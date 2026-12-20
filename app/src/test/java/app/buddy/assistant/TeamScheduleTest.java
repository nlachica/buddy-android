package app.buddy.assistant;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class TeamScheduleTest {
    private final Sessions.Session leader = new Sessions.Session("p", "claude");
    private final Sessions.Session worker = new Sessions.Session("w", "claude");
    private final List<Sessions.Session> all = Arrays.asList(leader, worker);

    public TeamScheduleTest() {
        leader.team = new Team();
        leader.team.rules = "Check sources";
        worker.parent = leader.id;
        worker.member = "worker";
    }

    private Sessions.Msg reply(Bubble.Kind kind, String text) {
        Sessions.Msg m = new Sessions.Msg(kind, text);
        m.from = worker.member;
        m.fromName = "Worker";
        leader.messages.add(m);
        return m;
    }

    private Team.Carry state() {
        return Team.carryState(all, leader, leader.outcome, false, null, h -> false);
    }

    @Test public void isolatedTurnsLeaveEveryPendingMessageForTheLeader() {
        Sessions.Msg question = new Sessions.Msg(Bubble.Kind.USER, "member question");
        question.to = "Worker";
        question.toLeader = false;
        leader.messages.add(question);
        Sessions.Msg direct = reply(Bubble.Kind.BUDDY, "direct answer");
        direct.direct = true;
        reply(Bubble.Kind.ERROR, "earlier failure");
        reply(Bubble.Kind.BUDDY, "already received").heard = true;
        assertEquals(Team.Carry.NONE, state());
        worker.running = true;
        worker.toldBy = "leader";
        leader.isolated = true;
        List<Sessions.Msg> heard = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            String prompt = ChatHub.teamPrompt(leader, "history", null, heard);
            assertTrue(prompt.contains("Check sources") && prompt.contains("history"));
            assertFalse(prompt.contains("member question") || prompt.contains("direct answer")
                    || prompt.contains("earlier failure") || prompt.contains("hand work") || prompt.contains("pending"));
            assertTrue(heard.isEmpty());
            ChatHub.commitDigest(leader, heard);
            assertEquals(0, leader.teamAt);
            assertFalse(direct.heard);
            if (i == 0) reply(Bubble.Kind.BUDDY, "pending");
            assertEquals(Team.Carry.WAITING, state());
        }
        worker.running = leader.isolated = false;
        assertEquals(Team.Carry.READY, state());
        for (int i = 0; i < leader.messages.size(); i++)
            assertEquals(i != 3, ChatHub.pendingTeamMessage(leader, leader.messages.get(i), i));
        String prompt = ChatHub.teamPrompt(leader, "", null, heard);
        assertTrue(prompt.contains("member question") && prompt.contains("direct answer")
                && prompt.contains("earlier failure") && prompt.contains("pending"));
        assertFalse(prompt.contains("already received"));
        ChatHub.commitDigest(leader, heard);
        assertEquals(leader.messages.size(), leader.teamAt);
        assertEquals(Team.Carry.NONE, state());
        assertFalse(ChatHub.pendingTeamMessage(leader, question, 0));
        assertFalse(ChatHub.pendingTeamMessage(leader, direct, 1));
        Sessions.Msg late = reply(Bubble.Kind.BUDDY, "");
        late.files.add("file");
        assertEquals(Team.Carry.READY, state());
    }

    @Test public void onlyEligibleAnswersAndAssignmentsHoldACarry() {
        worker.running = true;
        assertEquals(Team.Carry.NONE, state());
        reply(Bubble.Kind.BUDDY, "answer");
        assertEquals(Team.Carry.READY, state()); // direct worker still running
        worker.toldBy = "leader";
        assertEquals(Team.Carry.WAITING, state());
        worker.running = false;
        List<String> who = new ArrayList<>();
        assertEquals(Team.Carry.READY, Team.carryState(all, leader, null, false, who, h -> false));
        assertEquals(Arrays.asList("Worker"), who);
        for (String outcome : new String[]{"failed", "stopped"})
            assertEquals(Team.Carry.NONE, Team.carryState(all, leader, outcome, false, null, h -> false));
        assertEquals(Team.Carry.NONE, Team.carryState(all, leader, null, true, null, h -> false));
        leader.carriedOn = Team.MAX_CARRY_ON;
        assertEquals(Team.Carry.NONE, state());
        leader.carriedOn = 0;
        leader.team = null;
        assertEquals(Team.Carry.NONE, state());
    }

    @Test public void onlyTheIsolatedLeaderLosesTeamTools() {
        for (String name : new String[]{"team", "team_change", "team_start"}) {
            leader.isolated = true;
            assertTrue(Tools.blocksTeamTool(leader, name));
            assertFalse(Tools.blocksTeamTool(worker, name));
            assertFalse(Tools.blocksTeamTool(leader, "schedule_message"));
            leader.isolated = false;
            assertFalse(Tools.blocksTeamTool(leader, name));
        }
    }

    @Test public void checkInsCannotReplaceTheEarlierResultOrItsQuietFlags() {
        for (String previous : new String[]{null, "failed"}) {
            leader.outcome = previous;
            leader.lastReply = "earlier";
            leader.carryScheduled = leader.carryQuiet = leader.carryQuietSaid = true;
            leader.isolated = leader.scheduledRun = true;
            for (String outcome : new String[]{"failed", null}) {
                Team.beginTurn(leader);
                leader.lastReply = "check";
                leader.outcome = outcome;
                assertFalse(ChatHub.finishSchedule(leader, false, true));
                assertTrue(leader.carryScheduled && leader.carryQuiet && leader.carryQuietSaid);
                assertEquals(previous, Team.carryOutcome(leader));
                assertEquals("earlier", Team.carryReply(leader));
                assertEquals("check", leader.lastReply);
                assertEquals(outcome, leader.outcome);
            }
            leader.isolated = false;
            Team.beginTurn(leader);
            assertEquals("check", Team.carryReply(leader));
            assertNull(Team.carryOutcome(leader));
            leader.quietRun = true;
            assertTrue(ChatHub.finishSchedule(leader, true, true));
            assertTrue(leader.carryQuietSaid);
            assertFalse(ChatHub.finishSchedule(leader, false, false));
            assertFalse(leader.carryScheduled || leader.carryQuiet || leader.carryQuietSaid);
        }
    }

    @Test public void runStartedAloneLeavesThePreviousApprovalUsable() {
        try {
            McpServer.CALLER_KEY.set(leader.id);
            Guard.approved("Turn it on");
            Tools.runStarted(leader.id);
            assertTrue(Guard.takeApproval());
        } finally {
            Guard.forget(leader.id);
            McpServer.CALLER_KEY.remove();
        }
    }

    @Test public void isolatedBoundariesForgetOnlyTheLeadersApproval() {
        try {
            for (boolean isolated : new boolean[]{true, false}) {
                McpServer.CALLER_KEY.set(leader.id);
                Guard.approved("Turn it on");
                ChatHub.isolate(leader, isolated);
                assertFalse(Guard.takeApproval());
                assertNull(Guard.approvedPlan());
            }
            McpServer.CALLER_KEY.set(worker.id);
            Guard.approved("Turn it on");
            ChatHub.isolate(leader, true);
            ChatHub.isolate(leader, false);
            assertTrue(Guard.takeApproval());
        } finally {
            Guard.forget(worker.id);
            McpServer.CALLER_KEY.remove();
        }
    }

    @Test public void phoneCallsExcludeOnlyTheOtherSideOfThisTeam() throws Exception {
        for (String name : new String[]{"type_text", "do_steps", "phone_shell", "clipboard_read", "clipboard_write"})
            assertTrue(Tools.phoneCall(name, null));
        assertTrue(Tools.phoneCall("routine", new org.json.JSONObject().put("action", "run")));
        assertFalse(Tools.phoneCall("routine", new org.json.JSONObject().put("action", "list")));
        assertFalse(Tools.phoneCall("browser_read", null));
        Sessions.Session other = new Sessions.Session("other", "claude");
        for (boolean leaderFirst : new boolean[]{false, true}) {
            assertTrue(Team.tryPhone(leader, leaderFirst));
            assertTrue(Team.tryPhone(leader, leaderFirst));
            assertTrue(Team.phoneBusy(leader));
            leader.team = new Team(); // team_change replaces it while the member still has the phone
            assertFalse(Team.tryPhone(leader, !leaderFirst));
            assertTrue(Team.tryPhone(other, !leaderFirst));
            Team.releasePhone(other, !leaderFirst);
            Team.releasePhone(leader, leaderFirst);
            assertFalse(Team.tryPhone(leader, !leaderFirst));
            Team.releasePhone(leader, leaderFirst);
            assertFalse(Team.phoneBusy(leader));
            assertTrue(Team.tryPhone(leader, !leaderFirst));
            Team.releasePhone(leader, !leaderFirst);
        }
        try {
            TakeOver.BUSY.add(worker.id);
            assertTrue(Team.manual(all, leader));
        } finally {
            TakeOver.BUSY.remove(worker.id);
        }
        assertFalse(Team.manual(all, leader));
    }

    @Test public void appOwnershipLastsBetweenCallsInEitherOrder() {
        Sessions.Session other = new Sessions.Session("other", "claude");
        leader.isolated = true;
        try {
            for (String mode : new String[]{Team.TURN, Team.DIFF}) {
                leader.team.apps = mode;
                assertEquals(Team.App.TAKEN, Team.tryApp(leader, worker, "app"));
                assertEquals(Team.App.REFUSE, Team.tryApp(leader, leader, "app"));
                assertEquals(mode.equals(Team.TURN) ? Team.App.WAIT : Team.App.TAKEN, Team.tryApp(leader, other, "app"));
                Team.releaseApps(worker.id);
                if (mode.equals(Team.DIFF)) assertEquals(Team.App.REFUSE, Team.tryApp(leader, leader, "app"));
                Team.releaseApps(other.id);
                assertEquals(Team.App.TAKEN, Team.tryApp(leader, leader, "app"));
                assertEquals(Team.App.REFUSE, Team.tryApp(leader, worker, "app"));
                assertEquals(Team.App.TAKEN, Team.tryApp(leader, worker, "different"));
                Team.releaseApp(leader.id, "app"); // failed launch
                assertEquals(Team.App.TAKEN, Team.tryApp(leader, worker, "app"));
            }
        } finally {
            for (Sessions.Session s : Arrays.asList(leader, worker, other)) Team.releaseApps(s.id);
        }
    }
}
