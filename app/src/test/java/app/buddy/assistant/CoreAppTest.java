package app.buddy.assistant;

import static app.buddy.assistant.CoreApp.Node;
import static app.buddy.assistant.CoreApp.Step.*;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class CoreAppTest {
    static final String SENT = "when is it? Keep it short.";

    static Node at(String text, int top, int bottom) {
        Node n = new Node();
        n.text = text;
        n.top = top;
        n.bottom = bottom;
        n.y = (top + bottom) / 2;
        n.live = text + "@" + top;
        return n;
    }

    static Node heading(String text) {
        Node n = at(text, 50, 100);
        n.heading = true;
        return n;
    }

    /** A message or answer line in the thread. */
    static Node line(String text, int top) {
        Node n = at(text, top, top + 80);
        n.listed = true;
        return n;
    }

    static Node list(boolean up, boolean down) {
        Node n = at("", 120, 1800);
        n.scrollable = true;
        n.up = up;
        n.down = down;
        return n;
    }

    static Node field(String text) {
        Node n = at(text, 1850, 1950);
        n.editable = n.clickable = true;
        n.hint = CoreApp.ASK;
        n.live = "field";
        return n;
    }

    static Node button(String desc, int top) {
        Node n = at("", top, top + 90);
        n.desc = desc;
        n.clickable = true;
        return n;
    }

    /** The Core thread with these message lines. */
    static List<Node> thread(String field, String... lines) {
        List<Node> nodes = new ArrayList<>(Arrays.asList(heading("Core"), list(false, false)));
        for (int i = 0; i < lines.length; i++) nodes.add(line(lines[i], 200 + 100 * i));
        nodes.add(field(field));
        return nodes;
    }

    static Node tabNode() {
        Node n = at("Projects", 2000, 2100);
        n.clickable = true;
        return n;
    }

    static List<Node> projects() {
        Node row = line("Core", 300);
        row.clickable = true;
        return new ArrayList<>(Arrays.asList(heading("Projects"), list(false, false), row, tabNode()));
    }

    @Test public void coreThreadOnlyByItsHeading() {
        assertTrue(CoreApp.inCore(thread("")));
        List<Node> other = thread("", "Core");
        other.get(0).text = "Holiday plans";
        assertFalse(CoreApp.inCore(other));
        other.get(2).heading = true; // a markdown heading in a message
        assertFalse(CoreApp.inCore(other));
        List<Node> plain = thread("");
        plain.get(0).heading = false; // topmost text is not enough
        assertFalse(CoreApp.inCore(plain));
        List<Node> two = thread("");
        two.add(field(""));
        assertFalse(CoreApp.inCore(two));
        List<Node> none = thread("");
        none.remove(none.size() - 1);
        assertFalse(CoreApp.inCore(none));
    }

    @Test public void theWayThere() {
        assertEquals(READY, CoreApp.next(thread(""), false, true));
        assertEquals("a parked thread is left", BACK, CoreApp.next(thread(""), false, false));
        assertEquals("loading after the row tap", WAIT, CoreApp.next(thread("").subList(1, 3), true, true));
        assertEquals(TAB, CoreApp.next(projects(), false, false));
        assertEquals(ROW, CoreApp.next(projects(), true, false));
        Node sign = at("", 900, 1000);
        sign.editable = true;
        sign.hint = "Email";
        assertEquals(WAIT, CoreApp.next(Arrays.asList(at("Sign in", 100, 200), sign), false, false));
    }

    @Test public void tabAndRow() {
        List<Node> p = projects();
        assertSame(p.get(3), CoreApp.tab(p));
        assertSame(p.get(2), CoreApp.row(p));
        p.get(3).clickable = false;
        assertNull(CoreApp.tab(p));
        assertNull(CoreApp.row(p));
        p.get(3).clickable = true;
        p.add(at("below", 2200, 2300));
        assertNull("not in the bottom row", CoreApp.tab(p));
        p = projects();
        p.add(tabNode());
        assertNull(CoreApp.tab(p));
        p = projects();
        p.add(2, button("Core", 500));
        assertNull("two rows", CoreApp.row(p));
        p = projects();
        p.get(2).clickable = false;
        assertNull(CoreApp.row(p));
    }

    @Test public void fieldAndSend() {
        Node password = field("");
        password.password = true;
        assertNull(CoreApp.field(Arrays.asList(password)));
        assertNull(CoreApp.field(Arrays.asList(password, field(""))));
        assertFalse(CoreApp.empty(field("a draft")));
        assertTrue(CoreApp.empty(field("")));
        assertTrue(CoreApp.empty(field(CoreApp.ASK)));
        Node other = field("");
        other.hint = "Message";
        assertFalse(CoreApp.asks(other));

        List<Node> t = thread("hello");
        Node send = button("Send", 1860);
        t.add(send);
        assertSame(send, CoreApp.send(t));
        send.enabled = false;
        assertNull(CoreApp.send(t));
        send.enabled = true;
        send.clickable = false;
        assertNull(CoreApp.send(t));
        send.clickable = true;
        send.desc = "";
        send.text = "Send";
        assertNull("desc, not text", CoreApp.send(t));
        t.set(t.size() - 1, button("Send", 1000));
        assertNull("another row, above", CoreApp.send(t));
        t.set(t.size() - 1, button("Send", 2000));
        assertNull("another row, below", CoreApp.send(t));
        t.set(t.size() - 1, button("Send", 1860));
        t.add(button("Send", 700));
        assertNull("two", CoreApp.send(t));
    }

    @Test public void typingShows() {
        assertFalse(CoreApp.typing(thread("")));
        assertTrue(CoreApp.typing(thread("", "Claude is typing")));
    }

    @Test public void replyIsUnderHisMessage() {
        List<Node> t = thread("", "late old answer", SENT, "Claude is typing");
        assertEquals(Arrays.asList(), CoreApp.after(t, SENT));
        t = thread("", "late old answer", SENT, "At nine.", "Room 4.");
        t.add(button("Copy", 900));
        assertEquals(Arrays.asList("At nine.", "Room 4."), CoreApp.after(t, SENT));
        assertNull(CoreApp.after(thread("", "At nine."), SENT));
        assertNull("still in the field, not sent", CoreApp.after(thread(SENT), SENT));
    }

    @Test public void shownNeedsAChange() {
        List<Node> answered = thread("", SENT, "At nine.");
        assertFalse(CoreApp.shown(answered, answered, SENT));
        List<Node> unanswered = thread("", SENT);
        assertFalse(CoreApp.shown(unanswered, unanswered, SENT));
        assertFalse("its late answer", CoreApp.shown(unanswered, answered, SENT));
        assertTrue(CoreApp.shown(answered, thread("", SENT, "At nine.", SENT), SENT));
        assertTrue(CoreApp.shown(thread("", "x"), unanswered, SENT));
        assertTrue(CoreApp.shown(answered, unanswered, SENT));
        assertFalse("an older copy come into view", CoreApp.shown(thread("", "Old answer"),
                thread("", SENT, "Old answer"), SENT));
        assertTrue(CoreApp.shown(thread("", "Old answer"), thread("", "Old answer", SENT, "At nine."), SENT));
    }

    private static boolean join(List<String> read, List<String> prior, boolean scrolled, String... view) {
        boolean sure = CoreApp.join(read, Arrays.asList(view), new ArrayList<>(prior), scrolled);
        prior.clear();
        prior.addAll(Arrays.asList(view));
        return sure;
    }

    @Test public void joiningLooks() {
        List<String> read = new ArrayList<>(), prior = new ArrayList<>();
        assertTrue(join(read, prior, false, "a", "b", "c"));
        assertTrue(join(read, prior, true, "b", "c", "d"));
        assertTrue("grown", join(read, prior, true, "d and more", "e"));
        assertTrue("a smaller view of the same place", join(read, prior, false, "d and more"));
        assertEquals(Arrays.asList("a", "b", "c", "d and more", "e"), read);
        assertFalse("a gap", join(read, prior, true, "x"));
    }

    @Test public void repeatedTextIsNotTakenAsRead() {
        List<String> read = new ArrayList<>(), prior = new ArrayList<>();
        join(read, prior, false, "a", "b");
        assertTrue("same place, grown", join(read, prior, false, "a", "b", "a", "b"));
        assertEquals(Arrays.asList("a", "b", "a", "b"), read);
        assertFalse("scrolled onto the same words", join(read, prior, true, "a", "b", "a", "b"));
        read = new ArrayList<>(Arrays.asList("p", "x", "y"));
        prior = new ArrayList<>(Arrays.asList("x", "y"));
        assertFalse(join(read, prior, true, "x", "y"));
    }

    @Test public void shapeHasNoWords() {
        List<Node> t = thread("secret draft", "secret answer");
        t.get(2).desc = "secret";
        String shape = CoreApp.shape(t);
        assertFalse(shape, shape.contains("secret"));
        assertTrue(shape, shape.contains("hint:Ask Claude"));
    }

    // ------------------------------------------------------------------ the driver

    static final String WORDS = "when is it?";

    /** A Claude app: a Projects screen and the Core thread, with a window of rows lines that scrolls. */
    static final class Fake implements CoreApp.Screen {
        final List<String> did = new ArrayList<>(), thread = new ArrayList<>();
        /** What Core answers to the next Send; null: Send does nothing. */
        List<String> answer = Arrays.asList("At nine.");
        boolean core, sends = true, follows, stuck, heading = true;
        String draft = "", stop, refuses;
        long id = 1, time;
        int top, rows = 50;
        /** Core answers a second after the Send, as the real one takes its time. */
        private long due = Long.MAX_VALUE;
        /** Changes the screen just before the nth look from now. */
        java.util.function.Consumer<List<Node>> change;
        java.util.function.Consumer<String> after = what -> { };

        Fake(boolean parked) {
            core = parked;
        }

        private void did(String what) {
            did.add(what);
            after.accept(what);
        }

        @Override public long open() {
            after.accept("open");
            return id;
        }

        @Override public List<Node> look() {
            after.accept("look");
            if (time >= due) {
                due = Long.MAX_VALUE;
                thread.addAll(answer);
                if (follows) top = Math.max(0, thread.size() - rows);
            }
            List<Node> nodes;
            if (!core) {
                nodes = projects();
            } else {
                Node list = list(top > 0, top + rows < thread.size() || stuck);
                Node head = heading("Core");
                head.heading = heading;
                nodes = new ArrayList<>(Arrays.asList(head, list));
                for (int i = top; i < thread.size() && i < top + rows; i++) {
                    nodes.add(line(thread.get(i), 200 + 100 * (i - top)));
                }
                nodes.add(field(draft));
                if (sends && !draft.isEmpty()) nodes.add(button("Send", 1860));
            }
            if (change != null) change.accept(nodes);
            return nodes;
        }

        @Override public boolean start() {
            did("start");
            return true;
        }

        @Override public boolean tap(Node n) {
            if (refuses != null && n.is(refuses)) {
                did("refused");
                return false;
            }
            if (n.is("Projects")) {
                did("tab");
                core = false;
            } else if (n.is("Core")) {
                did("row");
                core = true;
            } else if (n.is("Send")) {
                did("send");
                if (answer != null) {
                    thread.add(draft);
                    draft = "";
                    top = follows ? Math.max(0, thread.size() - rows) : thread.size() - 1;
                    due = time + 1000;
                }
            } else {
                did("field");
            }
            return true;
        }

        @Override public boolean type(Node n, String text) {
            did(text.isEmpty() ? "clear" : "type");
            draft = text;
            return true;
        }

        @Override public void back() {
            did("back");
            core = false;
        }

        @Override public boolean scroll(Node n, boolean down) {
            did(down ? "down" : "up");
            top = Math.max(0, Math.min(thread.size() - rows, top + (down ? rows - 1 : 1 - rows)));
            return true;
        }

        @Override public void sleep(long ms) {
            time += ms;
        }

        @Override public long now() {
            return time;
        }

        @Override public String stop() {
            return stop;
        }
    }

    static int count(List<String> did, String what) {
        return java.util.Collections.frequency(did, what);
    }

    @Test public void aParkedThreadIsReachedThroughProjectsOnce() {
        Fake s = new Fake(true);
        CoreApp app = new CoreApp();
        CoreApp.Result r = app.ask(s, WORDS);
        assertNull(r.error);
        assertEquals("At nine.", r.reply);
        assertFalse(r.cut);
        assertEquals(Arrays.asList("back", "tab", "row", "field", "type", "send"), s.did);
        s.did.clear();
        assertEquals("At nine.", app.ask(s, WORDS).reply); // the same question again
        assertEquals(Arrays.asList("field", "type", "send"), s.did);
        s.did.clear();
        s.id = 2; // the screen was made anew
        assertNull(app.ask(s, WORDS).error);
        assertEquals(Arrays.asList("back", "tab", "row", "field", "type", "send"), s.did);
    }

    @Test public void noHeadingNothingTyped() {
        Fake s = new Fake(true);
        s.heading = false;
        assertEquals("no-core", new CoreApp().ask(s, WORDS).error);
        assertEquals(0, count(s.did, "type"));
        assertEquals(0, count(s.did, "field"));
    }

    @Test public void aLateBubbleBringsTheNewAnswer() {
        Fake s = new Fake(false);
        s.thread.addAll(Arrays.asList(SENT, "At eight."));
        s.answer = null;
        s.after = what -> {
            if (what.equals("look") && count(s.did, "send") == 1 && !s.draft.isEmpty() && s.time > 2000) {
                s.thread.addAll(Arrays.asList(s.draft, "At nine."));
                s.draft = "";
            }
        };
        assertEquals("At nine.", new CoreApp().ask(s, WORDS).reply);
    }

    @Test public void anUnansweredRetryNeverTakesTheOldAnswer() {
        Fake s = new Fake(false);
        s.thread.add(SENT);
        s.answer = null;
        CoreApp app = new CoreApp();
        s.after = what -> {
            if (what.equals("look") && count(s.did, "send") == 1 && s.thread.size() == 1) s.thread.add("At eight.");
        };
        CoreApp.Result r = app.ask(s, WORDS);
        assertEquals("not-sent", r.error);
        assertEquals("", r.reply);
        // the next turn clears what it could not send, and goes on
        s.did.clear();
        s.after = what -> { };
        s.answer = Arrays.asList("At nine.");
        assertEquals("At nine.", app.ask(s, WORDS).reply);
        assertEquals(Arrays.asList("clear", "field", "type", "send"), s.did);
    }

    private static void refusesToType(Fake s) {
        assertEquals("screen", new CoreApp().ask(s, WORDS).error);
        assertEquals(0, count(s.did, "type"));
        assertEquals(0, count(s.did, "send"));
    }

    @Test public void nothingTypedIntoADraftOrBesideAnotherSendOrAnotherField() {
        Fake s = new Fake(false);
        s.draft = "half a thought";
        refusesToType(s);
        s = new Fake(false);
        s.change = nodes -> {
            if (nodes.get(0).text.equals("Core")) nodes.add(button("Send", 700));
        };
        refusesToType(s);
        s = new Fake(false);
        s.change = nodes -> {
            if (nodes.get(0).text.equals("Core")) nodes.get(nodes.size() - 1).hint = "Message";
        };
        refusesToType(s);
        Fake swapped = new Fake(false);
        swapped.change = nodes -> {
            if (count(swapped.did, "field") == 1) nodes.get(nodes.size() - 1).live = "another";
        };
        refusesToType(swapped);
    }

    @Test public void noSendWhenTheScreenChangedAfterTyping() {
        List<java.util.function.Consumer<List<Node>>> changes = Arrays.asList(
                nodes -> nodes.clear(), // a dialog of its own
                nodes -> nodes.get(0).text = "Holiday plans",
                nodes -> nodes.get(nodes.size() - 2).live = "another",
                nodes -> nodes.get(nodes.size() - 1).top = 2000); // Send in another row
        for (int i = 0; i < changes.size(); i++) {
            Fake s = new Fake(false);
            int which = i;
            s.change = nodes -> {
                if (count(s.did, "type") == 1) {
                    if (which == 2) nodes.get(nodes.size() - 2).live = "another";
                    else if (which == 3) {
                        Node send = nodes.get(nodes.size() - 1);
                        send.top = 2000;
                        send.bottom = 2090;
                    } else changes.get(which).accept(nodes);
                }
            };
            assertEquals("case " + i, "screen", new CoreApp().ask(s, WORDS).error);
            assertEquals("case " + i, 0, count(s.did, "send"));
        }
    }

    @Test public void theHeaderGoingWhilePollingEndsIt() {
        Fake s = new Fake(false);
        s.answer = null;
        s.change = nodes -> {
            if (count(s.did, "send") == 1) nodes.get(0).text = "Holiday plans";
        };
        assertEquals("screen", new CoreApp().ask(s, WORDS).error);
    }

    @Test public void aStaleViewAfterTheTabTapIsNotTheProjects() {
        Fake s = new Fake(false);
        s.change = nodes -> {
            if (nodes.get(0).text.equals("Projects")) nodes.get(0).text = "Chats"; // Core row and tab still there
        };
        assertEquals("no-core", new CoreApp().ask(s, WORDS).error);
        assertEquals(0, count(s.did, "row"));
        assertEquals(0, count(s.did, "type"));
        assertEquals(0, count(s.did, "send"));
    }

    @Test public void onlyTheToolbarHeadingSaysWhereItIs() {
        for (boolean isHeading : new boolean[]{true, false}) {
            Fake s = new Fake(false);
            s.change = nodes -> {
                if (!nodes.get(0).text.equals("Core")) return;
                Node other = at("Holiday plans", 10, 40);
                other.heading = isHeading;
                nodes.add(0, other); // another title, with a Core heading under it
            };
            assertEquals("no-core", new CoreApp().ask(s, WORDS).error);
            assertEquals(0, count(s.did, "type"));
            assertEquals(0, count(s.did, "send"));
        }
    }

    @Test public void anOlderCopyComingIntoViewIsNotTheSend() {
        for (boolean clears : new boolean[]{false, true}) {
            Fake s = new Fake(false);
            s.thread.addAll(Arrays.asList(SENT, "Old answer"));
            s.top = 1; // the old question is above the view
            s.answer = null;
            s.after = what -> {
                if (what.equals("look") && count(s.did, "send") == 1) {
                    s.top = 0;
                    if (clears) s.draft = "";
                }
            };
            CoreApp.Result r = new CoreApp().ask(s, WORDS);
            assertEquals("not-sent", r.error);
            assertEquals("", r.reply);
        }
    }

    @Test public void repeatedLinesAcrossPagesAreKeptAndSaidToBeUnsure() {
        Fake s = new Fake(false);
        s.rows = 4;
        s.answer = Arrays.asList("A", "B", "C", "D", "E", "C", "D", "E", "C");
        CoreApp.Result r = new CoreApp().ask(s, WORDS);
        assertNull(r.error);
        assertEquals(String.join("\n", s.answer), r.reply);
        assertTrue(r.cut);
    }

    @Test public void whatWasSeenBeforeItScrolledAwayIsStillSaid() {
        for (boolean screenGoes : new boolean[]{false, true}) {
            Fake s = new Fake(false);
            s.answer = Arrays.asList("one", "two", "three");
            int[] seen = {0};
            s.change = nodes -> {
                if (s.thread.size() < 4 || ++seen[0] == 1) return; // the answer is on screen for one look
                if (screenGoes) nodes.clear();
                else nodes.removeIf(n -> n.listed); // his message and the answer left, with no way back
            };
            CoreApp.Result r = new CoreApp().ask(s, WORDS);
            assertNull(r.error);
            assertEquals("one\ntwo\nthree", r.reply);
            assertTrue(r.cut);
        }
    }

    @Test public void aShortAnswerSettlesOnce() {
        Fake s = new Fake(false);
        assertEquals("At nine.", new CoreApp().ask(s, WORDS).reply);
        // drawing, the answer a second after Send, then one second still
        assertTrue("" + s.time, s.time < 3500);
    }

    private static List<String> twenty() {
        List<String> lines = new ArrayList<>();
        for (int i = 1; i <= 20; i++) lines.add("line " + i);
        return lines;
    }

    @Test public void aLongAnswerIsReadToItsEnd() {
        for (boolean follows : new boolean[]{false, true}) {
            Fake s = new Fake(false);
            s.rows = 6;
            s.follows = follows;
            s.answer = twenty();
            CoreApp.Result r = new CoreApp().ask(s, WORDS);
            assertNull(r.error);
            assertEquals(String.join("\n", twenty()), r.reply);
            assertFalse(r.cut);
            assertEquals(follows, s.did.contains("up"));
            assertTrue(s.did.contains("down"));
        }
    }

    @Test public void aScrollThatBringsNothingNewIsNotTheEnd() {
        // after the scroll down: no readable row at all, or only rows already read
        for (int rows : new int[]{4, 5}) {
            Fake s = new Fake(false);
            s.rows = rows;
            s.answer = Arrays.asList("A", "B", "C", "D", "E", "F");
            s.change = nodes -> {
                if (s.did.contains("down")) {
                    nodes.removeIf(n -> n.listed && (rows == 4 || n.text.equals("E") || n.text.equals("F")));
                }
            };
            CoreApp.Result r = new CoreApp().ask(s, WORDS);
            assertNull(r.error);
            assertEquals(rows == 4 ? "A\nB\nC" : "A\nB\nC\nD", r.reply);
            assertTrue("" + rows, r.cut);
        }
    }

    @Test public void anAnswerWithoutAReachableEndIsSaidToBeCut() {
        Fake s = new Fake(false);
        s.stuck = true; // the list never says it is at its end
        CoreApp.Result r = new CoreApp().ask(s, WORDS);
        assertNull(r.error);
        assertEquals("At nine.", r.reply);
        assertTrue(r.cut);
        // his message can't be got back on screen: nothing of the thread is taken for the answer
        Fake gone = new Fake(false);
        gone.rows = 6;
        gone.answer = twenty();
        gone.follows = true;
        gone.change = nodes -> {
            for (Node n : nodes) if (n.scrollable) n.up = false;
        };
        r = new CoreApp().ask(gone, WORDS);
        assertNull(r.error);
        assertEquals("", r.reply);
        assertTrue(r.cut);
    }

    @Test public void aLostThreadIsReachedThroughProjectsAgain() {
        Fake s = new Fake(false);
        CoreApp app = new CoreApp();
        s.change = nodes -> {
            if (count(s.did, "field") == 1) nodes.get(0).text = "Sign in";
        };
        assertEquals("screen", app.ask(s, WORDS).error);
        s.change = null;
        s.did.clear();
        assertNull(app.ask(s, WORDS).error);
        assertEquals(Arrays.asList("back", "tab", "row", "field", "type", "send"), s.did);
    }

    @Test public void anotherComposerIsNeitherClearedNorReady() {
        Fake s = new Fake(false);
        s.answer = null;
        CoreApp app = new CoreApp();
        assertEquals("not-sent", app.ask(s, WORDS).error);
        s.did.clear();
        s.change = nodes -> {
            for (Node n : nodes) if (n.editable) n.hint = "Message";
        };
        assertEquals("screen", app.ask(s, WORDS).error);
        assertEquals("screen", app.prepare(s));
        assertEquals(Arrays.asList(), s.did);
    }

    @Test public void lessOfTheSameDoesNotReplaceWhatWasRead() {
        // what goes after one look: the end, the start, the middle, every answer row
        for (String went : new String[]{"three", "one two", "two", "one two three"}) {
            for (boolean screenGoes : new boolean[]{false, true}) {
                Fake s = new Fake(false);
                s.answer = Arrays.asList("one", "two", "three");
                int[] seen = {0};
                s.change = nodes -> {
                    if (s.thread.size() < 4 || ++seen[0] == 1) return; // all of it for one look
                    nodes.removeIf(n -> Arrays.asList(went.split(" ")).contains(n.text));
                    if (screenGoes && seen[0] > 2) nodes.clear();
                };
                CoreApp.Result r = new CoreApp().ask(s, WORDS);
                assertNull(went, r.error);
                assertEquals(went, "one\ntwo\nthree", r.reply);
                assertTrue(went, r.cut);
                assertTrue(went, s.time < CoreApp.READ_MS);
            }
        }
    }

    @Test public void wordsOfControlsAndRepeatedRowsStayInTheAnswer() {
        List<String> words = Arrays.asList("Do not click", "Send", "until approved.", "Ask Claude",
                "It says Claude is typing when busy", "third", "third", "end");
        for (int rows : new int[]{50, 6}) { // at once, and with the two equal rows across a scroll
            Fake s = new Fake(false);
            s.rows = rows;
            s.answer = words.subList(rows == 6 ? 1 : 0, words.size());
            if (rows == 6) s.answer = Arrays.asList("a", "b", "c", "d", "third", "third", "end");
            CoreApp.Result r = new CoreApp().ask(s, WORDS);
            assertNull(r.error);
            assertEquals(String.join("\n", s.answer), r.reply);
            assertFalse(r.cut);
        }
    }

    @Test public void aLineReadingSendDoesNotStopTheNextTurn() {
        Fake s = new Fake(false);
        s.answer = Arrays.asList("Do not click", "Send", "until approved.");
        CoreApp app = new CoreApp();
        assertEquals(String.join("\n", s.answer), app.ask(s, WORDS).reply);
        s.did.clear();
        CoreApp.Result r = app.ask(s, "and why?"); // the line is still on the screen
        assertNull(r.error);
        assertEquals(Arrays.asList("field", "type", "send"), s.did);
        s.did.clear();
        s.change = nodes -> nodes.add(button("Send", 700)); // a card's own button still stops the turn
        assertEquals("screen", app.ask(s, WORDS).error);
        assertEquals(Arrays.asList(), s.did);
    }

    @Test public void aQuotedTypingLineDoesNotStopTheNextTurn() {
        Fake s = new Fake(false);
        s.answer = Arrays.asList("It says Claude is typing when busy", "Claude is typing?");
        CoreApp app = new CoreApp();
        CoreApp.Result quoted = app.ask(s, WORDS);
        assertEquals(String.join("\n", s.answer), quoted.reply);
        assertFalse(quoted.cut);
        assertNull(app.ask(s, "and why?").error); // the line is still on the screen
        s.did.clear();
        s.change = nodes -> nodes.add(line("Claude is typing…", 1700)); // Core really is still typing
        assertEquals("still-answering", app.ask(s, "more?").error);
        assertEquals(Arrays.asList(), s.did);
    }

    @Test public void anAnswerQuotingHisMessageIsSaidToBeCut() {
        Fake s = new Fake(false);
        s.answer = Arrays.asList("You asked:", SENT, "Yes.");
        CoreApp.Result r = new CoreApp().ask(s, WORDS);
        assertNull(r.error);
        assertTrue(r.cut);
    }

    @Test public void aRefusedTapIsNotTriedAgain() {
        for (String target : new String[]{"Projects", "Core"}) {
            Fake s = new Fake(false);
            s.core = false;
            s.refuses = target;
            assertEquals("screen", new CoreApp().ask(s, WORDS).error);
            assertEquals(target, "refused", s.did.get(s.did.size() - 1));
            assertEquals(target, 1, count(s.did, "refused"));
        }
    }

    @Test public void stopBeforeAnyFurtherAction() {
        for (String at : new String[]{"open", "look", "tab", "row", "field", "type"}) {
            Fake s = new Fake(false);
            int[] count = {-1};
            s.after = what -> {
                if (what.equals(at) && s.stop == null) {
                    s.stop = "cancelled";
                    count[0] = s.did.size();
                }
            };
            assertEquals(at, "cancelled", new CoreApp().ask(s, WORDS).error);
            assertEquals(at, count[0], s.did.size());
        }
    }
}
