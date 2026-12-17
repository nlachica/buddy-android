package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.media.AudioDeviceInfo;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class GlassesAudioTest {
    private static final class Fake implements GlassesAudio.Port {
        int state = GlassesAudio.OTHER;
        boolean start, stop, speaking;
        long now = 1000;
        final List<String> log = new ArrayList<>();

        @Override public int state() { return state; }
        @Override public boolean start() { log.add("start"); return start; }
        @Override public boolean stop() { log.add("stop"); return stop; }
        @Override public long now() { return now; }
        @Override public boolean speaking() { return speaking; }
        @Override public void log(String line) { log.add(line); }
    }

    private final Fake f = new Fake();
    private final GlassesAudio g = new GlassesAudio(f);

    @Test
    public void otherStartsStopsAndWaitsUntilReady() {
        f.start = true;
        f.stop = true;
        assertTrue(g.waiting());
        assertEquals("[start, stop]", f.log.toString());
        f.now += 500;
        f.state = GlassesAudio.READY;
        assertFalse(g.waiting());
        assertEquals("[start, stop, glasses active after 500 ms]", f.log.toString());
    }

    @Test
    public void pendingAndBusyWaitWithoutStarting() {
        f.state = GlassesAudio.PENDING;
        assertTrue(g.waiting());
        f.state = GlassesAudio.BUSY;
        assertTrue(g.waiting());
        assertEquals("[]", f.log.toString());
    }

    @Test
    public void theWaitEndsAt3sAndIsNotRepeatedInTheSession() {
        f.state = GlassesAudio.BUSY;
        assertTrue(g.waiting());
        f.now += 2999;
        assertTrue(g.waiting());
        f.now += 1;
        assertFalse(g.waiting());
        assertEquals("[glasses switch failed]", f.log.toString());
        f.state = GlassesAudio.OTHER;
        f.now += 10;
        assertFalse(g.waiting()); // no second wait, no start
        assertEquals("[glasses switch failed]", f.log.toString());
        g.reset();
        assertTrue(g.waiting());
    }

    @Test
    public void aStartThatReturnsFalseButStopTrueIsAcceptedAndNotRepeated() {
        f.stop = true;
        assertTrue(g.waiting());
        assertTrue(g.waiting());
        assertEquals("[start, stop]", f.log.toString());
    }

    @Test
    public void bothFalseIsTriedAgainOnTheNextCheck() {
        assertTrue(g.waiting());
        assertTrue(g.waiting());
        assertEquals("[start, stop, start, stop]", f.log.toString());
    }

    @Test
    public void aStopThatFailedIsRepeatedUntilItWorks() {
        f.start = true;
        assertTrue(g.waiting());
        assertEquals("[start, stop]", f.log.toString());
        assertTrue(g.waiting()); // accepted: no new start, but the stop is tried again
        assertEquals("[start, stop, stop]", f.log.toString());
        f.stop = true;
        g.waiting();
        g.waiting();
        assertEquals("[start, stop, stop, stop]", f.log.toString()); // worked once, not again
    }

    @Test
    public void resetStopsOnceMore() {
        f.start = true;
        g.waiting();
        f.log.clear();
        g.reset();
        assertEquals("[stop]", f.log.toString());
    }

    @Test
    public void aFailedStopIsNotCarriedIntoTheNextSession() {
        f.start = true; // accepted, every stop fails
        assertTrue(g.waiting());
        f.now += 3000;
        assertFalse(g.waiting());
        g.reset();
        assertEquals("[start, stop, stop, glasses switch failed, stop]", f.log.toString());
        f.log.clear();
        f.state = GlassesAudio.BUSY;
        assertTrue(g.waiting()); // the next session: no stray stop
        assertEquals("[]", f.log.toString());
    }

    @Test
    public void aPickThenAutoIsANewTryEvenAfterATimeout() {
        f.state = GlassesAudio.BUSY;
        g.waiting();
        f.now += 3000;
        assertFalse(g.waiting()); // failed
        f.state = GlassesAudio.PICKED;
        assertFalse(g.waiting());
        f.state = GlassesAudio.OTHER;
        assertTrue(g.waiting());
        assertEquals("[glasses switch failed, start, stop]", f.log.toString());
    }

    @Test
    public void noTryStartsWhileAReadingPlaysAndTheNextAskStartsIt() {
        f.speaking = true;
        for (int state : new int[]{GlassesAudio.OTHER, GlassesAudio.BUSY, GlassesAudio.PENDING}) {
            f.state = state;
            assertFalse(g.waiting());
        }
        assertEquals("[]", f.log.toString());
        f.speaking = false;
        f.state = GlassesAudio.OTHER;
        assertTrue(g.waiting());
        assertEquals("[start, stop]", f.log.toString());
    }

    @Test
    public void aTryUnderWayIsNotCutShortBySpeaking() {
        f.state = GlassesAudio.BUSY;
        assertTrue(g.waiting());
        f.speaking = true;
        assertTrue(g.waiting());
        f.now += 3000;
        assertFalse(g.waiting());
        assertEquals("[glasses switch failed]", f.log.toString());
    }

    @Test
    public void aWaitThatSeesOtherWhileSpeakingNeverStarts() {
        f.state = GlassesAudio.BUSY;
        assertTrue(g.waiting());
        f.speaking = true;
        f.state = GlassesAudio.OTHER;
        assertTrue(g.waiting());
        assertEquals("[]", f.log.toString());
    }

    @Test
    public void readyIsNotFinalAHeadsetConnectedLaterIsMetByTheNextAsk() {
        f.state = GlassesAudio.READY;
        assertFalse(g.waiting());
        f.state = GlassesAudio.OTHER; // Arctis became active
        assertTrue(g.waiting());
        assertEquals("[start, stop]", f.log.toString());
    }

    @Test
    public void readyOrAwayClearAFailedTry() {
        f.state = GlassesAudio.BUSY;
        g.waiting();
        f.now += 3000;
        g.waiting();
        f.state = GlassesAudio.AWAY;
        assertFalse(g.waiting());
        f.state = GlassesAudio.OTHER;
        assertTrue(g.waiting());
    }

    @Test
    public void awayNeverWaitsOrStarts() {
        f.state = GlassesAudio.AWAY;
        assertFalse(g.waiting());
        assertEquals("[]", f.log.toString());
    }

    @Test
    public void theNameIsMatchedByPrefixIgnoringCase() {
        assertTrue(GlassesAudio.glasses("MemoMind One-DFB3"));
        assertTrue(GlassesAudio.glasses("MemoMind Two-1234"));
        assertTrue(GlassesAudio.glasses("memomind one"));
        assertFalse(GlassesAudio.glasses("My MemoMind"));
        assertFalse(GlassesAudio.glasses(""));
        assertFalse(GlassesAudio.glasses(null));
    }

    private static final int A2DP = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, SPK = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER;

    @Test
    public void readyFollowsTheRouteWhenAndroidGivesOne() {
        int[] out = {A2DP, A2DP, SPK};
        String[] on = {"MemoMind One-DFB3", "Arctis Pro Wireless", "Speaker"};
        assertFalse(GlassesAudio.ready(new int[]{A2DP}, new String[]{"Arctis Pro Wireless"}, out, on)); // listed, not routed
        assertFalse(GlassesAudio.ready(new int[]{SPK}, new String[]{"Speaker"}, out, on));
        assertTrue(GlassesAudio.ready(new int[]{A2DP}, new String[]{"MemoMind One-DFB3"}, out, on));
    }

    @Test
    public void withoutARouteTheConnectedOutputsDecide() {
        assertTrue(GlassesAudio.ready(null, null, new int[]{A2DP, SPK}, new String[]{"MemoMind One-DFB3", "Speaker"}));
        assertTrue(GlassesAudio.ready(new int[0], new String[0], new int[]{A2DP}, new String[]{"MemoMind One-DFB3"}));
        assertFalse(GlassesAudio.ready(null, null, new int[]{A2DP, SPK}, new String[]{"Arctis", "Speaker"}));
    }
}
