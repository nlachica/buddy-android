package app.buddy.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.speech.SpeechRecognizer;

import org.junit.Test;

/** 032 on upstream's voice stack: "nothing heard" is told apart from an error. */
public class VoiceWindowTest {
    @Test
    public void silenceIsNothingNotAnError() {
        assertTrue(Voice.isNothing(SpeechRecognizer.ERROR_NO_MATCH));
        assertTrue(Voice.isNothing(SpeechRecognizer.ERROR_SPEECH_TIMEOUT));
    }

    @Test
    public void realFailuresAreErrors() {
        for (int e : new int[]{SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_AUDIO,
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS}) {
            assertFalse(String.valueOf(e), Voice.isNothing(e));
        }
    }

    @Test
    public void onNothingFallsBackToOnEnd() {
        String[] got = new String[1];
        Voice.Listener l = new Voice.Listener() {
            @Override public void onPartial(String text) { }
            @Override public void onFinal(String text) { }
            @Override public void onEnd(String message) { got[0] = message; }
        };
        l.onNothing("nope"); // a listener that doesn't tell the two apart still hears the end
        org.junit.Assert.assertEquals("nope", got[0]);
    }
}
