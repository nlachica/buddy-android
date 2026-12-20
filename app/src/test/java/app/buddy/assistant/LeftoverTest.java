package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** 023: text the agent never got is delivered once, or goes back to the box; nothing goes live after Stop. */
public class LeftoverTest {
    private static Sessions.Session s(boolean running, String outcome) {
        Sessions.Session x = new Sessions.Session("a", "claude");
        x.running = running;
        x.outcome = outcome;
        return x;
    }

    /** The hub's part: a "send" records the text and starts a run; a run's end drains its notes back through placeLeftover. */
    private static class Hub {
        final List<String> sent = new ArrayList<>();
        final Sessions.Session ses;
        Hub(Sessions.Session ses) { this.ses = ses; }

        void leftover(String text) {
            if (ChatHub.placeLeftover(ses, text, true, -1) == ChatHub.LEFT_SEND) {
                sent.add(text);
                ses.running = true;
            }
        }

        void runEnds() {
            ses.running = false;
            String left = null;
            synchronized (ses.notes) {
                if (!ses.notes.isEmpty()) left = String.join("\n", ses.notes);
                ses.notes.clear();
            }
            if (left != null) leftover(left);
        }
    }

    @Test public void routes() {
        Sessions.Session gone = s(true, null);
        assertEquals(ChatHub.LEFT_DROP, ChatHub.placeLeftover(gone, "x", false, -1));
        assertTrue(gone.notes.isEmpty());
        assertNull(gone.unsent);

        Sessions.Session running = s(true, null);
        assertEquals(ChatHub.LEFT_NOTES, ChatHub.placeLeftover(running, "x", true, -1));
        assertEquals("x", running.notes.get(0));

        Sessions.Session stopped = s(false, "stopped");
        stopped.unsent = "first";
        assertEquals(ChatHub.LEFT_UNSENT, ChatHub.placeLeftover(stopped, "x", true, -1));
        assertEquals("first\nx", stopped.unsent);
        Sessions.Session fresh = s(false, "stopped");
        ChatHub.placeLeftover(fresh, "x", true, -1);
        assertEquals("x", fresh.unsent);

        Sessions.Session idle = s(false, null);
        assertEquals(ChatHub.LEFT_SEND, ChatHub.placeLeftover(idle, "x", true, -1));
        assertTrue(idle.notes.isEmpty());
        assertNull(idle.unsent);
    }

    // A was sent live and failed; B was a note that buddy_done drained: either can arrive first, each is sent once
    @Test public void eachIsSentOnceWhicheverArrivesFirst() {
        for (String[] o : new String[][]{{"A", "B"}, {"B", "A"}}) {
            Hub hub = new Hub(s(false, null));
            hub.leftover(o[0]);   // starts a run with it
            hub.leftover(o[1]);   // a run is going: joins its notes
            assertEquals(1, hub.sent.size());
            hub.runEnds();        // the run's end sends the note
            assertEquals(2, hub.sent.size());
            assertEquals(o[0], hub.sent.get(0));
            assertEquals(o[1], hub.sent.get(1));
            hub.runEnds();
            assertEquals(2, hub.sent.size());
            assertTrue(hub.ses.notes.isEmpty());
        }
    }

    // A's live send (from run 0) fails late; run 1 started meanwhile and its turn is over: A goes live, not into notes
    @Test public void aLateFailedSendGoesLiveToAnIdleReplacementRun() {
        Sessions.Session x = s(true, null);
        x.runId = 1;
        ChatHub.trackTurn(x, "result", "success");
        assertEquals(ChatHub.LEFT_LIVE, ChatHub.placeLeftover(x, "A", true, 0));
        assertTrue(x.notes.isEmpty());
        // the same run's input is what failed: no retry there; and a replacement still mid-turn takes it as a note
        assertEquals(ChatHub.LEFT_NOTES, ChatHub.placeLeftover(x, "A", true, 1));
        Sessions.Session busy = s(true, null);
        busy.runId = 1;
        assertEquals(ChatHub.LEFT_NOTES, ChatHub.placeLeftover(busy, "A", true, 0));
        // after Stop it is never live: notes, which buddy_done sends back to the box
        x.notes.clear();
        x.outcome = "stopped";
        assertEquals(ChatHub.LEFT_NOTES, ChatHub.placeLeftover(x, "A", true, 0));
    }

    @Test public void afterStopNothingIsSentAndBothGoBack() {
        for (String[] o : new String[][]{{"A", "B"}, {"B", "A"}}) {
            Hub hub = new Hub(s(false, "stopped"));
            hub.leftover(o[0]);
            hub.leftover(o[1]);
            assertTrue(hub.sent.isEmpty());
            assertEquals(o[0] + "\n" + o[1], hub.ses.unsent);
        }
    }

    @Test public void stopBeforeTheTurnEndsSendsNothingLive() {
        Sessions.Session x = s(true, null);
        x.unsent = "X";
        x.notes.add("B");
        x.outcome = "stopped"; // as stop() does
        ChatHub.trackTurn(x, "result", "success");
        assertTrue(x.turnOver);
        assertFalse(ChatHub.liveInput(x));
        assertNull(ChatHub.turnEndNotes(x));
        assertEquals(1, x.notes.size());
        Hub hub = new Hub(x);
        hub.runEnds(); // buddy_done
        assertTrue(hub.sent.isEmpty());
        assertEquals("X\nB", x.unsent);
    }

    @Test public void withoutStopTheTurnEndTakesTheNotes() {
        Sessions.Session x = s(true, null);
        x.notes.add("B");
        x.notes.add("C");
        ChatHub.trackTurn(x, "result", "success");
        assertTrue(ChatHub.liveInput(x));
        assertEquals("B\nC", ChatHub.turnEndNotes(x));
        assertTrue(x.notes.isEmpty());
        assertNull(ChatHub.turnEndNotes(x));
    }

    /** 038: a limit error with a correction queued on Auto: the next agent gets it once, in its first prompt. */
    @Test public void aFailedAutoTurnKeepsTheNotesForWhoTakesOver() {
        Sessions.Session x = s(true, "failed");
        x.turnOver = true;
        x.autoRun = true;
        x.autoPrompt = "do the thing";
        x.notes.add("no, the other thing");
        assertFalse(ChatHub.liveInput(x)); // nothing goes to the failed agent, at its turn's end or later
        assertNull(ChatHub.turnEndNotes(x));
        assertEquals(1, x.notes.size());

        assertNull(ChatHub.endNotes(x, true));
        assertTrue(x.notes.isEmpty());
        assertEquals(x.autoPrompt.indexOf("no, the other thing"), x.autoPrompt.lastIndexOf("no, the other thing"));
        assertTrue(x.autoPrompt, x.autoPrompt.startsWith("do the thing") && x.autoPrompt.contains("no, the other thing"));
        assertNull(ChatHub.endNotes(x, true)); // only once
    }

    /** 038: a rule's "Check again" may have the shell: a follow-up never reaches its process or its tool results. */
    @Test public void nothingOfTheUsersGoesIntoARechecksProcess() {
        Sessions.Session x = new Sessions.Session("checked", "claude");
        x.running = true;
        x.runId = 1;
        Triggers.recheckStarted("checked");
        try {
            x.notes.add("mid-turn");
            assertFalse(ChatHub.takesNotes(x, "checked")); // no tool result carries it
            assertFalse(ChatHub.takesNotes(x, null));
            ChatHub.trackTurn(x, "result", "success"); // a background job keeps the process alive
            assertFalse(ChatHub.liveInput(x));
            assertNull(ChatHub.turnEndNotes(x));
            assertEquals(ChatHub.LEFT_NOTES, ChatHub.placeLeftover(x, "later", true, 0)); // nor a late one
        } finally {
            Triggers.recheckEnded(chat -> false);
        }
        x.running = false; // buddy_done: all of it is sent once, as a run of the chat's own
        assertEquals("mid-turn\nlater", ChatHub.endNotes(x, false));
        assertNull(ChatHub.endNotes(x, false));
    }

    /** 038 (F24): given up on as not answering, a rule's helper lives on: its late events get nothing of the user's. */
    @Test public void aRuleRunThatAnswersLateStillGetsNothingOfTheUsers() {
        String token = McpServer.grant("late", true);
        Sessions.Session x = new Sessions.Session("late", "claude");
        x.running = false; // the watchdog's failRun; the rule's and recheck's own markers are gone with it
        x.outcome = "failed";
        assertTrue(Triggers.outsideRun("late"));

        x.running = true; // a late init: startRun
        x.outcome = null;
        ChatHub.trackTurn(x, "system", "init");
        x.notes.add("follow-up"); // typed while the chat shows as working again
        assertFalse(ChatHub.takesNotes(x, "late")); // a late tool result
        ChatHub.trackTurn(x, "result", "success"); // and the turn's
        assertFalse(ChatHub.liveInput(x));
        assertNull(ChatHub.turnEndNotes(x));

        x.running = false; // its buddy_done: sent once, as a run of the chat's own
        assertEquals("follow-up", ChatHub.endNotes(x, false));
        McpServer.revoke(token); // the helper has ended
        assertFalse(Triggers.outsideRun("late"));
    }

    /** 038 (F24): a follow-up queued when the watchdog gives up doesn't stay queued, whatever the helper says later. */
    @Test public void aFollowUpToATimedOutRuleRunGoesBackToTheBox() throws Exception {
        String token = McpServer.grant("timedOut", true);
        Sessions.Session x = new Sessions.Session("timedOut", "claude");
        x.running = true;
        x.notes.add("follow-up");
        ChatHub hub = hub(x);

        x.running = false; // the watchdog's failRun (the rest of it needs a phone)
        x.outcome = "failed";
        ChatHub.boxLimitedNotes(x);
        hub.onEvent(new JSONObject().put("buddy_session", "timedOut").put("type", "result").put("subtype", "success"));
        hub.onEvent(new JSONObject().put("buddy_session", "timedOut").put("type", "buddy_done"));
        assertEquals("follow-up", hub.takeUnsent(x));

        McpServer.revoke(token); // the helper has ended
        x.running = true; // the next, unrelated run
        assertFalse(hub.hasNotes("timedOut"));
    }

    /** A hub with this one chat and nothing of the phone's, which its constructor needs. */
    private static ChatHub hub(Sessions.Session ses) throws Exception {
        ChatHub hub = bare(ChatHub.class);
        Sessions sessions = bare(Sessions.class);
        set(sessions, "all", new ArrayList<>(java.util.Collections.singletonList(ses)));
        set(hub, "sessions", sessions);
        set(hub, "listeners", new ArrayList<>());
        return hub;
    }

    private static <T> T bare(Class<T> type) throws Exception {
        java.lang.reflect.Field f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        f.setAccessible(true);
        Object unsafe = f.get(null);
        return type.cast(unsafe.getClass().getMethod("allocateInstance", Class.class).invoke(unsafe, type));
    }

    private static void set(Object o, String field, Object value) throws Exception {
        java.lang.reflect.Field f = o.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(o, value);
    }

    /** 038 (F24): the same for a rule's helper that outlived Buddy, until a newer run's agent shows it is gone. */
    @Test public void aRuleRunThatOutlivedBuddyIsStillLimited() {
        android.content.Context before = FakePrefs.context(), after = FakePrefs.context();
        McpServer.load(before);
        String old = McpServer.grant("restored", true);
        String saved = before.getSharedPreferences("runs", 0).getString(old, null);
        McpServer.revoke(old); // (the process ends: only what was saved stays)
        after.getSharedPreferences("runs", 0).edit().putString("run-old", saved).apply();
        McpServer.load(after);
        assertTrue(Triggers.outsideRun("restored"));
        McpServer.agentStarted("run-old"); // the old run's own calls
        assertTrue(Triggers.outsideRun("restored"));

        String fresh = McpServer.grant("restored", false);
        assertTrue(Triggers.outsideRun("restored")); // only granted: buddy-run may still refuse it as busy
        McpServer.agentStarted(fresh);
        assertFalse(Triggers.outsideRun("restored"));
        McpServer.revoke(fresh);
    }

    @Test public void anOrdinaryRunStillTakesThemLive() {
        Sessions.Session x = s(true, null);
        assertTrue(ChatHub.takesNotes(x, "a"));
        assertTrue(ChatHub.takesNotes(x, null));
        assertFalse(ChatHub.takesNotes(x, "b"));
        ChatHub.trackTurn(x, "result", "success");
        assertTrue(ChatHub.liveInput(x));
    }

    @Test public void notesAreSentAsATurnWhenNobodyTakesOver() {
        Sessions.Session x = s(true, "failed");
        x.turnOver = true;
        assertTrue(ChatHub.liveInput(x)); // not on Auto: as before
        x.notes.add("a");
        x.notes.add("b");
        x.autoPrompt = "p";
        assertEquals("a\nb", ChatHub.endNotes(x, false));
        assertEquals("p", x.autoPrompt);
        assertTrue(x.notes.isEmpty());
    }

    @Test public void isolatedTurnDeliversTextOnlyAfterItsEnd() {
        Sessions.Session x = s(true, null);
        x.runId = 2;
        x.turnOver = x.isolated = true;
        x.notes.add("question");
        assertFalse(ChatHub.liveInput(x));
        assertFalse(ChatHub.takesNotes(x, x.id));
        assertFalse(ChatHub.takesNotes(x, null));
        assertNull(ChatHub.turnEndNotes(x));
        assertEquals(ChatHub.LEFT_NOTES, ChatHub.placeLeftover(x, "late", true, 1));
        x.running = x.isolated = false;
        String text = ChatHub.endNotes(x, false);
        assertEquals("question\nlate", text);
        assertNull(ChatHub.endNotes(x, false));
        assertEquals(ChatHub.LEFT_SEND, ChatHub.placeLeftover(x, text, true, -1));
        x.isolated = true;
        x.notes.add("unsent");
        ChatHub.boxLimitedNotes(x);
        assertEquals("unsent", x.unsent);
        assertNull(ChatHub.endNotes(x, false));
    }
}
