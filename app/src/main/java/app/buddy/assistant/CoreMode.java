package app.buddy.assistant;

import java.util.Locale;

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

    /** The mode's rules. Main thread only, except holds; times are SystemClock.elapsedRealtime(). */
    static final class State {
        boolean on, busy, closing, expired;
        int failures;
        long lastAt;
        private int gen;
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
}
