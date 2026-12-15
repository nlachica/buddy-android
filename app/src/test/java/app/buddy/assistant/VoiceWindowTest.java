package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.speech.SpeechRecognizer;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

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

    /** What a listener was told, in order. */
    private static final class Heard implements Voice.Listener {
        final List<String> log = new ArrayList<>();

        @Override public void onPartial(String text) { }
        @Override public void onFinal(String text) { log.add("final " + text); }
        @Override public void onEnd(String message) { log.add("end " + message); }
        @Override public void onNothing(String message) { log.add("nothing " + message); }
    }

    private static List<String> failed(int error, String said, boolean keep) {
        Heard h = new Heard();
        Voice.phoneFailure(h, error, said, keep, "?", "broke");
        return h.log;
    }

    @Test
    public void keptPartialWordsStandWhenTheRecognizerEndsWithNone() {
        assertEquals("[final turn it up]", failed(SpeechRecognizer.ERROR_NO_MATCH, " turn it up ", true).toString());
        assertEquals("[nothing ?]", failed(SpeechRecognizer.ERROR_NO_MATCH, "turn it up", false).toString());
        assertEquals("[nothing ?]", failed(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, " ", true).toString());
        assertEquals("[end broke]", failed(SpeechRecognizer.ERROR_NETWORK, "turn it up", true).toString());
        assertEquals("[end null]", failed(SpeechRecognizer.ERROR_CLIENT, "", false).toString());
        Heard h = new Heard();
        Voice.phoneResult(h, "", "turn it up", true, "?");
        Voice.phoneResult(h, null, "turn it up", false, "?");
        Voice.phoneResult(h, "louder", "turn it up", true, "?");
        assertEquals("[final turn it up, nothing ?, final louder]", h.log.toString());
    }

    @Test
    public void parakeetsSilenceIsNothingAndItsWordsAreFinal() {
        Heard h = new Heard();
        Parakeet.told(h, "", "no speech");
        Parakeet.told(h, "hello", "no speech");
        assertEquals("[nothing no speech, final hello]", h.log.toString());
    }

    @Test
    public void theDetectorsRecorderIsClosedBeforeTheRecognizersOwn() {
        Heard h = new Heard();
        List<String> order = new ArrayList<>();
        assertTrue(Voice.freeMicrophone(h, "mic", () -> order.add("unfed"), () -> order.add("release"), () -> order.add("finish")));
        assertEquals("[unfed, release]", order.toString());
        assertTrue(h.log.isEmpty());
        // it stays open: the turn ends with an error, and the caller doesn't start the recognizer
        order.clear();
        assertFalse(Voice.freeMicrophone(h, "mic", () -> order.add("unfed"), () -> !order.add("release"), () -> order.add("finish")));
        assertEquals("[unfed, release, finish]", order.toString());
        assertEquals("[end mic]", h.log.toString());
    }

    @Test
    public void unfedLetsTheAdoptedAudioGo() throws Exception {
        java.lang.reflect.Field turn = WakeWord.class.getDeclaredField("turn"),
                capture = WakeWord.class.getDeclaredField("capture");
        turn.setAccessible(true);
        capture.setAccessible(true);
        MicServer.Capture adopted = MicServer.adopt();
        assertTrue(adopted != null && MicServer.adopted());
        turn.set(null, new WakeWord.Turn(false));
        capture.set(null, adopted);
        try {
            WakeWord.unfed();
            assertFalse(MicServer.adopted());
            assertFalse(WakeWord.turnFed());
        } finally {
            turn.set(null, null);
            capture.set(null, null);
            MicServer.release(adopted);
        }
    }

    @Test
    public void aRecognizerFoundTwiceNotToReadBuddysAudioIsNotFedAgain() {
        assertTrue(Voice.readsOwnAudio(34, 0));
        assertTrue(Voice.readsOwnAudio(34, 1));
        assertFalse(Voice.readsOwnAudio(34, 2));
        assertFalse(Voice.readsOwnAudio(32, 0));
    }
}
