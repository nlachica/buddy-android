package app.buddy.assistant;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * 054: Core mode for the glasses. Every Hi Memo utterance goes to the Core thread of the Claude app (see CoreApp), with
 * no model of Buddy's in between.
 */
final class CoreMode {
    static final long IDLE_MS = 10 * 60_000;

    enum Command { NONE, START, EXIT }

    enum Route { NORMAL, ENTER, TURN, EXIT, BUSY, SAY_ON, SAY_OFF }

    enum Outcome { STALE, OK, FAIL, FAIL_EXIT }

    private static final String WORD = "(core|corps|cor|kor)";

    /** The whole utterance, so "stop core dumping on the server" is a question for Core. */
    static Command command(String utterance) {
        String s = utterance.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim()
                .replaceFirst("^(hi|hey) memo ?", "").replaceFirst("^please ", "").replaceFirst(" please$", "");
        if (s.matches("(start|open|enter|begin) " + WORD + "( mode)?|" + WORD + " mode( on)?")) return Command.START;
        if (s.matches("(exit|stop|end|close|leave|quit) " + WORD + "( mode)?|" + WORD + " mode off")) return Command.EXIT;
        return Command.NONE;
    }

    private static volatile State state;

    private static State state() {
        State s = state;
        if (s != null) return s;
        synchronized (CoreMode.class) {
            if (state == null) state = new State(Prefs.coreHeld(BuddyApp.context()));
            return state;
        }
    }

    /**
     * Is the chat's hidden screen Core mode's? Then no model, preview or step picture gets at it: from a start until
     * the display is known to be gone, also across a restart. Any thread.
     */
    static boolean holds(String chat) {
        if (MemoCollector.KEY.equals(chat)) return true;
        return chat != null && BuddyApp.context() != null && state().holds(chat);
    }

    static boolean holding() {
        return BuddyApp.context() != null && state().held() != null;
    }

    /**
     * Is this a Claude app window while Core mode holds the thread? Android moves the app's one task to whoever opens
     * it (another chat, the user), so then no model or picture gets at it wherever it is.
     */
    static boolean hides(AccessibilityWindowInfo w) {
        if (!holding()) return false;
        AccessibilityNodeInfo root = w.getRoot();
        return root != null && CoreApp.PACKAGE.contentEquals(String.valueOf(root.getPackageName()));
    }

    static boolean hides(BuddyService svc, int display) {
        if (MemoPhone.holding()) return true;
        if (!holding()) return false;
        List<AccessibilityWindowInfo> windows = svc.getWindowsOnAllDisplays().get(display);
        if (windows != null) for (AccessibilityWindowInfo w : windows) if (hides(w)) return true;
        return false;
    }

    /**
     * A team member's wait for its turn in an app can take minutes, so the hold is looked at again after it, right
     * before the launch. Null: launch; else what to tell the member, its claim on the app given back.
     */
    static String afterWait(Turn turn, BooleanSupplier core, Supplier<String> refusal, Runnable release)
            throws InterruptedException {
        String taken = turn.take();
        if (taken != null || !core.getAsBoolean()) return taken;
        release.run();
        return refusal.get();
    }

    interface Turn {
        String take() throws InterruptedException;
    }

    /** No preview or picture of this chat's hidden screen: it is Core mode's, or the Claude app is on it. */
    static boolean noPicture(String chat) {
        BuddyService svc = BuddyService.get();
        return holds(chat) || svc != null && hides(svc, Background.displayOf(chat));
    }

    /** May a chat's screen close now, a while after its run? */
    static boolean screenGoes(boolean running, boolean sameRun, boolean held) {
        return !running && sameRun && !held;
    }

    /** True when Core mode took this Hi Memo utterance (main thread). */
    static boolean take(String text, GlassesLink.Reply r) {
        return Phone.get().take(command(text), text, r);
    }

    /** Closes the hidden screen if the mode is off and still holds one. Any thread. */
    static void settle() {
        new Handler(Looper.getMainLooper()).post(() -> Phone.get().settleNow());
    }

    /** The mode's rules. Main thread only, except holds and current; times are SystemClock.elapsedRealtime(). */
    static final class State {
        boolean closing, expired;
        /** volatile with gen: the driver's thread asks current. */
        volatile boolean on, busy;
        int failures;
        long lastAt;
        private volatile int gen;
        private Object pending;
        /** The chat whose hidden screen is Core mode's, from a start until its display is known to be gone. */
        private volatile String held;

        State(String held) {
            this.held = held;
        }

        String held() {
            return held;
        }

        boolean holds(String chat) {
            return chat != null && chat.equals(held);
        }

        /** A hold still to be closed is not given up for another chat's. */
        boolean mayHold(String chat) {
            return !MemoPhone.holding() && (held == null || held.equals(chat));
        }

        Route take(Command c, long now) {
            expire(now);
            if (!on) return c == Command.START ? closing ? Route.BUSY : Route.ENTER
                    : c == Command.EXIT ? Route.SAY_OFF : Route.NORMAL;
            if (c == Command.EXIT) return Route.EXIT;
            if (busy) return Route.BUSY;
            return c == Command.START ? Route.SAY_ON : Route.TURN;
        }

        /** A start or a turn goes out. Returns its id, which end takes. */
        int begin(String chat, Object reply, long now) {
            on = busy = true;
            held = chat;
            pending = reply;
            lastAt = now;
            expired = false;
            return ++gen;
        }

        boolean current(int op) {
            return on && busy && op == gen;
        }

        Outcome end(int op, boolean ok, long now) {
            if (!current(op)) return Outcome.STALE;
            busy = false;
            pending = null;
            lastAt = now;
            gen++;
            if (ok) {
                failures = 0;
                return Outcome.OK;
            }
            if (++failures < 2) return Outcome.FAIL;
            off();
            return Outcome.FAIL_EXIT;
        }

        /** Leaves the mode. Returns the reply of the request it cut short, for the caller to end. */
        Object off() {
            on = busy = false;
            failures = 0;
            gen++;
            Object cut = pending;
            pending = null;
            return cut;
        }

        /** True when this call turned the mode off for being idle. */
        boolean expire(long now) {
            if (!on || busy || now - lastAt < IDLE_MS) return false;
            off();
            expired = true;
            return true;
        }

        boolean needsClose() {
            return !on && held != null && !closing;
        }

        void closing() {
            closing = true;
        }

        void closed(boolean gone) {
            closing = false;
            if (gone) held = null;
        }
    }

    /** MemoMind shows as much of a reply (see GlassesLink's turns). */
    static final int SHOWN_CHARS = 3000;

    /** The reply as the glasses show it: Core's own words (speaking it cleans up its own copy). */
    static String shown(String reply, boolean cut, String warning) {
        boolean over = reply.length() > SHOWN_CHARS;
        String words = over ? reply.substring(0, SHOWN_CHARS) + "…" : reply;
        return cut || over ? (words + " " + warning).trim() : words;
    }

    /**
     * An operation on the driver's thread. words: his question, or null to open the thread. kept: stores the hold,
     * without which the screen is not touched: after a restart nothing would know to close it.
     */
    static CoreApp.Result drive(CoreApp driver, CoreApp.Screen screen, BooleanSupplier kept, String words) {
        CoreApp.Result result = new CoreApp.Result();
        if (!kept.getAsBoolean()) result.error = "setup";
        else if (words == null) result.error = driver.prepare(screen);
        else result = driver.ask(screen, words);
        return result;
    }

    // ------------------------------------------------------------------ on the phone

    private static final String TAG = "BuddyGlasses";
    private static final long WORKING_MS = 6_000, TIMEOUT_MS = 60_000;

    /** Main thread only. Logs carry codes and times, never what was said or read. */
    private static final class Phone {
        private static Phone it;

        static Phone get() {
            if (it == null) it = new Phone();
            return it;
        }

        private final Context app = BuddyApp.context();
        private final Handler main = new Handler(Looper.getMainLooper());
        private final State s = state();
        /** The chat whose hold is known to be on disk. */
        private volatile String stored;
        /** This session's driver. */
        private CoreApp driver;
        /** Of the operation in flight. */
        private PowerManager.WakeLock wake;
        private Runnable working, limit;
        private final Runnable idle = () -> {
            if (!s.expire(SystemClock.elapsedRealtime())) return;
            s.expired = false;
            Log.i(TAG, "core off idle");
            Voice.speak(app, app.getString(R.string.core_off), true);
            settleNow();
        };

        boolean take(Command c, String text, GlassesLink.Reply r) {
            Route route = s.take(c, SystemClock.elapsedRealtime());
            boolean expired = s.expired;
            s.expired = false;
            if (route == Route.NORMAL || !GlassesLink.echoed(GlassesLink.words(text), r)) {
                switch (route) {
                    case NORMAL:
                        if (expired) { // said once, on the way to Buddy as usual
                            Log.i(TAG, "core off idle");
                            r.text(app.getString(R.string.core_off));
                            Voice.speak(app, app.getString(R.string.core_off), true);
                        }
                        break;
                    case ENTER:
                        enter(r);
                        break;
                    case TURN:
                        run(s.held(), r, text);
                        break;
                    case EXIT:
                        GlassesLink.Reply cut = (GlassesLink.Reply) s.off();
                        if (cut != null) {
                            done();
                            cut.end();
                        }
                        Log.i(TAG, "core off");
                        say(r, app.getString(R.string.core_off));
                        break;
                    case BUSY:
                        say(r, app.getString(R.string.core_busy));
                        break;
                    default:
                        say(r, app.getString(route == Route.SAY_ON ? R.string.core_on : R.string.core_off));
                }
            }
            settleNow();
            return route != Route.NORMAL;
        }

        private void enter(GlassesLink.Reply r) {
            // Admission through State.begin and trial acquisition must be mutually exclusive.
            synchronized (MemoPhone.class) {
                if (MemoPhone.holding()) say(r, app.getString(R.string.core_busy));
                else enterIdle(r);
            }
        }

        private void enterIdle(GlassesLink.Reply r) {
            if (!Background.setUp(app)) {
                say(r, app.getString(R.string.core_err_setup));
                return;
            }
            Sessions.Session ses = GlassesLink.glassesChat(app, ChatHub.get(app));
            if (ses == null || ses.running) {
                say(r, app.getString(R.string.memo_busy));
            } else if (!ses.background) {
                say(r, app.getString(R.string.core_err_setup));
            } else if (!s.mayHold(ses.id)) { // the old screen's close is tried again after this (take)
                say(r, app.getString(R.string.core_busy));
            } else {
                driver = new CoreApp();
                run(ses.id, r, null);
            }
        }

        /** words: his question, or null to open the thread. */
        private void run(String chat, GlassesLink.Reply r, String words) {
            long at = SystemClock.elapsedRealtime();
            int op = s.begin(chat, r, at);
            main.removeCallbacks(idle);
            // keeps the two timers running with the screen off
            wake = app.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "buddy:core");
            wake.acquire(TIMEOUT_MS + 30_000);
            Voice.warm(app);
            working = () -> r.text(app.getString(R.string.memo_working));
            limit = () -> {
                CoreApp.Result late = new CoreApp.Result();
                late.error = "timeout";
                finish(op, r, words == null, late, at);
            };
            main.postDelayed(working, WORKING_MS);
            main.postDelayed(limit, TIMEOUT_MS);
            BuddyService svc = BuddyService.get();
            CoreApp.Screen screen = new CoreApp.Phone(svc, chat, () -> !s.current(op) ? "cancelled"
                    : svc.controlRevoked() != null ? "stopped" : !Background.on(app, chat) ? "setup" : null);
            CoreApp d = driver;
            new Thread(() -> { // a thread of its own: a stuck one must not hold up the next
                CoreApp.Result result = new CoreApp.Result();
                try {
                    result = drive(d, screen, () -> {
                        if (chat.equals(stored)) return true;
                        if (!Prefs.holdCore(app, chat)) return false;
                        stored = chat;
                        return true;
                    }, words);
                    if (result.error != null && screen.stop() == null) shape(screen);
                } catch (RuntimeException e) {
                    Log.w(TAG, "core " + e.getClass().getSimpleName());
                    result.error = "screen";
                }
                CoreApp.Result got = result;
                main.post(() -> finish(op, r, words == null, got, at));
            }, "core").start();
        }

        /** The failed screen for the log, without a word of it. */
        private static void shape(CoreApp.Screen screen) {
            String shape = CoreApp.shape(screen.look());
            for (int i = 0; i < shape.length(); i += 3500) {
                Log.i(TAG, "core shape " + shape.substring(i, Math.min(shape.length(), i + 3500)));
            }
        }

        private void done() {
            main.removeCallbacks(working);
            main.removeCallbacks(limit);
            if (wake != null && wake.isHeld()) wake.release();
            wake = null;
        }

        private void finish(int op, GlassesLink.Reply r, boolean start, CoreApp.Result result, long at) {
            long now = SystemClock.elapsedRealtime();
            Outcome outcome = s.end(op, result.error == null, now);
            if (outcome == Outcome.STALE) return;
            done();
            String words;
            if (outcome != Outcome.OK) {
                Log.i(TAG, "core fail " + result.error);
                words = app.getString(error(result.error)) + " "
                        + app.getString(outcome == Outcome.FAIL ? R.string.core_stays : R.string.core_off);
            } else if (start) {
                Log.i(TAG, "core on " + (now - at) + " ms");
                words = app.getString(R.string.core_on);
            } else {
                words = shown(result.reply, result.cut, app.getString(R.string.core_cut));
                boolean cut = result.cut || result.reply.length() > SHOWN_CHARS;
                Log.i(TAG, "core turn " + (cut ? "cut " : "ok ") + (now - at) + " ms chars=" + result.reply.length());
            }
            say(r, words);
            if (s.on) main.postDelayed(idle, IDLE_MS);
            settleNow();
        }

        private static int error(String code) {
            switch (code) {
                case "no-app":
                case "no-core":
                    return R.string.core_err_app;
                case "screen":
                case "not-sent":
                    return R.string.core_err_screen;
                case "timeout":
                case "still-answering":
                    return R.string.core_err_timeout;
                default:
                    return R.string.core_err_setup;
            }
        }

        /**
         * Says words in the glasses and ends the reply only once they are spoken (052's rule): MemoMind listens again
         * when a reply ends, and would send Buddy's own voice to Core.
         */
        private void say(GlassesLink.Reply r, String words) {
            r.text(words);
            Voice.speak(app, words, true);
            PowerManager.WakeLock speaking = app.getSystemService(PowerManager.class)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "buddy:core");
            speaking.acquire(35_000);
            long at = SystemClock.elapsedRealtime();
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!GlassesLink.askOver(SystemClock.elapsedRealtime() - at, Voice.isSpeaking())) {
                        main.postDelayed(this, 500);
                        return;
                    }
                    r.end();
                    if (speaking.isHeld()) speaking.release();
                }
            }, 500);
        }

        /** The hold ends only when the helper says the display is gone, so no later run can read the thread. */
        void settleNow() {
            if (!s.needsClose()) return;
            s.closing();
            main.removeCallbacks(idle);
            String chat = s.held();
            new Thread(() -> {
                boolean gone = Background.closeNow(app, chat);
                main.post(() -> {
                    s.closed(gone);
                    if (gone) {
                        stored = null;
                        Prefs.releaseCore(app);
                    }
                });
            }, "core-close").start();
        }
    }
}
