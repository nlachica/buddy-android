package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 038: the rules screen's switch decides what a rule's run gets, and what its prompt says about it. */
public class RuleFilesTest {
    @Test
    public void theSwitchPicksTheHelpersMode() {
        assertEquals("rulefiles", ChatHub.ruleMode(true));
        assertEquals("rule", ChatHub.ruleMode(false));
    }

    @Test
    public void thePromptFollowsTheSwitch() {
        String on = Triggers.tools(true), off = Triggers.tools(false);
        assertTrue(on.contains("shell and files are there") && on.contains("only for what the rule asks"));
        assertFalse(on.contains("are off") && on.startsWith("shell, files"));
        assertTrue(off.startsWith("shell, files, the web and installing apps are off"));
    }
}
