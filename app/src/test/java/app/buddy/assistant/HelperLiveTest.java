package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** 049: is a chat's helper still there (Helper.live), from the pid file buddy-run writes. */
public class HelperLiveTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test(timeout = 5000)
    public void aPipeOrAnOversizedFileIsNotRead() throws Exception {
        String self = new File("/proc/self").getCanonicalFile().getName();
        File pid = new File(tmp.getRoot(), "pid");
        write(pid, self + "                \n");
        assertFalse("too long for a pid", Helper.live(pid));
        File pipe = new File(tmp.getRoot(), "pipe");
        assertEquals(0, new ProcessBuilder("mkfifo", pipe.getPath()).start().waitFor());
        assertFalse(Helper.live(pipe));
    }

    @Test
    public void liveOnlyWhileThePidInTheFileIsAProcess() throws Exception {
        File pid = new File(tmp.getRoot(), "pid");
        assertFalse("no file", Helper.live(pid));
        write(pid, new File("/proc/self").getCanonicalFile().getName() + "\n");
        assertTrue(Helper.live(pid));
        String self = new File("/proc/self").getCanonicalFile().getName();
        write(pid, self + " 0123456789abcdef\n");
        assertTrue(Helper.live(pid));
        write(pid, self + " broken\n");
        assertFalse(Helper.live(pid));
        Process ended = new ProcessBuilder("sh", "-c", "echo $$").start();
        String gone = new BufferedReader(new InputStreamReader(ended.getInputStream())).readLine();
        ended.waitFor();
        write(pid, gone + "\n");
        assertFalse(Helper.live(pid));
        write(pid, "self\n");
        assertFalse(Helper.live(pid));
    }

    private static void write(File f, String text) throws Exception {
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }
}
