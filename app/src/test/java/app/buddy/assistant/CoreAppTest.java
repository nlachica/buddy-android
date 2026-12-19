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
    }

    @Test public void joiningLooks() {
        List<String> read = new ArrayList<>();
        assertTrue(CoreApp.join(read, Arrays.asList("a", "b", "c")));
        assertTrue(CoreApp.join(read, Arrays.asList("b", "c", "d")));
        assertTrue("grown", CoreApp.join(read, Arrays.asList("d and more", "e")));
        assertTrue("seen", CoreApp.join(read, Arrays.asList("a", "b")));
        assertEquals(Arrays.asList("a", "b", "c", "d and more", "e"), read);
        assertFalse("a gap", CoreApp.join(read, Arrays.asList("x")));
    }

    @Test public void shapeHasNoWords() {
        List<Node> t = thread("secret draft", "secret answer");
        t.get(2).desc = "secret";
        String shape = CoreApp.shape(t);
        assertFalse(shape, shape.contains("secret"));
        assertTrue(shape, shape.contains("hint:Ask Claude"));
    }
}
