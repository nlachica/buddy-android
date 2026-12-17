package app.buddy.assistant;

import android.content.Context;
import android.util.Log;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/**
 * 039: the MemoMind glasses as a front end. A plugin in the MemoMind app (glasses/ in the repo) polls /glasses/state on
 * McpServer's loopback port and draws it; a click on the glasses posts /glasses/event, which starts a voice turn as
 * "hey buddy" does. Local only (McpServer routes it before anything remote), off unless the setting is on, and a token
 * the plugin gets by a pairing card on the phone. The token lives in memory only, as long as the listener: see forget().
 *
 * The decisions are plain Java, so GlassesTest runs them: {@link #handle} on a {@link Phone}, {@link #view} on a
 * {@link Look}, {@link #tap} on a {@link Talk}. {@link Real} is the Android side.
 */
final class Glasses {
    private Glasses() {
    }

    private static final String TAG = "BuddyGlasses";
    /** The click that starts a turn. The plugin has the same constant (glasses/plugin/buddy.js, TALK). */
    static final String TALK_EVENT = "button", TALK_ACTION = "single";
    /** How long a reply stays on the glasses after its run ends, and a "didn't catch that". */
    static final long REPLY_MS = 60_000, NOTE_MS = 10_000;
    /** The longest text sent to the glasses (shortcut: not measured on the glasses, see decisions.md; one constant to change). */
    static final int MAX_TEXT = 280;
    /** A poll answers after this long at the latest; a test shortens it. */
    static long pollMs = 25_000;
    /** Looks at what is shown at most this often. */
    static final long LOOK_GAP_MS = 300;

    private static final java.util.regex.Pattern ORIGIN = java.util.regex.Pattern.compile("http://(127\\.0\\.0\\.1|localhost):[0-9]{1,5}");
    private static final java.util.regex.Pattern CODE = java.util.regex.Pattern.compile("[0-9]{6}");

    // ---------------------------------------------------------------- the seams

    /** What the phone shows now, as plain values. Built on the main thread by {@link Real#look}. */
    static final class Look {
        boolean listening, running, incognito, cardHidden;
        /** The waiting card's text (from any chat), or null. */
        String card;
        /** The shown chat's last reply (already plain text), and when its run ended. */
        String reply = "";
        long replyAt;
        /** A "didn't catch that" and when. */
        String note;
        long noteAt;
    }

    /** What a click does with the microphone and the chat. */
    interface Talk {
        /** Buddy already listens, Live voice is on, or the phone is in a call. */
        boolean busy();

        /** Starts listening; null when started, else why not. */
        String listen(Voice.Listener l);

        /** The listening was cut off: the words are kept as a draft, not sent. True when kept. */
        boolean draft(String text);

        /** Sends the words like "hey buddy" does (the reply is read aloud). An error message, or null. */
        String send(String text);
    }

    interface Phone {
        boolean on();

        /** What is shown now, or null when the main thread didn't answer. */
        Look look();

        Talk talk();

        /** The pairing card, with its code; true when it was approved. gone: the pairing is revoked or the caller left. */
        boolean ask(String code, BooleanSupplier gone) throws InterruptedException;

        /** Runs on the main thread; null when it didn't (timed out, threw). */
        <T> T onMain(Callable<T> block);
    }

    // ---------------------------------------------------------------- state: switch, token, change signal

    private static final Object lock = new Object();
    private static long ticks;
    /** Raised by forget(): a pairing or a poll that began before it is over. */
    private static volatile int generation;
    private static volatile String token;
    private static final java.util.concurrent.atomic.AtomicBoolean pairing = new java.util.concurrent.atomic.AtomicBoolean();
    /** The text of the last pairing card: Bubble.speakCard leaves it alone (it would open the microphone for a stranger). */
    static volatile String cardText;
    /** A "didn't catch that" for the glasses, and when it was said. */
    static volatile String note;
    static volatile long noteAt;

    static boolean on(Context c) {
        return c.getApplicationContext().getSharedPreferences("glasses", Context.MODE_PRIVATE).getBoolean("on", false);
    }

    static void setOn(Context c, boolean on) {
        c.getApplicationContext().getSharedPreferences("glasses", Context.MODE_PRIVATE).edit().putBoolean("on", on).apply();
        if (!on) forget();
        changed();
    }

    static boolean paired() {
        return token != null;
    }

    /** Something the glasses show may have changed: waiting polls look again. */
    static void changed() {
        synchronized (lock) {
            ticks++;
            lock.notifyAll();
        }
    }

    /** The token is gone and every waiting poll ends: switching off, a new pairing, McpServer binding or stopping. */
    static void forget() {
        synchronized (lock) {
            token = null;
            generation++;
            ticks++;
            lock.notifyAll();
        }
    }

    static boolean isPairCard(String text) {
        String mine = cardText;
        return mine != null && text != null && text.contains(mine);
    }

    // ---------------------------------------------------------------- what is shown

    static final class View {
        final String state, text, v;
        /** Milliseconds until what is shown changes by itself (a reply or note expires), or -1. */
        final long expiresIn;

        View(String state, String text, long expiresIn) {
            this.state = state;
            this.text = text;
            this.expiresIn = expiresIn;
            this.v = hash(state + "\n" + text);
        }
    }

    /**
     * What the glasses show, by priority: listening, waiting, thinking, note, reply, idle. A card from the phone only or an
     * incognito chat gives no text, nor does an incognito chat's reply: that stays on the phone.
     */
    static View view(Look l, long now) {
        if (l.listening) return new View("listening", "", -1);
        if (l.card != null) return new View("waiting", l.cardHidden ? "Waiting on the phone" : clip(l.card), -1);
        if (l.running) return new View("thinking", "", -1);
        if (l.note != null && now - l.noteAt < NOTE_MS) return new View("note", clip(l.note), l.noteAt + NOTE_MS - now);
        if (!l.reply.isEmpty() && now - l.replyAt < REPLY_MS) {
            return new View("reply", l.incognito ? "The reply is on the phone" : clip(l.reply), l.replyAt + REPLY_MS - now);
        }
        return new View("idle", "", -1);
    }

    static String clip(String s) {
        String t = s.trim();
        return t.length() <= MAX_TEXT ? t : t.substring(0, MAX_TEXT - 1).trim() + "…";
    }

    private static String hash(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 8; i++) b.append(String.format("%02x", h[i]));
            return b.toString();
        } catch (Exception e) {
            return s;
        }
    }

    // ---------------------------------------------------------------- the click

    /** The click: a turn starts, or why not. {result, reason}. Main thread. */
    static String[] tap(Talk t) {
        if (t.busy()) return new String[]{"busy", null};
        final boolean[] ended = {false};
        Voice.Listener l = new Voice.Listener() {
            @Override
            public void onPartial(String text) {
            }

            @Override
            public void onFinal(String text) {
                ended[0] = true;
                if (text == null || text.trim().isEmpty()) {
                    say("I didn't catch that");
                } else if (t.draft(text)) {
                    log("cut off, kept as a draft");
                } else {
                    String e = t.send(text);
                    log(e == null ? "heard, sent" : "heard, not sent: " + e);
                    if (e != null) say(e);
                }
            }

            @Override
            public void onNothing(String message) {
                ended[0] = true;
                log("heard nothing");
                say("I didn't catch that");
            }

            @Override
            public void onEnd(String message) {
                ended[0] = true;
                log("ended: " + message);
                say(message == null || message.isEmpty() ? "I didn't catch that" : message);
            }
        };
        String err = t.listen(l);
        if (err != null) return new String[]{"failed", err};
        if (ended[0]) return new String[]{"failed", "listening ended at once"};
        return new String[]{"listening", null};
    }

    /** The log line (never the words); a test replaces it, as Android's Log isn't there. */
    static java.util.function.Consumer<String> logger = line -> Log.i(TAG, line);

    private static void log(String line) {
        logger.accept(line);
    }

    private static void say(String text) {
        note = text;
        noteAt = System.currentTimeMillis();
        changed();
    }

    // ---------------------------------------------------------------- the calls

    static final class Reply {
        final int code;
        final Map<String, String> headers;
        final String body;

        Reply(int code, Map<String, String> headers, String body) {
            this.code = code;
            this.headers = headers;
            this.body = body;
        }
    }

    private static Reply json(int code, String origin, JSONObject o) {
        return new Reply(code, origin == null ? new LinkedHashMap<String, String>() : cors(origin), o.toString());
    }

    private static Reply error(int code, String origin, String why) {
        try {
            return json(code, origin, new JSONObject().put("error", why));
        } catch (org.json.JSONException e) {
            return new Reply(code, new LinkedHashMap<String, String>(), "{}");
        }
    }

    private static Map<String, String> cors(String origin) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Access-Control-Allow-Origin", origin);
        h.put("Access-Control-Allow-Headers", "authorization, content-type");
        h.put("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        h.put("Access-Control-Allow-Private-Network", "true");
        h.put("Access-Control-Max-Age", "600");
        h.put("Vary", "Origin");
        return h;
    }

    static boolean tokenOk(String auth) {
        String mine = token;
        if (mine == null || auth == null || !auth.startsWith("Bearer ")) return false;
        return MessageDigest.isEqual(auth.substring(7).trim().getBytes(StandardCharsets.UTF_8), mine.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * One call to /glasses/*. Order: a foreign Origin gets 403 and no CORS headers; the preflight is answered even when
     * the switch is off (else the page sees a network error, not "off"); off gives 403; the token gives 401, except
     * for pairing.
     */
    static Reply handle(String method, String path, String query, String auth, String origin, byte[] body, Phone ph) {
        if (origin == null || !ORIGIN.matcher(origin).matches()) return error(403, null, "origin");
        if ("OPTIONS".equals(method)) return new Reply(204, cors(origin), "");
        if (!ph.on()) return error(403, origin, "off");
        try {
            if ("/glasses/pair".equals(path) && "POST".equals(method)) return pair(origin, body, ph);
            if (!tokenOk(auth)) return error(401, origin, "token");
            if ("/glasses/state".equals(path) && "GET".equals(method)) return state(origin, auth, WebDevices.param(query, "v"), ph);
            if ("/glasses/event".equals(path) && "POST".equals(method)) return event(origin, auth, body, ph);
            return error(404, origin, "not found");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return error(503, origin, "interrupted");
        } catch (Exception e) {
            return error(400, origin, "bad request");
        }
    }

    /** A pairing: the plugin's code, a card on the phone with the same code, and the token once it is approved. */
    private static Reply pair(String origin, byte[] body, Phone ph) throws Exception {
        String code = new JSONObject(new String(body, StandardCharsets.UTF_8)).optString("code");
        if (!CODE.matcher(code).matches()) return error(400, origin, "code");
        if (!pairing.compareAndSet(false, true)) return error(409, origin, "busy");
        try {
            final int g = generation;
            boolean yes = ph.ask(code, () -> g != generation);
            byte[] b = new byte[32];
            new SecureRandom().nextBytes(b);
            StringBuilder t = new StringBuilder("gl-");
            for (byte x : b) t.append(String.format("%02x", x));
            synchronized (lock) { // atomic with forget(); the old token stays until here, and its polls wake on the change
                if (!yes || g != generation || !ph.on()) return error(403, origin, "denied");
                token = t.toString();
                ticks++;
                lock.notifyAll();
            }
            return json(200, origin, new JSONObject().put("token", t.toString()));
        } finally {
            pairing.set(false);
        }
    }

    /** The long poll: the state once it differs from v, or the same after pollMs. */
    private static Reply state(String origin, String auth, String v, Phone ph) throws Exception {
        final int g = generation;
        final long by = System.currentTimeMillis() + pollMs;
        long last = 0;
        View w = null;
        while (true) {
            if (g != generation || !ph.on() || !tokenOk(auth)) return !ph.on() ? error(403, origin, "off") : error(401, origin, "token");
            long now = System.currentTimeMillis();
            long seen;
            synchronized (lock) {
                seen = ticks;
            }
            if (now - last < LOOK_GAP_MS) Thread.sleep(LOOK_GAP_MS - (now - last));
            last = System.currentTimeMillis();
            Look l = ph.look();
            if (l != null) {
                w = view(l, last);
                if (!w.v.equals(v)) break;
            }
            long ms = by - last;
            if (w != null && w.expiresIn >= 0) ms = Math.min(ms, w.expiresIn + 5);
            if (ms <= 0) break;
            synchronized (lock) {
                if (ticks == seen) lock.wait(ms);
            }
            if (System.currentTimeMillis() >= by) break;
        }
        if (g != generation || !tokenOk(auth)) return error(401, origin, "token"); // revoked while it waited: no text
        if (!ph.on()) return error(403, origin, "off");
        if (w == null) return error(503, origin, "busy"); // the main thread never answered
        return json(200, origin, new JSONObject().put("v", w.v).put("state", w.state).put("text", w.text));
    }

    /** The glasses' own events: the talk click starts a turn, everything else is ignored (phase 2: nod and shake). */
    private static Reply event(String origin, String auth, byte[] body, Phone ph) throws Exception {
        JSONObject in = new JSONObject(new String(body, StandardCharsets.UTF_8));
        String result = "ignored", reason = null;
        if (TALK_EVENT.equals(in.optString("event")) && TALK_ACTION.equals(in.optString("action"))) {
            final int g = generation;
            final Talk talk = ph.talk();
            // one block on the main thread: the switch and token once more, then the busy check and the start
            String[] r = ph.onMain(() -> g != generation || !ph.on() || !tokenOk(auth) ? new String[]{"ignored", null} : tap(talk));
            if (r == null) r = new String[]{"failed", "Buddy didn't answer"};
            result = r[0];
            reason = r[1];
            log("click: " + result + (reason == null ? "" : " (" + reason + ")"));
        }
        JSONObject o = new JSONObject().put("result", result);
        if (reason != null) o.put("reason", reason);
        return json(200, origin, o);
    }

    // ---------------------------------------------------------------- the phone

    static final class Real implements Phone {
        private static boolean following;
        private final Context c;

        Real(Context c) {
            this.c = c.getApplicationContext();
        }

        @Override
        public boolean on() {
            return Glasses.on(c);
        }

        @Override
        public Look look() {
            return WebDevices.onMain(() -> {
                if (!following) { // the chats' changes wake the polls (once; here, on the main thread)
                    following = true;
                    ChatHub.get(c).addListener(new ChatHub.Listener() {
                        @Override
                        public void onChatsChanged() {
                            changed();
                        }

                        @Override
                        public void onMessage(Sessions.Session ses, Sessions.Msg msg) {
                            changed();
                        }
                    });
                }
                Look l = new Look();
                l.listening = Voice.listening();
                BuddyService svc = BuddyService.get();
                Bubble b = svc == null ? null : svc.bubble();
                if (b != null) {
                    l.card = b.pendingConfirmText();
                    l.cardHidden = l.card != null && WebDevices.hidden(b);
                }
                Sessions.Session s = ChatHub.get(c).sessions.current;
                if (s != null) {
                    l.running = s.running;
                    l.incognito = s.incognito;
                    l.reply = s.lastReply.isEmpty() ? "" : Ui.linkText(s.lastReply);
                    l.replyAt = s.updated;
                }
                l.note = note;
                l.noteAt = noteAt;
                return l;
            });
        }

        @Override
        public Talk talk() {
            return new Talk() {
                @Override
                public boolean busy() {
                    BuddyService svc = BuddyService.get();
                    return Voice.listening() || CodexLive.on() || (svc != null && svc.autoPauser().callNow());
                }

                @Override
                public String listen(Voice.Listener l) {
                    BuddyService svc = BuddyService.get();
                    Bubble b = svc == null ? null : svc.bubble();
                    if (b == null) return "Buddy's accessibility service isn't running";
                    if (!AudioRoute.picksInput(svc)) HeadsetMic.start(svc); // the glasses' microphone, as for a headset button
                    String err = b.talk(l);
                    if (err == null) diagnose();
                    return err;
                }

                /** Screen and lock now, and 1.5 s on whether Android silenced a recording while the turn is still open. No words. */
                private void diagnose() {
                    android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
                    android.app.KeyguardManager km = (android.app.KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
                    log("turn: screen on=" + pm.isInteractive() + ", locked=" + km.isKeyguardLocked());
                    new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                        if (!Voice.listening()) return;
                        try {
                            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                            java.util.List<android.media.AudioRecordingConfiguration> rec = am.getActiveRecordingConfigurations();
                            if (rec.isEmpty()) {
                                log("turn +1.5s: no active recording listed (sample unavailable)");
                                return;
                            }
                            int silenced = 0;
                            for (android.media.AudioRecordingConfiguration r : rec) if (r.isClientSilenced()) silenced++;
                            log("turn +1.5s: recordings=" + rec.size() + ", silenced=" + silenced);
                        } catch (RuntimeException e) {
                            log("turn +1.5s: sample unavailable");
                        }
                    }, 1500);
                }

                @Override
                public boolean draft(String text) {
                    if (!Voice.takeInterrupted()) return false;
                    BuddyService svc = BuddyService.get();
                    Bubble b = svc == null ? null : svc.bubble();
                    if (b != null) b.keepInBox(text);
                    return true;
                }

                @Override
                public String send(String text) {
                    return ChatHub.get(c).sendTalk(text, true);
                }
            };
        }

        @Override
        public boolean ask(String code, BooleanSupplier gone) throws InterruptedException {
            BuddyService svc = BuddyService.get();
            if (svc == null) return false;
            String text = c.getString(R.string.glasses_card_pair, code.substring(0, 3) + " " + code.substring(3));
            cardText = text;
            // the card closes when the request's socket does, or when the pairing is revoked
            final BooleanSupplier socket = McpServer.CALLER_GONE.get();
            McpServer.CALLER_GONE.set(() -> gone.getAsBoolean() || (socket != null && socket.getAsBoolean()));
            try {
                return WebDevices.askOnPhone(svc, text).startsWith("APPROVED");
            } finally {
                McpServer.CALLER_GONE.set(socket);
            }
        }

        @Override
        public <T> T onMain(Callable<T> block) {
            return WebDevices.onMain(block);
        }
    }
}
