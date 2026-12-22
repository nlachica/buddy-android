package app.buddy.assistant;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.os.*;
import android.util.DisplayMetrics;
import android.util.SparseArray;
import android.view.Display;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.*;
import java.util.concurrent.*;
import static app.buddy.assistant.MemoCollector.*;

/** Disabled by default. The dedicated trial has no intake or destination. */
final class MemoPhone implements MemoCollector.Trial {
    private static final int TRIAL_VERSION = -1;
    static final boolean ELIGIBLE = !Flavor.FDROID && TRIAL_VERSION == BuildInfo.VERSION_CODE;
    private static boolean uncertain;
    private static int tools;
    static final String CHECK = "memo_recorder_check";
    private String chat;
    private boolean requestedByChat;
    private long transition;

    private static android.content.SharedPreferences state() {
        return BuddyApp.context().getSharedPreferences("memo_recorder", 0);
    }
    private static boolean releasing;
    static synchronized boolean holding() {
        try { return releasing || state().getBoolean("held", false); }
        catch (RuntimeException ignored) { return true; }
    }
    static synchronized boolean suppressToast(String pkg) {
        try { return holding() || ELIGIBLE && APP.equals(pkg) && state().getInt("attempt", -1) == BuildInfo.VERSION_CODE; }
        catch (RuntimeException ignored) { return true; }
    }
    static synchronized boolean enterTool() {
        if (holding()) return false;
        tools++;
        return true;
    }
    static synchronized void leaveTool() { tools--; }

    public boolean acquire() {
        synchronized (MemoPhone.class) {
            if (instance != this || tools != 0 || holding() || CoreMode.holding()) return false;
            require(state().edit().putBoolean("held", true).remove("reconciliation").commit());
            return true;
        }
    }
    public boolean held() { return holding(); }
    public void releaseHold(boolean reconciled) {
        synchronized (MemoPhone.class) {
            releasing = true;
            android.content.SharedPreferences.Editor edit = state().edit().putBoolean("held", false);
            if (reconciled) edit.putString("reconciliation", "reconciled");
            if (!edit.commit()) {
                state().edit().putBoolean("held", true).putString("reconciliation", "unavailable").commit();
                throw new IllegalStateException();
            }
            releasing = false;
        }
    }
    public boolean ready() {
        synchronized (MemoPhone.class) {
            try {
                int attempt = state().getInt("attempt", 0);
                String result = state().getString("result", null);
                return instance == this && BuddyService.get() == svc && !uncertain
                        && (!state().contains("attempt") ? result == null || MemoRecorder.valid(result)
                        : attempt > 0 && attempt <= BuildInfo.VERSION_CODE && MemoRecorder.valid(result));
            } catch (RuntimeException ignored) { return false; }
        }
    }
    public void consume() {
        synchronized (MemoPhone.class) {
            require(ready());
            uncertain = true;
            require(state().edit().putInt("attempt", BuildInfo.VERSION_CODE).putString("result", "interrupted").commit());
        }
    }
    public void report(String result, boolean spent) {
        synchronized (MemoPhone.class) {
            if (!spent && state().contains("attempt")) return;
            require(MemoRecorder.valid(result));
            if (!state().edit().putString("result", result).commit()) {
                uncertain = true;
                state().edit().putString("result", "interrupted").commit();
                throw new IllegalStateException();
            }
            uncertain = false;
        }
    }
    public void reconciliation(String status) {
        synchronized (MemoPhone.class) {
            require(state().edit().putString("reconciliation", status).commit());
        }
    }

    private static boolean switches(BuddyService svc, Sessions.Session session) {
        return ToolSwitch.on(svc, CHECK, session) && ToolSwitch.on(svc, "device_status", session);
    }

    static boolean offered(android.content.Context context, Sessions.Session session) {
        return context instanceof BuddyService && caller((BuddyService)context, session)
                && ChatHub.get(context).devFor(session.id);
    }

    private static boolean caller(BuddyService svc, Sessions.Session session) {
        return session != null && !Lite.WARM_ID.equals(session.id) && session.outcome == null
                && McpServer.currentCaller(session.id) && BuddyService.get() == svc && svc.controlRevoked() == null
                && MemoRecorder.local(ELIGIBLE, McpServer.CALLER_REMOTE.get() != null, session.running,
                        !session.parent.isEmpty(), session.isolated, Triggers.outsideRun(session.id))
                && switches(svc, session);
    }

    static String check(BuddyService svc, String action, String id) {
        MemoPhone phone = instance;
        if (phone == null || phone.svc != svc) return null;
        synchronized (phone.collector) {
            ChatHub hub = ChatHub.get(svc);
            Sessions.Session session = ToolSwitch.caller(svc);
            if (instance != phone || !caller(svc, session)) return null;
            if (!hub.devFor(session.id)) return "This check requires Linux tools in this chat.";
            if ("request".equals(action)) {
                int run = session.runId;
                String reply = phone.collector.request(session.id, run, () -> {
                    if (phone.policy(session.id, true) != null || !caller(svc, session) || session.runId != run)
                        return false;
                    phone.chat = session.id;
                    phone.requestedByChat = true;
                    return true;
                });
                if (reply.contains("phase=pending")) reply += "\nKeep the ID, finish this run and relay this warning. "
                        + "After this run ends, allow about 90 seconds before asking for the result. The background screen "
                        + "can take about 60 seconds to close and the check has a 30-second budget. A new message in any chat, "
                        + "even a status question, can delay or stop the check. Other activity can delay the start until the request expires.";
                return reply;
            }
            String reply = phone.collector.status(session.id, id, "cancel".equals(action));
            if (!reply.startsWith("request_id=")) return reply;
            synchronized (MemoPhone.class) {
                return reply + "\nheld=" + holding() + " reconciliation="
                        + MemoRecorder.recovery(state().getString("reconciliation", null));
            }
        }
    }

    static void runEnded(Sessions.Session session, boolean handed) {
        MemoPhone phone = instance;
        if (phone != null) phone.collector.runEnded(session.id, session.runId, !handed && session.outcome == null);
    }
    static void controlTaken() {
        MemoPhone phone = instance;
        if (phone != null) phone.collector.controlTaken();
    }

    private String policy(String id, boolean fromChat) {
        ChatHub hub = ChatHub.get(svc);
        Sessions.Session session = id == null ? null : hub.sessions.find(id);
        if (session == null || !Background.on(svc, id)) return "no_chat";
        if (fromChat && (!hub.devFor(id) || !switches(svc, session) || session.isolated)) return "policy";
        if (!session.parent.isEmpty() || Helpers.lookOnly(svc, id) || Triggers.outsideRun(id)
                || "strict".equals(hub.approvalsFor(id)) || !"trust".equals(Guard.mode(svc, APP, null))) return "policy";
        for (String tool : new String[]{"open_app", "read_screen", "tap", "scroll"})
            if (!ToolSwitch.on(svc, tool, session)) return "policy";
        if (Prefs.rulesOn(svc) && Rules.watches(svc, APP)) return "notification_rule";
        if (hub.sessions.find(KEY) != null || Background.hiddenChats().contains(KEY)) return "collision";
        return null;
    }

    String sessionConflict() {
        String id = requestedByChat ? chat : Prefs.glassesChat(svc);
        if (chat != null && !chat.equals(id)) return "no_chat";
        String reason = policy(id, requestedByChat);
        if (reason != null) return reason;
        ChatHub hub = ChatHub.get(svc);
        Sessions.Session session = hub.sessions.find(id);
        if (session == null) return "no_chat";
        if (session.running || session.isolated || hub.runningCount() != 0 || !Background.outsideActive().isEmpty()
                || BuddyService.get() != svc || svc.paused() || svc.controlActive() || svc.controlRevoked() != null
                || CoreMode.holding() || CodexLive.on() || !TakeOver.BUSY.isEmpty() || TakeOver.active(id)
                || Background.startBusy()) return "busy";
        for (String key : Background.hiddenChats()) if (TakeOver.active(key)) return "busy";
        chat = id;
        return null;
    }

    public String conflict() {
        if (Triggers.locked(svc) || !svc.getSystemService(PowerManager.class).isInteractive()) return "locked";
        String reason = sessionConflict();
        if (reason != null) return reason;
        if (svc.bubble() == null || svc.bubble().confirming() || svc.autoPauser().callNow()
                || !present(Display.DEFAULT_DISPLAY)
                || svc.getSystemService(AudioManager.class).getMode() != AudioManager.MODE_NORMAL) return "busy";
        return null;
    }

    boolean manual(boolean local) {
        synchronized (collector) {
            if (!collector.request(local)) return false;
            chat = null;
            requestedByChat = false;
            return true;
        }
    }

    public Notices notices() {
        android.service.notification.StatusBarNotification[] active = NotificationWatcher.active();
        if (active == null) return null;
        Notices result = new Notices();
        for (android.service.notification.StatusBarNotification s : active) {
            if (s == null || s.getPackageName() == null) return null;
            if (!APP.equals(s.getPackageName())) continue;
            Notification n = s.getNotification();
            if (n == null) return null;
            result.add(s.getPackageName(), (n.flags & Notification.FLAG_ONGOING_EVENT) != 0,
                    (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0,
                    Notification.CATEGORY_SERVICE.equals(n.category), n.getChannelId() != null);
        }
        return result;
    }

    public Occupant occupant(int id) {
        require(id > 0);
        SparseArray<List<AccessibilityWindowInfo>> all = svc.getWindowsOnAllDisplays();
        require(all.get(0) != null && !all.get(0).isEmpty());
        List<AccessibilityWindowInfo> windows = all.get(id);
        if (windows == null || windows.isEmpty()) return Occupant.EMPTY;
        if (windows.size() != 1) return Occupant.FOREIGN;
        AccessibilityWindowInfo w = windows.get(0);
        if (w.getDisplayId() != id || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) return Occupant.FOREIGN;
        AccessibilityNodeInfo n = w.getRoot();
        if (n == null) return Occupant.UNREADABLE;
        try {
            return n.getWindowId() == w.getId() && APP.contentEquals(n.getPackageName())
                    ? Occupant.ORIGINAL : Occupant.FOREIGN;
        } finally { n.recycle(); }
    }

    private final class RecorderNode extends MemoRecorder.Raw {
        final AccessibilityNodeInfo node;
        RecorderNode(AccessibilityNodeInfo n) {
            node = n;
            window = n.getWindowId();
            transition = MemoPhone.this.transition;
            pkg = n.getPackageName();
            type = String.valueOf(n.getClassName());
            count = n.getChildCount();
            visible = n.isVisibleToUser();
            enabled = n.isEnabled();
            editable = n.isEditable();
            password = n.isPassword();
            selected = n.isSelected();
            click = n.isClickable() && n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
            longClick = n.isLongClickable();
            scroll = n.isScrollable();
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            left = r.left; top = r.top; right = r.right; bottom = r.bottom;
            if (n.getCollectionInfo() != null) total = n.getCollectionInfo().getRowCount();
            if (n.getCollectionItemInfo() != null) index = n.getCollectionItemInfo().getRowIndex();
        }
        RecorderNode child(int i) { return new RecorderNode(hold(node.getChild(i))); }
        CharSequence text() { return node.getText(); }
        CharSequence description() { return node.getContentDescription(); }
    }

    public MemoRecorder.Raw recorder(int id) {
        display = id;
        AccessibilityNodeInfo root = onlyRoot(id);
        require(root.refresh());
        return new RecorderNode(root);
    }
    private boolean inside(AccessibilityNodeInfo hit, AccessibilityNodeInfo target) {
        AccessibilityNodeInfo current = hit;
        for (int depth=0; current != null && depth<=60; depth++) {
            if (current.equals(target)) return true;
            AccessibilityNodeInfo parent = current.getParent();
            if (parent == null) break;
            current = hold(parent);
        }
        return false;
    }
    public void gesture(MemoRecorder.Node target, MemoRecorder.Move move, Runnable check) {
        RecorderNode r = (RecorderNode)target.raw;
        boolean tap = move == MemoRecorder.Move.TAP;
        AccessibilityNodeInfo root = onlyRoot(display);
        require(root.getWindowId() == r.window && transition == r.transition);
        AccessibilityNodeInfo node = r.node;
        require(node.refresh() && node.isVisibleToUser() && node.isEnabled()
                && APP.contentEquals(node.getPackageName()) && node.getWindowId() == r.window
                && !node.isPassword() && !node.isEditable()
                && node.isLongClickable() == r.longClick && node.isScrollable() == r.scroll
                && node.isSelected() == r.selected && r.type.contentEquals(node.getClassName())
                && (tap ? node.isClickable() && node.getActionList().contains(
                        AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK) : node.isScrollable())
                && target.text.equals(Objects.toString(node.getText(), ""))
                && target.desc.equals(Objects.toString(node.getContentDescription(), "")));
        Rect bounds = new Rect(), area = new Rect();
        node.getBoundsInScreen(bounds);
        root.getBoundsInScreen(area);
        require(bounds.equals(new Rect(r.left, r.top, r.right, r.bottom)) && area.contains(bounds));
        int x = bounds.centerX(), y = bounds.centerY();
        int delta = tap ? 0 : bounds.height() / (move == MemoRecorder.Move.DOWN ? 5 : 10);
        if (!tap) require(delta >= 10);
        if (move == MemoRecorder.Move.SMALL_UP) delta = -delta;
        List<AccessibilityWindowInfo> windows = svc.getWindowsOnAllDisplays().get(display);
        require(windows != null && windows.size() == 1 && windows.get(0).getId() == r.window);
        AccessibilityNodeInfo hit = hold(Guard.nodeAt(windows, x, y + delta));
        require(hit.getWindowId() == r.window && APP.contentEquals(hit.getPackageName()));
        List<float[]> points = new ArrayList<>();
        points.add(new float[]{x, y + delta});
        if (tap) {
            AccessibilityNodeInfo button = Tools.clickableAncestor(hit, false);
            if (button != hit) hold(button);
            require(node.equals(button));
        } else {
            require(inside(hit, node) && inside(hold(Guard.nodeAt(windows, x, y - delta)), node));
            points.add(new float[]{x, y - delta});
        }
        check.run();
        require(Background.gesture(svc, KEY, points, tap ? 60 : 450));
    }

    // A restarted service must wait for the old pass to close the shared display key.
    private static final ScheduledExecutorService WORKER = Executors.newSingleThreadScheduledExecutor();
    private static volatile MemoPhone instance;
    private final BuddyService svc;
    private final MemoCollector collector = new MemoCollector(this, ELIGIBLE);
    private ScheduledFuture<?> future;
    private MediaSessionManager.OnActiveSessionsChangedListener listener;
    private final List<AccessibilityNodeInfo> held = new ArrayList<>();
    private int display;

    private MemoPhone(BuddyService service) { svc = service; }

    static void start(BuddyService svc) {
        if (instance != null) return;
        instance = new MemoPhone(svc);
        instance.collector.start();
    }
    static void unlocked() {
        if (instance != null) instance.collector.unlocked();
    }
    static String summary() {
        MemoPhone phone = instance;
        boolean pending = phone != null && phone.collector.pending();
        synchronized (MemoPhone.class) {
            try {
                android.content.SharedPreferences prefs = state();
                Integer attempt = prefs.contains("attempt") ? prefs.getInt("attempt", 0) : null;
                return MemoRecorder.summary(holding(), pending, attempt, BuildInfo.VERSION_CODE,
                        prefs.getString("result", null), prefs.getString("reconciliation", null));
            } catch (RuntimeException ignored) {
                return "state=unavailable attempt=unavailable\nresult=unavailable\nreconciliation=unavailable";
            }
        }
    }
    static void about(SetupActivity activity, android.widget.LinearLayout list, Runnable render) {
        boolean held = holding();
        if (!ELIGIBLE && !held && !state().contains("reconciliation")) return;
        button(activity, list, render);
        list.addView(Ui.text(activity, summary(), 13, Ui.MUTED));
        if (held) list.addView(Ui.text(activity, "Buddy is waiting for the private screen to clear. Leave it idle and check About again after unlocking. "
                + "If still stuck, save your work and wait until recording and calls have ended. Restart the phone when safe. "
                + "If Background mode hasn’t restarted, use Buddy → Settings → Background mode → Start now. Return here to check recovery.", 14, Ui.MUTED));
    }
    private static void button(SetupActivity activity, android.widget.LinearLayout list, Runnable render) {
        MemoPhone phone = instance;
        if (!ELIGIBLE || phone == null) return;
        int generation = phone.collector.pendingGeneration();
        boolean cancel = generation != 0;
        android.widget.Button button = Ui.forbid(Ui.button(activity,
                cancel ? "Cancel MemoMind check" : "Run one read-only MemoMind check", true));
        button.setEnabled(cancel || !holding() && phone.ready());
        button.setOnClickListener(view -> {
            boolean local = instance == phone && view.isShown() && activity.hasWindowFocus() && activity.getDisplay() != null
                    && activity.getDisplay().getDisplayId() == Display.DEFAULT_DISPLAY && !Triggers.locked(activity);
            if (cancel && local) phone.collector.cancelRequest(generation);
            else if (!cancel) phone.manual(local);
            render.run();
        });
        list.addView(button);
    }
    static void stop() {
        if (instance == null) return;
        instance.collector.stop();
        instance = null;
    }
    public long now() { return SystemClock.elapsedRealtime(); }
    public void schedule(Runnable r, long delay) {
        future = WORKER.schedule(r, delay, TimeUnit.MILLISECONDS);
    }
    public void cancel() {
        if (future != null) future.cancel(false);
    }
    public int version() { return Shell.VERSION; }
    public String metrics() {
        DisplayMetrics m = svc.getResources().getDisplayMetrics();
        return m.widthPixels + "\t" + m.heightPixels + "\t" + m.densityDpi;
    }
    public String launcher() {
        Intent launch = svc.getPackageManager().getLaunchIntentForPackage(APP);
        require(launch != null && Intent.ACTION_MAIN.equals(launch.getAction())
                && launch.hasCategory(Intent.CATEGORY_LAUNCHER));
        ComponentName component = launch.resolveActivity(svc.getPackageManager());
        require(component != null && APP.equals(component.getPackageName()));
        return component.flattenToString();
    }
    public String call(String command) throws Exception { return Background.call(svc, command); }
    public boolean present(int id) {
        Display d = svc.getSystemService(DisplayManager.class).getDisplay(id);
        return d != null && d.getDisplayId() == id;
    }

    private ComponentName watcher() { return new ComponentName(svc, NotificationWatcher.class); }
    private boolean quiet(List<MediaController> sessions) {
        if (sessions == null || !NotificationWatcher.enabled(svc)) return false;
        for (MediaController session : sessions)
            if (session == null || session.getPackageName() == null || APP.equals(session.getPackageName())) return false;
        return true;
    }
    public void listen(Runnable abort) {
        require(NotificationWatcher.enabled(svc));
        listener = sessions -> {
            try { if (quiet(sessions)) return; } catch (RuntimeException ignored) {}
            abort.run();
        };
        svc.getSystemService(MediaSessionManager.class).addOnActiveSessionsChangedListener(
                listener, watcher(), new Handler(Looper.getMainLooper()));
    }
    public boolean quiet() {
        return listener != null && quiet(svc.getSystemService(MediaSessionManager.class).getActiveSessions(watcher()));
    }
    public void unlisten() {
        if (listener != null) svc.getSystemService(MediaSessionManager.class).removeOnActiveSessionsChangedListener(listener);
        listener = null;
    }

    public boolean elsewhere(int target) {
        SparseArray<List<AccessibilityWindowInfo>> windows = svc.getWindowsOnAllDisplays();
        if (windows.get(Display.DEFAULT_DISPLAY) == null || windows.get(Display.DEFAULT_DISPLAY).isEmpty()) return true;
        for (int i = 0; i < windows.size(); i++) {
            if (windows.keyAt(i) == target) continue;
            for (AccessibilityWindowInfo w : windows.valueAt(i)) {
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null) return true;
                try {
                    if (root.getPackageName() == null || APP.contentEquals(root.getPackageName())) return true;
                } finally { root.recycle(); }
            }
        }
        return false;
    }
    private AccessibilityNodeInfo onlyRoot(int id) {
        List<AccessibilityWindowInfo> windows = svc.getWindowsOnAllDisplays().get(id);
        require(id > 0 && windows != null && windows.size() == 1);
        AccessibilityWindowInfo w = windows.get(0);
        require(w.getDisplayId() == id && w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION);
        transition = Build.VERSION.SDK_INT >= 34 ? w.getTransitionTimeMillis() : 0;
        AccessibilityNodeInfo n = hold(w.getRoot());
        require(n.getWindowId() == w.getId() && APP.contentEquals(n.getPackageName()));
        return n;
    }
    private AccessibilityNodeInfo hold(AccessibilityNodeInfo n) {
        require(n != null);
        held.add(n);
        require(held.size() <= MemoRecorder.MAX_NODES + 128);
        return n;
    }
    public void release() {
        for (AccessibilityNodeInfo n : held) n.recycle();
        held.clear();
    }
    public void waitForPage() throws InterruptedException { Thread.sleep(120); }
}
