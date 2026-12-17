package app.buddy.assistant;

import android.content.Context;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.LongFunction;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * 041 (fork): what an agent may do with a part of Buddy's own screens. The bubble, approval cards and whatever is
 * marked {@link Ui#forbid} are never touched: an agent that could answer its own card would make every card a no-op.
 * What is marked {@link Ui#protect}, and all of Buddy while "Let agents tap Buddy's screens" is off, takes a card for
 * each action. That card is a path of its own (see Tools.askOwn): no trust mode, never-ask list, run rule, reviewer,
 * earlier confirm or Bypass skips it.
 */
final class OwnScreens {
    /** In order of strictness. */
    enum Part { NEVER, ASK, OPEN }

    private OwnScreens() {
    }

    static Part part(boolean buddy, boolean forbidden, boolean guarded, boolean agentsTap) {
        if (!buddy) return Part.OPEN;
        if (forbidden) return Part.NEVER;
        return guarded || !agentsTap ? Part.ASK : Part.OPEN;
    }

    static Part part(Context c, AccessibilityNodeInfo n) {
        if (!Guard.isBuddy(n)) return Part.OPEN;
        boolean forbidden = false, guarded = false;
        AccessibilityNodeInfo cur = n;
        // all the way up: a forbid further out wins over a protect below it
        for (int i = 0; cur != null && i < 60 && !forbidden; i++, cur = cur.getParent()) {
            AccessibilityWindowInfo w = cur.getWindow();
            forbidden = cur.getExtras().getBoolean(Ui.FORBIDDEN)
                    || w != null && w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY;
            guarded |= cur.getExtras().getBoolean(Ui.PROTECTED);
        }
        // a walk that never reached the top can't rule out a mark further up
        return part(true, forbidden || cur != null, guarded, Prefs.agentsTapBuddy(c));
    }

    static Part stricter(Part a, Part b) {
        return a.compareTo(b) <= 0 ? a : b;
    }

    /** May the finger come down on this part now? carded: the user's yes was for a part of Buddy that asks. */
    static boolean mayLand(boolean carded, Part now) {
        return now == Part.OPEN || carded && now == Part.ASK;
    }

    /** What a finger on hit presses: hit itself or the nearest one around it that takes a press; else hit. */
    static <T> T control(T hit, UnaryOperator<T> parent, Predicate<T> pressable) {
        T cur = hit;
        for (int i = 0; cur != null && i < 60; i++, cur = parent.apply(cur)) if (pressable.test(cur)) return cur;
        return hit;
    }

    static AccessibilityNodeInfo control(AccessibilityNodeInfo hit) {
        return control(hit, AccessibilityNodeInfo::getParent, n -> n.isClickable() || n.isLongClickable());
    }

    /**
     * Not searched by text or id: approval cards, and the chat's messages and working line, which repeat the agent's
     * own words. (The bubble is a window of its own that the searches don't walk.)
     */
    static boolean unsearched(AccessibilityNodeInfo n) {
        return Guard.isBuddy(n) && (n.getExtras().getBoolean(Ui.FORBIDDEN) || n.getExtras().getBoolean(Ui.UNSEARCHED));
    }

    /** As above, for a node found without walking down to it (by id), the bubble and its cards included. */
    static boolean unsearchedAbove(AccessibilityNodeInfo n) {
        if (!Guard.isBuddy(n)) return false;
        AccessibilityNodeInfo cur = n;
        for (int i = 0; cur != null && i < 60; i++, cur = cur.getParent()) {
            AccessibilityWindowInfo w = cur.getWindow();
            if (unsearched(cur) || w != null && w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) return true;
        }
        return false;
    }

    // ------------------------------------------------------------- redraw only what changed

    // A screen that draws its rows again while a card waits would give them new nodes, and the approved tap would be
    // refused. So these keys say what is shown.

    /** Settings → Scheduled. */
    static String schedulesKey(List<Sessions.Session> chats) {
        StringBuilder b = new StringBuilder();
        for (Sessions.Session s : chats) {
            if (s.schedule == null && s.later.isEmpty()) continue;
            b.append(s.id).append('\0').append(s.title).append('\0').append(s.backend).append('\0').append(s.running)
                    .append('\0').append(s.schedule == null ? null : s.schedule.toJson())
                    .append(laterKey(s.later, Long::toString)).append('\n');
        }
        return b.toString();
    }

    /** A chat's scheduled messages and reminders; when: a time as the screen shows it. */
    static String laterKey(List<Schedules.Later> later, LongFunction<String> when) {
        StringBuilder b = new StringBuilder();
        for (Schedules.Later l : later) {
            b.append('\0').append(l.id).append('\0').append(when.apply(l.at)).append('\0').append(l.remind)
                    .append('\0').append(l.text);
        }
        return b.toString();
    }

    /**
     * The addresses a tap would send a saved key to for the first time: those typed that differ from the saved ones.
     * null when there are none, or a key was typed (that one is sent instead). saved: is there a saved key to send
     * (asked last, it has to be decrypted).
     */
    static String savedKeyTo(String typedKey, BooleanSupplier saved, String[] was, String[] now) {
        if (!typedKey.trim().isEmpty()) return null;
        java.util.Set<String> to = new java.util.LinkedHashSet<>();
        for (int i = 0; i < now.length; i++) {
            String a = now[i].trim();
            if (!a.isEmpty() && !a.equals(was[i])) to.add(a);
        }
        return to.isEmpty() || !saved.getAsBoolean() ? null : String.join(", ", to);
    }

    /** A control as a card names it: which node, its label, its note (see Ui.cardNote), and whether it is off limits. */
    static final class Seen {
        final Object node;
        final String label, note;
        final boolean never;

        Seen(Object node, String label, String note, boolean never) {
            this.node = node;
            this.label = label;
            this.note = note;
            this.never = never;
        }
    }

    /** The control as it is now; null when it is gone. */
    static Seen see(Context c, AccessibilityNodeInfo control) {
        if (control == null || !control.refresh()) return null;
        CharSequence note = control.getExtras().getCharSequence(Ui.CARD_NOTE);
        String label = firstText(control, 0);
        return new Seen(control, label != null ? label : Guard.buttonLabel(control), note == null ? null : note.toString(),
                part(c, control) == Part.NEVER);
    }

    /** A row's title rather than what stands beside it: the first text in the control itself. */
    private static String firstText(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 8) return null;
        String own = Guard.shortLabel(n);
        for (int i = 0; own == null && i < n.getChildCount(); i++) own = firstText(n.getChild(i), depth + 1);
        return own;
    }

    /** After the card: is it still the control the card named, saying the same? */
    static boolean still(Seen before, Seen now) {
        return before != null && now != null && !now.never && before.node.equals(now.node)
                && Objects.equals(before.label, now.label) && Objects.equals(before.note, now.note);
    }

    /** The card for one action. null: the user approved, go ahead; else what the agent is told. */
    static String ask(SettingsTool.Asker asker, boolean outsideRun, String what, String summary) throws InterruptedException {
        Guard.takeApproval(true); // an earlier confirm wasn't for this, and mustn't be spent on a later tap
        if (outsideRun) return "BLOCKED: a notification rule's run can't use these parts of Buddy. Tell the user what's "
                + "needed instead.";
        String answer = asker.ask(summary);
        if (answer.startsWith("APPROVED") && !BuddyService.selfApproved(answer)) return null;
        if (answer.startsWith("CHANGES")) return "Not tapped: the user wants changes first. " + answer;
        return "DENIED: the user did not approve “" + what + "” in Buddy. Don't retry it; ask what they want.";
    }

    // ------------------------------------------------------------- while such a card and its action are under way

    private static final AtomicInteger ASKING = new AtomicInteger();
    private static final ThreadLocal<Boolean> MINE = new ThreadLocal<>();

    /** A card of this kind is out or its action not yet done: the Chats list holds still and the card shows over it. */
    static boolean asking() {
        return ASKING.get() > 0;
    }

    static void begin() {
        if (MINE.get() != null) return;
        MINE.set(true);
        ASKING.incrementAndGet();
    }

    /** This thread's action is over. true: it had a card, so the screens should draw again. */
    static boolean end() {
        if (MINE.get() == null) return false;
        MINE.remove();
        ASKING.decrementAndGet();
        return true;
    }
}
