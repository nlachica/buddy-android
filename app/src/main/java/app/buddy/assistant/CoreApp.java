package app.buddy.assistant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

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

    /** The thread's own heading says Core: a heading outside what scrolls, so no message can pass for it. */
    static boolean inCore(List<Node> nodes) {
        Node field = field(nodes);
        if (field == null) return false;
        for (Node n : nodes) {
            if (n.heading && !n.listed && !n.editable && CORE.equals(n.text) && n.y < field.top) return true;
        }
        return false;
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

    static Node row(List<Node> nodes) {
        return tab(nodes) == null ? null : only(nodes, CORE);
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

    static boolean typing(List<Node> nodes) {
        for (Node n : nodes) if (n.text.contains(TYPING) || n.desc.contains(TYPING)) return true;
        return false;
    }

    /** Every enabled button that says Send. */
    static List<Node> sends(List<Node> nodes) {
        List<Node> sends = new ArrayList<>();
        for (Node n : nodes) if (n.enabled && !n.editable && n.is(SEND)) sends.add(n);
        return sends;
    }

    /** The field's own Send: the only enabled one, described so, in the field's row. */
    static Node send(List<Node> nodes) {
        Node field = field(nodes);
        List<Node> sends = sends(nodes);
        if (field == null || sends.size() != 1) return null;
        Node b = sends.get(0);
        return b.clickable && SEND.equals(b.desc) && b.top < field.bottom && b.bottom > field.top ? b : null;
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
        if (n.editable || scrolls && !n.listed || n.text.trim().isEmpty() || n.text.contains(TYPING)
                || n.text.equals(SEND) || n.text.equals(ASK)) return;
        if (lines.isEmpty() || !lines.get(lines.size() - 1).equals(n.text)) lines.add(n.text);
    }

    private static boolean own(Node n, String sent) {
        return !n.editable && spaced(n.text).equals(spaced(sent));
    }

    /** The lines under the newest copy of his message, or null when it is not on the screen. */
    static List<String> after(List<Node> nodes, String sent) {
        int anchor = -1;
        for (int i = 0; i < nodes.size(); i++) if (own(nodes.get(i), sent)) anchor = i;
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

    /** Adds a later look's lines to those read. False when nothing joins them: some may be missing in between. */
    static boolean join(List<String> read, List<String> view) {
        if (view.isEmpty() || Collections.indexOfSubList(read, view) >= 0) return true;
        for (int k = Math.min(read.size(), view.size()); k > 0; k--) {
            int from = read.size() - k;
            boolean same = true;
            for (int i = 0; same && i < k; i++) { // (the last one may have grown meanwhile)
                String old = read.get(from + i), now = view.get(i);
                same = i == k - 1 ? now.startsWith(old) : now.equals(old);
            }
            if (!same) continue;
            read.set(read.size() - 1, view.get(k - 1));
            read.addAll(view.subList(k, view.size()));
            return true;
        }
        boolean first = read.isEmpty();
        read.addAll(view);
        return first;
    }

    private static int copies(List<Node> nodes, String sent) {
        int n = 0;
        for (Node node : nodes) if (own(node, sent)) n++;
        return n;
    }

    /** Is the message just sent on screen? An unchanged screen is never proof. */
    static boolean shown(List<Node> before, List<Node> now, String sent) {
        if (copies(now, sent) > copies(before, sent)) return true;
        List<String> tail = after(now, sent), old = after(before, sent);
        return tail != null && tail.isEmpty() && !(old != null && old.isEmpty());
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
}
