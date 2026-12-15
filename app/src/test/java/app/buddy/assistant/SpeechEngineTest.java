package app.buddy.assistant;

import static org.junit.Assert.assertFalse;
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
}
