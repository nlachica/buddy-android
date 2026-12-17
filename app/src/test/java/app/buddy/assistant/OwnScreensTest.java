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
    public void anOrdinaryTapsYesNeverLandsOnAPartThatAsks() throws Exception {
        assertTrue(OwnScreens.mayLand(false, OPEN));
        assertFalse("an unchanged container, another child under its centre", OwnScreens.mayLand(false, ASK));
        assertTrue(OwnScreens.mayLand(true, ASK));
        assertFalse(OwnScreens.mayLand(false, NEVER));
        assertFalse(OwnScreens.mayLand(true, NEVER));
        String tap = method("Tools", "private String tapNow(");
        assertTrue("after the card, before the finger", tap.indexOf("mayLand(own != null") > tap.indexOf("CARD_SHOWN.get()")
                && tap.indexOf("mayLand(own != null") < tap.indexOf("gesture("));
        String swipe = method("Tools", "private String swipeNow(");
        assertTrue(swipe.indexOf("mayLand(false") > swipe.indexOf("guard(") && swipe.indexOf("mayLand(false") < swipe.indexOf("gesture("));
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

    private static Sessions.Session chat(String id) {
        Sessions.Session s = new Sessions.Session(id, "claude");
        s.title = "Chat " + id;
        s.schedule = new Schedules.Plan();
        s.schedule.text = "Morning news";
        return s;
    }

    @Test
    public void scheduledRedrawsOnlyWhenWhatItShowsChanges() {
        Sessions.Session a = chat("a"), b = chat("b");
        a.later.add(new Schedules.Later("l1", 1000, "Call Anna"));
        List<Sessions.Session> chats = new ArrayList<>(java.util.Arrays.asList(a, b));
        String shown = OwnScreens.schedulesKey(chats);
        b.status = "Waiting for your OK"; // what a card and its step notes change
        b.unread = true;
        assertEquals(shown, OwnScreens.schedulesKey(chats));
        b.schedule.paused = true;
        assertFalse(shown.equals(OwnScreens.schedulesKey(chats)));
        b.schedule.paused = false;
        b.schedule.text = "Evening news";
        assertFalse(shown.equals(OwnScreens.schedulesKey(chats)));
        b.schedule.text = "Morning news";
        assertFalse("reordered", shown.equals(OwnScreens.schedulesKey(java.util.Arrays.asList(b, a))));
        assertFalse("removed", shown.equals(OwnScreens.schedulesKey(java.util.Arrays.asList(a))));
        a.later.clear();
        assertFalse("a reminder goes", shown.equals(OwnScreens.schedulesKey(chats)));
    }

    @Test
    public void aChatsScheduledMessagesRedrawOnlyWhenTheyChange() {
        List<Schedules.Later> later = new ArrayList<>();
        later.add(new Schedules.Later("l1", 1000, "Call Anna"));
        later.add(new Schedules.Later("l2", 2000, "Water the plants"));
        String shown = OwnScreens.laterKey(later, Long::toString);
        assertEquals(shown, OwnScreens.laterKey(new ArrayList<>(later), Long::toString));
        assertFalse("shown time", shown.equals(OwnScreens.laterKey(later, t -> "Tomorrow " + t)));
        assertFalse("removed", shown.equals(OwnScreens.laterKey(later.subList(0, 1), Long::toString)));
        later.set(1, new Schedules.Later("l2", 2000, "Water the cactus"));
        assertFalse("text", shown.equals(OwnScreens.laterKey(later, Long::toString)));
        later.set(1, new Schedules.Later("l2", 3000, "Water the plants"));
        assertFalse("time", shown.equals(OwnScreens.laterKey(later, Long::toString)));
    }

    private static String string(String name) throws Exception {
        String xml = new String(Files.readAllBytes(new File("src/main/res/values/strings.xml").toPath()),
                StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("<string name=\"" + name + "\"[^>]*>(.*?)</string>", Pattern.DOTALL).matcher(xml);
        assertTrue(name, m.find());
        return m.group(1);
    }

    @Test
    public void theCardPathAsksOnThePhoneAndNothingGoesAroundIt() throws Exception {
        assertFalse(string("tools_card_tap_in").equals(string("tools_card_hold_in")));
        assertTrue(method("Tools", "private String askOwn(").contains("WebDevices.askOnPhone(svc, card, false)"));
        String guard = method("Tools", "private String guard(");
        assertTrue("own screens are decided before anything else gets a say",
                guard.indexOf("askPress(") > 0 && guard.indexOf("askPress(") < guard.indexOf("firstUse("));
        String swipe = method("Tools", "private String swipeNow(");
        assertTrue(swipe.indexOf("askSwipe(") > 0 && swipe.indexOf("askSwipe(") < swipe.indexOf("gesture("));
        assertTrue(method("Tools", "private String scroll(JSONObject a)").contains("return scrollList("));
        assertFalse(method("Tools", "private String scrollList(").contains("gesture("));
        assertFalse(source("Guard").contains("offLimits"));
    }

    @Test
    public void textAndIdLookupsSeeBuddysScreens() throws Exception {
        for (String lookup : new String[]{"private List<String> visibleTexts()", "private AccessibilityNodeInfo findText(",
                "private List<AccessibilityNodeInfo> findAll(", "private List<AccessibilityNodeInfo> byId("}) {
            assertFalse(lookup, method("Tools", lookup).contains("getPackageName()"));
        }
        for (String walk : new String[]{"private void texts(", "private void findIn(", "private void allIn("}) {
            assertTrue(walk, method("Tools", walk).contains("OwnScreens.unsearched(n)"));
        }
        assertTrue(method("Tools", "private List<AccessibilityNodeInfo> byId(").contains("OwnScreens.unsearchedAbove(n)"));
    }

    /** decisions.md 041 F1 and F2: controls that read the same say which one they are. */
    @Test
    public void theTrustButtonsAndCheckAndAddSayWhatTheyWouldChange() throws Exception {
        String perms = source("AppPermissionsActivity");
        assertTrue(perms.contains("getString(R.string.perms_all_apps)));"));
        assertTrue(perms.contains("a.label + \" (\" + a.pkg + \")\"));"));
        assertTrue("the chat's Approvals sheet has the same buttons",
                method("ChatActivity", "private void approvalsSheet()").contains("label + \" (\" + pkg + \")\"));"));
        assertFalse(OwnScreens.still(seen("trust", "Trust", "All apps"), seen("trust", "Trust", "Mail (com.mail)")));
        assertFalse(OwnScreens.still(seen("trust", "Trust", "Bank (com.bank)"), seen("trust", "Trust", "Mail (com.mail)")));
        String add = method("OtherDevicesActivity", "private void addSheet()");
        assertTrue(add.contains("cardNote(save,"));
        assertTrue(add.contains("tools_card_replaces"));
        assertFalse("a changed destination stops the tap, so no SSH check and no write",
                OwnScreens.still(seen("add", "Check and add", "me@a:22"), seen("add", "Check and add", "me@b:22")));
    }

    /** A stroke inside a row clicks what it starts on, so the card says which control that is. */
    @Test
    public void swipesFromTrustAndFromHardReadDifferently() throws Exception {
        String card = string("tools_card_swipe_in");
        assertFalse(String.format(card, "Trust", "Buddy").equals(String.format(card, "Hard", "Buddy")));
        String swipe = method("Tools", "private String askSwipe(");
        assertTrue(swipe.contains("getString(R.string.tools_card_swipe_in, label,"));
        assertTrue(swipe.contains("from.label") && swipe.contains("from.note"));
    }

    /** Both “Ask before each command” switches read the same, so the card says which and which way. */
    @Test
    public void theAskBeforeEachCommandSwitchesSayScopeAndDirection() throws Exception {
        java.util.Set<String> notes = new java.util.HashSet<>();
        for (String n : new String[]{"own_ask_all_off", "own_ask_all_on", "own_ask_chat_off", "own_ask_chat_on"}) {
            notes.add(string(n));
        }
        assertEquals(4, notes.size());
        assertTrue(source("BackgroundActivity").contains("asks[0] ? R.string.own_ask_all_off : R.string.own_ask_all_on"));
        assertTrue(source("ChatActivity").contains("asks[0] ? R.string.own_ask_chat_off : R.string.own_ask_chat_on"));
        assertFalse("switched meanwhile", OwnScreens.still(seen("ask", "Ask before each command", string("own_ask_all_off")),
                seen("ask", "Ask before each command", string("own_ask_all_on"))));
    }

    @Test
    public void aRefusalEndsABatch() {
        for (String word : Tools.NOT_DONE) {
            assertTrue(word, Tools.stops("type", word + " something", false));
            assertTrue(word, Tools.stops("wait_for", word + " something", true));
        }
        assertTrue(Tools.stops("type", "Not typed: this is a password field.", false));
        assertTrue(Tools.stops("type", "Typed 5 characters. Not sent: DENIED", false));
        assertFalse(Tools.stops("type", "Typed 5 characters.", false));
        assertFalse(Tools.stops("find", "FOUND after 0 scrolls: \"Blocked numbers\"", false));
        assertTrue(Tools.stops("scroll", "NOTHING CHANGED: nothing there scrolls down.", false));
        assertFalse(Tools.stops("scroll", "NOTHING CHANGED: nothing there scrolls down.", true));
    }

    @Test
    public void typingChecksThePasswordThenAsksOnce() throws Exception {
        String type = method("Tools", "private String typeNow(");
        assertTrue(type.indexOf("isPassword()") < type.indexOf("askOwn("));
        assertTrue("nothing is touched before the yes", type.indexOf("askOwn(") < type.indexOf("performAction("));
        assertTrue("no second card for Enter", type.contains("own != null || search ? null"));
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
        // the sheets are windows of their own, with no marked screen to take the mark from
        assertTrue(method("ChatActivity", "private void switchLinuxTools()").contains("c = protect(column(this))"));
        assertTrue(method("ChatActivity", "private void chatOptions()").contains("c = protect(column(this))"));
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

    @Test
    public void theSavedKeyGoingSomewhereNewIsNamed() {
        String[] was = {"https://a.example", "https://b.example/v1"};
        String[] moved = {"https://a.example", " https://new.example/v1 "};
        assertEquals("https://new.example/v1", OwnScreens.savedKeyTo("", () -> true, was, moved));
        assertEquals("https://n.example", OwnScreens.savedKeyTo("", () -> true, was,
                new String[]{"https://n.example", "https://n.example"}));
        assertNull(OwnScreens.savedKeyTo("", () -> true, was, was.clone()));
        assertNull(OwnScreens.savedKeyTo("", () -> true, was, new String[]{"", "https://b.example/v1"}));
        assertNull(OwnScreens.savedKeyTo("sk-typed", () -> true, was, moved));
        assertNull(OwnScreens.savedKeyTo("", () -> false, was, moved));
    }

    @Test
    public void theThreeButtonsThatSendASavedKeySaySo() throws Exception {
        assertTrue(source("ServiceEditor").contains("cardNote(save, note)"));
        assertTrue(source("ServiceEditor").contains("cardNote(checkNow, note)"));
        assertTrue(source("McpServersActivity").contains("cardNote(save, "));
    }

    @Test
    public void thePromptSaysWhichTapsAskByThemselves() {
        String on = Helper.ownScreens(true), off = Helper.ownScreens(false);
        assertTrue(on, on.contains("main Settings screen doesn't ask by itself, so before a change there call confirm"));
        for (String part : new String[]{"Linux tools chip", "Approvals line and sheet", "Chat options", "Add a connection", "MCP servers", "Scheduled",
                "Background mode", "Backup", "GitHub", "sign-in", "Other devices"}) {
            assertTrue(part, on.contains(part));
        }
        assertTrue(off, off.contains("every tap") && off.contains("don't call confirm first"));
        for (String p : new String[]{on, off}) assertTrue(p, p.contains("approval cards") && p.contains("never yours"));
    }

    @Test
    public void noTextStillCallsBuddysScreensOffLimits() throws Exception {
        String all = source("Helper") + source("Tools") + source("SettingsTool");
        for (String doc : new String[]{"../linux/system-prompt.md", "../docs/GUIDE.md"}) {
            all += new String(Files.readAllBytes(new File(doc).toPath()), StandardCharsets.UTF_8);
        }
        for (String old : new String[]{"bubble, cards or screens", "bubble, cards or settings", "stay the user's own",
                "or Buddy itself are refused", "shell_ask (read-only)", "not by tapping Buddy's screens",
                "Only you can use this screen", "agents can't tap", "only the user signs in", "only the user pairs",
                "Only the user turns them on"}) {
            assertFalse(old, all.contains(old));
        }
        assertTrue(source("AppPermissionsActivity").contains("R.string.own_perms_modes_intro"));
        assertFalse(string("own_perms_modes_intro").contains("never tap Buddy"));
    }
}
