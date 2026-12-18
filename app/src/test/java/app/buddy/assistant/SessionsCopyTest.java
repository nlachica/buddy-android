package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** 049: when a chat was last used is kept in its file, and a fork starts without it. */
public class SessionsCopyTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void aForkWasNeverUsedAndTheTimeSurvivesAReload() throws Exception {
        Context prefs = FakePrefs.context();
        File dir = tmp.getRoot();
        Context c = new ContextWrapper(null) {
            @Override
            public Context getApplicationContext() {
                return this;
            }

            @Override
            public SharedPreferences getSharedPreferences(String name, int mode) {
                return prefs.getSharedPreferences(name, mode);
            }

            @Override
            public File getFilesDir() {
                return dir;
            }
        };
        Sessions sessions = new Sessions(c);
        Sessions.Session a = sessions.create("claude", true, false);
        a.usedAt = 1234;
        sessions.save(a);
        assertEquals(0, sessions.copy(a, 0, "fork").usedAt);
        assertEquals(1234, a.usedAt);

        File file = new File(dir, "chats/" + a.id + ".json"); // written on another thread
        String written = "";
        for (long end = System.currentTimeMillis() + 5000; System.currentTimeMillis() < end; Thread.sleep(20)) {
            if (file.exists()) written = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            if (written.contains("\"used\":1234")) break;
        }
        assertTrue(written, written.contains("\"used\":1234"));
        assertEquals(1234, new Sessions(c).find(a.id).usedAt);
    }
}
