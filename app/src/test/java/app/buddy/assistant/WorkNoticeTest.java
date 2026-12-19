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
