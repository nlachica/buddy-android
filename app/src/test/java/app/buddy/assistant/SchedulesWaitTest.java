package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 027: a due scheduled task waits only for its own chat (however long), a pause, Stop or no internet. */
public class SchedulesWaitTest {
    private static final long H = 3600_000L, T0 = 1_000_000L;
    private static final String[] KEYS = {"b", "b/x"}; // a Schedule, and the agent's own message
    private void saved(String... ids) {
        java.util.List<String> actual = new java.util.ArrayList<>();
        for (Schedules.Later l : b.later) actual.add(Schedules.Later.of(l.toJson()).id);
        assertEquals(Arrays.asList(ids), actual);
    }

    @Test public void onlyTheCurrentUncancelledBusyClaimRestoresOnceInOrder() {
        Schedules.Later x = new Schedules.Later("x", T0, "task");
        b.later.add(x);
        b.later.add(new Schedules.Later("y", T0 + H, "later"));
        saved("x", "y");
        b.later.remove(x); // cancelled before dispatch
        assertEquals(null, Schedules.claimLater(b, x));
        saved("y");
        b.later.add(0, x);
        Schedules.Claim first = Schedules.claimLater(b, x);
        saved("y");
        assertEquals(null, Schedules.claimLater(b, x));
        assertTrue(Schedules.finishClaim(b, first, true));
        saved("x", "y");
        Schedules.Claim second = Schedules.claimLater(b, x);
        assertFalse(Schedules.finishClaim(b, first, true));
        assertTrue(Schedules.cancelClaim(b, "x"));
        assertFalse(Schedules.finishClaim(b, second, true));
        saved("y");
        for (boolean retry : new boolean[]{false, true}) {
            b.later.add(0, x);
            Schedules.Claim next = Schedules.claimLater(b, x);
            assertEquals(retry, Schedules.finishClaim(b, next, retry));
            assertFalse(Schedules.finishClaim(b, next, true));
            if (retry) assertTrue(b.later.remove(x)); // cancel after requeue
            saved("y");
        }
        assertEquals(null, Schedules.refused(null, b, x, null, null, false, waiting, because, T0));
        assertTrue(waiting.isEmpty());
    }

    @Test public void retryDoesNotMoveTheNextOccurrence() {
        b.schedule = new Schedules.Plan();
        long next = b.schedule.next(T0);
        Schedules.Plan sent = b.schedule.copy();
        waiting.put("b", T0);
        assertEquals("b", Schedules.refused(null, b, null, sent, null, true, waiting, because, T0));
        assertEquals(1, waiting.size());
        assertEquals(Long.valueOf(T0 + H), waiting.get("b"));
        assertEquals(next, b.schedule.next(T0));
    }


    private final Sessions.Session a = new Sessions.Session("a", "claude"); // the pipeline
    private final Sessions.Session b = new Sessions.Session("b", "claude"); // the task's chat
    private final List<Sessions.Session> all = Arrays.asList(a, b);
    private final Map<String, Long> waiting = new LinkedHashMap<>();
    private final Map<String, String> because = new LinkedHashMap<>();

    /** One look, as pump() makes it, for the task's chat. */
    private Schedules.Due look(String key, boolean paused, boolean stopped, boolean online, long now) {
        return Schedules.due(waiting, key, admission(all, now, null, false).waits(), paused, stopped, online, now);
    }

    @Test public void anotherChatAtWorkDoesNotHoldATaskUp() {
        // the old busy() held this task, because runningCount() was 1
        for (String key : KEYS) {
            a.running = true;
            waiting.put(key, T0 + H);
            assertEquals(Schedules.Due.START, look(key, false, false, true, T0));
            assertFalse(waiting.containsKey(key));
        }
    }

    @Test public void ownChatAtWorkWaitsPastTheHourThenStartsOnce() {
        for (String key : KEYS) {
            a.running = true;
            b.running = true;
            waiting.put(key, T0 + H);
            assertEquals(Schedules.Due.WAIT, look(key, false, false, true, T0));
            assertEquals(Schedules.Due.WAIT, look(key, false, false, true, T0 + 3 * H));
            assertTrue(waiting.containsKey(key));
            b.running = false;
            assertEquals(Schedules.Due.START, look(key, false, false, true, T0 + 3 * H + 1000));
            assertFalse(waiting.containsKey(key));
        }
    }

    @Test public void theHourCountsFromWhenItsChatIsFree() {
        for (String key : KEYS) {
            b.running = true;
            waiting.put(key, T0 + H);
            assertEquals(Schedules.Due.WAIT, look(key, false, false, true, T0 + 3 * H));
            b.running = false; // Stop ended the run: its minute, past the old deadline
            assertEquals(Schedules.Due.WAIT, look(key, false, true, true, T0 + 3 * H + 1000));
        }
    }

    @Test public void pauseStopOrOfflineWaitAnHourAtMost() {
        boolean[][] held = {{true, false, true}, {false, true, true}, {false, false, false}};
        for (String key : KEYS) {
            for (boolean[] h : held) {
                waiting.put(key, T0 + H);
                assertEquals(Schedules.Due.WAIT, look(key, h[0], h[1], h[2], T0 + H - 1));
                assertEquals(Schedules.Due.GIVE_UP, look(key, h[0], h[1], h[2], T0 + H));
                assertFalse(waiting.containsKey(key));
            }
        }
    }

    private static Set<String> set(String... ids) {
        return new HashSet<>(Arrays.asList(ids));
    }

    @Test public void aWaitingScheduleSurvivesARestart() {
        a.running = true;
        b.running = true;
        waiting.put("b", T0 + H);
        assertEquals(Schedules.Due.WAIT, look("b", false, false, true, T0));
        Set<String> stored = Schedules.kept(Collections.emptySet(), waiting, because, "b");
        assertEquals(set("b"), stored);
        // a restart: a new map, the stored ids come back, and the chat is free
        waiting.clear();
        Schedules.restore(waiting, because, stored, T0 + 5 * H);
        b.running = false;
        assertEquals(Schedules.Due.START, look("b", false, false, true, T0 + 5 * H + 1000));
        assertEquals(Collections.emptySet(), Schedules.kept(stored, waiting, because, "b"));
    }

    @Test public void aBootCancelOfAnotherChatKeepsTheStoredRun() {
        // cold process: b is stored, nothing restored yet, and boot's sync() cancels a paused schedule a
        Set<String> stored = set("b");
        assertEquals(set("b"), Schedules.kept(stored, waiting, because, "a"));
        // then the service starts
        Schedules.restore(waiting, because, stored, T0);
        assertEquals(Schedules.Due.START, look("b", false, false, true, T0 + 1000));
        assertEquals(Collections.emptySet(), Schedules.kept(stored, waiting, because, "b"));
    }

    @Test public void agentMessagesAreNotHeldInPrefs() {
        waiting.put("b/x", T0 + H);
        assertEquals(Collections.emptySet(), Schedules.kept(Collections.emptySet(), waiting, because, "b"));
    }

    @Test public void aWaitingEventRunSurvivesARestartWithItsEvent() {
        waiting.put("b", T0 + H);
        because.put("b", "charging");
        Set<String> stored = Schedules.kept(Collections.emptySet(), waiting, because, "b");
        assertEquals(set("b|charging"), stored);
        waiting.clear();
        because.clear();
        Schedules.restore(waiting, because, stored, T0 + 5 * H);
        assertTrue(waiting.containsKey("b"));
        assertEquals("charging", because.get("b"));
        // another chat's cancel leaves it alone; its own start clears it
        assertEquals(stored, Schedules.kept(stored, waiting, because, "a"));
        waiting.clear();
        assertEquals(Collections.emptySet(), Schedules.kept(stored, waiting, because, "b"));
    }

    @Test public void anOldIdOnlyEntryRestoresAsATimedRun() {
        Schedules.restore(waiting, because, set("b"), T0);
        assertTrue(waiting.containsKey("b"));
        assertTrue(because.isEmpty());
    }

    private static Sessions.Session member(String id, String parent) {
        Sessions.Session m = new Sessions.Session(id, "claude");
        m.parent = parent;
        m.member = id;
        return m;
    }

    private Schedules.Admission admission(List<Sessions.Session> chats, long now, Sessions.Session live, boolean phone) {
        return Schedules.admit(chats, b, now, h -> h == live,
                Team.carryState(chats, b, Team.carryOutcome(b), false, null, h -> h == live), phone);
    }

    @Test public void independentWorkersLeaveTheLeaderFree() {
        Sessions.Session mine = member("m", "b"), second = member("n", "b"), theirs = member("t", "a");
        List<Sessions.Session> chats = Arrays.asList(a, b, mine, second, theirs);
        a.running = theirs.running = true;
        a.team = new Team();
        a.carrySoonUntil = T0 + 4000;
        assertEquals(Schedules.Admission.NORMAL, admission(chats, T0, a, false));
        b.team = new Team();
        assertEquals(Schedules.Admission.NORMAL, admission(chats, T0, theirs, false));
        for (String by : new String[]{"", "leader"}) {
            mine.toldBy = by;
            for (int mode = 0; mode < 3; mode++) {
                mine.running = mode != 1;
                mine.interrupted = !mine.running;
                second.running = mode == 2;
                second.toldBy = by.isEmpty() ? "leader" : "";
                because.clear();
                for (String key : new String[]{"b/x", "b", "b"}) {
                    waiting.put(key, T0 + H);
                    Schedules.Admission result = admission(chats, T0, mine.interrupted ? mine : null, false);
                    assertEquals(Schedules.Admission.ISOLATED, result);
                    assertEquals(Schedules.Due.START, Schedules.due(waiting, key, result.waits(), false, false, true, T0));
                    assertFalse(waiting.containsKey(key));
                    if (key.equals("b")) because.put(key, "charging");
                }
            }
        }
        mine.running = second.running = false;
        mine.interrupted = true;
        assertEquals(Schedules.Admission.NORMAL, admission(chats, T0, null, false));
        b.carryScheduled = true;
        assertEquals(Schedules.Admission.ISOLATED, admission(chats, T0, null, false));
    }

    @Test public void imminentAndReadyCarriesGoFirstButWaitingForAnotherWorkerDoesNotBlock() {
        Sessions.Session m = member("m", "b");
        b.team = new Team();
        List<Sessions.Session> chats = Arrays.asList(a, b, m);
        Sessions.Msg reply = new Sessions.Msg(Bubble.Kind.BUDDY, "first");
        reply.from = "other";
        b.messages.add(reply);
        m.toldBy = "leader";
        m.running = true;
        assertEquals(Schedules.Admission.ISOLATED, admission(chats, T0, null, false));
        m.running = false;
        m.interrupted = true;
        assertEquals(Schedules.Admission.ISOLATED, admission(chats, T0, m, false));
        b.carrySoonUntil = T0 + 4000;
        assertEquals(Schedules.Admission.WAIT, admission(chats, T0, null, false));
        Schedules.Admission ready = admission(chats, T0 + 4000, null, false);
        assertEquals(Schedules.Admission.CARRY_FIRST, ready);
        waiting.put("b", T0 + H);
        assertEquals(Schedules.Due.WAIT, Schedules.due(waiting, "b", ready.waits(), false, false, true, T0));
        b.running = reply.heard = true;
        assertEquals(Schedules.Admission.WAIT, admission(chats, T0 + 3 * H, null, false));
        b.running = false;
        assertEquals(Schedules.Admission.NORMAL, admission(chats, T0 + 3 * H, null, false));
        assertEquals(Schedules.Admission.WAIT, admission(chats, T0 + 3 * H, b, false));
        b.followUpPosted = true;
        assertEquals(Schedules.Admission.WAIT, admission(chats, T0 + 3 * H, null, false));
    }

    @Test public void phoneConflictRenewsTheHourBeforePauseStopOrOffline() {
        for (String key : KEYS) {
            for (boolean[] hold : new boolean[][]{{true, false, true}, {false, true, true}, {false, false, false}}) {
                waiting.put(key, T0 + H);
                long now = T0 + 3 * H;
                Schedules.Admission result = admission(all, now, null, true);
                assertEquals(Schedules.Admission.WAIT, result);
                assertEquals(Schedules.Due.WAIT, Schedules.due(waiting, key, result.waits(), true, true, false, now));
                assertEquals(Long.valueOf(now + H), waiting.get(key));
                assertEquals(Schedules.Due.WAIT, look(key, hold[0], hold[1], hold[2], now + H - 1));
                assertEquals(Schedules.Due.GIVE_UP, look(key, hold[0], hold[1], hold[2], now + H));
            }
        }
    }

    @Test public void idleTeamsUseTheOrdinaryDigestAndCanDelegateOnBothTurns() {
        b.team = new Team();
        b.carrySoonUntil = T0 - 1;
        for (Bubble.Kind kind : new Bubble.Kind[]{Bubble.Kind.BUDDY, Bubble.Kind.ERROR, Bubble.Kind.USER}) {
            Sessions.Msg m = new Sessions.Msg(kind, "pending " + kind);
            if (kind == Bubble.Kind.USER) {
                m.to = "member";
                m.toLeader = false;
            } else {
                m.from = "m";
                m.direct = kind == Bubble.Kind.BUDDY;
            }
            b.messages.add(m);
            for (int turn = 0; turn < 2; turn++) {
                assertEquals(Schedules.Admission.NORMAL, admission(all, T0, null, false));
                List<Sessions.Msg> heard = new java.util.ArrayList<>();
                assertEquals(turn == 0, ChatHub.teamPrompt(b, "", null, heard).contains(m.text));
                ChatHub.commitDigest(b, heard);
                assertFalse(Tools.blocksTeamTool(b, "team"));
            }
        }
    }

    @Test public void aRefusedChargerRunAtACapOfOneIsRetriedWithItsReasonAndCountsOnce() {
        android.content.Context c = FakePrefs.context();
        b.schedule = new Schedules.Plan();
        b.schedule.text = "check in";
        b.schedule.cap = 1;
        Schedules.Plan sent = b.schedule.copy();
        assertTrue(Events.allowed(c, b));
        Events.ran(c, b.id); // the first send counts
        assertFalse(Events.allowed(c, b));
        // refused as busy: given back, and it waits with its reason
        assertEquals("b", Schedules.refused(c, b, null, sent, "the charger is connected", true, waiting, because, T0));
        assertEquals(0, Events.runsToday(c, b.id));
        assertEquals("the charger is connected", because.get("b"));
        assertEquals(set("b|the charger is connected"), Schedules.kept(Collections.emptySet(), waiting, because, "b"));
        assertEquals(Schedules.Due.START, look("b", false, false, true, T0 + 1000));
        Events.ran(c, b.id); // the retry counts when it starts
        assertEquals(1, Events.runsToday(c, b.id));
        // edited meanwhile: nothing waits, and the count is still given back
        because.clear();
        b.schedule.text = "other";
        assertEquals(null, Schedules.refused(c, b, null, sent, "the charger is connected", true, waiting, because, T0));
        assertEquals(0, Events.runsToday(c, b.id));
        assertTrue(waiting.isEmpty() && because.isEmpty());
    }

    @Test public void editingAScheduleEndsTheOldRunThatWaits() throws Exception {
        // supersede() takes the key out of waiting and out of the stored set; pump() drops what it doesn't find
        waiting.put("b", T0 + H);
        waiting.remove("b");
        assertEquals(Collections.emptySet(), Schedules.kept(set("b"), waiting, because, "b"));
        String hub = src("ChatHub.java");
        int sup = hub.indexOf("Schedules.supersede(app, ses.id)");
        assertTrue("setSchedule clears the old run", sup > 0);
        assertTrue("before the new alarm", sup < hub.indexOf("Schedules.set(app, ses)", sup));
    }

    @Test public void savingWithoutChangingTheRunKeepsTheWaitingOne() throws Exception {
        Schedules.Plan old = new Schedules.Plan();
        old.text = "check in";
        Schedules.Plan same = old.copy();
        same.quiet = true; // an option, not the run
        same.wake = true;
        assertTrue(old.sameRun(same));
        Schedules.Plan text = old.copy(), time = old.copy(), days = old.copy();
        text.text = "other";
        time.minutes = new int[]{8 * 60};
        days.days = Schedules.Plan.WEEKDAYS;
        assertFalse(old.sameRun(text));
        assertFalse(old.sameRun(time));
        assertFalse(old.sameRun(days));
        assertFalse(old.sameRun(null));
        String hub = src("ChatHub.java");
        assertTrue("setSchedule asks sameRun", hub.contains("!plan.sameRun(ses.schedule)) Schedules.supersede"));
    }

    @Test public void aRefusedRunWaitsForTheEarlierOneThenStartsOnce() throws Exception {
        // busy() puts the occurrence back in waiting; its chat is working (the earlier run) until that ends
        b.running = true;
        waiting.put("b", T0 + H);
        assertEquals(Schedules.Due.WAIT, look("b", false, false, true, T0 + 2 * H));
        b.running = false;
        assertEquals(Schedules.Due.START, look("b", false, false, true, T0 + 2 * H + 1000));
        assertFalse(waiting.containsKey("b"));
        // the refusal is handled before the "chat is idle or has a new run" return: the earlier run may end first
        String hub = src("ChatHub.java");
        int gone = hub.indexOf("private void helperGone");
        assertTrue(hub.indexOf("exited.accept(code)", gone) > 0 && hub.indexOf("exited.accept(code)", gone) < hub.indexOf("if (!ses.running", gone));
    }

    @Test public void aRefusedRunIsRetriedAsWhatWasSentAndOnlyIfStillWanted() {
        Schedules.Plan sent = new Schedules.Plan();
        sent.text = "17:00 report";
        Schedules.Later oneShot = new Schedules.Later("x", T0, "08:00 reminder");
        // the one-shot is refused in a chat with a different Schedule: it waits under its own key, not the Schedule's
        b.schedule = sent.copy();
        assertEquals("b/x", Schedules.retryKey(b, oneShot, null));
        // the Schedule is refused: wanted while unchanged (options aside), not after an edit, a pause or its removal
        assertEquals("b", Schedules.retryKey(b, null, sent));
        b.schedule.quiet = true;
        assertEquals("b", Schedules.retryKey(b, null, sent));
        b.schedule.text = "other";
        assertEquals(null, Schedules.retryKey(b, null, sent));
        b.schedule = sent.copy();
        b.schedule.paused = true;
        assertEquals(null, Schedules.retryKey(b, null, sent));
        b.schedule = null;
        assertEquals(null, Schedules.retryKey(b, null, sent));
    }

    @Test public void aWaitingTaskStartsAfterTheOtherListenersSawTheRunEnd() throws Exception {
        // posted twice, so after the end check the watch posts in the same notification, whichever listener is first
        String s = src("Schedules.java");
        assertTrue(s.contains("lookLater = () -> main.post(look)"));
        int l = s.indexOf("hubListener");
        String listener = s.substring(l, s.indexOf("private static void listen"));
        assertTrue(listener.contains("main.post(lookLater)"));
        assertFalse(listener.contains("pump()"));
    }

    @Test public void aListenerStartingARunCannotTakeTheChatFromTheOneShotBeingSent() throws Exception {
        // the change notification comes after start() has claimed the chat, not before
        String s = src("Schedules.java");
        int pump = s.indexOf("private static void pump()");
        int start = s.indexOf("else start(s, claim, event, admission == Admission.ISOLATED);", pump);
        int claim = s.indexOf("claimLater(s, l)", pump);
        int save = s.indexOf("hub.sessions.save(s)", claim);
        assertTrue(claim > pump && save > claim && save < start);
        assertTrue(start > 0 && s.indexOf("hub.changed()", start) > start && s.indexOf("hub.changed()", start) < s.indexOf("main.removeCallbacks(look)", pump));
        assertFalse(s.substring(pump, start).contains("hub.changed()"));
    }

    @Test public void launchAndDeliveryGuardsPrecedeTheirSideEffects() throws Exception {
        String schedules = src("Schedules.java"), hub = src("ChatHub.java"), team = src("Team.java"), tools = src("Tools.java");
        int pump = schedules.indexOf("private static void pump()");
        int live = schedules.indexOf("Helper.live(app, h.id)", pump);
        assertTrue(live > pump && live < schedules.indexOf("claimLater(s, l)", pump));
        assertTrue(schedules.contains("Math.max(System.currentTimeMillis(), at)"));
        int carry = team.indexOf("if (Helper.live(hub.app, parent.id))");
        assertTrue(carry > 0 && carry < team.indexOf("parent.carriedOn++", carry));
        int gate = tools.indexOf("if (blocksTeamTool(caller, name))");
        assertTrue(gate > 0 && gate < tools.indexOf("Team.tool(svc,"));
        int done = hub.indexOf("case \"buddy_done\":");
        int follow = hub.indexOf("settleNotes(ses, handed)", done);
        int settle = hub.indexOf("private void settleNotes(");
        int posted = hub.indexOf("ses.followUpPosted = true", settle);
        int post = hub.indexOf("main.post(", posted);
        assertTrue(settle > 0 && posted > settle && post > posted && post < hub.indexOf("leftover(ses, msg, -1)", post));
        assertTrue(done > 0 && follow > done && follow < hub.indexOf("\n        changed();", done));
    }

    private static String src(String name) throws Exception {
        return new String(Files.readAllBytes(Paths.get("src/main/java/app/buddy/assistant/" + name)), StandardCharsets.UTF_8);
    }

    @Test public void oldWaitsDoNotComeBack() throws Exception {
        String s = src("Schedules.java");
        String why = " - an upstream sync brought back a wait or skip that feature 027 removed, see "
                + "docs/features/027-missed-schedules";
        // (busy(hub, svc), with runningCount, is upstream's and still holds notification rules' runs: ChatHub)
        assertFalse("hub.runningCount in pump" + why, s.substring(s.indexOf("private static void pump()"), s.indexOf("enum Due")).contains("runningCount"));
        assertFalse("schedule_skip_running" + why, s.contains("schedule_skip_running"));
    }
}
