package app.buddy.assistant;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** 028: dictation reads only Claude Code's input box, never the /voice hold echo above it (upstream's ClaudePrompt, 038). */
public class ClaudeDictationTest {
    private static final String RULE = "────────────────────────────────";
    private static final String BANNER = "  Claude Code v2.1.328\n\n";
    private static final String ECHO = "❯ /voice hold\n  ⎿  Turned on voice mode (hold). Hold space to record.\n\n";

    private static String box(String inside) {
        return RULE + "\n" + inside + "\n" + RULE + "\n  ? for shortcuts\n";
    }

    @Test
    public void echoWhileRecordingIsNotText() { // T1
        assertEquals("", ClaudePrompt.text(BANNER + ECHO + RULE + "\n  ● Recording…\n" + RULE + "\n"));
    }

    @Test
    public void boxTextWins() { // T2
        assertEquals("hello from the phone", ClaudePrompt.text(BANNER + ECHO + box("❯ hello from the phone")));
    }

    @Test
    public void emptyBox() { // T3
        assertEquals("", ClaudePrompt.text(BANNER + ECHO + box("❯ ")));
    }

    @Test
    public void wrappedBoxText() { // T4
        assertEquals("one two three", ClaudePrompt.text(BANNER + ECHO + box("❯ one two\n  three")));
    }

    @Test
    public void typedVoiceCommandIsNotText() { // T5
        assertEquals("", ClaudePrompt.text(BANNER + box("❯ /voice hold")));
    }

    @Test
    public void ruleAboveTheEchoWithNoBox() { // T6
        assertEquals("", ClaudePrompt.text(BANNER + RULE + "\n" + ECHO));
        // typed and run, inside a closed box: only the /voice hold guard rejects it
        assertEquals("", ClaudePrompt.text(box("❯ /voice hold\n  ⎿  Turned on voice mode (hold). Hold space to record.")));
    }

    @Test
    public void statusLinesAreNotText() { // T7
        assertEquals("", ClaudePrompt.text(box("❯ ALSA lib pcm.c: unable to open")));
        assertEquals("", ClaudePrompt.text(box("❯ keep holding")));
    }

    @Test
    public void emptyScreens() { // T8
        assertEquals("", ClaudePrompt.text(""));
        assertEquals("", ClaudePrompt.text("❯ hi\n" + RULE + "\n"));
    }

    @Test
    public void oldWordingEchoIsNotText() { // T9
        String old = "❯ /voice hold\n  ⎿  Voice mode is on (hold). Hold space to record.\n\n";
        assertEquals("", ClaudePrompt.text(BANNER + old + RULE + "\n  ● Recording…\n" + RULE + "\n"));
    }

    @Test
    public void dictatedWordsLikeTheEchoPass() { // T10
        assertEquals("Hold space to record a memo",
                ClaudePrompt.text(BANNER + ECHO + box("❯ Hold space to record a memo")));
    }

    @Test
    public void otherSlashWordsPass() { // T11
        assertEquals("/voicemail", ClaudePrompt.text(BANNER + ECHO + box("❯ /voicemail")));
        assertEquals("/voice holder", ClaudePrompt.text(BANNER + ECHO + box("❯ /voice holder")));
    }

    @Test
    public void menuRowBelowTheBoxIsNotText() { // T12
        assertEquals("hello", ClaudePrompt.text(RULE + "\n❯ hello\n" + RULE + "\n❯ menu item\n"));
    }

    @Test
    public void textAfterTheCommandNamePasses() { // T13
        assertEquals("/voice hold the mic", ClaudePrompt.text(box("❯ /voice hold the mic")));
    }

    @Test
    public void blankRowInsideTheBoxIsJoined() { // T14
        assertEquals("hello", ClaudePrompt.text(RULE + "\n❯ hello\n\n" + RULE + "\n"));
        assertEquals("one two", ClaudePrompt.text(box("❯ one\n\n  two")));
    }
}
