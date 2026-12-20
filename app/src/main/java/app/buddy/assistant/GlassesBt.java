package app.buddy.assistant;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHeadset;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

/**
 * Whether MemoMind glasses are connected over Bluetooth (on the headset profile), for WorkNotice (057). Main thread
 * only: the profile's and the receiver's callbacks arrive there. The answer is read from the profile's list at every
 * event, never taken from a broadcast, and without the service, Bluetooth or the permission it is "not connected".
 */
final class GlassesBt {
    private static final String TAG = "BuddyGlassesBt";
    private static final long GIVE_UP_MS = 5000;

    private final Context c;
    private final Runnable changed;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable giveUp = () -> {
        Log.i(TAG, "no answer from the headset service");
        first();
    };
    private BroadcastReceiver receiver;
    private BluetoothAdapter adapter;
    /** Kept until stop(): Android reconnects this one registration after Bluetooth was off. */
    private BluetoothHeadset proxy;
    private boolean asked, up, pending, on, stopped, denied;
    private long askedAt;

    GlassesBt(Context c, Runnable changed) {
        this.c = c;
        this.changed = changed;
    }

    /** True also while the first answer is out: a notice posted then couldn't be taken off the glasses again. */
    boolean connected() {
        ensure();
        return on;
    }

    /** Starts whatever isn't started yet; a permission or Bluetooth that comes later is picked up at the next call. */
    private void ensure() {
        if (stopped) return;
        if (!Events.bluetoothAllowed(c)) {
            on = pending = false;
            main.removeCallbacks(giveUp);
            if (!denied) Log.i(TAG, "no Nearby devices permission");
            denied = true;
            return;
        }
        try {
            if (receiver == null) {
                BroadcastReceiver r = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent i) {
                        ensure();
                        check();
                    }
                };
                IntentFilter f = new IntentFilter(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED);
                // exported: Bluetooth's broadcasts come from the Bluetooth app (as in Events)
                if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(r, f, null, main, Context.RECEIVER_EXPORTED);
                else c.registerReceiver(r, f, null, main);
                receiver = r;
            }
            if (asked) return;
            BluetoothManager bm = c.getSystemService(BluetoothManager.class);
            adapter = bm == null ? null : bm.getAdapter();
            if (adapter == null || !adapter.isEnabled()) return;
            askedAt = SystemClock.elapsedRealtime();
            asked = adapter.getProfileProxy(c.getApplicationContext(), new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int profile, BluetoothProfile p) {
                    if (stopped) {
                        adapter.closeProfileProxy(BluetoothProfile.HEADSET, p);
                        return;
                    }
                    proxy = (BluetoothHeadset) p;
                    up = true;
                    if (pending) first();
                    else check();
                }

                @Override
                public void onServiceDisconnected(int profile) {
                    up = false;
                    check();
                }
            }, BluetoothProfile.HEADSET);
            if (!asked) return;
            pending = on = true;
            main.postDelayed(giveUp, GIVE_UP_MS);
            Log.i(TAG, "asked");
        } catch (SecurityException ignored) {
        }
    }

    /** The first answer, or none in time: changed runs either way, as a notice may be held back. */
    private void first() {
        pending = false;
        main.removeCallbacks(giveUp);
        on = up && listed();
        Log.i(TAG, (on ? "glasses connected" : "no glasses") + " (" + (SystemClock.elapsedRealtime() - askedAt)
                + " ms after asking)");
        changed.run();
    }

    private void check() {
        if (pending || stopped) return;
        boolean now = up && listed();
        if (now == on) return;
        on = now;
        Log.i(TAG, now ? "glasses connected" : "glasses gone");
        changed.run();
    }

    private boolean listed() {
        try {
            for (BluetoothDevice d : proxy.getConnectedDevices()) if (GlassesAudio.glasses(d.getName())) return true;
        } catch (SecurityException ignored) {
        }
        return false;
    }

    void stop() {
        stopped = true;
        on = pending = false;
        main.removeCallbacks(giveUp);
        if (receiver != null) c.unregisterReceiver(receiver);
        receiver = null;
        if (proxy != null) adapter.closeProfileProxy(BluetoothProfile.HEADSET, proxy);
        proxy = null;
        up = false;
    }
}
