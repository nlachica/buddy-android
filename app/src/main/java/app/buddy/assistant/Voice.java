package app.buddy.assistant;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.io.File;

import java.util.ArrayList;

/** Speech in (Android's recognizer) and speech out (text-to-speech) for chats. Main thread only. */
final class Voice {
    interface Listener {
        void onPartial(String text);

        void onFinal(String text);

        /** Stopped without a result (silence, error, cancelled). message may be null. */
        void onEnd(String message);

        /** Stopped because nothing was heard (an error is onEnd): a listener that tells the two apart overrides this. */
        default void onNothing(String message) {
            onEnd(message);
        }

        /** Microphone loudness, 0..1, many times a second while recording. */
        default void onLevel(float level) {
        }

        /** What's happening when not simply recording ("Starting Claude…", "Transcribing…"); null: recording. */
        default void onStatus(String status) {
        }
    }

    /**
     * The mic is held or locked (ManualMic). No pause or longest recording ends the listening
     * then: only the user's send does; and it counts as listening between the phone recognizer's restarts.
     */
    static boolean held;

    /** {@link #held} changes: KeepAwake looks again (an Undo of a take still coming ends it with no listener told). */
    static void setHeld(boolean on) {
        if (held == on) return;
        held = on;
        screenHold();
    }

    private static SpeechRecognizer recognizer;
    /** The phone's recognizer hears Buddy's own recording, from the tap (Android 13+). */
    private static MicServer.Capture phoneCap;
    private static android.os.ParcelFileDescriptor phoneIn;
    /** The recognizer's latest words: fed Buddy's audio, its final result comes empty, so these are the words. */
    private static String phonePartial = "";
    private static long phonePartialAt;
    private static Listener current;
    private static TextToSpeech tts;
    private static boolean ttsReady;
    /** The engine package {@link #tts} was created with: when the phone's default changes, it is recreated. */
    private static String boundEngine;
    /** Counts recreated engines: a stale instance's callback (shut down mid-start) must not touch the new one. */
    private static int ttsGen;
    private static String pending;
    /**
     * The voice the engine started with (the one chosen in the phone's settings: a Marmalade alias, say). A reply in
     * another language switches the language; the next one back in this language gets this voice again, not the
     * engine's default for the language.
     */
    private static android.speech.tts.Voice userVoice;

    private Voice() {
    }

    static boolean micAllowed(Context c) {
        return c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Asks for the microphone, saying first which answer to give: one given "Only this time" ends when Buddy has been
     * out of sight for a minute, which Android does by stopping Buddy, a task that is running included (issue #54).
     */
    static void askMic(android.app.Activity a, int code) {
        android.widget.Toast.makeText(a, R.string.voice_mic_while_using, android.widget.Toast.LENGTH_LONG).show();
        a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, code);
    }

    static boolean listening() {
        return held || current != null || ClaudeDictation.active() || CodexDictation.active() || Parakeet.active();
    }

    /**
     * 031: a microphone is really taking words now: Buddy's own recording until the user finished (or a pause ended
     * it), or the phone's recognizer until it saw the end of speech. {@link #listening()} also holds while an engine
     * waits for its transcript, and between a held mic's runs.
     */
    static boolean capturing() {
        return MicServer.recording() || (current != null && !phoneSpoken);
    }

    /** An engine is listening now (not only {@link #held} between two runs of one). */
    static boolean engineListening() {
        return current != null || ClaudeDictation.active() || CodexDictation.active() || Parakeet.active();
    }

    /** Listening now goes through the phone's recognizer, which ends by itself on a pause. */
    static boolean endsByItself(Context c) {
        String e = Prefs.voiceEngine(c), lang = Prefs.voiceLang(c);
        if ("claude".equals(e)) return !ClaudeDictation.supports(lang);
        if ("chatgpt".equals(e)) return false;
        if ("parakeet".equals(e)) return !Parakeet.supports(lang);
        return true;
    }

    /** Languages offered for voice: {BCP-47 tag, name}. */
    static final String[][] LANGUAGES = {
            {"en-US", "English"}, {"fr-FR", "Français"}, {"de-DE", "Deutsch"}, {"ar-TN", "العربية · تونس"},
            {"ar-SA", "العربية"}, {"es-ES", "Español"}, {"it-IT", "Italiano"}, {"pt-PT", "Português"},
            {"nl-NL", "Nederlands"}, {"tr-TR", "Türkçe"}, {"ru-RU", "Русский"}, {"ja-JP", "日本語"},
    };

    static String languageName(String tag) {
        for (String[] l : LANGUAGES) if (l[0].equals(tag)) return l[1];
        return tag;
    }

    /** Warm up the chosen engine (a chat or the bubble opened) so the first tap on the mic is quick. */
    static void prepare(Context c) {
        String engine = Prefs.voiceEngine(c), lang = Prefs.voiceLang(c);
        if ("claude".equals(engine) && ClaudeDictation.supports(lang)) ClaudeDictation.prepare(c, lang);
        else if ("chatgpt".equals(engine)) CodexDictation.prepare(c);
        else if ("parakeet".equals(engine) && Parakeet.supports(lang)) Parakeet.prepare(c);
    }

    /** This language is heard by the phone's recognizer, not the chosen engine (which doesn't have it). */
    static boolean phoneFor(Context c, String tag) {
        String e = Prefs.voiceEngine(c);
        return ("claude".equals(e) && !ClaudeDictation.supports(tag)) || ("parakeet".equals(e) && !Parakeet.supports(tag));
    }

    /** Start listening. Returns an error message, or null when started. */
    static String listen(Context c, Listener given) {
        return listen(c, given, false);
    }

    /**
     * Queue, with Claude's dictation: if the only listening is earlier recordings still being
     * written, this one doesn't cancel them but waits in line (recording from now), its words coming after theirs.
     */
    static String listen(Context c, Listener given, boolean queue) {
        return listen(c, given, queue, null);
    }

    /** audio: a recording kept by {@link #detach} (Redo), written instead of listening to the microphone. */
    static String listen(Context c, Listener given, boolean queue, MicServer.Capture audio) {
        if (!micAllowed(c)) return c.getString(R.string.voice_mic_needed);
        if (CodexLive.on()) return c.getString(R.string.live_mic_busy); // the call has the microphone
        if (!(queue && queues(c) && ClaudeDictation.onlyWriting())) stopListening();
        interrupted = false;
        // the detector's microphone closes before the recognizer (another app) starts, unless a wake window just took MicServer
        if (!WakeWord.release()) return c.getString(R.string.dictation_mic_failed);
        stopSpeaking();
        AudioRoute.use(c);
        final Listener e = endpoint(c, given), l = holdingScreen(e); // (e: what endpoint() watches, for unwatchOnError)
        screenHold(); // On while it listens, off when it's done (see KeepAwake)
        SpeechPause.listen(c); // before the microphone starts, so it hears the user and not the video (#56)
        String lang = Prefs.voiceLang(c);
        // Claude's dictation (on the user's Claude plan) for the languages it supports; otherwise the phone's
        if ("claude".equals(Prefs.voiceEngine(c)) && ClaudeDictation.supports(lang)) {
            return unwatchOnError(e, ClaudeDictation.listen(c, lang, l, given, audio));
        }
        if ("chatgpt".equals(Prefs.voiceEngine(c))) return unwatchOnError(e, CodexDictation.listen(c, l));
        // Parakeet on this phone, for the languages it has (its pause is the microphone's loudness: it shows no words
        // while the user talks, so endpoint()'s words rule never ends it)
        if ("parakeet".equals(Prefs.voiceEngine(c)) && Parakeet.supports(lang)) return unwatchOnError(e, Parakeet.listen(c, l));
        if (!SpeechRecognizer.isRecognitionAvailable(c)) return unwatchOnError(e, c.getString(R.string.voice_no_recognizer));
        current = l;
        // Buddy's own recording for the mic by hand; hands-free listening (cards, talk, notes) as before, on the
        // recognizer's own microphone
        startPhone(c, l, lang, (held || MicServer.adopted()) && ownAudio(c));
        return null;
    }

    /** Which recognizer run is the current one (an abandoned one's callbacks are dropped). */
    private static Object phoneRun;
    /** The phone's recognizer saw the end of speech (031: it no longer takes words). */
    private static boolean phoneSpoken;
    /** When the recognizer was started, for a fed one that fails early (see {@link #notReading}). */
    private static long phoneStartedAt;

    /** A "hey buddy" turn can hand the detector's audio to the input in use (Claude, ChatGPT, Parakeet, or Phone while it reads it). */
    static boolean takesFeed(Context c) {
        String engine = Prefs.voiceEngine(c), lang = Prefs.voiceLang(c);
        if ("claude".equals(engine) && ClaudeDictation.supports(lang)) return true;
        if ("chatgpt".equals(engine)) return true;
        if ("parakeet".equals(engine) && Parakeet.supports(lang)) return true;
        return ownAudio(c);
    }

    /** A foreign recording cancelled a wake turn: if its window was fed to the phone's recognizer, that counts against feeding. */
    static void fedCancelled() {
        if (phoneCap != null && phoneCap.adopted) notReading(BuddyApp.context());
    }

    /**
     * What a phone recognizer error means to the listener: the user said nothing (no match, or a timeout, which is how
     * silence arrives) or it failed. A pure function, tested without a phone.
     */
    static boolean isNothing(int error) {
        return error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
    }

    /**
     * The phone's recognizer. own: it hears Buddy's recording, from the tap (Android 13+), through a small pipe; if
     * it doesn't read it (it opened its own microphone instead), it's started again on its own microphone.
     */
    private static void startPhone(final Context c, final Listener l, final String lang, boolean own) {
        final Object run = new Object();
        // the mic by hand: the words heard stand when the recognizer ends with no result (fed Buddy's audio, its final
        // result comes empty). Hands-free (a card's answer, talk, a note), a rejected guess answers nothing, as before
        final boolean keepHeard = held || own;
        phoneRun = run;
        phoneSpoken = false;
        phoneStartedAt = android.os.SystemClock.elapsedRealtime();
        // Recording starts now, in Buddy; the recognizer gets it all once it's up (no first words lost)
        if (own) {
            // a wake turn's audio comes from the detector and never ends by itself: its pause ends it (EndOfSpeech)
            final EndOfSpeech eos = MicServer.adopted() ? new EndOfSpeech(Prefs.voicePauseMs(c)) : null;
            final boolean[] over = {false};
            phoneCap = MicServer.capture(c.getApplicationContext(), v -> ends.post(() -> {
                if (current != l) return;
                l.onLevel(v);
                if (eos != null && !over[0] && eos.feed(v)) {
                    over[0] = true;
                    finishListening();
                }
            }));
            if (phoneCap != null) {
                try {
                    android.os.ParcelFileDescriptor[] p = android.os.ParcelFileDescriptor.createPipe();
                    phoneIn = p[0];
                    try { // small: one that doesn't read it is found out quickly (the audio waits in the capture meanwhile)
                        android.system.Os.fcntlInt(p[1].getFileDescriptor(), 1031 /* F_SETPIPE_SZ */, 4096);
                    } catch (Exception ignored) {
                    }
                    final MicServer.Capture k = phoneCap;
                    final java.io.OutputStream out = new android.os.ParcelFileDescriptor.AutoCloseOutputStream(p[1]);
                    new Thread(() -> {
                        MicServer.pump(k, out);
                        final long in = android.os.SystemClock.uptimeMillis();
                        ends.post(new Runnable() { // all of it in (after Pause or Send): once its words settle, it finishes
                            @Override
                            public void run() {
                                if (current != l || phoneCap != k || k.recording || recognizer == null) return;
                                long now = android.os.SystemClock.uptimeMillis();
                                if (now - phonePartialAt < 400 && now - in < 2000) {
                                    ends.postDelayed(this, 100);
                                    return;
                                }
                                recognizer.stopListening();
                            }
                        });
                    }, "phone-pump").start();
                    watchPipe(c, l, lang, run, k);
                } catch (java.io.IOException e) {
                    phoneCap.end();
                    phoneCap = null;
                }
            }
        }
        if (phoneCap == null) {
            // the recognizer records by itself: a wake turn's fed audio is let go, and the detector's recorder closed first
            // (two recorders on the microphone); if that one stays open the turn ends, the recognizer doesn't start
            if (!freeMicrophone(l, c.getString(R.string.dictation_mic_failed), WakeWord::unfed, WakeWord::release, Voice::finish)) return;
        }
        phonePartial = "";
        l.onStatus(phoneCap != null ? null : c.getString(R.string.voice_starting));
        recognizer = SpeechRecognizer.createSpeechRecognizer(c.getApplicationContext());
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override
            public void onPartialResults(Bundle b) {
                if (phoneRun != run) return; // (abandoned: started again on its own microphone)
                String t = best(b);
                if (t != null && !t.trim().isEmpty() && current == l) {
                    if (!t.equals(phonePartial)) phonePartialAt = android.os.SystemClock.uptimeMillis();
                    phonePartial = t;
                }
                if (t != null && current == l) l.onPartial(t);
            }

            @Override
            public void onResults(Bundle b) {
                if (phoneRun != run) return; // (abandoned: started again on its own microphone)
                String t = best(b), said = phonePartial;
                finish();
                phoneResult(l, t, said, keepHeard, c.getString(R.string.voice_didnt_catch));
            }

            @Override
            public void onError(int error) {
                if (phoneRun != run) return; // (abandoned: started again on its own microphone)
                String said = phonePartial;
                // a wake turn's fed window that failed within seconds: the recognizer may not read Buddy's audio (see notReading)
                boolean fedEarly = phoneCap != null && phoneCap.adopted && !isNothing(error) && error != SpeechRecognizer.ERROR_CLIENT
                        && android.os.SystemClock.elapsedRealtime() - phoneStartedAt < 3000;
                finish();
                if (fedEarly) notReading(c);
                phoneFailure(l, error, said, keepHeard, c.getString(R.string.voice_didnt_catch),
                        c.getString(R.string.voice_error, error));
            }

            @Override
            public void onReadyForSpeech(Bundle b) {
                if (phoneRun != run) return; // (abandoned: started again on its own microphone)
                phoneReadyAt = android.os.SystemClock.uptimeMillis();
                if (current == l) l.onStatus(null);
            }

            @Override
            public void onRmsChanged(float rms) { // about -2 (quiet) to 10 dB (loud)
                if (phoneRun != run) return; // (abandoned: started again on its own microphone)
                if (current == l && phoneCap == null) l.onLevel(Math.max(0f, Math.min(1f, (rms + 2f) / 12f)));
            }

            @Override public void onBeginningOfSpeech() {}
            @Override public void onBufferReceived(byte[] buf) {}
            @Override
            public void onEndOfSpeech() {
                if (phoneRun != run) return; // (abandoned: started again on its own microphone)
                phoneSpoken = true;
                if (current == l) l.onStatus(c.getString(R.string.voice_finishing));
            }
            @Override public void onEvent(int type, Bundle b) {}
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang);
        ArrayList<String> langs = new ArrayList<>(java.util.Arrays.asList(Prefs.voiceLangs(c).split(",")));
        if (langs.size() > 1 && android.os.Build.VERSION.SDK_INT >= 33) {
            // detect which of the user's languages is being spoken
            i.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, langs);
        }
        if (langs.size() > 1 && android.os.Build.VERSION.SDK_INT >= 34) {
            // and follow a switch of language mid-sentence
            i.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, langs);
        }
        if (phoneIn != null) {
            i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, phoneIn)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, android.media.AudioFormat.ENCODING_PCM_16BIT)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, 16000)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1);
        }
        phoneReadyAt = 0;
        recognizer.startListening(i);
    }

    private static long phoneReadyAt;

    /** How a run of the phone's recognizer with a result ends. said: the last words heard, kept if keepHeard. */
    static void phoneResult(Listener l, String result, String said, boolean keepHeard, String didntCatch) {
        String t = (result == null || result.trim().isEmpty()) && keepHeard ? said : result;
        if (t != null && !t.trim().isEmpty()) l.onFinal(t.trim());
        else l.onNothing(didntCatch);
    }

    /** How a failed run ends: kept words stand, silence is "nothing" (a wake turn listens once more), the rest ends it. */
    static void phoneFailure(Listener l, int error, String said, boolean keepHeard, String didntCatch, String failed) {
        // (heard, then "no match" at the end of Buddy's audio: the words stand)
        if (keepHeard && !said.trim().isEmpty() && isNothing(error)) l.onFinal(said.trim());
        else if (isNothing(error)) l.onNothing(didntCatch);
        else l.onEnd(error == SpeechRecognizer.ERROR_CLIENT ? null : failed);
    }

    /**
     * fork 032: before the recognizer records by itself, a wake turn's fed audio is let go (unfed) and the detector's
     * recorder closed (release). One that stays open ends the turn: false, and the recognizer must not start.
     */
    static boolean freeMicrophone(Listener l, String failed, Runnable unfed, java.util.function.BooleanSupplier release,
                                  Runnable finish) {
        unfed.run();
        if (release.getAsBoolean()) return true;
        finish.run();
        l.onEnd(failed);
        return false;
    }

    /**
     * Does the recognizer read Buddy's audio? Its pipe is tiny, so if nobody reads, Buddy's write
     * waits. Over 2 s waiting, counted only once the recognizer says it's ready (a cold start is no proof), means it
     * opened its own microphone: this run goes on there at once; twice (two runs) and this recognizer always does.
     */
    private static void watchPipe(final Context c, final Listener l, final String lang, final Object run, final MicServer.Capture k) {
        ends.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (phoneRun != run || current != l || phoneCap != k || !k.on) return;
                long w = k.writing, now = android.os.SystemClock.uptimeMillis();
                if (w != 0 && phoneReadyAt != 0 && now - Math.max(w, phoneReadyAt) > 2000) {
                    notReading(c);
                    phoneRun = null; // (its callbacks dropped)
                    if (recognizer != null) {
                        recognizer.destroy();
                        recognizer = null;
                    }
                    k.end();
                    phoneCap = null;
                    closePhoneIn();
                    startPhone(c, l, lang, false);
                    return;
                }
                ends.postDelayed(this, 250);
            }
        }, 250);
    }

    /** The recognizer chosen in Android's settings, and its version: what a "doesn't read Buddy's audio" is about. */
    private static String recognizerId(Context c) {
        String comp = android.provider.Settings.Secure.getString(c.getContentResolver(), "voice_recognition_service");
        if (comp == null || comp.isEmpty()) return "default";
        try {
            String pkg = android.content.ComponentName.unflattenFromString(comp).getPackageName();
            return comp + "@" + c.getPackageManager().getPackageInfo(pkg, 0).getLongVersionCode();
        } catch (Exception e) {
            return comp;
        }
    }

    private static android.content.SharedPreferences ownPrefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("voice_own_audio", Context.MODE_PRIVATE);
    }

    /** Buddy's audio for the phone's recognizer: Android 13+, unless it was found twice not to read it. */
    private static boolean ownAudio(Context c) {
        return readsOwnAudio(android.os.Build.VERSION.SDK_INT, ownPrefs(c).getInt(recognizerId(c), 0));
    }

    /** failures: how often this recognizer was found not to read Buddy's audio (see notReading). */
    static boolean readsOwnAudio(int sdk, int failures) {
        return sdk >= 33 && failures < 2;
    }

    private static void notReading(Context c) {
        String id = recognizerId(c);
        ownPrefs(c).edit().putInt(id, ownPrefs(c).getInt(id, 0) + 1).apply();
    }

    private static void closePhoneIn() {
        if (phoneIn != null) {
            try {
                phoneIn.close();
            } catch (java.io.IOException ignored) {
            }
            phoneIn = null;
        }
    }

    /** The listening that endpoint() watches now: an earlier one's timer must not end a later one. */
    private static Listener watched;
    private static final android.os.Handler ends = new android.os.Handler(android.os.Looper.getMainLooper());

    /**
     * The screen stays on while Buddy listens. Nothing held it: a long message outlasted
     * the screen timeout, and the screen going off ended the listening (the panel closes, the chat pauses) with the
     * words lost. KeepAwake holds it while listening() (unlocked only); this asks it to look again, after the engine
     * has taken or dropped the listening (posted).
     */
    private static void screenHold() {
        Glasses.changed(); // 039: the glasses show whether Buddy listens
        ends.post(() -> {
            BuddyService s = BuddyService.get();
            if (s != null) s.keepAwake().update();
        });
    }

    /** The listener, telling KeepAwake when the listening ends (with words or without). */
    private static Listener holdingScreen(final Listener l) {
        return new Listener() {
            @Override
            public void onPartial(String text) {
                l.onPartial(text);
            }

            @Override
            public void onFinal(String text) {
                l.onFinal(text);
                screenHold();
            }

            @Override
            public void onEnd(String message) {
                l.onEnd(message);
                screenHold();
            }

            @Override
            public void onNothing(String message) {
                l.onNothing(message);
                screenHold();
            }

            @Override
            public void onLevel(float level) {
                l.onLevel(level);
            }

            @Override
            public void onStatus(String status) {
                l.onStatus(status);
            }
        };
    }

    /**
     * Buddy's own end of listening (issue #60), on top of the engine's: done once the words heard so far haven't
     * changed for the chosen pause after the user started speaking, or at the longest recording. Noise around (music,
     * a car) keeps the engine listening, as it waits for quiet; it doesn't make new words, so this pause still ends.
     */
    private static Listener endpoint(Context c, final Listener l) {
        final long pause = Prefs.voicePauseMs(c), max = Prefs.voiceMaxMs(c);
        if (pause <= 0 && max <= 0) return l; // Auto: the engine decides, as before
        final long started = android.os.SystemClock.elapsedRealtime();
        // Parakeet's words come a piece at a time (15 s or more each): no pause between them is the user's, so only
        // the longest recording applies (its own pause is the microphone's loudness)
        final boolean words = !silentWhileListening(c);
        final Listener[] me = new Listener[1];
        final String[] last = {""};
        final long[] changed = {0};
        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (watched != me[0]) return;
                long now = android.os.SystemClock.elapsedRealtime();
                boolean pauseDone = !held && words && pause > 0 && !last[0].trim().isEmpty() && now - changed[0] >= pause;
                if ((!held && max > 0 && now - started >= max) || pauseDone) {
                    watched = null;
                    finishListening(); // what was heard goes out, as a tap would send it
                    return;
                }
                ends.postDelayed(this, 200);
            }
        };
        me[0] = new Listener() {
            @Override
            public void onPartial(String text) {
                String t = text == null ? "" : text;
                if (!t.equals(last[0])) {
                    last[0] = t;
                    changed[0] = android.os.SystemClock.elapsedRealtime();
                }
                l.onPartial(text);
            }

            @Override
            public void onFinal(String text) {
                if (watched == me[0]) watched = null;
                l.onFinal(text);
            }

            @Override
            public void onEnd(String message) {
                if (watched == me[0]) watched = null;
                l.onEnd(message);
            }

            @Override
            public void onNothing(String message) {
                if (watched == me[0]) watched = null;
                l.onNothing(message);
            }

            @Override
            public void onLevel(float level) {
                l.onLevel(level);
            }

            @Override
            public void onStatus(String status) {
                l.onStatus(status);
            }
        };
        watched = me[0];
        ends.postDelayed(tick, 200);
        return me[0];
    }

    /** Listening didn't start (error): endpoint()'s timer has nothing to end. */
    private static String unwatchOnError(Listener l, String error) {
        if (error != null && watched == l) watched = null;
        return error;
    }

    /** Stop listening now; whatever was heard so far is delivered as the final result. */
    static void finishListening() {
        if (ClaudeDictation.active()) {
            ClaudeDictation.finish();
            return;
        }
        if (CodexDictation.active()) {
            CodexDictation.finish();
            return;
        }
        if (Parakeet.active()) {
            Parakeet.finish();
            return;
        }
        if (phoneCap != null) { // (its own audio: the stream ends once all of it is in; the recognizer then finishes)
            phoneCap.stop();
            final SpeechRecognizer r = recognizer;
            ends.postDelayed(() -> {
                if (recognizer == r && r != null) r.stopListening(); // (in case it waits for more)
            }, 4500); // (after the trailing silence and the words settling)
            return;
        }
        if (recognizer != null) recognizer.stopListening();
    }

    /**
     * The listening was interrupted (screen off, panel closed, chat left), not cancelled by
     * the user: what was heard so far is kept as a draft in the box instead of being thrown away or sent.
     */
    private static boolean interrupted;

    static void interruptListening() {
        interrupted = true;
        finishListening();
    }

    /** True once after an interrupted listening: its final text goes to the box as a draft, not sent. */
    static boolean takeInterrupted() {
        boolean was = interrupted;
        interrupted = false;
        return was;
    }

    /** The engine shows no words while it listens (Parakeet): the box shows the dots instead. */
    static boolean silentWhileListening(Context c) {
        return "parakeet".equals(Prefs.voiceEngine(c)) && Parakeet.supports(Prefs.voiceLang(c));
    }

    /** Listening goes through Claude's dictation, which can queue recordings (see listen). */
    static boolean queues(Context c) {
        return "claude".equals(Prefs.voiceEngine(c)) && ClaudeDictation.supports(Prefs.voiceLang(c));
    }

    /** Stop only the recording started with this listener (Claude's queue). False: none. */
    static MicServer.Capture detach(Listener given) {
        MicServer.Capture k = ClaudeDictation.detach(given);
        screenHold(); // (its listener isn't told: the screen is let go here)
        return k;
    }

    static boolean cancel(Listener given) {
        return ClaudeDictation.cancel(given);
    }

    static void stopListening() {
        if (ClaudeDictation.active()) {
            ClaudeDictation.cancel();
            return;
        }
        if (CodexDictation.active()) {
            CodexDictation.cancel();
            return;
        }
        if (Parakeet.active()) {
            Parakeet.cancel();
            return;
        }
        Listener l = current;
        if (recognizer != null) recognizer.cancel();
        finish();
        if (l != null) l.onEnd(null);
    }

    private static void finish() {
        current = null;
        if (phoneCap != null) {
            phoneCap.end();
            phoneCap = null;
        }
        if (phoneIn != null) {
            try {
                phoneIn.close();
            } catch (java.io.IOException ignored) {
            }
            phoneIn = null;
        }
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
    }

    private static String best(Bundle b) {
        ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return r == null || r.isEmpty() ? null : r.get(0);
    }

    // ------------------------------------------------------------- speaking

    static void speak(Context c, String text) {
        speak(c, text, false);
    }

    /** phoneVoice: read by the phone's engine whatever voice_output says (050: the glasses, to start at once). */
    static void speak(Context c, String text, boolean phoneVoice) {
        speak(c, text, phoneVoice, null);
    }

    static void speak(Context c, String text, boolean phoneVoice, Sessions.Msg reply) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            // (a reply on a chat's worker thread: whether Buddy listens is known on the main thread)
            final Context app = c.getApplicationContext();
            ends.post(() -> speak(app, text, phoneVoice, reply));
            return;
        }
        // never over the user's voice (issue #149): the microphone would hear it, and the user is talking. What comes
        // while Buddy listens isn't read (it's in the chat); listening itself stops what was being read (see listen)
        if (listening()) return;
        String clean = spoken(c, text);
        if (clean.isEmpty()) return;
        lastSaid = text;
        if (phoneVoice) GlassesLink.spoke(clean);
        SpeechPause.begin(c);
        AudioRoute.use(c);
        // github build: every reading goes through ReadQueue, which decides watch or phone when it starts (016).
        // 047: so does one that waits for the glasses to become the active headset, and any that follows it (order)
        boolean link = WatchVoice.link() != null;
        // 050: a phone-voice reading too: the queue reads it with the phone's engine and keeps it from talking over another
        if (phoneVoice || AudioRoute.waiting(c) || link || WatchVoice.active()) {
            Glasses.Reading reading = reply == null ? null : new Glasses.Reading(reply, clean);
            WatchVoice.speak(c, clean, WatchVoice.quiet(link, Prefs.audioDevice(c)), phoneVoice, reading);
        } else {
            if (reply != null) Glasses.readingLog("timing outcome=direct clock=60s");
            here(c, clean);
        }
    }

    /** A reply as it is read aloud: code blocks and links become the (localized) words "code" and "link", markup goes. */
    static String spoken(Context c, String text) {
        return spoken(text, c.getString(R.string.voice_code_omitted), c.getString(R.string.voice_link));
    }

    static String spoken(String text, String omitted, String label) {
        // the words spoken in place of code and links are plain text, not regex replacement syntax
        String code = " " + java.util.regex.Matcher.quoteReplacement(omitted) + " ";
        String link = java.util.regex.Matcher.quoteReplacement(label);
        return text.replaceAll("```[\\s\\S]*?```", code)
                .replaceAll("[*_`#>|]", "")
                .replaceAll("\\[(.*?)\\]\\(.*?\\)", "$1")
                .replaceAll("https?://\\S+", link)
                .trim();
    }

    /** Whether replies are read in ChatGPT's voice (the user's plan), which the watch route can take as audio. */
    static boolean chatgptVoice(Context c) {
        return "chatgpt".equals(Prefs.speechEngine(c)) && SetupState.planSignedIn(c, "codex");
    }

    /** Whether replies are read in an ElevenLabs voice (the user's key). */
    static boolean elevenVoice(Context c) {
        return "elevenlabs".equals(Prefs.speechEngine(c)) && ElevenLabs.signedIn(c);
    }

    /** Read on the phone: ElevenLabs' or ChatGPT's voice with the phone's as the fallback, or the phone's. */
    static void here(Context c, String clean) {
        if (elevenVoice(c)) {
            final Context app = c.getApplicationContext();
            final int said = sayGen; // (stopped since: the phone's voice doesn't read it instead)
            ElevenLabs.speak(app, clean, t -> { // the phone's voice if ElevenLabs' fails (its error shows)
                if (said != sayGen) return;
                SpeechPause.begin(app);
                phoneSpeak(app, t);
            });
            return;
        }
        if (chatgptVoice(c)) {
            final Context app = c.getApplicationContext();
            final int said = sayGen; // (stopped since: the phone's voice doesn't read it instead)
            CodexSpeech.speak(app, clean, t -> { // the phone's voice if ChatGPT's fails
                if (said != sayGen) return;
                SpeechPause.begin(app); // what was paused stays so while that voice gets ready
                phoneSpeak(app, t);
            });
            return;
        }
        phoneSpeak(c, clean);
    }

    private static void phoneSpeak(Context c, String clean) {
        final Context app = c.getApplicationContext();
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            // a reply arrives on the chat's worker thread: every TextToSpeech call and its callback stay on one thread
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> phoneSpeak(app, clean));
            return;
        }
        appCtx = app;
        String wanted = wantedEngine(app);
        if (tts != null && engineStale(boundEngine, wanted)) {
            // the phone's default engine changed (Marmalade picked after Buddy started, say): follow it now
            if (routedActive != null) {
                Runnable done = routedActive.done;
                dropRouted();
                post(done);
            }
            ttsGen++; // (its start callback, if still on its way, is about the engine we're dropping)
            try {
                tts.shutdown();
            } catch (Exception ignored) {
            }
            tts = null;
            ttsReady = false;
        }
        if (tts == null) {
            boundEngine = wanted;
            pending = clean;
            final boolean pinned = !Prefs.ttsEngine(app).isEmpty();
            final int gen = ++ttsGen;
            tts = wanted == null
                    ? new TextToSpeech(app, status -> initPhoneTts(app, status, pinned, gen))
                    : new TextToSpeech(app, status -> initPhoneTts(app, status, pinned, gen), wanted);
        } else if (ttsReady) {
            if (clean != null) say(clean);
        } else if (clean != null) {
            pending = clean;
        }
    }

    /** Start the phone's engine ahead of a reading, without speaking. Only a never-started one: nothing is cut. */
    static void warm(Context c) {
        if (tts == null) phoneSpeak(c, null);
    }

    private static void initPhoneTts(Context app, int status, boolean pinned, int gen) {
        if (gen != ttsGen) return; // (a newer instance was made meanwhile)
        ttsReady = status == TextToSpeech.SUCCESS && tts != null;
        ttsFailed = !ttsReady;
        userVoice = null;
        if (ttsReady) {
            try {
                userVoice = tts.getVoice() != null ? tts.getVoice() : tts.getDefaultVoice();
            } catch (Exception ignored) {
            }
            try {
                tts.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                tts.setOnUtteranceProgressListener(TAPS);
            } catch (Exception ignored) {
            }
            String text = pending;
            pending = null;
            if (text != null) say(text);
            Req routed = routedPending; // (a reading for the watch waits for the engine, see routed)
            routedPending = null;
            if (routed != null) submitRouted(routed);
            return;
        }
        String text = pending;
        pending = null;
        if (!retryOnDefault(pinned, Voice::post)) return;
        // the engine the user pinned can't speak (uninstalled, or its data missing): drop it and read with the phone's
        // default instead, once this failed instance is out of the way
        Prefs.setTtsEngine(app, "");
        final int said = sayGen; // (stopped meanwhile: the reply isn't read after all)
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            if (gen != ttsGen) return;
            try {
                if (tts != null) tts.shutdown();
            } catch (Exception ignored) {
            }
            tts = null;
            ttsReady = false;
            boundEngine = null;
            if ((text != null && said == sayGen) || routedPending != null) phoneSpeak(app, said == sayGen ? text : null);
        });
    }

    /**
     * An engine didn't start. True when it was a pinned one: the default is tried next, and a routed reading stays
     * waiting for it ({@link #dropRouted} still cancels it). The default failing ends that reading.
     */
    static boolean retryOnDefault(boolean pinned, java.util.concurrent.Executor main) {
        if (pinned) return true;
        Req routed = routedPending;
        routedPending = null;
        if (routed != null) routed.failed(main);
        return false;
    }

    /** The running engine isn't the one to speak with any more (another one picked, or the pin cleared). */
    static boolean engineStale(String bound, String wanted) {
        return !java.util.Objects.equals(bound, wanted);
    }

    /** The engine Buddy should speak with: the one pinned in Settings, else the phone's default. */
    static String wantedEngine(Context c) {
        String pinned = Prefs.ttsEngine(c);
        if (pinned != null && !pinned.isEmpty()) {
            if (engineInstalled(c, pinned)) return pinned;
            Prefs.setTtsEngine(c, ""); // (uninstalled since it was pinned)
        }
        return systemEngine(c);
    }

    private static boolean engineInstalled(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** The package of the phone's default TTS engine, or null when it can't be read. */
    static String systemEngine(Context c) {
        try {
            String e = android.provider.Settings.Secure.getString(c.getContentResolver(), "tts_default_synth");
            return e == null || e.isEmpty() ? null : e;
        } catch (Exception ignored) {
            return null;
        }
    }

    /** The phone's installed TTS engines, for the voice settings: {package, name}. */
    static java.util.List<String[]> engines(Context c) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        try {
            android.content.pm.PackageManager pm = c.getPackageManager();
            java.util.List<android.content.pm.ResolveInfo> found = pm.queryIntentServices(
                    new android.content.Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0);
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (android.content.pm.ResolveInfo ri : found) {
                if (ri.serviceInfo == null) continue;
                String pkg = ri.serviceInfo.packageName;
                if (pkg != null && seen.add(pkg)) out.add(new String[]{pkg, engineLabel(c, pkg)});
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** An installed TTS engine's name for people ("Marmalade TTS"), else its package. */
    static String engineLabel(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return "";
        try {
            android.content.pm.PackageManager pm = c.getPackageManager();
            CharSequence name = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            if (name != null && name.length() > 0) return name.toString();
        } catch (Exception ignored) {
        }
        return pkg;
    }

    /** The user's region for a language ("BR" for pt), or "": from the TTS engine's own voice, then the phone's languages. */
    private static String region(String language) {
        try {
            android.speech.tts.Voice def = tts.getDefaultVoice();
            if (def != null && language.equals(def.getLocale().getLanguage()) && !def.getLocale().getCountry().isEmpty())
                return def.getLocale().getCountry();
        } catch (Exception ignored) { // (some engines throw before a voice is loaded)
        }
        android.os.LocaleList phone = android.os.LocaleList.getDefault();
        for (int i = 0; i < phone.size(); i++) {
            java.util.Locale l = phone.get(i);
            if (language.equals(l.getLanguage()) && !l.getCountry().isEmpty()) return l.getCountry();
        }
        return "";
    }

    /**
     * Speak in the reply's own language, keeping the voice the user chose in the phone's text-to-speech settings (a
     * Marmalade alias, say): only a reply in another language changes the language, and the engine picks its own voice
     * for it (in the user's region: pt-BR, not pt-PT, issue #84). Buddy never picks a voice itself: that overrode the
     * user's, which is how Marmalade's own alias/per-app voice was lost.
     */
    private static void say(String text) {
        withLanguage(text, true, () -> {
            AudioRoute.use(appCtx); // the phone voice can start well after speak(): a cold engine, language detection, a fallback
            tts.speak(text, TextToSpeech.QUEUE_ADD, new Bundle(), "buddy-" + System.nanoTime());
        });
    }

    /**
     * Detects the text's language off the main thread, then on main puts the engine in it (see {@link #say}) and runs
     * submit. unlessListening: not when listening began meanwhile (a reading for the watch's route goes on).
     */
    private static void withLanguage(String text, boolean unlessListening, Runnable submit) {
        final Context c = appCtx;
        final int gen = sayGen;
        sayPending++;
        new Thread(() -> {
            java.util.Locale loc = c == null ? null : detectLanguage(c, text);
            post(() -> {
                // (stopped while its language was being found: it doesn't come after all, and Stop counted it out)
                if (gen != sayGen) return;
                sayPending--;
                // (listening began while the language was being found, or the engine started: not over the user)
                if (tts == null || !ttsReady || (unlessListening && listening())) return;
                android.speech.tts.Voice mine = userVoice;
                if (loc != null && mine != null && mine.getLocale() != null
                        && mine.getLocale().getLanguage().equals(loc.getLanguage())) {
                    try { // back in the user's language: the user's own voice again
                        if (!mine.equals(tts.getVoice())) tts.setVoice(mine);
                    } catch (Exception ignored) {
                    }
                } else if (loc != null) {
                    java.util.Locale now = null;
                    try {
                        android.speech.tts.Voice v = tts.getVoice();
                        if (v == null) v = tts.getDefaultVoice();
                        if (v != null) now = v.getLocale();
                    } catch (Exception ignored) {
                    }
                    if (now == null) {
                        try {
                            now = tts.getLanguage();
                        } catch (Exception ignored) {
                        }
                    }
                    // (an engine that doesn't say which language it has is left alone: the user's choice is safer)
                    boolean same = now == null || now.getLanguage().isEmpty()
                            || now.getLanguage().equals(loc.getLanguage());
                    if (!same && tts.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE) {
                        String region = region(loc.getLanguage());
                        tts.setLanguage(region.isEmpty() ? loc : new java.util.Locale(loc.getLanguage(), region));
                    }
                }
                submit.run();
            });
        }, "tts-language").start();
    }

    // ------------------------------------------------- the phone's voice for the Watch route (WatchVoice)

    private static android.os.Handler mainHandler;

    private static void post(Runnable r) { // not a static initializer: JVM tests load Voice
        if (mainHandler == null) mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        mainHandler.post(r);
    }

    /** One routed request. */
    static final class Req {
        final String text;
        final CodexSpeech.Sink sink;
        final Runnable done;
        final int gen = routedGen;
        final Glasses.Reading reading;
        final int base;

        Req(String text, CodexSpeech.Sink sink, Runnable done, Glasses.Reading reading, int base) {
            this.text = text;
            this.sink = sink;
            this.done = done;
            this.reading = sink == null ? reading : null;
            this.base = base;
        }

        void partEnded(String failure, long playbackAt) {
            if (reading == null) return;
            if (failure != null) reading.manual(failure);
            if (reading.lastPart(base, text)) {
                reading.ended(playbackAt, playbackAt == 0 ? failure : "phone");
                reading.finish(null);
            }
        }

        void failed(java.util.concurrent.Executor main) {
            partEnded("engine failed", 0);
            main.execute(() -> {
                if (gen == routedGen) done.run();
            });
        }
    }

    /** A registered utterance. Only audible phone requests have a display to follow. */
    private static final class Tap {
        final Req request;
        final Glasses.Phone phone;
        boolean usable;
        volatile boolean arrived;
        volatile Pcm16k conv;

        Tap(Req request, Glasses.Phone phone) {
            this.request = request;
            this.phone = phone;
        }
    }

    private static final java.util.Map<String, Tap> taps = new java.util.concurrent.ConcurrentHashMap<>(); // callbacks come on binder threads
    static Req routedPending;
    private static Req routedActive; // includes language detection and completion posted to main
    private static int routedGen;
    private static boolean ttsFailed;
    private static long routedSeq;

    private static File readFile() {
        return new File(appCtx.getCacheDir(), "read.wav");
    }

    static String register(Req r, String engine, Glasses.Phone phone) {
        if (r.gen != routedGen) return null;
        routedActive = r;
        if (r.reading != null && r.reading.engine == null) r.reading.engine = engine == null ? "unknown" : engine;
        String id = "read-" + ++routedSeq;
        taps.put(id, new Tap(r, phone));
        return id;
    }

    static void range(String id, int start, int end, java.util.concurrent.Executor main) {
        Tap t = taps.get(id);
        if (t == null || t.request.reading == null) return;
        Req r = t.request;
        t.arrived = r.reading.ranges = true;
        if (start < 0 || start >= end || end > r.text.length()) return;
        main.execute(() -> {
            if (r.gen != routedGen || taps.get(id) != t || r.reading.logged) return;
            if (r.base + start <= r.reading.last) return;
            t.usable = true;
            try {
                r.reading.range(t.phone, r.base + start);
            } catch (RuntimeException ignored) {
                r.reading.manual("display unavailable");
            }
        });
    }

    /** Unregister immediately, so even ranges in the main queue cannot overtake an interruption. */
    static void end(String id, String failure, java.util.concurrent.Executor main) {
        Tap t;
        synchronized (taps) { // claim and publish together, before a competing drop can restore the silent clock
            t = taps.remove(id);
            if (t == null) return;
            Req r = t.request;
            if (failure == null && r.reading != null && r.reading.lastPart(r.base, r.text))
                r.reading.receivedAt = t.phone.now();
        }
        Req r = t.request;
        if (r.sink != null) readFile().delete();
        main.execute(() -> {
            if (r.gen != routedGen) return;
            routedActive = null;
            String why = failure;
            if (why == null && !t.usable) why = t.arrived ? "unusable ranges" : "no ranges";
            try {
                r.partEnded(why, r.reading == null ? 0 : r.reading.receivedAt);
            } finally {
                r.done.run();
            }
        });
    }

    private static final UtteranceProgressListener TAPS = new UtteranceProgressListener() {
        @Override public void onStart(String id) { android.util.Log.i("BuddyAudio", "voice start"); }
        @Override public void onDone(String id) { end(id, null, Voice::post); }
        @Override public void onError(String id) { end(id, "error", Voice::post); }
        @Override public void onError(String id, int code) { end(id, "error", Voice::post); }
        @Override public void onStop(String id, boolean interrupted) { end(id, "stopped", Voice::post); }
        @Override public void onRangeStart(String id, int start, int end, int frame) {
            range(id, start, end, Voice::post);
        }

        @Override
        public void onBeginSynthesis(String id, int rate, int format, int channels) {
            Tap t = taps.get(id);
            if (t == null || t.request.sink == null) return;
            try {
                t.conv = new Pcm16k(rate, format, channels);
            } catch (IllegalArgumentException e) {
                t.conv = null; // no audio reaches the sink: the reading is refused and the phone reads it
            }
        }

        @Override
        public void onAudioAvailable(String id, byte[] audio) {
            Tap t = taps.get(id);
            Pcm16k conv = t == null ? null : t.conv;
            if (conv == null) return;
            byte[] out = conv.feed(audio, 0, audio.length);
            if (out.length > 0) t.request.sink.pcm(out);
        }
    };

    /**
     * The phone's voice for a reading on the Watch route (main thread; one request at a time, WatchVoice's queue
     * sees to that). sink: the audio goes to it as PCM 16-bit mono 16 kHz and the phone stays silent; null: spoken on
     * the phone. done runs exactly once, on main, when the text has been spoken or the attempt failed (unless
     * {@link #dropRouted} came first). The sink is not closed here.
     */
    static void routed(Context c, String text, CodexSpeech.Sink sink, Runnable done, Glasses.Reading reading, int base) {
        appCtx = c.getApplicationContext();
        Req r = new Req(text, sink, done, reading, base);
        // (a warm engine is used only if it is still the picked one, the picker's own sample included)
        boolean warm = tts != null && !engineStale(boundEngine, wantedEngine(appCtx));
        if (warm && ttsReady) {
            submitRouted(r);
        } else if (warm && ttsFailed) {
            r.failed(Voice::post);
        } else {
            routedPending = r;
            phoneSpeak(c, null); // starts (or changes) the engine; initPhoneTts then submits it
        }
    }

    private static void submitRouted(Req r) {
        if (r.gen != routedGen) return;
        routedActive = r;
        withLanguage(r.text, false, () -> {
            String id = register(r, boundEngine, r.reading == null ? null : new Glasses.Real(appCtx));
            if (id == null) return; // dropped while the language was detected
            int status;
            try {
                if (r.sink != null) {
                    status = tts.synthesizeToFile(r.text, new Bundle(), readFile(), id);
                } else {
                    AudioRoute.use(appCtx);
                    status = tts.speak(r.text, TextToSpeech.QUEUE_ADD, new Bundle(), id);
                }
            } catch (RuntimeException ignored) {
                status = TextToSpeech.ERROR;
            }
            if (status != TextToSpeech.SUCCESS) end(id, "rejected", Voice::post);
        });
    }

    /** Forget every routed request and stop what the engine is doing for them (main thread). Their done never runs. */
    static void dropRouted() {
        dropRouted("dropped");
    }

    static void dropRouted(String why) {
        boolean tapped;
        synchronized (taps) {
            routedGen++;
            tapped = !taps.isEmpty();
            taps.clear();
        }
        Req r = routedActive != null ? routedActive : routedPending;
        routedActive = routedPending = null;
        if (appCtx != null) readFile().delete();
        if (tapped && tts != null && ttsReady) tts.stop();
        if (r != null && r.reading != null) {
            if (r.reading.lastPart(r.base, r.text))
                r.reading.ended(r.reading.receivedAt, r.reading.receivedAt == 0 ? why : "phone");
            r.reading.finish(why);
        }
    }

    private static Context appCtx;
    /** Goes up at each stop: a reply whose language was still being found then isn't read (say). Main thread. */
    private static int sayGen, sayPending;
    /** The text last given to speak, as given. */
    private static volatile String lastSaid;

    static String lastSaid() {
        return lastSaid;
    }

    private static java.util.Locale detectLanguage(Context c, String text) {
        try {
            android.view.textclassifier.TextClassificationManager m =
                    c.getSystemService(android.view.textclassifier.TextClassificationManager.class);
            android.view.textclassifier.TextLanguage r = m.getTextClassifier().detectLanguage(
                    new android.view.textclassifier.TextLanguage.Request.Builder(text).build());
            if (r.getLocaleHypothesisCount() > 0 && r.getConfidenceScore(r.getLocale(0)) > 0.5f) {
                return r.getLocale(0).toLocale();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Buddy is reading something aloud (phone voice, ChatGPT's or ElevenLabs', or on the watch). */
    static boolean isSpeaking() {
        return phoneSpeaking() || WatchVoice.active();
    }

    /** The phone itself is speaking (ChatGPT's, ElevenLabs' or the phone's voice), not the watch queue. */
    static boolean phoneSpeaking() {
        return CodexSpeech.active() || ElevenLabs.active() || pending != null || sayPending > 0
                || (tts != null && ttsReady && tts.isSpeaking());
    }

    static void stopSpeaking() {
        sayGen++;
        sayPending = 0; // (the ones still finding their language belong to the stopped reading)
        pending = null;
        WatchVoice.stop(); // first: its streams are cancelled before CodexSpeech.stop() closes them
        dropRouted();
        CodexSpeech.stop();
        ElevenLabs.stop();
        if (tts != null && ttsReady) tts.stop();
    }

    /**
     * A reply's read-aloud button: reads it, or stops it while it is being read (from this button, or read by itself
     * with "Read replies aloud" on; also a second tap while its language is still being found).
     */
    static void toggle(Context c, String text) {
        boolean same = isSpeaking() && text.equals(lastSaid());
        stopSpeaking();
        if (!same) speak(c, text);
    }
}
