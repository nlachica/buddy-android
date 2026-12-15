package app.buddy.assistant;

import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/**
 * The phone's microphone for programs in Buddy's Linux (Claude Code's /voice, Codex's dictation): raw 16-bit
 * mono PCM over a local socket. A stand-in `arecord` (linux/arecord) connects with a token. It only runs while
 * the Terminal is on screen, so nothing in Linux can listen in the background.
 */
final class MicServer {
    static final int PORT = 8766;

    interface Host {
        /** The microphone permission is missing: ask for it on screen. */
        void needMicPermission();

        void onListening(boolean on);
    }

    /** Loudness of what's being recorded (0..1), for a waveform. Called on a background thread. */
    interface Levels {
        void onLevel(float level);
    }

    static volatile Levels levels;

    // Dictation capture: recording starts the moment the user taps the mic, before the program's recorder
    // connects, so the first words aren't lost. A recorder that connects meanwhile gets everything from the tap.
    // Each recording has its own Capture, so one waiting in Claude's queue never mixes with the
    // one before it (still being sent while it's written).
    static final class Capture {
        final java.util.ArrayList<byte[]> chunks = new java.util.ArrayList<>();
        volatile boolean on = true, recording = true;
        /** A recorder has received everything captured, after the capture stopped. */
        volatile boolean drained;
        /** Since when a write to the phone's recognizer has been waiting (0: none): it isn't reading Buddy's audio. */
        volatile long writing;
        /** Its own loudness listener (null: {@link MicServer#levels}). */
        volatile Levels levels;
        int pullChunk, pullOff;
        /** A wake turn's: the wake-word detector's recorder feeds it ({@link MicServer#adopt}); no recorder of its own. */
        volatile boolean adopted;

        /** None (the microphone wasn't available): a recorder records live, as without a capture. */
        static Capture none() {
            Capture k = new Capture();
            k.on = k.recording = false;
            return k;
        }

        /** The user finished talking: stop the microphone; recorders still get what was captured. */
        void stop() {
            recording = false;
        }

        /** Over: forget its audio (its recorder stops getting it). */
        void end() {
            recording = false;
            on = false;
            levels = null;
            synchronized (chunks) {
                chunks.clear();
                pullChunk = pullOff = 0;
                chunks.notifyAll();
            }
            if (feed == this) feed = null;
            if (adoptedCap == this) adoptedCap = null;
        }
    }

    /** The latest capture (what the static calls below act on). */
    private static volatile Capture cur;

    static Capture current() {
        return cur;
    }
    /** The capture a recorder connecting now gets (Claude's queue); null: the latest. */
    static volatile Capture feed;
    /** The wake turn's capture, while it is on (see {@link #adopt}). */
    private static volatile Capture adoptedCap;
    /** Audio sessions of the AudioRecords MicServer runs, so WakeWord can tell them from other apps' recordings. */
    private static final java.util.Set<Integer> sessions = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static ServerSocket server;
    private static Host host;
    private static String token;
    private static volatile int active;

    private MicServer() {
    }

    /** Start accepting (Terminal visible). Writes a fresh token where the stand-in recorder reads it. */
    static synchronized void start(Context c, Host h) {
        host = h;
        if (server != null) return;
        try {
            byte[] b = new byte[16];
            new SecureRandom().nextBytes(b);
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            token = sb.toString();
            File f = new File(Linux.root(c), "root/.buddy/mic-token");
            f.getParentFile().mkdirs();
            try (FileOutputStream o = new FileOutputStream(f)) {
                o.write((token + "\n").getBytes(StandardCharsets.UTF_8));
            }
            server = new ServerSocket(PORT, 4, InetAddress.getByName("127.0.0.1"));
        } catch (IOException e) {
            server = null;
            return;
        }
        final ServerSocket s = server;
        final Context app = c.getApplicationContext();
        Thread t = new Thread(() -> {
            while (!s.isClosed()) {
                try {
                    Socket sock = s.accept();
                    new Thread(() -> serve(app, sock), "mic-client").start();
                } catch (IOException e) {
                    break;
                }
            }
        }, "mic-server");
        t.setDaemon(true);
        t.start();
    }

    /** Stop accepting and end any recording (Terminal left the screen). */
    static synchronized void stop() {
        host = null;
        if (server != null) {
            try {
                server.close();
            } catch (IOException ignored) {
            }
            server = null;
        }
    }

    /** Start recording now (the user tapped the mic). False if the microphone isn't available. */
    static boolean startCapture(Context c) {
        Capture a = adoptedCap;
        if (a != null && a.on) return true; // a wake turn's audio is already coming in, pre-roll first: keep it
        endCapture();
        return capture(c, null) != null;
    }

    /**
     * Start a new capture, leaving the ones before it as they are (Claude's queue ends each
     * itself); its loudness goes to lv. Null if the microphone isn't available.
     */
    static Capture capture(Context c, Levels lv) {
        Capture a = adoptedCap;
        if (a != null && a.on) { // a wake turn's: the detector's recorder stays open and feeds it, so no second recorder
            a.levels = lv;
            cur = a;
            return a;
        }
        if (c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return null;
        int rate = 16000, ch = AudioFormat.CHANNEL_IN_MONO;
        int min = AudioRecord.getMinBufferSize(rate, ch, AudioFormat.ENCODING_PCM_16BIT);
        final AudioRecord r;
        try {
            r = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, ch, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, rate));
            if (r.getState() != AudioRecord.STATE_INITIALIZED) {
                r.release();
                return null;
            }
            r.startRecording();
        } catch (Exception e) {
            return null;
        }
        final int session = r.getAudioSessionId();
        sessions.add(session);
        final Capture k = new Capture();
        k.levels = lv;
        cur = k;
        Thread t = new Thread(() -> {
            byte[] buf = new byte[1280]; // 40 ms
            long kept = 0;
            while (k.recording) {
                int n = r.read(buf, 0, buf.length);
                if (n < 0) break;
                if (n == 0) continue;
                // all of it is kept (recorders and Redo replay it from the start): at most this much, then it stops
                if ((kept += n) > MicRules.CAPTURE_MAX_BYTES) break;
                byte[] chunk = java.util.Arrays.copyOf(buf, n);
                synchronized (k.chunks) {
                    if (!k.on) break;
                    k.chunks.add(chunk);
                    k.chunks.notifyAll();
                }
                Levels own = k.levels, lvl = own != null ? own : levels;
                if (lvl != null) lvl.onLevel(loudness(chunk, n));
            }
            k.recording = false;
            try {
                r.stop();
            } catch (Exception ignored) {
            }
            r.release();
            sessions.remove(session);
            synchronized (k.chunks) {
                k.chunks.notifyAll();
            }
        }, "mic-capture");
        t.start();
        return k;
    }

    /** For a reader in Buddy itself (ChatGPT voice): the next captured audio, at most max bytes, from the start. */
    static byte[] pull(int max) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(max);
        Capture k = cur;
        if (k == null) return out.toByteArray();
        synchronized (k.chunks) {
            while (out.size() < max && k.pullChunk < k.chunks.size()) {
                byte[] c = k.chunks.get(k.pullChunk);
                int n = Math.min(c.length - k.pullOff, max - out.size());
                out.write(c, k.pullOff, n);
                k.pullOff += n;
                if (k.pullOff == c.length) {
                    k.pullChunk++;
                    k.pullOff = 0;
                }
            }
        }
        return out.toByteArray();
    }

    static boolean recording() {
        Capture k = cur;
        return k != null && k.recording;
    }

    /** The user finished talking: stop the microphone; recorders still get what was captured. */
    static void stopCapture() {
        Capture k = cur;
        if (k != null) k.stop();
    }

    /** Dictation over: forget the captured audio. */
    static void endCapture() {
        Capture k = cur;
        if (k != null) k.end();
    }

    /** This audio session is one of the recordings MicServer runs (the Terminal's, a dictation's), not another app's. */
    static boolean mine(int session) {
        return sessions.contains(session);
    }

    /** A program in Buddy's Linux is recording through the socket now. */
    static boolean serving() {
        return active > 0;
    }

    /**
     * A wake turn takes the capture: the detector's recorder stays open and feeds it (pre-roll first) instead of a
     * recorder of ours. Null when another capture is recording on its own.
     */
    static synchronized Capture adopt() {
        Capture k = cur;
        if (k != null && k.on && k.recording && !k.adopted) return null;
        if (k != null && k != adoptedCap) k.end();
        k = new Capture();
        k.adopted = true;
        cur = adoptedCap = k;
        return k;
    }

    /** Audio for an adopted capture. False (nothing kept) once it is over: ended, stopped, or too long. */
    static boolean feedAdopted(Capture k, byte[] chunk) {
        if (!k.adopted || !k.on || !k.recording) return false;
        synchronized (k.chunks) {
            if (!k.on) return false;
            k.chunks.add(chunk);
            k.chunks.notifyAll();
        }
        Levels own = k.levels, lvl = own != null ? own : levels;
        if (lvl != null) lvl.onLevel(loudness(chunk, chunk.length));
        return true;
    }

    /** The turn is over: end the capture, if it is still this one. */
    static void release(Capture k) {
        if (k != null) k.end();
    }

    /** A wake turn's capture is the current one and still on. */
    static boolean adopted() {
        Capture k = adoptedCap;
        return k != null && k.on;
    }

    /** Whether the Terminal's recorder may be given a captured buffer: Claude's dictation is the engine listening. */
    static boolean shares(boolean captureOn, boolean claudeListening, int rate, int channels) {
        return captureOn && claudeListening && rate == 16000 && channels == 1;
    }

    /**
     * The phone's recognizer fed from a capture (Android 13+): everything from the tap, then live,
     * and the end of the stream once the capture has stopped and all of it is written (the recognizer then finishes).
     */
    static void pump(Capture k, OutputStream out) {
        int i = 0;
        try (OutputStream o = out) {
            while (k.on) {
                byte[] next = null;
                boolean live;
                synchronized (k.chunks) {
                    if (i < k.chunks.size()) next = k.chunks.get(i++);
                    live = k.recording;
                    if (next == null && live) {
                        k.chunks.wait(200);
                        continue;
                    }
                }
                if (next == null) break; // (stopped, all written)
                k.writing = android.os.SystemClock.uptimeMillis();
                o.write(next);
                k.writing = 0;
            }
            // a little silence after the last word, at its pace, so the recognizer gets to show it before the end
            byte[] quiet = new byte[1280];
            for (int n = 0; n < 20 && k.on; n++) {
                k.writing = android.os.SystemClock.uptimeMillis();
                o.write(quiet);
                k.writing = 0;
                Thread.sleep(40);
            }
        } catch (Exception ignored) {
        }
    }

    /** Captured audio from the start, then live; silence once it's all sent (the recorder decides when to stop). */
    static void streamCapture(Capture k, OutputStream out) throws IOException, InterruptedException {
        int i = 0;
        byte[] silence = new byte[1280];
        while (server != null && k.on) {
            byte[] next = null;
            boolean live;
            synchronized (k.chunks) {
                if (i < k.chunks.size()) next = k.chunks.get(i++);
                live = k.recording;
                if (next == null && live) {
                    k.chunks.wait(200);
                    continue;
                }
            }
            if (next != null) {
                out.write(next);
            } else {
                k.drained = true;
                out.write(silence);
                Thread.sleep(40);
            }
        }
    }

    private static void serve(Context c, Socket sock) {
        AudioRecord rec = null;
        boolean counted = false; // listening(+1) was done: only then is there a -1 to pair with it
        try (Socket s = sock) {
            s.setTcpNoDelay(true);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String first = in.readLine(); // "<token> <rate> <channels>"
            String[] p = first == null ? new String[0] : first.trim().split("\\s+");
            if (p.length < 1 || !p[0].equals(token)) return;
            int rate = p.length > 1 ? Integer.parseInt(p[1]) : 16000;
            int channels = p.length > 2 && "2".equals(p[2]) ? 2 : 1;
            if (c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                Host h = host;
                if (h != null) h.needMicPermission();
                return;
            }
            Capture k = feed != null ? feed : cur;
            if (shares(k != null && k.on, ClaudeDictation.active(), rate, channels)) {
                streamCapture(k, s.getOutputStream());
                return;
            }
            int chMask = channels == 2 ? AudioFormat.CHANNEL_IN_STEREO : AudioFormat.CHANNEL_IN_MONO;
            int min = AudioRecord.getMinBufferSize(rate, chMask, AudioFormat.ENCODING_PCM_16BIT);
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, chMask,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, rate)); // ~0.5 s of buffer
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) return;
            rec.startRecording();
            sessions.add(rec.getAudioSessionId());
            listening(+1);
            counted = true;
            OutputStream out = s.getOutputStream();
            byte[] buf = new byte[Math.max(min, 3200)];
            while (server != null) {
                int n = rec.read(buf, 0, buf.length);
                if (n < 0) break;
                if (n > 0) {
                    out.write(buf, 0, n); // throws once the program stops reading (recording done)
                    Levels lv = levels;
                    if (lv != null) lv.onLevel(loudness(buf, n));
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (rec != null) {
                try {
                    rec.stop();
                } catch (Exception ignored) {
                }
                sessions.remove(rec.getAudioSessionId());
                rec.release();
            }
            if (counted) listening(-1);
        }
    }

    /** RMS of 16-bit little-endian samples, on a -50..-10 dBFS scale mapped to 0..1. */
    static float loudness(byte[] b, int n) {
        double sum = 0;
        int count = n / 2;
        for (int i = 0; i + 1 < n; i += 2) {
            int v = (short) ((b[i] & 0xff) | (b[i + 1] << 8));
            sum += (double) v * v;
        }
        if (count == 0 || sum == 0) return 0;
        double db = 20 * Math.log10(Math.sqrt(sum / count) / 32768.0);
        return (float) Math.max(0, Math.min(1, (db + 50) / 40));
    }

    private static synchronized void listening(int d) { // several clients can come and go at once
        boolean was = active > 0;
        active += d;
        boolean now = active > 0;
        Host h = host;
        if (h != null && was != now) h.onListening(now);
    }
}
