package app.buddy.assistant;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** "Runs on": the screen and buddy_settings offer the same devices (038, review F17). */
public class OnPhoneDeviceTest {
    private static String offered(boolean snapdragon, boolean own) {
        StringBuilder b = new StringBuilder();
        for (String d : new String[]{"auto", "npu", "gpu", "cpu"}) {
            if (OnPhone.deviceOk(d, snapdragon, own)) b.append(d).append(' ');
        }
        return b.toString().trim();
    }

    @Test
    public void onASnapdragonEverything() {
        assertEquals("auto npu gpu cpu", offered(true, false));
    }

    @Test
    public void elsewhereTheGpuOnlyWithTheDownloadedEngine() {
        assertEquals("cpu", offered(false, false));
        assertEquals("auto gpu cpu", offered(false, true));
    }
}
