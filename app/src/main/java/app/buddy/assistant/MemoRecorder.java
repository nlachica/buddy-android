package app.buddy.assistant;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.regex.*;
import static app.buddy.assistant.MemoCollector.*;

/** One local Recorder observation. Screen strings never enter the result. */
final class MemoRecorder {
    static final int MAX_NODES = 512;

    // No resource IDs, extras, global cache or element numbers. Handles live for one read.
    abstract static class Raw {
        CharSequence pkg;
        String type;
        int window, count, left, top, right, bottom;
        int index = -1, total = -1;
        long transition;
        boolean visible, enabled, editable, password, click, longClick, scroll, selected;
        abstract Raw child(int index);
        abstract CharSequence text();
        abstract CharSequence description();
    }

    static final class Node {
        final Raw raw;
        final String text, desc;
        final List<Node> children = new ArrayList<>();

        Node(Raw raw, String text, String desc) {
            this.raw = raw;
            this.text = text;
            this.desc = desc;
        }
        String label() {
            return text.isEmpty() || text.equals(desc) ? desc : desc.isEmpty() ? text : "";
        }
        boolean view() { return "android.view.View".equals(raw.type); }
        boolean button() { return raw.enabled && raw.click && !raw.longClick && !raw.scroll; }
    }

    static final class Stop extends RuntimeException {
        final String code;
        Stop(String code) { this.code = code; }
    }

    static final class Tree {
        int nodes, bytes;
        final int window;
        final Node root;
        Tree(Raw raw) {
            require(raw != null && raw.visible && raw.window >= 0);
            window = raw.window;
            root = read(raw, 0);
        }
        private String copy(CharSequence s) {
            if (s == null) return "";
            require(s.length() <= LIMIT - bytes);
            String value = s.toString();
            bytes += value.getBytes(StandardCharsets.UTF_8).length;
            require(bytes <= LIMIT);
            return value;
        }
        private Node read(Raw r, int depth) {
            require(r != null && ++nodes <= MAX_NODES && depth <= 60
                    && r.window == window && r.pkg != null && APP.contentEquals(r.pkg));
            if (!r.visible) return null;
            require(!r.editable && !r.password && r.count >= 0 && r.count <= 256
                    && r.right > r.left && r.bottom > r.top && r.type != null);
            Node n = new Node(r, copy(r.text()), copy(r.description()));
            for (int i = 0; i < r.count; i++) {
                Node child = read(r.child(i), depth + 1);
                if (child != null) n.children.add(child);
            }
            return n;
        }
    }

    private static final String SEP = "(?:\\s*\\n\\s*|, *)";
    private static final Pattern CARD = Pattern.compile("([^\\n]+?)" + SEP
            + "(\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}|[A-Z][a-z]{2} \\d{1,2}, \\d{4})"
            + "(?: |" + SEP + ")(\\d{1,2}:\\d{2}(?: [AP]M)?)" + SEP + "Memo AI");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern(
            "[uuuu-M-d][MMM d, uuuu]", Locale.US).withResolverStyle(ResolverStyle.STRICT);

    static LocalDateTime date(Node n) {
        if (n.desc.length() > 1024) return null;
        Matcher m = CARD.matcher(n.desc);
        if (!m.matches() || m.group(1).trim().isEmpty() || m.group(1).contains("Memo AI")
                || m.group(1).matches("(?i).*\\b(manual|loading)\\b.*")) return null;
        try {
            String time = m.group(3);
            return LocalDate.parse(m.group(2).replace('/', '-'), DATE).atTime(LocalTime.parse(time,
                    DateTimeFormatter.ofPattern(time.contains(" ") ? "h:mm a" : "H:mm", Locale.US)
                            .withResolverStyle(ResolverStyle.STRICT)));
        } catch (DateTimeException invalid) { return null; }
    }

    enum Route { LIST, SUMMARY, ORIGINAL, UNKNOWN }

    static final class Page {
        final Tree tree;
        final List<Node> cards = new ArrayList<>();
        Node heading, summary, original, back, list;
        Route route = Route.UNKNOWN;
        boolean cardShape, cardInList;

        Page(Raw root) {
            tree = new Tree(root);
            scan(tree.root, false);
            if (heading != null && original == null && summary == null && cardShape)
                route = Route.LIST;
            if (heading == null && !cardShape && original != null && summary != null
                    && original.raw.top < summary.raw.bottom && summary.raw.top < original.raw.bottom
                    && summary.raw.right <= original.raw.left && !(original.raw.selected && summary.raw.selected)) {
                if (original.raw.selected || (!summary.raw.selected && list != null && hasRows(list)))
                    route = Route.ORIGINAL;
                else if (original.button()) route = Route.SUMMARY;
            }
        }
        private boolean hasRows(Node n) {
            if (n.view() && TIME.matcher(n.desc).find()) return true;
            for (Node child : n.children) if (hasRows(child)) return true;
            return false;
        }
        private Node unique(Node previous, Node n) {
            if (previous != null) throw new Stop("ambiguous");
            return n;
        }
        private void scan(Node n, boolean insideList) {
            Raw r = n.raw;
            if (UNSAFE.matcher(n.text).matches() || UNSAFE.matcher(n.desc).matches()
                    || r.type.endsWith("Dialog") || r.type.endsWith("PopupWindow")) throw new Stop("unsafe_view");
            if (n.view() && r.click && r.longClick && r.scroll) {
                cardShape = true;
                cardInList |= insideList;
                if (r.enabled && date(n) != null) cards.add(n);
                return; // A title or a nested action is never a navigation control.
            }
            String label = n.label();
            if ("android.widget.ScrollView".equals(r.type) && r.scroll && r.enabled) {
                list = unique(list, n);
                insideList = true;
            }
            if (!insideList && r.enabled) {
                if ("Recorder".equals(label) && !r.click) heading = unique(heading, n);
                if ("AI Summary".equals(label) && (n.button() || r.selected)) summary = unique(summary, n);
                if ("Original".equals(label) && (n.button() || r.selected)) original = unique(original, n);
                if (n.button() && "Back".equals(label) && r.left >= tree.root.raw.left
                        && r.right <= tree.root.raw.left + (tree.root.raw.right - tree.root.raw.left) / 3
                        && r.bottom <= tree.root.raw.top + (tree.root.raw.bottom - tree.root.raw.top) / 4)
                    back = unique(back, n);
            }
            for (Node child : n.children) scan(child, insideList);
        }
    }

    private static final Pattern UNSAFE = Pattern.compile(
            "(?i)Card Lock|Recording( in progress)?|Meeting in progress|Stop recording|End meeting");
    private static final Pattern TIME = Pattern.compile("^((?:\\d{1,2}:)?\\d{1,2}:[0-5]\\d)(?=,|\\s)");

    enum Move { TAP, DOWN, SMALL_DOWN, SMALL_UP }
    interface Screen {
        // Every read waits, checks the pass and replaces the preceding handles.
        Raw read() throws Exception;
        void act(Node target, Move move) throws Exception;
    }

    enum Kind { missing, label_only, self_marker, voiceprint_marker, ambiguous }
    static final class Turn {
        final String whole;
        final List<String> labels = new ArrayList<>();
        final int index;
        final Kind kind;
        int times;

        Turn(Node row) {
            Matcher m = TIME.matcher(row.desc);
            if (!m.find() || row.desc.substring(m.end()).replaceFirst("^[,\\s]+", "").isEmpty()
                    || row.desc.endsWith("…") || row.desc.endsWith("...")) throw new Stop("partial_row");
            whole = row.desc;
            index = row.raw.index;
            attach(row, m.group(1));
            if (times != 1) throw new Stop("time_mismatch");
            boolean self = labels.contains("You") || labels.contains("Me");
            boolean voice = labels.contains("Voiceprint ID");
            if (labels.isEmpty()) kind = Kind.missing;
            else if (labels.size() > 1) kind = Kind.ambiguous;
            else if (voice) kind = Kind.voiceprint_marker;
            else if (self) kind = Kind.self_marker;
            else kind = Kind.label_only;
        }
        private void attach(Node n, String time) {
            for (Node child : n.children) {
                String label = child.label();
                if (label.isEmpty() && (!child.text.isEmpty() || !child.desc.isEmpty()))
                    throw new Stop("ambiguous");
                if (label.matches("(?:\\d{1,2}:)?\\d{1,2}:\\d{2}")) {
                    if (!time.equals(label)) throw new Stop("time_mismatch");
                    times++;
                } else if (!label.isEmpty()) labels.add(label);
                attach(child, time);
            }
        }
        boolean same(Turn other) {
            return whole.equals(other.whole) && labels.equals(other.labels) && index == other.index;
        }
    }

    private static void rows(Node parent, List<Turn> out) {
        for (Node n : parent.children) {
            if (n.view() && TIME.matcher(n.desc).find()) out.add(new Turn(n));
            else if (n.text.isEmpty() && n.desc.isEmpty() && !n.children.isEmpty()) rows(n, out);
            else throw new Stop("partial_row");
        }
    }

    private static boolean same(Node a, Node b) {
        Raw x = a.raw, y = b.raw;
        if (x.window != y.window || x.transition != y.transition || !x.type.equals(y.type)
                || x.left != y.left || x.top != y.top || x.right != y.right || x.bottom != y.bottom
                || x.click != y.click || x.longClick != y.longClick || x.scroll != y.scroll
                || x.selected != y.selected || x.enabled != y.enabled || x.index != y.index || x.total != y.total
                || !a.text.equals(b.text) || !a.desc.equals(b.desc) || a.children.size() != b.children.size()) return false;
        for (int i=0; i<a.children.size(); i++) if (!same(a.children.get(i), b.children.get(i))) return false;
        return true;
    }

    private static boolean matches(List<Turn> a, int start, List<Turn> b, int length) {
        for (int i=0; i<length; i++) if (!a.get(start+i).same(b.get(i))) return false;
        return true;
    }
    static int overlap(List<Turn> a, List<Turn> b) {
        int found = 0;
        for (int k=1; k<=Math.min(a.size(), b.size()); k++) {
            if (!matches(a, a.size()-k, b, k)) continue;
            if (found != 0) throw new Stop("ambiguous_overlap");
            found = k;
        }
        return found;
    }

    // This is the only data returned. All range ordinals are local to one observation.
    static final class Result {
        int cards, resumed, observed, reopened, overlap, matched, pages, sampleMatches;
        final int[][] agreement = new int[Kind.values().length][3];
        String stop = "interrupted", end = "unknown", secondEnd = "unknown";
        void observe(Turn t) {
            observed++;
            agreement[t.kind.ordinal()][2]++;
        }
        void compare(Kind kind, boolean same) {
            int[] row = agreement[kind.ordinal()];
            row[2]--;
            row[same ? 0 : 1]++;
        }
        String report() {
            StringBuilder s = new StringBuilder(stop).append(" cards=").append(cards)
                    .append(" resumed=").append(resumed).append(" sample_matches=").append(sampleMatches)
                    .append(" pages=").append(pages).append(" overlap=").append(overlap)
                    .append(" observed=[0,").append(observed).append(") ").append(end)
                    .append(" reopened=[0,").append(reopened).append(") ").append(secondEnd)
                    .append(" matched=[0,").append(matched).append(") owner_unknown=").append(observed);
            s.append(" agreement=same/changed/unchecked");
            for (Kind kind : Kind.values()) {
                int[] row = agreement[kind.ordinal()];
                s.append(' ').append(kind).append('=').append(row[0]).append('/').append(row[1]).append('/').append(row[2]);
            }
            return s.toString();
        }
    }

    static boolean allowed(int fields, Object selector, boolean eligible, boolean remote, boolean running,
                           boolean helper, boolean isolated, boolean outside, boolean developer) {
        return fields == 1 && Boolean.TRUE.equals(selector) && developer
                && local(eligible, remote, running, helper, isolated, outside);
    }

    static boolean local(boolean eligible, boolean remote, boolean running, boolean helper, boolean isolated, boolean outside) {
        return eligible && !remote && running
                && !helper && !isolated && !outside;
    }

    private static final String COUNT = "(0|[1-9][0-9]{0,4})";
    private static final String END = " (?:unknown|observed_stop|indexed_end)";
    private static final Pattern REPORT = reportPattern();
    private static Pattern reportPattern() {
        String format = "(?:locked|no_chat|policy|notification_rule|collision|busy|cancelled|launch_timeout|timeout"
                + "|notification_unavailable|media|mapping|elsewhere|occupied|unavailable|ambiguous|unsafe_view"
                + "|partial_row|time_mismatch|ambiguous_overlap|page_limit|unknown_route|unstable|no_target|list_changed"
                + "|stale|no_rows|changed|gap|byte_limit|index_gap|ambiguous_card|no_candidate|repeatable_range"
                + "|ongoing_unknown count=" + COUNT + " foreground=" + COUNT + " service=" + COUNT + " with_channel=" + COUNT + ")"
                + " cards=" + COUNT + " resumed=" + COUNT + " sample_matches=" + COUNT + " pages=" + COUNT
                + " overlap=" + COUNT + " observed=\\[0," + COUNT + "\\)" + END + " reopened=\\[0," + COUNT + "\\)" + END
                + " matched=\\[0," + COUNT + "\\) owner_unknown=" + COUNT + " agreement=same/changed/unchecked";
        for (Kind kind : Kind.values()) format += " " + kind + "=" + COUNT + "/" + COUNT + "/" + COUNT;
        return Pattern.compile(format + "(?: nodes=release_failed)?(?: cleanup=ownership_unknown)?");
    }

    static boolean valid(String report) {
        if (report == null || report.length() > 1800) return false;
        Matcher match = REPORT.matcher(report);
        if (!match.matches()) return false;
        int[] counts = new int[match.groupCount() + 1];
        for (int index = 1; index < counts.length; index++) {
            if (match.group(index) == null) continue;
            counts[index] = Integer.parseInt(match.group(index));
            if (counts[index] > 32 * MAX_NODES) return false;
        }
        if (match.group(1) != null && (counts[1] == 0 || counts[2] > counts[1] || counts[3] > counts[1]
                || counts[4] > counts[1])) return false;
        int observed = counts[10], reopened = counts[11], matched = counts[12];
        if (counts[5] > MAX_NODES || counts[6] > MAX_NODES || counts[8] > 32 || counts[13] != observed
                || counts[7] != 0 && (counts[7] != counts[6] || counts[7] > observed)) return false;
        int same = 0, changed = 0, unchecked = 0;
        for (int index = 14; index < counts.length; index += 3) {
            same += counts[index];
            changed += counts[index + 1];
            unchecked += counts[index + 2];
        }
        return same + changed + unchecked == observed && same + changed == Math.min(observed, reopened)
                && matched <= same && (changed != 0 || matched == same)
                && (!report.startsWith("repeatable_range ") || observed > 0 && matched == observed && matched == reopened);
    }

    static String summary(boolean held, boolean pending, Integer attempt, int version, String result, String recovery) {
        String currency = attempt == null ? "none" : attempt <= 0 || attempt > version ? "unavailable"
                : attempt == version ? "current" : "previous";
        String observation = result == null && attempt == null ? "none" : "interrupted".equals(result) ? "interrupted"
                : valid(result) ? result : "unavailable";
        return "state=" + (held ? "held" : pending ? "pending" : "idle") + " attempt=" + currency
                + "\nresult=" + observation + "\nreconciliation=" + recovery(recovery);
    }

    static String recovery(String recovery) {
        return recovery == null ? "none" : "ownership_unknown".equals(recovery)
                || "reconciled".equals(recovery) ? recovery : "unavailable";
    }

    private final Screen screen;
    private final Result result;
    private int bytes;
    MemoRecorder(Screen screen, Result result) { this.screen = screen; this.result = result; }

    private Page settled(Route... routes) throws Exception {
        if (result.pages >= 32) throw new Stop("page_limit");
        result.pages++;
        Page before = null;
        for (int i=0; i<12; i++) {
            Page p = new Page(screen.read());
            if ("Loading".equalsIgnoreCase(p.tree.root.label())
                    || (p.route == Route.ORIGINAL && (p.list == null || p.list.children.isEmpty()))) {
                before = null;
                continue;
            }
            if (before != null && same(before.tree.root, p.tree.root)
                    && Arrays.asList(routes).contains(p.route)) return p;
            before = p;
        }
        throw new Stop(before == null || before.route == Route.UNKNOWN ? "unknown_route" : "unstable");
    }
    private void act(Page p, Node target, Move move) throws Exception {
        if (target == null) throw new Stop("no_target");
        Page fresh = new Page(screen.read());
        if (p.route == Route.LIST && fresh.route == Route.LIST && !keys(p).equals(keys(fresh)))
            throw new Stop("list_changed");
        if (!same(p.tree.root, fresh.tree.root)) throw new Stop("stale");
        Node live;
        if (target == p.back) live = fresh.back;
        else if (target == p.original) live = fresh.original;
        else if (target == p.list) live = fresh.list;
        else live = fresh.cards.get(p.cards.indexOf(target));
        require(live != null && (move == Move.TAP ? live.raw.click : live.raw.scroll));
        screen.act(live, move);
    }
    private Page back(Page p) throws Exception {
        act(p, p.back, Move.TAP);
        return settled(Route.LIST);
    }
    private Page open(Page p, Node card) throws Exception {
        act(p, card, Move.TAP);
        Page d = settled(Route.SUMMARY, Route.ORIGINAL);
        if (d.route == Route.SUMMARY) {
            act(d, d.original, Move.TAP);
            d = settled(Route.ORIGINAL);
        }
        return d;
    }
    private List<Turn> turns(Page p) {
        if (p.list == null) throw new Stop("no_rows");
        List<Turn> part = new ArrayList<>();
        rows(p.list, part);
        if (part.isEmpty()) throw new Stop("no_rows");
        return part;
    }
    private Page walk(Page p, List<Turn> all, List<Turn> first) throws Exception {
        int total = p.list == null ? -1 : p.list.raw.total;
        boolean stalled = false, gap = false;
        for (;;) {
            List<Turn> part = turns(p);
            if (p.list.raw.total != total) throw new Stop("changed");
            int skip = 0;
            if (!all.isEmpty()) {
                if (part.size() <= all.size() && matches(all, all.size()-part.size(), part, part.size())) {
                    if (gap) throw new Stop("gap");
                    if (stalled) {
                        if (first == null) result.end = "observed_stop";
                        else result.secondEnd = "observed_stop";
                        return p;
                    }
                    stalled = true;
                    Page delayed = settled(Route.ORIGINAL);
                    if (same(p.tree.root, delayed.tree.root)) {
                        act(delayed, delayed.list, Move.SMALL_DOWN);
                        delayed = settled(Route.ORIGINAL);
                    }
                    p = delayed;
                    continue;
                }
                skip = overlap(all, part);
                if (skip == 0) {
                    if (gap) throw new Stop("gap");
                    gap = true;
                    act(p, p.list, Move.SMALL_UP);
                    p = settled(Route.ORIGINAL);
                    continue;
                }
                if (first == null) result.overlap += skip;
            }
            stalled = gap = false;
            bytes += p.tree.bytes;
            if (bytes > LIMIT) throw new Stop("byte_limit");
            for (int i=skip; i<part.size(); i++) {
                Turn t = part.get(i);
                int at = all.size();
                if (total >= 0 && (t.index != at || at >= total)) throw new Stop("index_gap");
                if (first == null) result.observe(t);
                else {
                    result.reopened++;
                    if (at < first.size()) {
                        boolean same = t.same(first.get(at));
                        result.compare(first.get(at).kind, same);
                        if (same && at == result.matched) result.matched++;
                    }
                }
                all.add(t);
            }
            if (all.size() == total) {
                if (first == null) result.end = "indexed_end";
                else result.secondEnd = "indexed_end";
                return p;
            }
            act(p, p.list, Move.DOWN);
            p = settled(Route.ORIGINAL);
        }
    }

    private static List<String> keys(Page p) {
        List<String> keys = new ArrayList<>();
        for (Node n : p.cards) keys.add(n.desc);
        return keys;
    }
    private Node newest(Page list) {
        Node best = null;
        for (Node n : list.cards) if (best == null || date(n).isAfter(date(best))) best = n;
        if (best != null) for (Node n : list.cards)
            if (n != best && date(n).equals(date(best))) throw new Stop("ambiguous_card");
        return best;
    }
    void run() throws Exception {
        Page p = settled(Route.LIST, Route.ORIGINAL, Route.SUMMARY, Route.UNKNOWN);
        if (p.route == Route.UNKNOWN) throw new Stop("unknown_route");
        List<Turn> sample = Collections.emptyList();
        if (p.route != Route.LIST) {
            if (p.route == Route.ORIGINAL) {
                sample = turns(p);
                result.resumed = sample.size();
                bytes += p.tree.bytes;
            }
            p = back(p);
        }
        for (;;) {
            result.cards = Math.max(result.cards, p.cards.size());
            Node card = newest(p);
            if (card == null) {
                if (p.list == null || !p.cardInList) throw new Stop("no_candidate");
                act(p, p.list, Move.DOWN);
                Page next = settled(Route.LIST);
                if (same(p.tree.root, next.tree.root)) throw new Stop("no_candidate");
                p = next;
                continue;
            }
            List<String> selected = keys(p);
            Page fresh = settled(Route.LIST);
            if (!selected.equals(keys(fresh))) { p = fresh; continue; }
            List<Turn> first = new ArrayList<>();
            Page detail;
            try { detail = open(fresh, newest(fresh)); }
            catch (Stop changed) {
                if (!"list_changed".equals(changed.code)) throw changed;
                p = settled(Route.LIST);
                continue;
            }
            Page last = walk(detail, first, null);
            if (!sample.isEmpty()) {
                int hits = 0;
                for (int i=0; i+sample.size()<=first.size(); i++)
                    if (matches(first, i, sample, sample.size())) hits++;
                if (hits == 1) result.sampleMatches = sample.size();
            }
            Page again = back(last);
            result.cards = Math.max(result.cards, again.cards.size());
            if (!selected.equals(keys(again))) throw new Stop("list_changed");
            walk(open(again, newest(again)), new ArrayList<>(), first);
            result.stop = result.matched == result.observed && result.observed == result.reopened
                    ? "repeatable_range" : "changed";
            return;
        }
    }
}
