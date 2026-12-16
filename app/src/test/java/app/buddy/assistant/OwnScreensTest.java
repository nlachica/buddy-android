package app.buddy.assistant;

import static app.buddy.assistant.OwnScreens.Part.ASK;
import static app.buddy.assistant.OwnScreens.Part.NEVER;
import static app.buddy.assistant.OwnScreens.Part.OPEN;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 041: Buddy's own screens ask with a card instead of blocking; the bubble and cards stay untouchable. */
public class OwnScreensTest {
    @After
    public void noCaller() {
        McpServer.CALLER_CHAT.remove();
    }

    @Test
    public void thePartFollowsBuddyTheMarksAndTheSwitch() {
        boolean[] no = {false, true};
        for (boolean forbidden : no) for (boolean guarded : no) for (boolean on : no) {
            assertEquals(OPEN, OwnScreens.part(false, forbidden, guarded, on));
            assertEquals(forbidden ? NEVER : guarded || !on ? ASK : OPEN, OwnScreens.part(true, forbidden, guarded, on));
        }
        assertEquals(NEVER, OwnScreens.stricter(ASK, NEVER));
        assertEquals(ASK, OwnScreens.stricter(ASK, OPEN));
        assertEquals(OPEN, OwnScreens.stricter(OPEN, OPEN));
    }

    /** Nodes are indexes from the hit one (0) up; a node's flags: clickable, long-clickable. */
    private static int control(boolean[]... up) {
        return OwnScreens.control(0, i -> i + 1 < up.length ? i + 1 : null, i -> up[i][0] || up[i][1]);
    }

    @Test
    public void theCardIsAboutTheControlThatGetsPressed() {
        boolean[] none = {false, false}, click = {true, false}, hold = {false, true};
        assertEquals("Save inside a scroll container, for a long press too", 0, control(click, none, none));
        assertEquals("the text in a row", 1, control(none, click, none));
        assertEquals(2, control(none, none, hold));
        assertEquals("nothing takes a press: the hit node", 0, control(none, none, none));
    }

    private static OwnScreens.Seen seen(Object node, String label, String note) {
        return new OwnScreens.Seen(node, label, note, false);
    }

    @Test
    public void afterTheCardItMustBeTheSameControlSayingTheSame() {
        OwnScreens.Seen save = seen("save", "Save", "to a");
        assertTrue(OwnScreens.still(save, seen("save", "Save", "to a")));
        assertFalse("gone", OwnScreens.still(save, null));
        assertFalse("never seen", OwnScreens.still(null, save));
        assertFalse("another label", OwnScreens.still(save, seen("save", "Delete", "to a")));
        assertFalse("another row with the same label", OwnScreens.still(save, seen("save2", "Save", "to a")));
        assertFalse("changed note", OwnScreens.still(save, seen("save", "Save", "to b")));
        assertFalse("note gone", OwnScreens.still(save, seen("save", "Save", null)));
        assertFalse("now off limits", OwnScreens.still(save, new OwnScreens.Seen("save", "Save", "to a", true)));
        assertFalse("another control under the element's centre", OwnScreens.still(save, seen("list", null, null)));
    }

    @Test
    public void onlyTheUsersOwnYesGoesAheadAndNoConfirmIsLeft() throws Exception {
        McpServer.CALLER_CHAT.set("own-screens");
        String[][] answers = {
                {"APPROVED by the user. Go ahead.", null},
                {"DENIED by the user.", "DENIED"},
                {"CHANGES: not that one", "Not tapped"},
                {"NOT ANSWERED: timed out", "DENIED"},
                {BuddyService.NOT_NOW, "DENIED"},
                {BuddyService.AUTO_APPROVED, "DENIED"},
                {BuddyService.RULE_APPROVED, "DENIED"}};
        for (String[] a : answers) {
            Guard.approved("Turn it on", false);
            List<String> cards = new ArrayList<>();
            String told = OwnScreens.ask(card -> {
                cards.add(card);
                return a[0];
            }, false, "Tap “Save”", "Tap “Save” in Buddy");
            if (a[1] == null) assertNull(a[0], told);
            else assertTrue(a[0] + " -> " + told, told.startsWith(a[1]));
            assertEquals(1, cards.size());
            assertFalse(a[0], Guard.takeApproval(true));
        }
        Guard.approved("Turn it on", false);
        String told = OwnScreens.ask(card -> {
            throw new AssertionError("a rule's run gets no card");
        }, true, "Tap “Save”", "card");
        assertTrue(told, told.startsWith("BLOCKED"));
        assertFalse(Guard.takeApproval(true));
    }

    @Test
    public void askingLastsUntilTheActionEnds() {
        assertFalse(OwnScreens.asking());
        assertFalse(OwnScreens.end());
        OwnScreens.begin();
        OwnScreens.begin(); // (a second card in the same action)
        assertTrue(OwnScreens.asking());
        assertTrue(OwnScreens.end());
        assertFalse(OwnScreens.asking());
    }

    // ------------------------------------------------------------- the marks, in the sources

    private static String source(String name) throws Exception {
        return new String(Files.readAllBytes(new File("src/main/java/app/buddy/assistant/" + name + ".java").toPath()),
                StandardCharsets.UTF_8);
    }

    /** The files that match, once per match. */
    private static List<String> naming(String regex) throws Exception {
        List<String> out = new ArrayList<>();
        File[] files = new File("src/main/java/app/buddy/assistant").listFiles((d, n) -> n.endsWith(".java"));
        for (File f : files) {
            String name = f.getName().replace(".java", "");
            Matcher m = Pattern.compile(regex).matcher(source(name));
            while (m.find()) out.add(name);
        }
        java.util.Collections.sort(out);
        return out;
    }

    private static String method(String file, String signature) throws Exception {
        String s = source(file);
        int from = s.indexOf(signature);
        assertTrue(file + " " + signature, from >= 0);
        return s.substring(from, s.indexOf("\n    }\n", from));
    }

    @Test
    public void theListedScreensAreMarked() throws Exception {
        for (String screen : new String[]{"AddConnectionActivity", "ConnectionActivity", "McpServersActivity",
                "RulesActivity", "SchedulesActivity", "SkillsActivity", "BackgroundActivity", "BackupActivity",
                "GitHubActivity", "AppPermissionsActivity", "OtherDevicesActivity"}) {
            assertTrue(screen, source(screen).contains("setContentView(protect(frame));"));
        }
        assertTrue(source("SignInActivity").contains("setContentView(protect(root));"));
        assertEquals("both service sheets", 2, source("ServiceEditor").split("bottomSheet\\(a, protect\\(c\\)\\)", -1).length - 1);
        assertTrue(method("OtherDevicesActivity", "private void addSheet()").contains("bottomSheet(this, protect(scroll))"));
        String chat = source("ChatActivity");
        assertTrue(chat.contains("linux = protect(linuxChip(this));"));
        assertTrue(chat.contains("options = protect(iconButton("));
        assertTrue(method("ChatActivity", "private void scheduleSheet()").contains("protect(column(this))"));
        String project = method("ChatActivity", "private void projectSheet()");
        assertTrue(project.contains("bottomSheet(this, protect(sv))"));
        assertEquals("both confirm dialogs", 2, project.split("false, true, set\\)", -1).length - 1);
        assertTrue(method("ChatActivity", "private void newProject(").contains("bottomSheet(this, protect(c))"));
        assertTrue(method("Ui", "static Dialog bottomSheet(").contains("mark(scroll, ((Mark) screen.getAccessibilityDelegate()).key)"));
    }

    @Test
    public void approvalCardsAreForbiddenAndOnlyTheChatScreenAnswersThem() throws Exception {
        assertEquals(java.util.Arrays.asList("ChatActivity", "WaitingActivity"),
                naming("(?<![.\\w])forbid\\((?!T v)"));
        for (String f : naming("\\.(answerFromApp|pickFromApp)\\(")) {
            assertTrue(f, !f.endsWith("Activity") || f.equals("ChatActivity"));
        }
        assertEquals("the message list and the working line", java.util.Arrays.asList("ChatActivity", "ChatActivity"),
                naming("(?<![.\\w])unsearched\\(column\\("));
    }
}
