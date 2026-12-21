package app.buddy.assistant;

import static app.buddy.assistant.CoreMode.Command.*;
import static app.buddy.assistant.CoreMode.IDLE_MS;
import static app.buddy.assistant.CoreMode.Outcome.*;
import static app.buddy.assistant.CoreMode.Route.*;
import static org.junit.Assert.*;

import java.util.Collections;
import org.junit.Test;

public class CoreModeTest {
    @Test public void phrases() {
        for (String s : new String[]{"start core", "Hi Memo, start core.", "Start Core mode please", "core mode on",
                "start corps", "Hey Memo, please open core"}) {
            assertEquals(s, START, CoreMode.command(s));
        }
        for (String s : new String[]{"exit core", "stop core", "end core", "Exit core mode.", "core mode off"}) {
            assertEquals(s, CoreMode.Command.EXIT, CoreMode.command(s));
        }
        for (String s : new String[]{"stop core dumping on the server", "what is core", "start", "exit", "",
                "start corel", "hi memo"}) {
            assertEquals(s, NONE, CoreMode.command(s));
        }
    }

    @Test public void offRoutes() {
        CoreMode.State s = new CoreMode.State(null);
        assertEquals(NORMAL, s.take(NONE, 0));
        assertEquals(SAY_OFF, s.take(CoreMode.Command.EXIT, 0));
        assertEquals(ENTER, s.take(START, 0));
        assertFalse(s.on);
    }

    private static void replay(CoreMode.State s, String words, long now, CoreMode.Route expected) {
        GlassesLink.Said said = new GlassesLink.Said();
        said.add(words, now - 1);
        assertEquals(expected, s.take(CoreMode.command(words), now));
        GlassesLinkTest.checkDrop(said.heard(GlassesLink.words(words), now), true);
    }

    @Test public void theIdleAnnouncementCannotRestartItselfOrPreventCleanup() {
        for (boolean timer : new boolean[]{true, false}) {
            CoreMode.State s = new CoreMode.State(null);
            s.end(s.begin("g", "start", 0), true, 0);
            if (timer) {
                assertTrue(s.expire(IDLE_MS));
                s.expired = false; // the timer announced it
            }
            replay(s, "Core mode off.", IDLE_MS + 1, SAY_OFF);
            assertEquals(!timer, s.expired);
            s.expired = false;
            assertFalse(s.on);
            assertTrue(s.needsClose());
            assertEquals(NORMAL, s.take(NONE, IDLE_MS + 2));
            assertFalse(s.expired);
        }
    }

    @Test public void echoesLeaveOffReadyAndBusyModesAloneAndShortExitStillWorks() {
        CoreMode.State s = new CoreMode.State(null);
        replay(s, "Core mode on", 1, ENTER);
        assertFalse(s.on);
        assertNull(s.held());
        assertEquals(ENTER, s.take(CoreMode.command("start core"), 2));
        s.end(s.begin("g", "start", 2), true, 3);
        replay(s, "Core mode on", 4, SAY_ON);
        replay(s, "Core mode off", 5, CoreMode.Route.EXIT);
        assertTrue(s.on);
        assertFalse(s.busy);
        GlassesLinkTest.Recording pending = new GlassesLinkTest.Recording();
        int op = s.begin("g", pending, 6);
        replay(s, "The sky is blue", 7, BUSY);
        replay(s, "Core mode off", 8, CoreMode.Route.EXIT);
        assertTrue(s.current(op));
        assertEquals(0, pending.ends);
        assertFalse(s.needsClose());
        GlassesLink.Said said = new GlassesLink.Said();
        said.add("exit core", 8);
        assertEquals(CoreMode.Route.EXIT, s.take(CoreMode.command("exit core"), 9));
        GlassesLinkTest.checkDrop(said.heard(GlassesLink.words("exit core"), 9), false);
        ((GlassesLink.Reply) s.off()).end();
        assertEquals(1, pending.ends);
        assertNull(s.off());
        assertFalse(s.on);
        assertFalse(s.current(op));
    }

    @Test public void aLongReadingCanEchoAfterTheCoreStreamEnds() {
        CoreMode.State s = new CoreMode.State(null);
        s.end(s.begin("g", "start", 0), true, 0);
        String middle = "a small red kite flies high above the trees near the lake";
        String side = String.join(" ", Collections.nCopies(94, "cloud"));
        GlassesLink.Said said = new GlassesLink.Said();
        said.add(side + " " + middle + " " + side, 0);
        assertTrue(GlassesLink.askOver(30000, true));
        assertEquals(TURN, s.take(CoreMode.command(middle), 45000));
        GlassesLinkTest.checkDrop(said.heard(GlassesLink.words(middle), 45000), true);
        assertFalse(s.busy);
        assertEquals(0, s.lastAt);
        String next = "Where is the nearest park?";
        assertEquals(TURN, s.take(CoreMode.command(next), 46000));
        GlassesLinkTest.checkDrop(said.heard(GlassesLink.words(next), 46000), false);
        assertTrue(s.current(s.begin("g", "next", 46000)));
    }

    @Test public void whileStartingNothingGoesToBuddy() {
        CoreMode.State s = new CoreMode.State(null);
        int op = s.begin("g", "start", 0);
        assertEquals(BUSY, s.take(NONE, 1));
        assertEquals(BUSY, s.take(START, 1));
        assertEquals(CoreMode.Route.EXIT, s.take(CoreMode.Command.EXIT, 1));
        assertEquals("start", s.off());
        assertEquals(STALE, s.end(op, true, 2));
        assertFalse(s.on);
    }

    @Test public void onRoutes() {
        CoreMode.State s = new CoreMode.State(null);
        assertEquals(OK, s.end(s.begin("g", "a", 0), true, 5));
        assertEquals(TURN, s.take(NONE, 6));
        assertEquals(SAY_ON, s.take(START, 6));
        assertEquals(CoreMode.Route.EXIT, s.take(CoreMode.Command.EXIT, 6));
    }

    @Test public void voiceExit() {
        CoreMode.State s = new CoreMode.State(null);
        s.end(s.begin("g", "start", 0), true, 1);
        assertNull(s.off()); // nothing in flight: only the exit's own reply
        int op = s.begin("g", "turn", 2);
        assertEquals("turn", s.off());
        assertNull(s.off());
        assertEquals(STALE, s.end(op, true, 3));
    }

    @Test public void twoFailuresInARow() {
        CoreMode.State s = new CoreMode.State(null);
        assertEquals(FAIL, s.end(s.begin("g", "a", 0), false, 1)); // a failed start counts
        assertTrue(s.on);
        assertEquals(OK, s.end(s.begin("g", "b", 2), true, 3));
        assertEquals(FAIL, s.end(s.begin("g", "c", 4), false, 5));
        int op = s.begin("g", "d", 6);
        assertEquals(FAIL_EXIT, s.end(op, false, 7));
        assertFalse(s.on);
        assertEquals(STALE, s.end(op, false, 8)); // the worker after the timer
    }

    @Test public void idle() {
        CoreMode.State s = new CoreMode.State(null);
        int op = s.begin("g", "a", 0);
        assertFalse(s.expire(IDLE_MS * 2)); // busy
        s.end(op, true, 1000);
        assertFalse(s.expire(1000 + IDLE_MS - 1));
        assertEquals(TURN, s.take(NONE, 1000 + IDLE_MS - 1));
        assertFalse(s.expired);
        assertEquals(NORMAL, s.take(NONE, 1000 + IDLE_MS));
        assertTrue(s.expired);
        s.expired = false; // said once
        assertEquals(NORMAL, s.take(NONE, 2000 + IDLE_MS));
        assertFalse(s.expired);
        assertFalse(s.expire(3000 + IDLE_MS));
        assertTrue("refused start after expiry still closes", s.needsClose());
    }

    @Test public void startAfterExpiry() {
        CoreMode.State s = new CoreMode.State(null);
        s.end(s.begin("g", "a", 0), true, 0);
        assertEquals(ENTER, s.take(START, IDLE_MS));
        s.begin("g", "b", IDLE_MS);
        assertFalse(s.needsClose());
    }

    @Test public void holdUntilTheDisplayIsGone() {
        CoreMode.State s = new CoreMode.State(null);
        assertFalse(s.holds("g"));
        s.begin("g", "a", 0);
        assertTrue(s.holds("g"));
        assertFalse(s.holds("other"));
        assertFalse(s.needsClose());
        s.off();
        assertTrue(s.holds("g"));
        assertTrue(s.needsClose());
        s.closing();
        assertFalse(s.needsClose());
        assertEquals(BUSY, s.take(START, 1));
        s.closed(false);
        assertTrue(s.holds("g"));
        assertTrue(s.needsClose());
        s.closing();
        s.closed(true);
        assertFalse(s.holds("g"));
        assertFalse(s.needsClose());
    }

    @Test public void anUnclosedHoldIsNotReplaced() throws Exception {
        java.lang.reflect.Field context = BuddyApp.class.getDeclaredField("ctx");
        context.setAccessible(true);
        Object previous = context.get(null);
        try {
            context.set(null, FakePrefs.context());
            CoreMode.State s = new CoreMode.State(null);
            assertTrue(s.mayHold("g"));
            s.begin("g", "a", 0);
            s.off();
            s.closing();
            s.closed(false);
            assertEquals(ENTER, s.take(START, 1));
            assertFalse("the Glasses chat changed", s.mayHold("new"));
            assertTrue(s.mayHold("g"));
            assertTrue(s.needsClose());
            s.closing();
            s.closed(true);
            assertTrue(s.mayHold("new"));
        } finally {
            context.set(null, previous);
        }
    }

    @Test public void noScreenWithoutTheHoldOnDisk() {
        CoreAppTest.Fake screen = new CoreAppTest.Fake(false);
        for (String words : new String[]{null, "when is it?"}) {
            assertEquals("setup", CoreMode.drive(new CoreApp(), screen, () -> false, words).error);
        }
        assertEquals(java.util.Arrays.asList(), screen.did);
        assertNull(CoreMode.drive(new CoreApp(), screen, () -> true, "when is it?").error);
    }

    @Test public void shownKeepsCoresOwnWords() {
        String reply = "INC_42 is at https://example.com/a_b";
        assertEquals(reply, CoreMode.shown(reply, false, "Cut."));
        assertEquals(reply + " Cut.", CoreMode.shown(reply, true, "Cut."));
        assertEquals("Cut.", CoreMode.shown("", true, "Cut."));
        String over = new String(new char[CoreMode.SHOWN_CHARS + 1]).replace('\0', 'x');
        assertEquals(over.substring(1) + "… Cut.", CoreMode.shown(over, false, "Cut."));
    }

    @Test public void afterARestart() {
        CoreMode.State s = new CoreMode.State("g");
        assertFalse(s.on);
        assertTrue(s.holds("g"));
        assertTrue(s.needsClose());
        assertEquals(NORMAL, s.take(NONE, 0));
        s.closing();
        s.closed(true);
        assertFalse(s.holds("g"));
    }

    @Test public void aQueuedLaunchIsRefusedWhenCoreModeBeganDuringTheWait() throws Exception {
        CoreMode.State s = new CoreMode.State(null);
        java.util.List<String> did = new java.util.ArrayList<>();
        for (boolean starts : new boolean[]{false, true}) {
            String answer = CoreMode.afterWait(() -> {
                if (starts) s.begin("g", "a", 0); // while this member waited for the other one
                return null;
            }, () -> s.held() != null, () -> "refused", () -> did.add("released"));
            assertEquals(starts ? "refused" : null, answer);
        }
        assertEquals(java.util.Arrays.asList("released"), did);
        assertEquals("still busy", CoreMode.afterWait(() -> "still busy", () -> true, () -> "refused",
                () -> fail("nothing was claimed")));
    }

    @Test public void aChatsScreenStaysWhileCoreModeHoldsIt() {
        assertTrue(CoreMode.screenGoes(false, true, false));
        assertFalse("a close scheduled before the start", CoreMode.screenGoes(false, true, true));
        assertFalse(CoreMode.screenGoes(true, true, false));
        assertFalse(CoreMode.screenGoes(false, false, false));
    }
}
