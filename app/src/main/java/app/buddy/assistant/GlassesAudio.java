package app.buddy.assistant;

import android.annotation.TargetApi;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHeadset;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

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

        /** Buddy's voice is playing on the phone now (Voice.phoneSpeaking()). */
        boolean speaking();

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
        if (since == 0) {
            if (port.speaking()) return false; // 048: a call link opened mid-reply would cut the media link
            since = now;
        } else if (now - since >= SWITCH_MS) {
            port.log("glasses switch failed");
            since = 0;
            failed = true;
            return false;
        }
        if (s == OTHER && !accepted && !port.speaking()) { // stop always follows: a start that returns false may have switched anyway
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
        if (dangling) port.stop(); // best effort: never carried into the next session, where it could cut another's recognition
        dangling = false;
    }

    /** Android's side. Nothing is asked of the headset service unless a MemoMind device is paired. */
    @TargetApi(31)
    static final class Android implements Port {
        private final Context c;
        private final BooleanSupplier foreign; // another app's call mode is on: not ours to cut
        private BluetoothHeadset headset;
        private boolean asked;
        private BluetoothDevice dev;

        Android(Context c, BooleanSupplier foreign) {
            this.c = c;
            this.foreign = foreign;
        }

        @Override
        public int state() {
            try {
                if (!Events.bluetoothAllowed(c)) return AWAY;
                if (!AudioRoute.auto(c)) return PICKED;
                BluetoothManager bm = c.getSystemService(BluetoothManager.class);
                BluetoothAdapter a = bm == null ? null : bm.getAdapter();
                if (a == null || !a.isEnabled() || foreign.getAsBoolean()) return AWAY;
                if (headset == null) {
                    if (!asked) { // the bonded scan only decides whether to ask
                        boolean paired = false;
                        for (BluetoothDevice d : a.getBondedDevices()) if (paired = glasses(d.getName())) break;
                        if (!paired) return AWAY;
                        asked = a.getProfileProxy(c, new BluetoothProfile.ServiceListener() {
                            @Override
                            public void onServiceConnected(int profile, BluetoothProfile proxy) {
                                headset = (BluetoothHeadset) proxy;
                            }

                            @Override
                            public void onServiceDisconnected(int profile) {
                                headset = null;
                                asked = false;
                            }
                        }, BluetoothProfile.HEADSET);
                    }
                    return asked ? PENDING : AWAY; // false: the request was rejected, ask again next time
                }
                dev = null;
                List<BluetoothDevice> con = headset.getConnectedDevices();
                for (BluetoothDevice d : con) if (glasses(d.getName())) { dev = d; break; }
                if (dev == null) return AWAY;
                AudioManager am = c.getSystemService(AudioManager.class);
                List<AudioDeviceInfo> out = Arrays.asList(am.getDevices(AudioManager.GET_DEVICES_OUTPUTS));
                List<AudioDeviceInfo> r = null; // in call mode the answer follows the call device
                if (Build.VERSION.SDK_INT >= 33 && am.getMode() == AudioManager.MODE_NORMAL) {
                    r = am.getAudioDevicesForAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                }
                if (ready(AudioRoute.types(r), r == null ? null : AudioRoute.names(r), AudioRoute.types(out), AudioRoute.names(out))) {
                    return READY;
                }
                for (BluetoothDevice d : con) if (headset.isAudioConnected(d)) return BUSY;
                return OTHER;
            } catch (SecurityException e) {
                return AWAY;
            }
        }

        @Override
        public boolean start() {
            try {
                return dev != null && headset.startVoiceRecognition(dev);
            } catch (SecurityException | NullPointerException e) {
                return false;
            }
        }

        @Override
        public boolean stop() {
            try {
                return dev != null && headset.stopVoiceRecognition(dev);
            } catch (SecurityException | NullPointerException e) {
                return false;
            }
        }

        @Override
        public long now() {
            return SystemClock.elapsedRealtime();
        }

        @Override
        public boolean speaking() {
            return Voice.phoneSpeaking();
        }

        @Override
        public void log(String line) {
            Log.i("BuddyAudio", line);
        }
    }
}
