package app.buddy.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 058: a hidden screen that shares the phone's power group is never slept or woken (it would do the phone's too). */
public class ShellPowerTest {
    @Test
    public void groupZeroIsNeverSleptOrWoken() { // the S21 FE's reading; an unreadable group is 0 too
        assertFalse(Shell.mayPower(false, 0));
    }

    @Test
    public void aPhoneThatSharedPowerOnceIsNeverSleptOrWokenAgain() {
        assertFalse(Shell.mayPower(true, 3));
        assertFalse(Shell.mayPower(true, 0));
    }

    @Test
    public void aGroupOfItsOwnIsSleptAndWokenAsBefore() {
        assertTrue(Shell.mayPower(false, 3));
    }

    @Test
    public void theAppStillRecognisesTheError() { // Background matches this part of it
        assertTrue(Shell.ASLEEP.contains("sleeps and wakes"));
    }
}
