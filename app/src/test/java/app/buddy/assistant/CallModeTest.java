package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.media.AudioManager;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class CallModeTest {
    /** Android's side: the request is kept until withdrawn, and counts only while something records as a call. */
    private static final class Fake implements CallMode.Port {
        boolean request, recording, live;
        final List<Integer> sets = new ArrayList<>();

        @Override public void set(int mode) { sets.add(mode); request = mode == AudioManager.MODE_IN_COMMUNICATION; }
        @Override public boolean live() { return live; }
        int mode() { return request && recording ? AudioManager.MODE_IN_COMMUNICATION : AudioManager.MODE_NORMAL; }
    }

    private final Fake f = new Fake();
    private final CallMode m = new CallMode(f);

    @Test
    public void anIdleRequestIsWithdrawnAndTheWakeMicrophoneDoesNotBringItBack() {
        m.take();
        assertTrue(m.own());
        m.drop(); // the old code skipped this when getMode() read NORMAL
        f.recording = true;
        assertEquals(AudioManager.MODE_NORMAL, f.mode());
        assertFalse(m.own());
    }

    @Test
    public void aRequestNotTakenHereIsWithdrawnByClear() {
        f.request = true; // the WebView's
        m.clear();
        f.recording = true;
        assertEquals(AudioManager.MODE_NORMAL, f.mode());
    }

    @Test
    public void aReplyInTheTailOfALiveCallWithdrawsBeforeTheMicrophoneOpens() {
        f.request = true; // left by the live call, idle
        assertEquals(AudioManager.MODE_NORMAL, f.mode());
        m.before(true, false);
        f.recording = true;
        assertEquals(AudioManager.MODE_NORMAL, f.mode());
    }

    @Test
    public void aWantedLinkIsKept() {
        m.take();
        m.before(true, true);
        assertEquals("[3]", f.sets.toString());
        assertTrue(m.own());
        m.before(false, true);
        assertEquals("[3, 0]", f.sets.toString());
        assertFalse(m.own());
    }

    @Test
    public void aLiveCallIsLeftAlone() {
        m.take();
        f.sets.clear();
        f.live = true;
        m.drop();
        m.clear();
        m.before(true, false);
        assertEquals("[]", f.sets.toString());
        assertFalse(m.own());
        f.live = false;
        m.clear();
        assertEquals("[0]", f.sets.toString());
    }

    @Test
    public void dropWithoutTakeSetsNothing() {
        m.drop();
        assertEquals("[]", f.sets.toString());
    }
}
