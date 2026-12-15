package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class InstallCheckTest {
    @Test
    public void appearsAtOnceAndLate() {
        assertTrue(Updates.appears(() -> true, 50));
        long t = System.currentTimeMillis() + 100;
        assertTrue(Updates.appears(() -> System.currentTimeMillis() > t, 2000));
    }

    @Test
    public void neverAppearsGivesUp() {
        assertFalse(Updates.appears(() -> false, 50));
    }

    @Test
    public void installerPackages() {
        assertTrue(Updates.installerPkg("com.google.android.packageinstaller"));
        assertTrue(Updates.installerPkg("com.samsung.android.packageinstaller"));
        for (String p : new String[]{"com.android.vending", "android", "com.android.chrome", null}) {
            assertFalse(String.valueOf(p), Updates.installerPkg(p));
        }
    }

    @Test
    public void agentTexts() {
        String seen = Updates.afterInstall(Updates.OPENED, "2.9.0-fork.1", true);
        assertTrue(seen.startsWith("The installer is open with Buddy 2.9.0-fork.1. Tell the user now, in one line, to tap "
                + "Update (only they can): Buddy restarts once it's installed, which ends this task, and their chats "
                + "stay. Then stop; don't call wait_for_install."));
        String unseen = Updates.afterInstall(Updates.OPENED, "2.9.0-fork.1", false);
        assertTrue(unseen.contains("2.9.0-fork.1") && unseen.contains("couldn't see it") && unseen.contains(Updates.MANUAL));
        assertFalse(unseen.contains("The installer is open"));
        String err = "Couldn't open Android's installer (x), so it isn't on screen.";
        assertEquals(err + " " + Updates.MANUAL, Updates.afterInstall(err, "2.9.0-fork.1", true));
    }
}
