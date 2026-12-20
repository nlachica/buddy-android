package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 055: the JVM tests can't inspect a posted Android notification or a paired display. */
public class WorkNoticeTest {
    private static final File JAVA = new File("src/main/java/app/buddy/assistant");

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void onlyWorkNoticeRequestsLocalDelivery() throws Exception {
        assertTrue(read(new File(JAVA, "WorkNotice.java")).contains(".setLocalOnly(true)"));
        for (File file : JAVA.listFiles((dir, name) -> name.endsWith(".java") && !name.equals("WorkNotice.java"))) {
            assertFalse(file.toString(), read(file).contains("setLocalOnly"));
        }
    }

    @Test
    public void ongoingNoticeStillListsChatsAndOffersStop() throws Exception {
        String work = read(new File(JAVA, "WorkNotice.java"));
        assertTrue(work.contains(".setContentTitle(svc.getString(R.string.work_title))"));
        assertTrue(work.contains(".setContentText(android.text.TextUtils.join(\", \", names))"));
        assertTrue(work.contains(".setOngoing(true)"));
        assertTrue(work.contains(".setAction(ACTION_STOP)"));
        assertTrue(work.contains(".addAction(new Notification.Action.Builder(null, svc.getString(R.string.control_stop), stop)"));
    }

    private static final int KEEP = WorkNotice.Gate.KEEP, POST = WorkNotice.Gate.POST, CANCEL = WorkNotice.Gate.CANCEL;

    @Test
    public void postsNothingWhileGlassesAreConnectedAndAgainAfter() {
        WorkNotice.Gate g = new WorkNotice.Gate();
        assertEquals(POST, g.next("a", false));
        assertEquals(CANCEL, g.next("a", true)); // they connect
        assertEquals(KEEP, g.next("a, b", true)); // chats start, stop and change: nothing is posted
        assertEquals(KEEP, g.next(null, true));
        assertEquals(KEEP, g.next("b", true));
        assertEquals(POST, g.next("b", false)); // they disconnect
    }

    /** A pending first Bluetooth lookup reads as connected. */
    @Test
    public void startupLookupThenGlasses() {
        WorkNotice.Gate g = new WorkNotice.Gate();
        assertEquals(CANCEL, g.next("a", true)); // clears a leftover, posts nothing
        assertEquals(KEEP, g.next("a, b", true)); // a due task starts before the answer
        assertEquals(KEEP, g.next("a, b", true)); // the answer: glasses
        assertEquals(POST, g.next("a, b", false));
    }

    @Test
    public void startupLookupWithoutGlasses() {
        WorkNotice.Gate g = new WorkNotice.Gate();
        assertEquals(CANCEL, g.next("a", true));
        assertEquals(POST, g.next("a", false)); // the first answer, or the timeout
    }

    @Test
    public void withoutGlassesItBehavesAsBefore() {
        WorkNotice.Gate g = new WorkNotice.Gate();
        assertEquals(CANCEL, g.next(null, false)); // fresh: clears one left by an earlier process
        assertEquals(POST, g.next("a", false));
        assertEquals(KEEP, g.next("a", false));
        assertEquals(POST, g.next("b", false));
        assertEquals(CANCEL, g.next(null, false));
        assertEquals(KEEP, g.next(null, false));
    }

    @Test
    public void workTitlesLeaveTheAppNameToAndroid() throws Exception {
        Pattern title = Pattern.compile("<string name=\"work_title\"[^>]*>(.*?)</string>", Pattern.DOTALL);
        String english = null;
        int seen = 0;
        for (File dir : new File("src/main/res").listFiles((d, name) -> name.startsWith("values"))) {
            File file = new File(dir, "strings.xml");
            if (!file.exists()) continue;
            Matcher match = title.matcher(read(file));
            if (!match.find()) continue;
            seen++;
            assertFalse(file.toString(), match.group(1).contains("Buddy"));
            if (dir.getName().equals("values")) english = match.group(1);
        }
        assertEquals("Working in the background", english);
        assertTrue("Found " + seen + " work titles", seen >= 19);
    }
}
