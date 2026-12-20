package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/** 059: the working members of a Bypass chat's team skip Buddy's cards as the leader does, and no more. */
public class TeamBypassTest {
    private final Sessions.Session lead = new Sessions.Session("lead", "claude");
    private final Sessions.Session member = new Sessions.Session("member", "claude");
    private final Team team = new Team();

    public TeamBypassTest() {
        lead.approvals = "bypass";
        member.parent = "lead";
        member.member = team.add("Builder", "claude", "", "").id;
        member.works = true;
        lead.team = team;
    }

    private String mode(boolean ruleRun) {
        return Bypass.memberApprovals(member, lead, ruleRun);
    }

    private String mode() {
        return mode(false);
    }

    @Test
    public void aWorkingMemberOfABypassChatSkipsAsTheLeader() throws Exception {
        assertEquals("bypass", mode());
        assertTrue(Bypass.skips(true, mode(), false));
        assertEquals("output", Tools.computerRun("git status", bypass -> {
            if (Bypass.skips(bypass, mode(), false)) return BuddyService.BYPASSED;
            throw new AssertionError("a card");
        }, () -> "output"));
    }

    @Test
    public void whatBypassKeepsKeepsItsCardForAMember() throws Exception {
        for (String command : new String[]{"cat ~/.ssh/id_ed25519", "gh auth token", "cat .env", "echo payment"}) {
            int[] cards = new int[1];
            Tools.computerRun(command, bypass -> {
                if (Bypass.skips(bypass, mode(), false)) return BuddyService.BYPASSED;
                cards[0]++;
                return "DENIED: no";
            }, () -> "output");
            assertEquals(command, 1, cards[0]);
        }
        // a button the user set to always ask: its site doesn't opt in
        assertFalse(Bypass.skips(false, mode(), false));
    }

    @Test
    public void aChangeOfTheModeOrTheTeamAppliesToTheNextCard() {
        String[][] modes = {{"bypass", "bypass"}, {"", ""}, {"routine", ""}, {"strict", "strict"}, {"bypass", "bypass"}};
        for (String[] m : modes) {
            lead.approvals = m[0];
            assertEquals(m[0], m[1], mode());
        }
        Team without = new Team();
        Team look = team.copy();
        look.workspace = Team.LOOK;
        for (Team t : new Team[]{without, null, look}) {
            lead.team = t;
            assertEquals("", mode()); // (works is still true: it goes stale until the member is next told)
            lead.team = team;
            assertEquals("bypass", mode());
        }
    }

    @Test
    public void everyoneElseKeepsTheCard() {
        assertEquals("", mode(true)); // a notification rule's run in the lead's chat
        assertEquals("", Bypass.memberApprovals(member, null, false)); // the parent is gone
        member.works = false;
        assertEquals("", mode());
        lead.approvals = "strict";
        assertEquals("", mode());
        lead.approvals = "bypass";
        member.works = true;

        lead.approvals = "";
        member.approvals = "bypass"; // a member's own mode is never read
        assertEquals("", mode());
        lead.approvals = "bypass";

        String id = member.member;
        member.member = ""; // an old sub-agent
        assertEquals("", mode());
        member.member = "m9"; // not in the team
        assertEquals("", mode());
        member.member = id;

        lead.parent = "other"; // nothing is inherited twice over
        assertEquals("", mode());
    }

    /** A member gets no tool, access or permission it didn't have. */
    @Test
    public void theRefusedToolsStayRefused() throws Exception {
        for (String name : new String[]{"buddy_settings", "update_buddy", "install_apk", "wait_for_install", "team",
                "team_change", "team_start", "schedule_message", "add_notification_rule", "cancel_scheduled", "take_photo",
                "share", "notify", "point_out", "reply_notification"}) {
            assertTrue(name, Tools.helperRefused(name, true));
        }
        for (String name : new String[]{"run_on_computer", "phone_shell"}) {
            assertTrue(name, Tools.helperRefused(name, false)); // nor does a look-only member run a command
        }
        String call = body("Tools", "private JSONObject call0(");
        call = call.substring(0, call.indexOf("if (\"team\".equals(name))"));
        int works = call.indexOf("if (Helpers.works("), looks = call.indexOf("} else if (Helpers.is(");
        assertTrue(call, works > 0 && looks > works);
        String working = call.substring(works, looks), looking = call.substring(looks);
        assertTrue(working, working.contains("helperRefused(name, true)) return"));
        assertTrue(working, working.contains("if (\"ask\".equals(name)) return"));
        assertTrue(looking, looking.contains("helperRefused(name, false)) return"));
        assertTrue(looking, looking.contains("if (\"confirm\".equals(name)) return text(\"DENIED: \""));
    }

    // -------------------------------------------------- the wiring at the real sites, read from the source

    @Test
    public void theRuleIsWhatTheCardsGoBy() throws Exception {
        has(body("ChatHub", "String approvalsFor(String chat) {"),
                "return Bypass.memberApprovals(s, byId(s.parent), Triggers.ruleRun(s.parent));");
        inOrder(body("BuddyService", "String askConfirm(final String summary, boolean canAuto, boolean bypass)"),
                "Helpers.lookOnly(this, chat)",
                "Bypass.skips(bypass, ChatHub.get(this).approvalsFor(chat), Triggers.ruleRun(chat))",
                "noteBypassed(chat, summary);", "return BYPASSED;", "card(");
        has(body("Bypass", "static boolean on(android.content.Context c, String chat) {"), "approvalsFor(chat)");
    }

    @Test
    public void theUsersAlwaysAskListReachesTheCardsOptIn() throws Exception {
        inOrder(body("Tools", "private String guard(AccessibilityNodeInfo element"), "boolean money = Bypass.tapMoney(",
                "|| userAsks", "return guardAction(what, card, draft == null ? null : draft.toString(), send, byRule, other, money);");
        has(body("Tools", "private String guardAction("), "ask(summary, send, what, !money && !Bypass.secretOrMoney(summary))");
        has(body("Tools", "private String ask(String summary"), "svc.askConfirm(summary, canAuto, bypass)");
        has(body("BrowserTools", "private String click(String key, int ref)"), "boolean money = userAsks ||");
        has(body("BrowserTools", "private String approve("), "!money && !Bypass.secretOrMoney(summary)");
    }

    @Test
    public void aSkippedConfirmApprovesNothingLater() throws Exception {
        String s = source("java/app/buddy/assistant/Tools.java");
        has(s, "if (answer.startsWith(\"APPROVED\") && !BuddyService.BYPASSED.equals(answer)) Guard.approved(");
    }

    @Test
    public void theKeptSitesStillDontOptIn() throws Exception {
        has(body("PhoneTools", "private String clipboardRead()"), "svc.askConfirm(svc.getString(R.string.tools_card_clipboard), false);");
        has(body("Tools", "private String openUrlChecked(String url)"),
                "svc.askConfirm(svc.getString(R.string.tools_card_open_url, url), false);");
        has(body("Team", "static String change(final BuddyService svc"),
                "android.text.TextUtils.join(\"\\n\", card), false);");
        has(body("Tools", "private String askOwn("), "WebDevices.askOnPhone(svc, card, false)");
        has(body("Tools", "private String ask(String summary"), "money ? WebDevices.askOnPhone(svc, summary, canAuto)");
        has(body("Tools", "private String phoneShell("), "!own && !remote && !Bypass.secretOrMoney(cmd)");
    }

    @Test
    public void locationIsSharedOnlyAfterTheCardAndAndroidsPermission() throws Exception {
        inOrder(body("PhoneTools", "private String location()"),
                "svc.askConfirm(svc.getString(R.string.tools_card_location), false, true)",
                "if (!answer.startsWith(\"APPROVED\")) return", "checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)",
                "checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)", "PhoneToolActivity.LOCATION_PERMISSION",
                "getSystemService(Context.LOCATION_SERVICE)");
    }

    // -------------------------------------------------- the page's dialog after a skipped card

    private static final String PAD = new String(new char[150]).replace("\0", "a ") + "a";

    @Test
    public void aDialogAfterASkippedCardIsJudgedOnItsWholeText() {
        String a = PAD + " Pay $20?", b = "Send " + a, c = "Send " + PAD + " Withdraw funds?";
        assertEquals(301, PAD.length());
        assertTrue(BrowserTools.dialogAsks(false, false, a));
        assertFalse(BrowserTools.dialogAsks(false, false, ChatHub.clip(a, 300)));
        for (String s : new String[]{b, c}) { // the phone-only routing reads the whole text too
            assertTrue(s, WebDevices.money(s));
            assertFalse(s, WebDevices.money(ChatHub.clip(s, 300)));
        }
        assertTrue(BrowserTools.dialogAsks(false, false, "Pay $20?"));
        assertTrue(BrowserTools.dialogAsks(false, true, "Pay $20?"));
        assertFalse(BrowserTools.dialogAsks(true, false, "Pay $20?")); // a person's approval still covers it
    }

    @Test
    public void afterASkippedCardMoneyOrASecretAsksWithNoRiskyWord() {
        for (String s : new String[]{"Authorize payment of $20?", "Withdraw funds?", "Share password?", PAD + " Share password?"}) {
            for (boolean bypass : new boolean[]{true, false}) { // still on, or ended since the tap
                assertTrue(s, BrowserTools.dialogAsks(true, bypass, true, s));
            }
            assertFalse(s, BrowserTools.dialogAsks(true, false, false, s)); // an opener a person approved
            // the card it gets is never one Bypass skips: the phone-only one for money, else the secret keeps it
            assertTrue(s, WebDevices.money(s) || !Bypass.skips(!Bypass.secretOrMoney(s), "bypass", false));
        }
        assertFalse(BrowserTools.dialogAsks(true, true, true, "Are you still there?"));
    }

    @Test
    public void aSkippedCardApprovesNothingForTheDialog() throws Exception {
        has(body("BrowserTools", "private String approve("), "skipped[0] = BuddyService.BYPASSED.equals(answer);");
        String click = body("BrowserTools", "private String click(String key, int ref)");
        inOrder(click, "money, skipped);", "markSkipped(key, skipped[0]);", "Browser.click(",
                "pendingDialog(key, approved, money, skipped[0])", "pendingDialog(key, approved, money, skipped[0])");
        inOrder(body("BrowserTools", "private String type("), "money, skipped);", "markSkipped(key, skipped[0]);",
                "Browser.key(key, \"Enter\")", "pendingDialog(key, risky, money, skipped[0])");
        inOrder(body("BrowserTools", "private String pendingDialog(String key, boolean approved, boolean money, boolean skipped)"),
                "String judged = skipped || bypass ? full : msg;", "dialogAsks(approved, bypass, skipped, judged)",
                "WebDevices.money(judged) ? WebDevices.askOnPhone(svc, ask)", "ok = answer.startsWith(\"APPROVED\");",
                "Browser.answerDialog(key, ok);"); // a denial sends Cancel
    }

    /** A dialog card Bypass skipped is a skipped action too: a second question in that tab asks, whatever it says. */
    @Test
    public void aSecondDialogAfterASkippedOneStillAsks() throws Exception {
        for (String second : new String[]{"Withdraw funds?", "Share password?"}) {
            assertFalse(second, BrowserTools.dialogAsks(false, true, false, second)); // without the mark: OK
            for (boolean bypass : new boolean[]{true, false}) {
                assertTrue(second, BrowserTools.dialogAsks(false, bypass, true, second));
            }
        }
        assertTrue(WebDevices.money("Withdraw funds?")); // phone-only
        String s = body("BrowserTools", "private String pendingDialog(String key, boolean approved, boolean money, boolean skipped)");
        inOrder(s, "ok = answer.startsWith(\"APPROVED\");", "mark(tab, BuddyService.BYPASSED.equals(answer));",
                "Browser.answerDialog(key, ok);");
        assertFalse(s, s.contains("mark(tab, false)")); // an OK with no card leaves the mark
    }

    /** The skip outlives the check 500 ms after the tap, for that tab only. */
    @Test
    public void theSkipStaysWithItsTabUntilAPersonAnswers() throws Exception {
        has(body("BrowserTools", "private void markSkipped("), "mark(Browser.tab(key, false), skipped);");
        inOrder(body("BrowserTools", "private static void mark("), "if (tab == null) return;",
                "if (skipped) Browser.skippedTabs.add(tab);", "else Browser.skippedTabs.remove(tab);");
        has(body("BrowserTools", "private String pendingDialog(String key, boolean approved, boolean money) throws"),
                "pendingDialog(key, approved, money, tab != null && Browser.skippedTabs.contains(tab))");
        inOrder(body("BrowserTools", "private String pendingDialog(String key, boolean approved, boolean money, boolean skipped)"),
                "if (skipped) mark(tab, true);", "Browser.answerDialog(key, ok);");
    }

    /** A tab that goes (closed by anyone, or with the whole browser) takes its mark, and only its own. */
    @Test
    public void aClosedTabTakesItsMarkWithIt() throws Exception {
        Browser.skippedTabs.add("a");
        Browser.skippedTabs.add("b");
        java.lang.reflect.Method message = Browser.class.getDeclaredMethod("onMessage", org.json.JSONObject.class);
        message.setAccessible(true);
        message.invoke(null, new org.json.JSONObject("{\"method\":\"Target.targetDestroyed\",\"params\":{\"targetId\":\"a\"}}"));
        assertEquals(java.util.Collections.singleton("b"), Browser.skippedTabs);
        java.lang.reflect.Method reset = Browser.class.getDeclaredMethod("reset");
        reset.setAccessible(true);
        reset.invoke(null);
        assertTrue(Browser.skippedTabs.isEmpty());
    }

    /** A tab a marked tab opens carries the mark: the chat goes on there. The opener keeps it, others get none. */
    @Test
    public void aTabAMarkedTabOpensCarriesTheMark() throws Exception {
        java.lang.reflect.Method message = Browser.class.getDeclaredMethod("onMessage", org.json.JSONObject.class);
        message.setAccessible(true);
        Browser.skippedTabs.add("a");
        for (String[] tab : new String[][]{{"child", "a"}, {"other", "z"}, {"alone", ""}}) {
            message.invoke(null, new org.json.JSONObject("{\"method\":\"Target.targetCreated\",\"params\":{\"targetInfo\":"
                    + "{\"type\":\"page\",\"targetId\":\"" + tab[0] + "\",\"openerId\":\"" + tab[1] + "\"}}}"));
        }
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList("a", "child")), Browser.skippedTabs);
        for (String dialog : new String[]{"Withdraw funds?", "Share password?"}) {
            for (boolean bypass : new boolean[]{true, false}) {
                assertTrue(dialog, BrowserTools.dialogAsks(false, bypass, Browser.skippedTabs.contains("child"), dialog));
            }
        }
        java.lang.reflect.Method reset = Browser.class.getDeclaredMethod("reset");
        reset.setAccessible(true);
        reset.invoke(null);
    }

    // -------------------------------------------------- what the user reads where the mode is chosen

    @Test
    public void everyTextThatOffersBypassSaysMembersFollow() throws Exception {
        String[] card = new String[1];
        SettingsTool.change(SettingsTool.approvals("c1", "Trip", null, () -> "", v -> { }), "bypass",
                "%1$s / %2$s / %3$s", text -> {
                    card[0] = text;
                    return "APPROVED";
                }, Runnable::run);
        Matcher m = Pattern.compile("<string name=\"chat_approvals_bypass_sum\">(.*?)</string>")
                .matcher(source("res/values/strings.xml"));
        assertTrue(m.find());
        String guide = source("assets/linux/GUIDE.md");
        for (String text : new String[]{m.group(1).replace("\\'", "'"), card[0], line(guide, "- **Bypass** (nlachica fork)")}) {
            has(text, "working team members");
            has(text, "Buddy's cards");
        }
        has(line(guide, "- **Approvals:** a member can't ask you questions."), "**Bypass**");
    }

    private static String line(String text, String start) {
        int from = text.indexOf(start);
        assertTrue(start, from >= 0);
        return text.substring(from, text.indexOf('\n', from));
    }

    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(new File("src/main/" + path).toPath()), StandardCharsets.UTF_8);
    }

    /** From a method's signature to its closing brace. */
    private static String body(String file, String signature) throws Exception {
        String s = source("java/app/buddy/assistant/" + file + ".java");
        int from = s.indexOf(signature);
        assertTrue(signature, from >= 0);
        return s.substring(from, s.indexOf("\n    }\n", from));
    }

    private static void has(String text, String part) {
        assertTrue(part + " in: " + text, text.contains(part));
    }

    private static void inOrder(String text, String... parts) {
        int at = 0;
        for (String part : parts) {
            at = text.indexOf(part, at);
            assertTrue(part + " in: " + text, at >= 0);
            at += part.length();
        }
    }
}
