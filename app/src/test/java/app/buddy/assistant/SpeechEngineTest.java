package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 038: both ways of speaking drop a warm engine that is no longer the picked one. */
public class SpeechEngineTest {
    @Test
    public void aChangedOrClearedPinMakesTheWarmEngineStale() {
        assertFalse(Voice.engineStale("system.tts", "system.tts"));
        assertFalse(Voice.engineStale(null, null)); // the phone's default can't be read
        assertTrue(Voice.engineStale("system.tts", "picked.tts")); // another one picked
        assertTrue(Voice.engineStale("picked.tts", "system.tts")); // the pin cleared
    }

    // review F19: a pinned engine that doesn't start keeps the routed reply for the default one. (The restart itself
    // is a TextToSpeech, which JVM tests don't have: only what becomes of the waiting reading is checked here.)

    @Test
    public void aPinnedFailureKeepsTheReadingAndTheDefaultsFailureEndsItOnce() {
        int[] done = {0};
        Voice.Req r = new Voice.Req("hi", null, () -> done[0]++, 0);
        Voice.routedPending = r;
        assertTrue(Voice.retryOnDefault(true, Runnable::run));
        assertSame(r, Voice.routedPending); // the default engine's start takes it from here
        assertEquals(0, done[0]);
        assertFalse(Voice.retryOnDefault(false, Runnable::run));
        assertNull(Voice.routedPending);
        assertFalse(Voice.retryOnDefault(false, Runnable::run));
        assertEquals(1, done[0]);
    }
}
