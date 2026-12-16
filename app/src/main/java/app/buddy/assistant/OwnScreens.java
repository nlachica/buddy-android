package app.buddy.assistant;

import android.content.Context;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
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

    /** What a finger on hit presses: hit itself or the nearest one around it that takes a press; else hit. */
    static <T> T control(T hit, UnaryOperator<T> parent, Predicate<T> pressable) {
        T cur = hit;
        for (int i = 0; cur != null && i < 60; i++, cur = parent.apply(cur)) if (pressable.test(cur)) return cur;
        return hit;
    }

    static AccessibilityNodeInfo control(AccessibilityNodeInfo hit) {
        return control(hit, AccessibilityNodeInfo::getParent, n -> n.isClickable() || n.isLongClickable());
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
