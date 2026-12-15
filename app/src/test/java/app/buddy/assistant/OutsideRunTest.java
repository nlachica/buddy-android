package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 038: "Check again" is held to a rule run's tool limits; helpers of both kinds can't reach buddy_settings. */
public class OutsideRunTest {
    @Test
    public void checkAgainIsLimitedWithoutARuleRunsPrivileges() {
        assertFalse(Triggers.outsideRun("c1"));
        Triggers.recheckStarted("c1");
        assertTrue(Triggers.outsideRun("c1"));
        assertFalse(Triggers.ruleRun("c1")); // Trust, the user's cards: as in their own run
        assertEquals(0, Triggers.countdown("c1"));
        assertFalse(Triggers.instant("c1"));
        assertNull(Triggers.note("c1"));
        assertFalse(Triggers.outsideRun("c2"));
        assertFalse(Triggers.outsideRun(null));
        Triggers.recheckEnded(chat -> true); // still working
        assertTrue(Triggers.outsideRun("c1"));
        Triggers.recheckEnded(chat -> false); // done, failed or stopped
        assertFalse(Triggers.outsideRun("c1"));
    }

    @Test
    public void noHelperReachesBuddysSettingsOrInstalls() {
        for (String tool : new String[]{"buddy_settings", "update_buddy", "install_apk", "team"}) {
            assertTrue(tool, Tools.helperRefused(tool, true));
            assertTrue(tool, Tools.helperRefused(tool, false));
        }
        assertFalse(Tools.helperRefused("read_screen", true));
        assertFalse(Tools.helperRefused("read_screen", false));
        assertFalse(Tools.helperRefused("phone_shell", true)); // (upstream's: a working helper works like its chat)
    }
}
