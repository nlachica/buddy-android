package app.buddy.assistant;

import static org.junit.Assert.assertEquals;

import java.util.Collections;
import java.util.Map;
import org.junit.Test;

/** Restoring a backup never turns a notification rule's files and commands back on (038, review F14). */
public class BackupRuleFilesTest {

    private static Object restored(Map<String, Object> backup, Map<String, Object> mine) {
        return Backup.merge(null, backup, mine).get("rule_files"); // (null: the key isn't set, so it reads as on)
    }

    @Test
    public void switchedOffHereStaysOff() {
        Map<String, Object> off = Collections.singletonMap("rule_files", false);
        assertEquals(false, restored(Collections.singletonMap("rule_files", true), off));
        assertEquals(false, restored(Collections.emptyMap(), off)); // a backup from before the switch
    }

    @Test
    public void aNewPhoneTakesABackupsOffAndOtherwiseKeepsTheDefault() {
        assertEquals(false, restored(Collections.singletonMap("rule_files", false), Collections.emptyMap()));
        assertEquals(null, restored(Collections.singletonMap("rule_files", true), Collections.emptyMap()));
        assertEquals(null, restored(Collections.emptyMap(), Collections.emptyMap()));
    }
}
