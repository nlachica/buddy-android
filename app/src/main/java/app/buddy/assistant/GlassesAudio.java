package app.buddy.assistant;

/**
 * 047: Auto puts connected MemoMind glasses first. Android keeps one active Bluetooth headset and tells apps only about
 * that one, so Buddy makes the glasses the active headset: a short startVoiceRecognition(glasses), stopped in the same
 * check. Today's Auto rules then see the glasses as the only headset. The rules are here, Android is behind Port, so
 * they are unit-tested. Main thread.
 */
final class GlassesAudio {
    /** PICKED: a pick is in effect. AWAY: nothing to switch. PENDING: Android's headset service hasn't answered. BUSY: a
     * call link is in use. READY: Android plays Buddy's voice on the glasses. OTHER: connected, and none of those. */
    static final int PICKED = 0, AWAY = 1, PENDING = 2, BUSY = 3, READY = 4, OTHER = 5;
    static final long SWITCH_MS = 3000;

    interface Port {
        int state();

        /** startVoiceRecognition(glasses) */
        boolean start();

        /** stopVoiceRecognition(glasses) */
        boolean stop();

        long now();

        void log(String line);
    }

    private final Port port;
    private long since; // 0: no try going
    private boolean accepted, failed, dangling;

    GlassesAudio(Port port) {
        this.port = port;
    }

    /** Whether the name is MemoMind glasses' (any suffix). */
    static boolean glasses(String name) {
        return name != null && name.regionMatches(true, 0, "MemoMind", 0, 8);
    }

    /**
     * Whether Android plays Buddy's voice on the glasses. routed: Android's own answer for it (API 33+, normal mode), or
     * null; names are the product names. Without it, a connected glasses output of a headset type counts.
     */
    static boolean ready(int[] routed, String[] routedName, int[] out, String[] outName) {
        if (routed != null && routed.length > 0) {
            int i = AudioRoute.headsetIn(routed, out);
            return i >= 0 && glasses(routedName[i]);
        }
        for (int j = 0; j < out.length; j++) if (AudioRoute.headset(out[j]) && glasses(outName[j])) return true;
        return false;
    }

    /**
     * Asked whenever Buddy's voice is about to start or go on, never final: a headset connected later is met by the
     * next ask. True while the voice should wait for the switch. A try that times out isn't repeated until the glasses
     * are READY or AWAY, a pick comes, or reset().
     */
    boolean waiting() {
        if (dangling) dangling = !port.stop();
        int s = port.state();
        if (s == PICKED) {
            reset();
            return false;
        }
        long now = port.now();
        if (s == AWAY || s == READY) {
            if (since != 0 && s == READY) port.log("glasses active after " + (now - since) + " ms");
            since = 0;
            accepted = failed = false;
            return false;
        }
        if (failed) return false;
        if (since == 0) since = now;
        else if (now - since >= SWITCH_MS) {
            port.log("glasses switch failed");
            since = 0;
            failed = true;
            return false;
        }
        if (s == OTHER && !accepted) { // stop always follows: a start that returns false may have switched anyway
            boolean a = port.start(), b = port.stop();
            accepted = a || b;
            dangling = a && !b;
        }
        return true;
    }

    /** AudioRoute.finish(): the next voice session may try again. */
    void reset() {
        since = 0;
        accepted = failed = false;
        if (dangling) dangling = !port.stop();
    }
}
