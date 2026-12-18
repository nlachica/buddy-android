package app.buddy.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** 049: which chat a Hi Memo question goes to. */
public class GlassesTargetTest {
    private static Sessions.Session chat(String id, long usedAt) {
        Sessions.Session s = new Sessions.Session(id, "claude");
        s.usedAt = usedAt;
        return s;
    }

    private static Sessions.Session target(List<Sessions.Session> all, String kept, String live) {
        return GlassesLink.target(true, all, id -> id.equals(kept), s -> s.id.equals(live));
    }

    private static Sessions.Session target(Sessions.Session... all) {
        return target(Arrays.asList(all), "", "");
    }

    @Test
    public void onlyTheUsersOwnSendCountsAsUsingAChat() {
        assertTrue(ChatHub.counts(true, false, false, false, false));
        assertFalse("Buddy's own send (a team's kickoff)", ChatHub.counts(false, false, false, false, false));
        assertFalse("scheduled", ChatHub.counts(true, true, false, false, false));
        assertFalse("a rule's run", ChatHub.counts(true, false, true, false, false));
        assertFalse("the leader carrying on", ChatHub.counts(true, false, false, true, false));
        assertFalse("a Hi Memo question", ChatHub.counts(true, false, false, false, true));
    }

    @Test
    public void theChatUsedLastWhateverTheListsOrder() {
        Sessions.Session a = chat("a", 1), b = chat("b", 3), c = chat("c", 2), never = chat("never", 0);
        assertSame(b, target(never, a, b, c));
        assertSame(b, target(c, b, a));
        assertNull("never used", target(never));
        assertNull(target());
        assertNull("the setting says glasses", GlassesLink.target(false, Arrays.asList(a, b), id -> false, s -> false));
    }

    @Test
    public void helpersArchivedIncognitoAndRuleChatsAreNeverChosen() {
        Sessions.Session mine = chat("mine", 1), helper = chat("helper", 9), member = chat("member", 8),
                archived = chat("archived", 7), incognito = chat("incognito", 6), rule = chat("rule", 5);
        helper.parent = "mine";
        member.parent = "mine";
        member.member = "m1";
        archived.archived = true;
        incognito.incognito = true;
        assertSame(mine, target(Arrays.asList(mine, helper, member, archived, incognito, rule), "rule", ""));
    }

    @Test
    public void aBusyChatMeansTheGlassesChatNotTheOneBefore() {
        Sessions.Session older = chat("older", 1), last = chat("last", 2);
        assertSame(last, target(older, last));
        last.running = true; // its own task, or a rule bound to it
        assertNull(target(older, last));
        // two questions in a row: nothing was sent since, so the second goes to Glasses too; after a send elsewhere, there
        assertNull(target(older, last));
        older.usedAt = 3;
        assertSame(older, target(older, last));
        older.usedAt = 1;
        last.running = false;
        last.autoWaitAt = 5;
        assertNull(target(older, last));
        last.autoWaitAt = 0;
        last.scheduledRun = true;
        assertNull(target(older, last));
        last.scheduledRun = false;

        Sessions.Session member = chat("member", 0);
        member.parent = "last";
        member.member = "m1";
        member.running = true;
        last.team = new Team();
        assertNull("a working team", target(older, last, member));
        member.running = false;
        assertSame(last, target(older, last, member));
    }

    @Test
    public void aHelperThatOutlivedItsRunKeepsItsChatBusy() {
        Sessions.Session older = chat("older", 1), last = chat("last", 2);
        assertNull(target(Arrays.asList(older, last), "", "last"));
        assertTrue(GlassesLink.refuses(last, true));
        assertSame(last, target(Arrays.asList(older, last), "", "")); // the helper has ended
        assertFalse(GlassesLink.refuses(last, false));
        last.running = true; // on the user's own message: the question joins it as a note
        assertFalse(GlassesLink.refuses(last, true));
    }

    @Test
    public void theGlassesChatRefusesWhenItCannotTakeAQuestion() {
        Sessions.Session s = chat("g", 0);
        assertFalse(GlassesLink.refuses(s, false));
        s.autoWaitAt = 5;
        assertTrue(GlassesLink.refuses(s, false));
        s.autoWaitAt = 0;
        s.scheduledRun = true;
        assertTrue(GlassesLink.refuses(s, false));
        s.scheduledRun = false;
        s.running = true;
        assertFalse(GlassesLink.refuses(s, false));
    }

    @Test
    public void aRulesLateHelperKeepsTheChatFromTheGlasses() {
        Sessions.Session s = chat("lateRule", 1);
        String token = McpServer.grant("lateRule", true); // no active job, not running
        assertTrue(GlassesLink.outside(s));
        assertTrue(GlassesLink.refuses(s, false));
        assertTrue(GlassesLink.taken(s, new Sessions.Msg(Bubble.Kind.BUDDY, "about someone else's message")));
        assertNull(target(s));
        McpServer.revoke(token);
        assertFalse(GlassesLink.outside(s));
        assertFalse(GlassesLink.refuses(s, false));
        assertSame(s, target(s));
    }

    @Test
    public void aRulesHelperThatOutlivedBuddyDoesTooUntilANewRunsAgentConnects() {
        android.content.Context before = FakePrefs.context(), after = FakePrefs.context();
        McpServer.load(before);
        String old = McpServer.grant("restoredGlasses", true);
        String saved = before.getSharedPreferences("runs", 0).getString(old, null);
        McpServer.revoke(old);
        after.getSharedPreferences("runs", 0).edit().putString("run-old-glasses", saved).apply();
        McpServer.load(after);
        Sessions.Session s = chat("restoredGlasses", 1);
        assertNull(target(s));
        assertTrue(GlassesLink.refuses(s, false));
        String fresh = McpServer.grant("restoredGlasses", false);
        McpServer.agentStarted(fresh);
        assertSame(s, target(s));
        assertFalse(GlassesLink.refuses(s, false));
        McpServer.revoke(fresh);
    }

    @Test
    public void anIncognitoOrMissingGlassesChatIsReplacedAnArchivedOneIsUsed() {
        Sessions.Session s = chat("g", 0);
        assertNull(GlassesLink.saved(null));
        assertSame(s, GlassesLink.saved(s));
        s.archived = true;
        assertSame(s, GlassesLink.saved(s));
        s.incognito = true;
        assertNull(GlassesLink.saved(s));
    }

    @Test
    public void aTypedMessageThatStartsATurnEndsTheGlassesReplyANoteDoesNot() {
        Sessions.Session s = chat("typed", 1);
        s.running = true;
        Sessions.Msg typed = new Sessions.Msg(Bubble.Kind.USER, "and another thing");
        assertFalse("a note to a working agent", GlassesLink.taken(s, typed));
        ChatHub.trackTurn(s, "result", "success"); // a background job keeps the process alive
        assertTrue(GlassesLink.taken(s, typed));
        assertFalse(GlassesLink.taken(s, new Sessions.Msg(Bubble.Kind.BUDDY, "the job is done")));
    }

    @Test
    public void aMessageTypedAfterTheRunEndedButBeforeTheEndCheckEndsTheGlassesReply() {
        Sessions.Session s = chat("ended", 1); // buddy_done: idle, the end check is still posted
        Sessions.Msg typed = new Sessions.Msg(Bubble.Kind.USER, "and another thing");
        assertTrue(GlassesLink.taken(s, typed)); // ChatHub adds the message before the new run starts
    }

    @Test
    public void aMembersDirectReplyIsNotTheAnswerTheLeadersIs() {
        Sessions.Msg member = new Sessions.Msg(Bubble.Kind.BUDDY, "what you asked me"); // arrives first
        member.direct = true;
        Sessions.Msg failed = new Sessions.Msg(Bubble.Kind.ERROR, "no credit");
        failed.direct = true;
        assertFalse(GlassesLink.forGlasses(member));
        assertFalse(GlassesLink.forGlasses(failed));
        assertFalse(GlassesLink.forGlasses(new Sessions.Msg(Bubble.Kind.USER, "typed")));
        assertTrue(GlassesLink.forGlasses(new Sessions.Msg(Bubble.Kind.BUDDY, "It's 3 PM.")));
        assertTrue(GlassesLink.forGlasses(new Sessions.Msg(Bubble.Kind.ERROR, "the leader failed")));
    }
}
