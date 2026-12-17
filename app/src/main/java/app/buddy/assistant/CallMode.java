package app.buddy.assistant;

import android.media.AudioManager;

/**
 * 048: Buddy's request for call mode. Android keeps it until the app withdraws it, and getMode() reads NORMAL while it is
 * idle, then counts it again as soon as something records with VOICE_COMMUNICATION (the wake word): never ask getMode()
 * here. setMode(NORMAL) withdraws only this process's own request. Main thread.
 */
final class CallMode {
    interface Port {
        /** AudioManager.setMode */
        void set(int mode);

        /** CodexLive.on(): the WebView owns the mode in live voice. */
        boolean live();
    }

    private final Port port;
    private boolean own;

    CallMode(Port port) {
        this.port = port;
    }

    void take() {
        port.set(AudioManager.MODE_IN_COMMUNICATION);
        own = true;
    }

    /** Buddy itself holds call mode (AutoPause doesn't count that as a call). */
    boolean own() {
        return own;
    }

    /** Buddy's link is let go: withdraw what Buddy took. */
    void drop() {
        if (own) clear();
    }

    /** Withdraw whatever this process asked for, Buddy's or the WebView's. Not in a live call. */
    void clear() {
        if (port.live()) {
            own = false;
            return;
        }
        port.set(AudioManager.MODE_NORMAL);
        own = false;
    }

    /** Voice is about to start: call mode stays only for a device that is here and needs it. */
    void before(boolean on, boolean wanted) {
        if (!on || !wanted) clear();
    }
}
