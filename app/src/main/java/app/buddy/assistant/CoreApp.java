package app.buddy.assistant;

import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * 054: the Claude app's Core thread on a hidden screen, driven without a model. The rules fail closed: it taps only the
 * Projects tab, the Core row, the "Ask Claude" field and that field's "Send", and reads only under his own message.
 * The app's real screen tree is unverified (docs/features/054-core-mode, device check C).
 */
final class CoreApp {
    static final String PACKAGE = "com.anthropic.claude";
    static final String PROJECTS = "Projects", CORE = "Core", SEND = "Send", TYPING = "Claude is typing",
            ASK = "Ask Claude";

    /** One thing on the screen, in reading order. */
    static final class Node {
        String text = "", desc = "", hint = "";
        /** listed: inside something that scrolls. up, down: it can be scrolled that way itself. */
        boolean editable, password, enabled = true, clickable, heading, listed, scrollable, up, down;
        int x, y, top, bottom;
        /** The accessibility node; equal for the same field across looks. */
        Object live;

        boolean is(String label) {
            return label.equals(text) || label.equals(desc);
        }
    }

    enum Step { READY, ROW, TAB, BACK, WAIT }

    /** The only field on the screen, and not a password one. */
    static Node field(List<Node> nodes) {
        Node field = null;
        for (Node n : nodes) {
            if (!n.editable) continue;
            if (field != null || n.password) return null;
            field = n;
        }
        return field;
    }

    static boolean asks(Node field) {
        return ASK.equals(field.hint) || ASK.equals(field.desc);
    }

    static boolean empty(Node field) {
        return field.text.trim().isEmpty() || ASK.equals(field.text);
    }

    /**
     * The toolbar heading, which says where the app is: the only heading outside what scrolls (so no message can pass
     * for it), with no text above it. null when that is not clear.
     */
    static Node title(List<Node> nodes) {
        Node title = null;
        for (Node n : nodes) {
            if (!n.heading || n.listed || n.editable || n.text.isEmpty()) continue;
            if (title != null) return null;
            title = n;
        }
        if (title == null) return null;
        for (Node n : nodes) if (!n.listed && !n.editable && !n.text.isEmpty() && n.top < title.top) return null;
        return title;
    }

    static boolean inCore(List<Node> nodes) {
        Node field = field(nodes), title = title(nodes);
        return field != null && title != null && CORE.equals(title.text) && title.y < field.top;
    }

    private static Node only(List<Node> nodes, String label) {
        Node found = null;
        for (Node n : nodes) {
            if (!n.clickable || n.editable || !n.is(label)) continue;
            if (found != null) return null;
            found = n;
        }
        return found;
    }

    /** The Projects tab: in the bottom row, so the word in a message is not it. */
    static Node tab(List<Node> nodes) {
        Node tab = only(nodes, PROJECTS);
        if (tab == null) return null;
        for (Node n : nodes) if (n.top >= tab.bottom && !(n.text.isEmpty() && n.desc.isEmpty())) return null;
        return tab;
    }

    /** The Core row, only once the Projects view is the one showing: its tab is there on other views too. */
    static Node row(List<Node> nodes) {
        Node title = title(nodes);
        return title == null || !PROJECTS.equals(title.text) || tab(nodes) == null ? null : only(nodes, CORE);
    }

    /**
     * tabTapped: the driver tapped Projects; reached: then the Core row. A thread that wasn't reached that way (parked,
     * or another one) is left with Back.
     */
    static Step next(List<Node> nodes, boolean tabTapped, boolean reached) {
        if (reached && inCore(nodes)) return Step.READY;
        if (tabTapped && row(nodes) != null) return Step.ROW;
        if (tab(nodes) != null) return Step.TAB;
        Node field = field(nodes);
        return !reached && field != null && (asks(field) || inCore(nodes)) ? Step.BACK : Step.WAIT;
    }

    /** The typing line itself (with its dots), not a sentence that quotes it. */
    private static boolean typingLine(String s) {
        return s.startsWith(TYPING) && s.length() <= TYPING.length() + 3;
    }

    static boolean typing(List<Node> nodes) {
        for (Node n : nodes) if (typingLine(n.text) || typingLine(n.desc)) return true;
        return false;
    }

    /** Every enabled button that says Send. */
    static List<Node> sends(List<Node> nodes) {
        List<Node> sends = new ArrayList<>();
        // clickable: a message line that only reads "Send" is not a button
        for (Node n : nodes) if (n.enabled && n.clickable && !n.editable && n.is(SEND)) sends.add(n);
        return sends;
    }

    /** The field's own Send: the only enabled one, described so, in the field's row. */
    static Node send(List<Node> nodes) {
        Node field = field(nodes);
        List<Node> sends = sends(nodes);
        if (field == null || sends.size() != 1) return null;
        Node b = sends.get(0);
        return SEND.equals(b.desc) && b.top < field.bottom && b.bottom > field.top ? b : null;
    }

    private static String spaced(String s) {
        return s.replaceAll("\\s+", " ").trim();
    }

    /** What scrolls: the tallest of it. null when nothing does. */
    static Node list(List<Node> nodes) {
        Node list = null;
        for (Node n : nodes) {
            if (n.scrollable && !n.editable && (list == null || n.bottom - n.top > list.bottom - list.top)) list = n;
        }
        return list;
    }

    private static void add(List<String> lines, Node n, boolean scrolls) {
        if (n.editable || scrolls && !n.listed || n.text.trim().isEmpty()) return;
        // a control is told by its node: in a message, its words are part of the answer
        if (!n.listed && n.clickable && (n.text.equals(SEND) || n.text.equals(ASK))) return;
        if (typingLine(n.text)) return;
        lines.add(n.text);
    }

    private static boolean own(Node n, String sent) {
        return !n.editable && spaced(n.text).equals(spaced(sent));
    }

    private static int newest(List<Node> nodes, String sent) {
        int at = -1;
        for (int i = 0; i < nodes.size(); i++) if (own(nodes.get(i), sent)) at = i;
        return at;
    }

    /** The lines under the newest copy of his message, or null when it is not on the screen. */
    static List<String> after(List<Node> nodes, String sent) {
        int anchor = newest(nodes, sent);
        if (anchor < 0) return null;
        boolean scrolls = list(nodes) != null;
        List<String> lines = new ArrayList<>();
        for (int i = anchor + 1; i < nodes.size() && !nodes.get(i).editable; i++) add(lines, nodes.get(i), scrolls);
        return lines;
    }

    /** All the message lines on the screen, for a part of the answer scrolled past his message. */
    static List<String> listed(List<Node> nodes) {
        List<String> lines = new ArrayList<>();
        for (Node n : nodes) add(lines, n, true);
        return lines;
    }

    /** Do the last k lines read begin this view? (The last one may have grown meanwhile.) */
    private static boolean overlaps(List<String> read, List<String> view, int k) {
        for (int i = 0; i < k; i++) {
            String old = read.get(read.size() - k + i), now = view.get(i);
            if (i == k - 1 ? !now.startsWith(old) : !now.equals(old)) return false;
        }
        return true;
    }

    /**
     * Adds a look's lines to those read. prior: the lines of the look before; scrolled: the driver moved the list in
     * between, so the same words are a new place. False when some may be missing: nothing joins them, or repeated text
     * joins them in more than one way (then the least is taken as read).
     */
    static boolean join(List<String> read, List<String> view, List<String> prior, boolean scrolled) {
        if (view.isEmpty() || !scrolled && Collections.indexOfSubList(prior, view) >= 0) return true;
        int most = Math.min(read.size(), view.size()), overlap = 0, ways = 0;
        if (!scrolled && !prior.isEmpty() && prior.size() <= most && overlaps(read, view, prior.size())) {
            overlap = prior.size(); // the same place, grown
            ways = 1;
        } else {
            for (int k = most; k > 0; k--) {
                if (!overlaps(read, view, k)) continue;
                overlap = k;
                ways++;
            }
        }
        boolean sure = read.isEmpty() || ways == 1 && !(scrolled && view.equals(prior));
        if (overlap > 0) read.set(read.size() - 1, view.get(overlap - 1));
        read.addAll(view.subList(overlap, view.size()));
        return sure;
    }

    private static int copies(List<Node> nodes, String sent) {
        int n = 0;
        for (Node node : nodes) if (own(node, sent)) n++;
        return n;
    }

    /**
     * Is the message just sent on screen? An unchanged screen is never proof. Nor is an older copy of it that a larger
     * view brought in: with something under it, what was last before sending has to be above it.
     */
    static boolean shown(List<Node> before, List<Node> now, String sent) {
        List<String> tail = after(now, sent), old = after(before, sent), was = listed(before);
        if (tail == null) return false;
        if (!tail.isEmpty() && !was.isEmpty()
                && !listed(now.subList(0, newest(now, sent))).contains(was.get(was.size() - 1))) return false;
        return copies(now, sent) > copies(before, sent) || tail.isEmpty() && !(old != null && old.isEmpty());
    }

    /** The screen for the log: positions, flags and lengths, never a word of it (labels known here by name). */
    static String shape(List<Node> nodes) {
        StringBuilder b = new StringBuilder();
        for (Node n : nodes) {
            b.append(n.editable ? "E" : "").append(n.password ? "P" : "").append(n.clickable ? "C" : "")
                    .append(n.enabled ? "" : "X").append(n.heading ? "H" : "").append(n.listed ? "L" : "")
                    .append(n.scrollable ? "S" : "").append(n.up ? "u" : "").append(n.down ? "d" : "")
                    .append(' ').append(n.top).append('-').append(n.bottom).append(' ').append(n.text.length())
                    .append('/').append(n.desc.length());
            for (String label : new String[]{PROJECTS, CORE, SEND, TYPING, ASK}) {
                if (n.is(label)) b.append(' ').append(label);
                if (label.equals(n.hint)) b.append(" hint:").append(label);
            }
            b.append("; ");
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ the driver

    /** All the driver touches, so it runs in tests against a scripted screen. */
    interface Screen {
        /** Opens or wakes the hidden screen: a number that changes when it was made anew or taken over; -1: none. */
        long open();

        /** The Claude app's top window there; empty when something else is on top. */
        List<Node> look();

        boolean start();

        boolean tap(Node n);

        boolean type(Node n, String text);

        void back();

        boolean scroll(Node n, boolean down);

        void sleep(long ms);

        long now();

        /** Why this operation must not go on (cancelled, stopped, setup), or null. */
        String stop();
    }

    static final class Result {
        /** A code (see CoreMode), or null. */
        String error;
        String reply = "";
        /** The answer may not be all of it. */
        boolean cut;
    }

    private static final class Failed extends RuntimeException {
        final String code;

        Failed(String code) {
            this.code = code;
        }
    }

    static final long PREPARE_MS = 10_000, SHOWN_MS = 5_000, SETTLE_MS = 1_000, DRAW_MS = 300;
    /** Reading stops before the mode's 60 s timer, so what was read is still said. */
    static final long READ_MS = 50_000;

    /** One session's memory: which screen the thread was reached on, and text typed but not sent. */
    private long screen = -1;
    private boolean reached;
    private String left = "";
    private Object leftIn;

    /** Gets the Core thread on screen. null, or why not. */
    String prepare(Screen s) {
        try {
            ready(s);
            return null;
        } catch (Failed f) {
            return f.code;
        }
    }

    /** Sends his words to Core and reads the answer. */
    Result ask(Screen s, String words) {
        Result r = new Result();
        try {
            long until = s.now() + READ_MS;
            List<Node> now = ready(s);
            if (typing(now)) throw new Failed("still-answering");
            Node field = field(now);
            if (!left.isEmpty() && field.live.equals(leftIn) && left.equals(field.text)) {
                type(s, field, ""); // our own, from a turn that could not send it
                now = look(s);
            }
            field = blank(now);
            tap(s, field);
            pause(s, DRAW_MS);
            List<Node> before = look(s);
            Node focused = blank(before);
            if (!focused.live.equals(field.live)) throw new Failed("screen");
            String sent = words + " Keep it short.";
            left = sent;
            leftIn = focused.live;
            type(s, focused, sent);
            now = look(s);
            Node typed = inCore(now) ? field(now) : null;
            if (typed == null || !typed.live.equals(focused.live) || !sent.equals(typed.text)) {
                throw new Failed("screen");
            }
            Node send = send(now);
            if (send == null) throw new Failed(sends(now).isEmpty() ? "not-sent" : "screen");
            tap(s, send); // once: a doubled message is worse than an error
            long sentAt = s.now();
            while (true) {
                pause(s, 250);
                now = core(s);
                Node f = field(now);
                // the same field emptied (Send took it), and his message newly there
                if (f.live.equals(focused.live) && empty(f) && shown(before, now, sent)) break;
                if (s.now() - sentAt >= SHOWN_MS) throw new Failed("not-sent");
            }
            left = "";
            read(s, now, sent, until, r);
        } catch (Failed f) {
            r.error = f.code;
        }
        return r;
    }

    private static void go(Screen s) {
        String why = s.stop();
        if (why != null) throw new Failed(why);
    }

    private List<Node> look(Screen s) {
        go(s);
        List<Node> nodes = s.look();
        if (!inCore(nodes)) reached = false; // left or lost: it has to be reached through Projects again
        go(s);
        return nodes;
    }

    private List<Node> core(Screen s) {
        List<Node> nodes = look(s);
        if (!inCore(nodes)) throw new Failed("screen");
        return nodes;
    }

    private static void pause(Screen s, long ms) {
        go(s);
        s.sleep(ms);
        go(s);
    }

    private static void tap(Screen s, Node n) {
        go(s);
        if (!s.tap(n)) throw new Failed("screen");
        go(s);
    }

    private static void type(Screen s, Node n, String text) {
        go(s);
        if (!s.type(n, text)) throw new Failed("screen");
        pause(s, DRAW_MS); // the field shows it a moment later
    }

    private static boolean scroll(Screen s, Node n, boolean down) {
        go(s);
        boolean did = s.scroll(n, down);
        go(s);
        return did;
    }

    /** The empty "Ask Claude" field of the Core thread, with nothing on screen offering to send. */
    private static Node blank(List<Node> nodes) {
        if (inCore(nodes)) {
            Node f = field(nodes);
            if (asks(f) && empty(f) && sends(nodes).isEmpty()) return f;
        }
        throw new Failed("screen");
    }

    private List<Node> ready(Screen s) {
        go(s);
        long id = s.open();
        go(s);
        if (id < 0) throw new Failed("setup");
        if (id != screen) {
            screen = id;
            reached = false;
        }
        boolean tabTapped = false, rowTapped = false, started = false;
        int backs = 0;
        long until = s.now() + PREPARE_MS;
        while (true) {
            List<Node> nodes = look(s);
            if (nodes.isEmpty()) {
                tabTapped = rowTapped = false;
                if (!started) {
                    go(s);
                    if (!s.start()) throw new Failed("no-app");
                    go(s);
                    started = true;
                }
            } else {
                switch (next(nodes, tabTapped, reached || rowTapped)) {
                    case READY:
                        // before anything is cleared or typed, and before a start says it is on
                        if (!asks(field(nodes))) throw new Failed("screen");
                        reached = true;
                        return nodes;
                    case ROW:
                        tap(s, row(nodes));
                        rowTapped = true;
                        break;
                    case TAB:
                        reached = rowTapped = false;
                        tap(s, tab(nodes));
                        tabTapped = true;
                        break;
                    case BACK:
                        if (backs < 3) {
                            backs++;
                            go(s);
                            s.back();
                            started = false;
                            pause(s, 400);
                        }
                        break;
                    default:
                }
                go(s);
            }
            if (s.now() >= until) throw new Failed(nodes.isEmpty() ? "screen" : "no-core");
            pause(s, 300);
        }
    }

    private static String words(List<Node> nodes) {
        StringBuilder b = new StringBuilder();
        for (Node n : nodes) b.append(n.text).append('\n').append(n.desc).append('\n');
        return b.toString();
    }

    /** The screen went while reading: what was read is still said, as cut off. */
    private static boolean gone(List<Node> nodes, Result r) {
        if (inCore(nodes)) return false;
        if (r.reply.isEmpty()) throw new Failed("screen");
        r.cut = true;
        return true;
    }

    /** Waits until Core is done with what can be seen, then reads from under his message to the end of the thread. */
    private void read(Screen s, List<Node> now, String sent, long until, Result r) {
        String seen = "";
        long changed = s.now();
        int asked = copies(now, sent); // on entry, before the answer is there
        while (true) {
            String words = words(now);
            if (!words.equals(seen)) {
                seen = words;
                changed = s.now();
            }
            List<String> view = after(now, sent);
            if (view != null && !view.isEmpty()) {
                // kept in case it can't be got back; only a straight extension replaces it, never a view with rows gone
                String text = String.join("\n", view);
                if (text.startsWith(r.reply)) r.reply = text;
            }
            Node list = list(now);
            boolean something = !r.reply.isEmpty() || view == null || list != null && list.down;
            if (something && (!typing(now) && s.now() - changed >= SETTLE_MS || s.now() >= until)) break;
            pause(s, 250);
            now = look(s);
            if (gone(now, r)) return;
        }
        // the thread may have followed the answer down past his message: back up to it
        for (int ups = 0; after(now, sent) == null; ups++) {
            Node list = list(now);
            if (list == null || !list.up || ups >= 30 || !scroll(s, list, false)) {
                r.cut = true;
                return;
            }
            pause(s, 400);
            now = look(s);
            if (gone(now, r)) return;
            changed = s.now();
        }
        // (changed carries over, so a short answer that has been still long enough is not waited for twice)
        List<String> read = new ArrayList<>(), prior = new ArrayList<>();
        String kept = r.reply, last = r.reply;
        // stalled: nothing new was read since the last scroll down, so the rows there may not be readable
        boolean gap = false, scrolled = false, stalled = false;
        while (true) {
            // an answer that repeats his message moves where it is read from
            if (copies(now, sent) > asked) gap = true;
            List<String> view = after(now, sent);
            if (view == null) view = listed(now);
            if (!join(read, view, prior, scrolled)) gap = true;
            if (!view.isEmpty()) {
                prior = view;
                scrolled = false;
            }
            String all = String.join("\n", read);
            if (!all.equals(last)) {
                last = all;
                changed = s.now();
                stalled = false;
            }
            if (all.length() >= r.reply.length()) r.reply = all; // never less than was seen before going back up
            boolean typing = typing(now);
            Node list = list(now);
            boolean more = list != null && list.down;
            if (!typing && !more && !r.reply.isEmpty() && s.now() - changed >= SETTLE_MS) {
                r.cut = gap || stalled || !all.startsWith(kept); // what was seen has to be in it
                return;
            }
            if (s.now() >= until && !r.reply.isEmpty()) break;
            if (!typing && more) {
                if (!scroll(s, list, true)) break;
                scrolled = stalled = true;
                changed = s.now(); // the new place gets as long to draw as the first
                pause(s, 400);
            } else {
                pause(s, 250);
            }
            now = look(s);
            if (gone(now, r)) return;
        }
        r.cut = true;
    }

    // ------------------------------------------------------------------ on the phone

    /** The chat's hidden screen, with the same primitives Tools uses but no cards, step log or bubble. */
    static final class Phone implements Screen {
        private final BuddyService svc;
        private final String chat;
        private final Supplier<String> stop;
        /** Set when the helper refuses (it can't start the app on a sleeping screen, say). */
        private volatile String failed;

        Phone(BuddyService svc, String chat, Supplier<String> stop) {
            this.svc = svc;
            this.chat = chat;
            this.stop = stop;
        }

        @Override public long open() {
            try {
                int display = Background.display(svc, chat);
                return TakeOver.backAt(chat) << 20 | display; // an app given back may be on another page
            } catch (Background.Unavailable e) {
                return -1;
            }
        }

        private List<AccessibilityWindowInfo> windows() {
            List<AccessibilityWindowInfo> windows = svc.getWindowsOnAllDisplays().get(Background.displayOf(chat));
            return windows == null || Background.displayOf(chat) == android.view.Display.DEFAULT_DISPLAY
                    ? new ArrayList<>() : windows;
        }

        @Override public List<Node> look() {
            AccessibilityWindowInfo top = null;
            for (AccessibilityWindowInfo w : windows()) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION
                        && (top == null || w.getLayer() > top.getLayer())) top = w;
            }
            List<Node> nodes = new ArrayList<>();
            AccessibilityNodeInfo root = top == null ? null : top.getRoot();
            if (root != null && PACKAGE.contentEquals(String.valueOf(root.getPackageName()))) add(nodes, root, false, 0);
            return nodes;
        }

        private static String str(CharSequence s) {
            return s == null ? "" : s.toString();
        }

        private static void add(List<Node> nodes, AccessibilityNodeInfo a, boolean listed, int depth) {
            if (depth > 60) return;
            if (a.isVisibleToUser()) {
                Node n = new Node();
                n.live = a;
                n.text = a.isShowingHintText() ? "" : str(a.getText());
                n.desc = str(a.getContentDescription());
                n.hint = str(a.getHintText());
                n.editable = a.isEditable();
                n.password = a.isPassword();
                AccessibilityNodeInfo button = Tools.clickableAncestor(a, false);
                n.clickable = button != null;
                n.enabled = a.isEnabled() && (button == null || button.isEnabled());
                n.heading = a.isHeading();
                n.listed = listed;
                n.scrollable = a.isScrollable();
                n.up = can(a, false);
                n.down = can(a, true);
                Rect r = new Rect();
                a.getBoundsInScreen(r);
                n.x = r.centerX();
                n.y = r.centerY();
                n.top = r.top;
                n.bottom = r.bottom;
                nodes.add(n);
            }
            for (int i = 0; i < a.getChildCount(); i++) {
                AccessibilityNodeInfo child = a.getChild(i);
                if (child != null) add(nodes, child, listed || a.isScrollable(), depth + 1);
            }
        }

        /** By direction where the list says it (also right for a bottom-up list), else forward and backward. */
        private static AccessibilityAction action(AccessibilityNodeInfo a, boolean down) {
            List<AccessibilityAction> can = a.getActionList();
            boolean directed = can.contains(AccessibilityAction.ACTION_SCROLL_UP)
                    || can.contains(AccessibilityAction.ACTION_SCROLL_DOWN);
            if (directed) return down ? AccessibilityAction.ACTION_SCROLL_DOWN : AccessibilityAction.ACTION_SCROLL_UP;
            return down ? AccessibilityAction.ACTION_SCROLL_FORWARD : AccessibilityAction.ACTION_SCROLL_BACKWARD;
        }

        private static boolean can(AccessibilityNodeInfo a, boolean down) {
            return a.isScrollable() && a.getActionList().contains(action(a, down));
        }

        @Override public boolean start() {
            Intent launch = svc.getPackageManager().getLaunchIntentForPackage(PACKAGE);
            if (launch == null || launch.getComponent() == null) return false;
            try {
                Background.call(svc, "start\t" + chat + "\t" + launch.getComponent().flattenToString());
            } catch (IOException e) {
                failed = "setup";
            }
            return true;
        }

        /** Only when the tap would reach that very control: nothing over it, and it has not moved. */
        @Override public boolean tap(Node n) {
            AccessibilityNodeInfo node = (AccessibilityNodeInfo) n.live;
            AccessibilityNodeInfo hit = Guard.nodeAt(windows(), n.x, n.y);
            if (hit == null) return false;
            AccessibilityNodeInfo button = Tools.clickableAncestor(node, false);
            if (!hit.equals(node) && !Tools.isInside(hit, node)
                    && (button == null || !button.equals(Tools.clickableAncestor(hit, false)))) return false;
            return Background.gesture(svc, chat, Collections.singletonList(new float[]{n.x, n.y}), 60);
        }

        @Override public boolean type(Node n, String text) {
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            return ((AccessibilityNodeInfo) n.live).performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        }

        @Override public void back() {
            try {
                Background.call(svc, "key\t" + chat + "\t" + android.view.KeyEvent.KEYCODE_BACK);
            } catch (IOException e) {
                failed = "setup";
            }
        }

        @Override public boolean scroll(Node n, boolean down) {
            AccessibilityNodeInfo node = (AccessibilityNodeInfo) n.live;
            return node.performAction(action(node, down).getId());
        }

        @Override public void sleep(long ms) {
            SystemClock.sleep(ms);
        }

        @Override public long now() {
            return SystemClock.elapsedRealtime();
        }

        @Override public String stop() {
            String why = stop.get();
            if (why == null && TakeOver.active(chat)) why = "setup"; // he has the Claude app on his own screen
            return why != null ? why : failed;
        }
    }
}
