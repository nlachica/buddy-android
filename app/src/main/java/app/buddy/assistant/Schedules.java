package app.buddy.assistant;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Scheduled tasks: a chat's "Schedule" (Chat options) sends its saved message into the chat at a time of day, on the
 * days picked, as if the user typed it: same agent, same chat options, the same approval cards. An exact alarm when
 * Android allows Buddy one, otherwise an inexact one (a few minutes late at most, usually); set again at boot, after
 * an update and when the clock or time zone changes.
 *
 * At its time the task starts, also with the phone locked: the background browser and Linux tools work without the
 * screen, and a partial wake lock lets the run finish with the screen off. Only when the agent needs the screen while
 * the phone is locked does the run wait (see awaitUnlock): a notification asks the user to unlock (with "Wake the
 * phone for this task" the screen comes on too, see WakeActivity), and after an hour without that the run stops.
 * The task waits for its leader and conflicting phone use. Independent workers can keep going (see admit). A pause,
 * Stop or no internet holds it for up to an hour once free. Missing service or sign-in skips it with a notification.
 * Main thread except for phone tool calls.
 *
 * A schedule can also start on events instead of, or as well as, times (see Events): the charger, Wi-Fi, a Bluetooth
 * device, the first unlock of the day. Those runs take the same way, within a daily cap and 10 minutes apart.
 *
 * The agent can schedule messages to itself too (schedule_message, see agentTool): "check the price again tomorrow at
 * 9". Each is sent once, into its own chat, and runs like a scheduled task; the chat lists them above its composer,
 * where the user can cancel them.
 */
public final class Schedules extends BroadcastReceiver {
    /** A message the agent scheduled for itself in a chat: sent once, at its time. */
    static final class Later {
        final String id;
        final long at;
        String text; // (not final: a job's waiting note takes the next one in, see jobNote)
        /** fork 064: a note from a background job (buddy-wake), not a message the agent scheduled. */
        boolean job;
        /** A plain reminder: at its time the user gets it as a notification, and the agent doesn't run. */
        boolean remind;
        /** The run may end without a notification when there's no news (see ChatHub, QUIET). */
        boolean quiet;

        Later(String id, long at, String text) {
            this.id = id;
            this.at = at;
            this.text = text;
        }

        JSONObject toJson() {
            try {
                // (a job's note has a key of its own: a Buddy without this feature skips the record, instead of sending
                // it as "you scheduled this, do what it says")
                return new JSONObject().put("id", id).put("at", at).put(job ? "jobText" : "text", text).put("remind", remind)
                        .put("quiet", quiet);
            } catch (Exception e) {
                return new JSONObject();
            }
        }

        static Later of(JSONObject o) {
            if (o == null || o.optString("id").isEmpty() || o.optLong("at") <= 0) return null;
            boolean job = o.has("jobText");
            String text = o.optString(job ? "jobText" : "text");
            if (text.trim().isEmpty()) return null;
            Later l = new Later(o.optString("id"), o.optLong("at"), text);
            l.job = job;
            l.remind = o.optBoolean("remind");
            l.quiet = o.optBoolean("quiet");
            return l;
        }
    }

    /** A chat's schedule: when, and what to send. */
    static final class Plan {
        /** Days of the week as bits (1 << (Calendar.DAY_OF_WEEK - 1)), Sunday first. */
        static final int EVERY_DAY = 0x7F, WEEKDAYS = 0x3E;
        /** The times of day it runs, as minutes after midnight (the phone's time), earliest first; at least one. */
        int[] minutes = {9 * 60};
        int days = EVERY_DAY;
        /** The message, sent as the user's own. */
        String text = "";
        /**
         * Wake the phone for this task: when the run needs the screen while the phone sleeps, the screen comes on, and
         * a lock screen without a PIN, pattern or fingerprint goes (see WakeActivity). Off unless the user turns it on.
         */
        boolean wake;
        /** Only tell the user when there's news: the agent can end a run without a notification (see ChatHub, QUIET). */
        boolean quiet;
        /** Paused on the Scheduled page: kept, but doesn't run. */
        boolean paused;
        /** It runs at its times (minutes, days); off for a schedule that only starts on events. */
        boolean timed = true;
        /** The events that start it too (Events.ALL), in no order. */
        final java.util.Set<String> events = new java.util.LinkedHashSet<>();
        /** Wi-Fi connected: only this network's name ("" any); Bluetooth: only this device's address ("" any), its name. */
        String wifi = "", bt = "", btName = "";
        /** Runs from events a day at most. */
        int cap = Events.CAP_DEFAULT;

        Plan copy() {
            Plan p = new Plan();
            p.minutes = minutes.clone();
            p.days = days;
            p.text = text;
            p.wake = wake;
            p.quiet = quiet;
            p.paused = paused;
            p.timed = timed;
            p.events.addAll(events);
            p.wifi = wifi;
            p.bt = bt;
            p.btName = btName;
            p.cap = cap;
            return p;
        }

        /** fork 027: the same message at the same times and events, so a run already waiting for the old plan is still due. */
        boolean sameRun(Plan o) {
            return o != null && text.equals(o.text) && days == o.days && java.util.Arrays.equals(minutes, o.minutes)
                    && timed == o.timed && events.equals(o.events) && wifi.equals(o.wifi) && bt.equals(o.bt) && cap == o.cap;
        }

        JSONObject toJson() {
            try {
                // "minute" (the first time) is what versions before several times read
                return new JSONObject().put("minute", minutes[0]).put("minutes", new org.json.JSONArray(minutes))
                        .put("days", days).put("text", text).put("wake", wake).put("quiet", quiet).put("paused", paused)
                        .put("timed", timed).put("events", new org.json.JSONArray(events)).put("wifi", wifi).put("bt", bt)
                        .put("bt_name", btName).put("cap", cap);
            } catch (Exception e) {
                return new JSONObject();
            }
        }

        static Plan of(JSONObject o) {
            if (o == null || o.optString("text").trim().isEmpty()) return null;
            Plan p = new Plan();
            p.timed = o.optBoolean("timed", true);
            org.json.JSONArray ev = o.optJSONArray("events");
            for (int i = 0; ev != null && i < ev.length(); i++) {
                if (java.util.Arrays.asList(Events.ALL).contains(ev.optString(i))) p.events.add(ev.optString(i));
            }
            if (p.timed && (o.optInt("days") & EVERY_DAY) == 0 || !p.timed && p.events.isEmpty()) return null;
            p.wifi = o.optString("wifi");
            p.bt = o.optString("bt");
            p.btName = o.optString("bt_name", p.bt);
            p.cap = Math.max(Events.CAP_MIN, Math.min(Events.CAP_MAX, o.optInt("cap", Events.CAP_DEFAULT)));
            org.json.JSONArray ms = o.optJSONArray("minutes");
            int[] in = new int[ms == null || ms.length() == 0 ? 1 : ms.length()];
            if (ms == null || ms.length() == 0) in[0] = o.optInt("minute");
            else for (int i = 0; i < in.length; i++) in[i] = ms.optInt(i);
            p.minutes = tidy(in);
            p.days = o.optInt("days") & EVERY_DAY;
            if (p.days == 0) p.days = EVERY_DAY; // (an events-only schedule: what its times would be if switched on)
            p.text = o.optString("text");
            p.wake = o.optBoolean("wake");
            p.quiet = o.optBoolean("quiet");
            p.paused = o.optBoolean("paused");
            return p;
        }

        /** Times in range, earliest first, each once. */
        static int[] tidy(int[] in) {
            java.util.TreeSet<Integer> t = new java.util.TreeSet<>();
            for (int m : in) t.add(Math.max(0, Math.min(24 * 60 - 1, m)));
            int[] out = new int[t.size()];
            int i = 0;
            for (int m : t) out[i++] = m;
            return out;
        }

        boolean on(int dayOfWeek) {
            return (days & (1 << (dayOfWeek - 1))) != 0;
        }

        /** The first time after this moment (wall clock), or 0 with no days picked or no times at all. */
        long next(long after) {
            if (!timed) return 0;
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(after);
            for (int i = 0; i < 8; i++) {
                if (on(c.get(Calendar.DAY_OF_WEEK))) {
                    for (int minute : minutes) { // earliest first
                        c.set(Calendar.HOUR_OF_DAY, minute / 60); // each day again: a clock change can move it
                        c.set(Calendar.MINUTE, minute % 60);
                        c.set(Calendar.SECOND, 0);
                        c.set(Calendar.MILLISECOND, 0);
                        if (c.getTimeInMillis() > after) return c.getTimeInMillis();
                    }
                }
                c.add(Calendar.DAY_OF_YEAR, 1);
            }
            return 0;
        }

        /** The times of day in the user's format ("14:00", "9:00 AM, 2:00 PM"). */
        String time(Context c) {
            StringBuilder b = new StringBuilder();
            for (int minute : minutes) b.append(b.length() > 0 ? ", " : "").append(time(c, minute));
            return b.toString();
        }

        static String time(Context c, int minute) {
            Calendar t = Calendar.getInstance();
            t.set(Calendar.HOUR_OF_DAY, minute / 60);
            t.set(Calendar.MINUTE, minute % 60);
            return android.text.format.DateFormat.getTimeFormat(c).format(t.getTime());
        }

        /** Its times, then its events: "Every day at 14:00 · Charger connected". */
        String summary(Context c) {
            if (events.isEmpty()) return times(c);
            String ev = Events.summary(c, this);
            return timed ? times(c) + " · " + ev : ev;
        }

        /** "Every day at 14:00", "Weekdays at 14:00", "Mon, Thu at 14:00". */
        String times(Context c) {
            if (days == EVERY_DAY) return c.getString(R.string.schedule_summary_daily, time(c));
            if (days == WEEKDAYS) return c.getString(R.string.schedule_summary_weekdays, time(c));
            String[] names = new java.text.DateFormatSymbols(Ui.locale(c)).getShortWeekdays();
            StringBuilder b = new StringBuilder();
            for (int d : week()) if (on(d)) b.append(b.length() > 0 ? ", " : "").append(names[d]);
            return c.getString(R.string.schedule_summary_days, b.toString(), time(c));
        }

        /** For the agent: "every day at 14:00", "when the charger is connected", in English like its instructions. */
        String english() {
            StringBuilder w = new StringBuilder();
            for (String k : Events.ALL) {
                if (events.contains(k)) w.append(w.length() == 0 ? "when " : " or when ").append(Events.english(this, k));
            }
            if (!timed) return w.toString();
            return w.length() == 0 ? englishTimes() : englishTimes() + ", and " + w;
        }

        private String englishTimes() {
            StringBuilder t = new StringBuilder(" at ");
            for (int i = 0; i < minutes.length; i++) {
                t.append(i == 0 ? "" : i == minutes.length - 1 ? " and " : ", ")
                        .append(String.format(java.util.Locale.ROOT, "%02d:%02d", minutes[i] / 60, minutes[i] % 60));
            }
            String at = t.toString();
            if (days == EVERY_DAY) return "every day" + at;
            if (days == WEEKDAYS) return "on weekdays" + at;
            String[] names = new java.text.DateFormatSymbols(java.util.Locale.ENGLISH).getShortWeekdays();
            StringBuilder b = new StringBuilder("on ");
            for (int d = Calendar.SUNDAY; d <= Calendar.SATURDAY; d++) if (on(d)) b.append(b.length() > 3 ? ", " : "").append(names[d]);
            return b + at;
        }
    }

    /** The days of the week in the order of the user's calendar (Calendar.DAY_OF_WEEK values). */
    static int[] week() {
        int first = Calendar.getInstance().getFirstDayOfWeek();
        int[] out = new int[7];
        for (int i = 0; i < 7; i++) out[i] = (first - 1 + i) % 7 + 1;
        return out;
    }

    static final String ACTION_FIRE = "app.buddy.assistant.SCHEDULE";
    private static final String CHANNEL = "schedules", TAG = "schedule";
    /** How long a task waits for Buddy to be free, or a run for the user to unlock, before giving up. */
    private static final long WAIT_MS = 3600_000L, LOOK_MS = 30_000L, UNLOCK_WAIT_MS = 45_000L;
    private static final Handler main = new Handler(Looper.getMainLooper());
    /** Tasks whose time came while Buddy was busy: chat id → when they're given up (elapsedRealtime). Main thread. */
    private static final Map<String, Long> waiting = new LinkedHashMap<>();
    /** Of those, the ones an event started: chat id → the event, for the agent ("the charger is connected"). */
    private static final Map<String, String> because = new java.util.HashMap<>();
    /** A fresh identity for each dispatch, until cancellation or its helper exit (main thread). */
    static final class Claim {
        final Later later;

        Claim(Later later) {
            this.later = later;
        }
    }

    private static final Map<String, Claim> claims = new java.util.HashMap<>();

    /** Chats in a scheduled task's run (the phone tools look them up from their own threads). */
    private static final Set<String> running = ConcurrentHashMap.newKeySet();
    /** Unlike wake ownership, an unlock request never spans leader turns. */
    private static final class Screen {
        final int run;
        volatile long until;
        boolean timedOut;

        Screen(Sessions.Session s) {
            run = s.runId;
        }
    }

    private static final Map<String, Screen> screens = new ConcurrentHashMap<>();
    private static PowerManager.WakeLock wake;
    private static Context app;
    private static boolean pumping;

    @Override
    public void onReceive(Context c, Intent i) {
        if (!ACTION_FIRE.equals(i.getAction())) return;
        if (i.getBooleanExtra("auto", false)) ChatHub.get(c.getApplicationContext()).autoWake(i.getStringExtra("id"));
        else if (i.hasExtra("later")) fireLater(c.getApplicationContext(), i.getStringExtra("id"), i.getStringExtra("later"));
        else fire(c.getApplicationContext(), i.getStringExtra("id"), i.getLongExtra("at", 0));
    }

    /** Boot, an update of Buddy, a clock or time zone change, exact alarms allowed: every chat's alarm is set again. */
    public static final class Boot extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            sync(c.getApplicationContext());
        }
    }

    // ---------------------------------------------------------------- alarms

    /** Sets every scheduled chat's next alarm (main thread). */
    static void sync(Context c) {
        for (Sessions.Session s : new ArrayList<>(ChatHub.get(c).sessions.all)) {
            if (s.schedule != null) set(c, s);
            for (Later l : s.later) setLater(c, s, l); // one whose time passed while the phone was off comes at once
            if (s.autoWaitAt > 0) Auto.arm(c, s); // a chat set to Auto that waits for a free agent
        }
    }

    /** Sets the chat's next alarm, or cancels it when the chat has no schedule. */
    static void set(Context c, Sessions.Session s) {
        set(c, s, System.currentTimeMillis());
    }

    private static void set(Context c, Sessions.Session s, long after) {
        long at = s.schedule == null || s.schedule.paused ? 0 : s.schedule.next(after);
        if (at == 0 && s.schedule != null && !s.schedule.paused) {
            // no time of its own (a plan of events only): no alarm, but a run an event started still waits its turn
            c.getSystemService(AlarmManager.class).cancel(alarm(c, s.id, 0));
            return;
        }
        if (at == 0) {
            cancel(c, s.id);
            return;
        }
        setAlarm(c, at, alarm(c, s.id, at));
    }

    static void setAlarm(Context c, long at, PendingIntent pi) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (exact(c)) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
                return;
            } catch (SecurityException ignored) { // taken back meanwhile: the inexact one below
            }
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }

    /** The chat's alarm goes (its schedule was removed, or the chat deleted), and whatever of it waited. */
    static void cancel(Context c, String id) {
        c.getSystemService(AlarmManager.class).cancel(alarm(c, id, 0));
        waiting.remove(id);
        because.remove(id);
        keep(c, id);
        clearNotice(c, id);
    }

    /** A chat goes: its schedule's alarm, and those of the messages its agent scheduled. */
    static void cancelAll(Context c, Sessions.Session s) {
        cancel(c, s.id);
        for (Later l : s.later) cancelLater(c, s, l);
        claims.keySet().removeIf(key -> key.startsWith(s.id + "/"));
        Auto.cancel(c, s.id);
    }

    private static void setLater(Context c, Sessions.Session s, Later l) {
        setAlarm(c, l.at, laterAlarm(c, s.id, l.id));
    }

    private static void cancelLater(Context c, Sessions.Session s, Later l) {
        c.getSystemService(AlarmManager.class).cancel(laterAlarm(c, s.id, l.id));
        waiting.remove(s.id + "/" + l.id);
    }

    private static PendingIntent laterAlarm(Context c, String chat, String later) {
        Intent i = new Intent(c, Schedules.class).setAction(ACTION_FIRE).setData(Uri.parse("buddy-later:" + chat + "/" + later))
                .putExtra("id", chat).putExtra("later", later);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** The user cancels one of the agent's scheduled messages (main thread). */
    static void cancelLater(Context c, Sessions.Session s, String id) {
        if (cancelClaim(s, id)) {
            android.widget.Toast.makeText(c, "Already dispatching. Cancelled any retry.", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        for (Later l : new ArrayList<>(s.later)) {
            if (!l.id.equals(id)) continue;
            cancelLater(c, s, l);
            s.later.remove(l);
            ChatHub.get(c).sessions.save(s);
            ChatHub.get(c).changed();
        }
    }

    private static PendingIntent alarm(Context c, String id, long at) {
        // one alarm per chat: told apart by its data, which the extras don't do
        Intent i = new Intent(c, Schedules.class).setAction(ACTION_FIRE).setData(Uri.parse("buddy-schedule:" + id))
                .putExtra("id", id).putExtra("at", at);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** May Buddy set exact alarms? (Android 12+ asks the user; without, the alarm may come a few minutes late.) */
    static boolean exact(Context c) {
        return android.os.Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    /** A moment as the user reads it: weekday and time ("Tue 14:00"). */
    static String when(Context c, long at) {
        return android.text.format.DateUtils.formatDateTime(c, at, android.text.format.DateUtils.FORMAT_SHOW_WEEKDAY
                | android.text.format.DateUtils.FORMAT_ABBREV_WEEKDAY | android.text.format.DateUtils.FORMAT_SHOW_TIME);
    }

    // ------------------------------------------------------------------- runs

    /** A chat's time came: its next alarm is set at once, then the task starts, or waits until Buddy is free. */
    private static void fire(Context c, String id, long at) {
        Sessions.Session s = ChatHub.get(c).sessions.find(id);
        if (s == null || s.schedule == null || s.schedule.paused) { // stale alarm
            c.getSystemService(AlarmManager.class).cancel(alarm(c, String.valueOf(id), 0));
            return;
        }
        set(c, s, Math.max(System.currentTimeMillis(), at)); // never this same time again
        // an earlier time of this chat may still wait (several times a day): one run does for both, and it gets
        // this time's full hour before it is given up
        waiting.put(id, SystemClock.elapsedRealtime() + WAIT_MS);
        keep(c, id);
        listen(c);
        pump();
    }

    /** The Scheduled page's Run now: the chat's task starts as at its time (or waits, as it would then). */
    static void runNow(Context c, Sessions.Session s) {
        if (s.schedule == null || waiting.containsKey(s.id)) return;
        app = c.getApplicationContext();
        waiting.put(s.id, SystemClock.elapsedRealtime() + WAIT_MS);
        keep(c, s.id);
        listen(c);
        pump();
    }

    /**
     * An event this chat's schedule waits for happened (see Events; main thread): its run starts, or waits as a
     * scheduled one does. Not past the chat's cap for today, nor within 10 minutes of the last event that came for it.
     */
    static boolean fireEvent(Context c, Sessions.Session s, String english) {
        if (s.schedule == null || s.schedule.paused || waiting.containsKey(s.id)) return false;
        if (!Events.allowed(c, s)) return false;
        Events.tried(c, s.id);
        because.put(s.id, english);
        waiting.put(s.id, SystemClock.elapsedRealtime() + WAIT_MS);
        keep(c, s.id);
        listen(c);
        pump();
        return true; // (taken: it runs, or waits its turn)
    }

    /** Pause or resume a chat's schedule. */
    static void setPaused(Context c, Sessions.Session s, boolean paused) {
        if (s.schedule == null) return;
        s.schedule.paused = paused;
        ChatHub.get(c).sessions.save(s);
        set(c, s);
        ChatHub.get(c).changed();
    }

    /** A message the agent scheduled came due: it starts, or waits as a task does (keyed "chat/message"). */
    private static void fireLater(Context c, String chat, String id) {
        Sessions.Session s = ChatHub.get(c).sessions.find(chat);
        Later l = s == null ? null : later(s, id);
        if (l == null) return; // cancelled or deleted meanwhile
        if (l.remind) { // a plain reminder: the user gets it, the agent doesn't run
            ChatHub hub = ChatHub.get(c);
            s.later.remove(l);
            hub.sessions.save(s);
            hub.note(s, Bubble.Kind.STEP, c.getString(R.string.schedule_reminder_line, l.text));
            notice(c, s, c.getString(R.string.schedule_reminder_title), l.text);
            return;
        }
        waiting.put(chat + "/" + id, SystemClock.elapsedRealtime() + WAIT_MS);
        listen(c);
        pump();
    }

    private static Later later(Sessions.Session s, String id) {
        for (Later l : s.later) if (l.id.equals(id)) return l;
        return null;
    }

    /** A phone operation or the short carry reservation ended. Let posted follow-ups go first. */
    static void recheck() {
        main.post(() -> {
            if (!waiting.isEmpty()) main.post(lookLater);
        });
    }

    private static final Runnable look = Schedules::pump;
    private static final Runnable lookLater = () -> main.post(look);

    /** Starts what waits, skips what can't run, gives up on what waited too long. */
    private static void pump() {
        if (pumping || app == null) return;
        pumping = true;
        try {
            ChatHub hub = ChatHub.get(app);
            long now = SystemClock.elapsedRealtime();
            for (String key : new ArrayList<>(waiting.keySet())) {
                Long until = waiting.get(key);
                int slash = key.indexOf('/');
                Sessions.Session s = hub.sessions.find(slash < 0 ? key : key.substring(0, slash));
                Later l = s == null || slash < 0 ? null : later(s, key.substring(slash + 1));
                if (until == null || s == null || (slash < 0 ? s.schedule == null : l == null)) {
                    waiting.remove(key);
                    because.remove(key);
                    keep(app, key);
                    continue;
                }
                BuddyService svc = BuddyService.get();
                String skip = svc == null ? app.getString(R.string.rules_log_no_service) // its server is how the agent works
                        : !SetupState.signedIn(app, s.backend) ? app.getString(R.string.rules_log_not_signed_in, s.brainName())
                        : null;
                Admission admission = Admission.WAIT;
                if (skip == null) {
                    boolean revoked = svc.controlRevoked() != null;
                    java.util.function.Predicate<Sessions.Session> live = h -> Helper.live(app, h.id);
                    Team.Carry carry = Team.carryState(hub.sessions.all, s, Team.carryOutcome(s), revoked, null, live);
                    admission = admit(hub.sessions.all, s, now, live, carry,
                            Team.phoneBusy(s) || Team.manual(hub.sessions.all, s));
                    if (admission == Admission.CARRY_FIRST) Team.carryOnSoon(hub, s);
                    Due d = due(waiting, key, admission.waits(), svc.paused(), revoked, online(), now);
                    if (d == Due.WAIT) continue;
                    if (d == Due.GIVE_UP) skip = app.getString(R.string.schedule_skip_busy);
                }
                waiting.remove(key);
                String event = because.remove(key);
                keep(app, key);
                Claim claim = null;
                if (l != null) {
                    if (skip == null) {
                        claim = claimLater(s, l);
                        if (claim == null) continue;
                    } else s.later.remove(l);
                    hub.sessions.save(s);
                }
                if (skip != null) notice(app, s, app.getString(R.string.schedule_skipped_title, s.label()), skip);
                else start(s, claim, event, admission == Admission.ISOLATED);
                // after start has claimed the chat: a listener may start a run of its own at once (a bound rule's)
                if (l != null) hub.changed();
            }
            main.removeCallbacks(look);
            if (!waiting.isEmpty()) main.postDelayed(look, LOOK_MS);
        } finally {
            pumping = false;
        }
    }

    enum Admission {
        WAIT, CARRY_FIRST, ISOLATED, NORMAL;

        boolean waits() {
            return this == WAIT || this == CARRY_FIRST;
        }
    }

    /** Only a free leader can start. An unrelated schedule must leave unfinished team work alone. */
    static Admission admit(List<Sessions.Session> chats, Sessions.Session s, long now,
                           java.util.function.Predicate<Sessions.Session> live, Team.Carry carry, boolean phoneBusy) {
        if (s.running || s.followUpPosted || s.carrySoonUntil > now || phoneBusy || live.test(s)) return Admission.WAIT;
        if (carry == Team.Carry.READY) return Admission.CARRY_FIRST;
        if (s.carryScheduled || carry == Team.Carry.WAITING) return Admission.ISOLATED;
        if (s.team != null) {
            for (Sessions.Session h : chats) {
                if (s.id.equals(h.parent) && !h.member.isEmpty() && (h.running || h.interrupted && live.test(h)))
                    return Admission.ISOLATED;
            }
        }
        return Admission.NORMAL;
    }

    /** fork 027: what one look at a due task does (see due). */
    enum Due { START, WAIT, GIVE_UP }

    /**
     * fork 027: while this leader, its continuation or conflicting phone use holds a due task, it waits however
     * long and its hour starts again. A pause, Stop's minute or no internet make it wait an hour at most, then
     * it is given up. Other chats at work (and cards waiting for the user) don't hold it up: they did, and on pipeline
     * days the morning's tasks were dropped. START and GIVE_UP take the key out of waiting.
     */
    static Due due(Map<String, Long> waiting, String key, boolean own, boolean paused, boolean stopped, boolean online,
                   long now) {
        if (own) {
            waiting.put(key, now + WAIT_MS);
            return Due.WAIT;
        }
        boolean held = paused || stopped || !online;
        Long until = waiting.get(key);
        if (held && until != null && now < until) return Due.WAIT;
        waiting.remove(key);
        return held ? Due.GIVE_UP : Due.START;
    }

    /**
     * fork 027: the stored entries of waiting Schedules once id's key in waiting changed: "id" (a timed run) or
     * "id|event" (started by an event, which the run's prompt names). Per chat, not the whole map: a boot-time cancel
     * of another chat's schedule, before restore, must leave a stored run alone.
     */
    static Set<String> kept(Set<String> stored, Map<String, Long> waiting, Map<String, String> because, String id) {
        Set<String> out = new HashSet<>();
        for (String e : stored) if (!e.equals(id) && !e.startsWith(id + "|")) out.add(e);
        if (waiting.containsKey(id)) out.add(because.containsKey(id) ? id + "|" + because.get(id) : id);
        return out;
    }

    /** fork 027: Buddy started again: the Schedules stored as waiting wait again, with their hour and their event (see keep). */
    static void restore(Map<String, Long> waiting, Map<String, String> because, Set<String> held, long now) {
        for (String e : held) {
            int bar = e.indexOf('|');
            String id = bar < 0 ? e : e.substring(0, bar);
            waiting.putIfAbsent(id, now + WAIT_MS);
            if (bar >= 0) because.putIfAbsent(id, e.substring(bar + 1));
        }
    }

    /** fork 027: a Schedule's wait survives a restart of Buddy; an agent's own message does, in its chat's later. */
    private static void keep(Context c, String id) {
        if (id.indexOf('/') >= 0) return;
        Set<String> stored = Prefs.heldSchedules(c), now = kept(stored, waiting, because, id);
        if (!now.equals(stored)) Prefs.setHeldSchedules(c, now);
    }

    /**
     * fork 027: the key to wait under again after the helper refused a scheduled run (BUSY: an earlier run of this
     * chat, from before Buddy restarted, is still going), or null if that run is no longer wanted. l: the agent's own
     * message that was sent, or null for the Schedule, then plan is the copy sent: still wanted if the chat's Schedule is
     * there, not paused and unchanged in what it sends (an edit or a pause ended its wait).
     */
    static String retryKey(Sessions.Session s, Later l, Plan plan) {
        if (l != null) return s.id + "/" + l.id;
        return s.schedule != null && !s.schedule.paused && s.schedule.sameRun(plan) ? s.id : null;
    }

    static Claim claimLater(Sessions.Session s, Later l) {
        String key = s.id + "/" + l.id;
        if (claims.containsKey(key) || !s.later.remove(l)) return null;
        Claim claim = new Claim(l);
        claims.put(key, claim);
        return claim;
    }

    static boolean cancelClaim(Sessions.Session s, String id) {
        return claims.remove(s.id + "/" + id) != null;
    }

    /** Only a refused attempt that still owns this key may put its message back. */
    static boolean finishClaim(Sessions.Session s, Claim claim, boolean retry) {
        Later l = claim.later;
        if (!claims.remove(s.id + "/" + l.id, claim) || !retry) return false;
        insertLater(s, l);
        return true;
    }

    private static void insertLater(Sessions.Session s, Later l) {
        int i = 0;
        while (i < s.later.size() && s.later.get(i).at <= l.at) i++;
        s.later.add(i, l);
    }

    /**
     * fork 027: the helper refused the run sent for (s, l, plan) (see retryKey): it waits again and starts once the
     * earlier run ends. event: what started it, put back, and its count for today given back (it counts when it starts).
     */
    private static void busy(Sessions.Session s, Later l, Plan plan, String event) {
        ChatHub hub = ChatHub.get(app);
        String key = refused(app, s, l, plan, event, hub.sessions.find(s.id) == s, waiting, because,
                SystemClock.elapsedRealtime());
        if (key == null) return;
        if (l != null) { // taken out of its chat's later when sent
            hub.sessions.save(s);
        }
        keep(app, key);
        main.post(look);
    }

    /**
     * fork 027: what a refused run leaves behind: today's count given back, and (there: its chat still exists), if the
     * run is still wanted (see retryKey), it waits again with its event. Its key in waiting, or null.
     */
    static String refused(Context c, Sessions.Session s, Later l, Plan plan, String event, boolean there,
                          Map<String, Long> waiting, Map<String, String> because, long now) {
        if (event != null) Events.undo(c, s.id);
        String key = retryKey(s, l, plan);
        if (key == null || !there) return null; // changed or deleted meanwhile
        if (event != null) because.put(key, event);
        waiting.put(key, now + WAIT_MS);
        return key;
    }

    /** fork 027: editing a chat's Schedule ends the run of the old one that waits (before the new one is armed). */
    static void supersede(Context c, String id) {
        waiting.remove(id);
        because.remove(id);
        keep(c, id);
    }

    /**
     * Another chat at work (they'd share the screen), a pause, Stop's minute, a card waiting for the user or no
     * internet: the task waits, as notification rules' runs do.
     */
    static boolean busy(ChatHub hub, BuddyService svc) {
        return hub.runningCount() > 0 || Team.aboutToCarryOn(hub) || svc.paused() || (svc.bubble() != null && svc.bubble().confirming())
                || svc.controlRevoked() != null || !online();
    }

    /** event: what started it, when an event did (for the agent: "the charger is connected"), else null. */
    private static void start(Sessions.Session s, Claim claim, String event, boolean isolated) {
        Later l = claim == null ? null : claim.later;
        String text = l != null ? l.text : s.schedule.text;
        boolean locked = Triggers.locked(app);
        boolean job = l != null && l.job; // fork 064: outside text, marked and fenced
        String fence = job ? Untrusted.code() : null;
        StringBuilder prompt = new StringBuilder(job ? JobWake.head(fence) : l != null
                ? "[BUDDY_SCHEDULED] Earlier in this chat you scheduled the message below for " + english(l.at)
                + " (schedule_message), and Buddy sent it now: the user may not be watching. Do what it says; approval "
                + "cards still wait for them.\n"
                : event != null ? "[BUDDY_SCHEDULED] The user set this chat to send the message below when " + event
                + ", and that just happened, so Buddy sent it now on its own: they may not be watching. Do it as if they "
                + "had just typed it; approval cards still wait for them.\n"
                : "[BUDDY_SCHEDULED] The user set this chat to send the message below " + s.schedule.english()
                + ", and Buddy sent it now on its own: they may not be watching. Do it as if they had just typed it; "
                + "approval cards still wait for them.\n");
        if (locked && Background.on(app, s.id)) {
            // this chat works on a screen of its own: the lock doesn't stop its phone tools (issue #35: told
            // otherwise, the agent gave up without trying)
            prompt.append("The phone is locked right now, but this chat works in the background, on a screen of its ")
                    .append("own: the phone tools work there as usual. Only an approval or a question waits for the user.\n");
        } else if (locked) {
            prompt.append("The phone is locked right now. The background browser and Linux tools work as usual; a ")
                    .append("phone tool that needs the screen asks the user to unlock and waits for them, so use the ")
                    .append("screen only when the task needs it.\n");
        }
        boolean quiet = l != null ? l.quiet : s.schedule.quiet;
        if (quiet) {
            prompt.append("Only tell the user when there's news: if this run finds nothing they need to hear about ")
                    .append("(nothing new or changed, nothing they must do), end your last reply with the line ")
                    .append(ChatHub.QUIET).append(", and Buddy won't notify them. Leave it out whenever there's news, ")
                    .append("a problem, or something for them to do.\n");
        }
        prompt.append('\n').append(job ? JobWake.body(fence, text) : text);
        Plan sent = l == null ? s.schedule.copy() : null;
        String line = shown(l, text, job ? app.getString(R.string.job_wake_shown) : null);
        String err = ChatHub.get(app).sendScheduled(s, line, prompt.toString(), isolated, code -> {
            boolean retry = code == Helper.BUSY;
            if (claim != null && !finishClaim(s, claim, retry && ChatHub.get(app).sessions.find(s.id) == s)) return;
            if (retry) busy(s, l, sent, event);
        });
        if (err != null) {
            if (claim != null) finishClaim(s, claim, false);
            notice(app, s, app.getString(R.string.schedule_skipped_title, s.label()), err);
            return;
        }
        s.quietRun = quiet;
        if (event != null) Events.ran(app, s.id); // counts toward the chat's cap for today
        clearNotice(app, s.id);
        carriedOn(app, s);
    }

    /** Is there a network to reach the agent's model? */
    static boolean online() {
        try {
            ConnectivityManager cm = app.getSystemService(ConnectivityManager.class);
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return true;
        }
    }

    /** Runs that ended let the wake lock go, and maybe a waiting task start. */
    private static final ChatHub.Listener hubListener = new ChatHub.Listener() {
        @Override
        public void onChatsChanged() {
            if (!running.isEmpty()) {
                ChatHub hub = ChatHub.get(app);
                for (String id : new ArrayList<>(running)) {
                    Sessions.Session s = hub.sessions.find(id);
                    // (or its leader's turn is over and its team isn't done: the run goes on, see Team.carryOn)
                    if (s != null && ((s.running && s.scheduledRun) || s.carryScheduled)) continue;
                    running.remove(id);
                    Screen screen = screens.remove(id);
                    if (screen != null && screen.until != 0 && !screen.timedOut) clearNotice(app, id);
                }
                if (running.isEmpty()) {
                    releaseWake();
                    WakeActivity.close();
                }
            }
            // fork 027: after the other listeners saw this run end (the watch's, a notification rule's), not before:
            // else a waiting task starts in the chat while they still count it as the old run's. Two posts, so
            // after the end check the watch posts in this same notification, whichever listener came first
            if (!waiting.isEmpty()) {
                main.removeCallbacks(lookLater);
                main.post(lookLater);
            }
        }

        @Override
        public void onMessage(Sessions.Session ses, Sessions.Msg msg) {
        }
    };

    private static void listen(Context c) {
        if (app != null) return;
        app = c.getApplicationContext();
        ChatHub.get(app).addListener(hubListener);
    }

    /** The service started (after boot, an update, or being switched on): alarms are set again (main thread). */
    static void serviceStarted(Context c) {
        listen(c);
        restore(waiting, because, Prefs.heldSchedules(c), SystemClock.elapsedRealtime()); // fork 027
        sync(c);
        pump();
    }

    // --------------------------------------------------- the screen while locked

    /**
     * A phone tool that needs the screen was called while the phone is locked (a phone tool's thread). In a scheduled
     * task's run, the user is asked to unlock with a notification and the tool waits a little for that: null once
     * they have (the tool goes on), otherwise what the agent is told. Null too outside such runs, where the tools say
     * the phone is locked as before.
     */
    static String awaitUnlock(Context c, String chat, String tool) throws InterruptedException {
        Screen screen = chat == null ? null : screens.get(chat);
        if (screen == null || !Triggers.locked(c)) return null;
        long now = SystemClock.elapsedRealtime(), until;
        boolean first;
        synchronized (screen) {
            first = screen.until == 0;
            if (first) screen.until = now + WAIT_MS;
            until = screen.until;
        }
        if (first) {
            final long end = System.currentTimeMillis() + WAIT_MS;
            main.post(() -> {
                Sessions.Session s = ChatHub.get(c).sessions.find(chat);
                if (s != null && s.runId == screen.run && screens.get(chat) == screen && screen.until == until) {
                    if (s.schedule != null && s.schedule.wake) wakeScreen(c);
                    notice(c, s, c.getString(R.string.schedule_screen_title),
                            c.getString(R.string.schedule_screen_text, s.label(), android.text.format.DateFormat.getTimeFormat(c)
                                    .format(new java.util.Date(end))));
                }
            });
        }
        long stop = Math.min(until, now + UNLOCK_WAIT_MS);
        while (Triggers.locked(c) && SystemClock.elapsedRealtime() < stop) {
            if (screens.get(chat) != screen) return "STOPPED: this scheduled turn ended.";
            Thread.sleep(1000);
            main.post(() -> {
                if (screens.get(chat) == screen) ChatHub.get(c).onToolActivity();
            }); // waiting for the user isn't the agent hanging
        }
        if (screens.get(chat) != screen) return "STOPPED: this scheduled turn ended.";
        if (!Triggers.locked(c)) {
            main.post(() -> {
                if (screens.get(chat) != screen || screen.until != until) return;
                screen.until = 0;
                clearNotice(c, chat);
                WakeActivity.close(); // still over the screen the agent is about to use
            });
            return null;
        }
        if (SystemClock.elapsedRealtime() < until) {
            return "LOCKED: this is a scheduled task and the phone is locked, so the screen can't be used. Buddy asked "
                    + "the user to unlock it. Nothing was done. Call " + tool + " again to keep waiting for them, or "
                    + "finish what you can without the screen.";
        }
        main.post(() -> { // an hour without the user: the run stops, and says so once
            Sessions.Session s = ChatHub.get(c).sessions.find(chat);
            if (s == null || !s.running || s.runId != screen.run || screens.get(chat) != screen
                    || screen.until != until || screen.timedOut) return;
            screen.timedOut = true;
            if (s.isolated) ChatHub.get(c).stopLeader(s);
            else ChatHub.get(c).stop(s);
            notice(c, s, c.getString(R.string.schedule_stopped_title, s.label()), c.getString(R.string.schedule_skip_screen));
        });
        return "STOPPED: the phone stayed locked for an hour, so this scheduled task is stopped. Don't call any more tools.";
    }

    // ---------------------------------------------------------- notifications

    /** One notification per chat, opening it: waiting for the screen, skipped or stopped. */
    private static void notice(Context c, Sessions.Session s, String title, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, c.getString(R.string.schedule_channel),
                NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(c, s.id.hashCode(), new Intent(c, ChatActivity.class)
                        .putExtra("id", s.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(TAG, s.id.hashCode(), n);
        } catch (SecurityException ignored) { // notifications off
        }
    }

    private static void clearNotice(Context c, String id) {
        c.getSystemService(NotificationManager.class).cancel(TAG, id.hashCode());
    }

    // ------------------------------------------------ the agent's own messages

    private static final int MAX_LATER = 10;
    private static final long MAX_AHEAD_MS = 30 * 24 * 3600_000L;
    /** fork 064: the most a chat's waiting job note holds. */
    private static final int MAX_JOB_NOTES = 4000;

    /** What the chat shows for a run: never a job's note (Smart review takes the chat's line as what the user asked). */
    static String shown(Later l, String text, String jobLine) {
        return l != null && l.job ? jobLine : text;
    }

    /**
     * fork 064: a job's note waits in the chat, due at once. One that already waits takes it on a new line, so jobs that
     * ended during one turn make one run. Null: too much waits already.
     */
    static Later jobNote(Sessions.Session s, String text, long now) {
        Later waits = null;
        for (Later l : s.later) {
            if (!l.job) continue;
            waits = l;
            break;
        }
        // (the whole note: two lines can join into a marker, and taking one apart makes the text longer)
        String all = Untrusted.defuse(waits == null ? text : waits.text + "\n" + text);
        if (all.length() > MAX_JOB_NOTES) return null;
        if (waits != null) {
            waits.text = all;
            return waits;
        }
        Later l = new Later(java.util.UUID.randomUUID().toString().substring(0, 6), now, all);
        l.job = l.quiet = true;
        insertLater(s, l);
        return l;
    }

    /** fork 064: POST /wake's note goes into its chat (from the server's thread): null once it waits there, or why not. */
    static String jobWake(Context c, String chat, String text) {
        java.util.concurrent.FutureTask<String> t = new java.util.concurrent.FutureTask<>(() -> {
            ChatHub hub = ChatHub.get(c);
            Sessions.Session s = hub.sessions.find(chat);
            if (s == null) return "This chat is gone.";
            if (!s.parent.isEmpty()) return "Only a main chat can be woken by a job: tell your leader instead.";
            Later l = jobNote(s, text, System.currentTimeMillis());
            if (l == null) return "Too many job notes are waiting in this chat.";
            listen(c);
            hub.sessions.save(s);
            hub.changed();
            fireLater(c, chat, l.id); // waits while the chat is busy, as a scheduled message does
            return null;
        });
        main.post(t);
        try {
            return t.get();
        } catch (Exception e) {
            android.util.Log.w("BuddyWake", e);
            return "Buddy couldn't queue it.";
        }
    }


    /**
     * schedule_message, list_scheduled and cancel_scheduled, from a phone tool's thread: what the agent is told. The
     * chat's list changes on the main thread.
     */
    static String agentTool(Context c, String chat, String name, JSONObject a) throws Exception {
        if (chat == null) return "Only in Buddy's own chats.";
        if (Triggers.outsideRun(chat)) return "Not available in a notification rule's run.";
        java.util.concurrent.FutureTask<String> t = new java.util.concurrent.FutureTask<>(() -> {
            Sessions.Session s = ChatHub.get(c).sessions.find(chat);
            if (s == null) return "This chat is gone.";
            listen(c);
            switch (name) {
                case "schedule_message": return scheduleMessage(c, s, a);
                case "cancel_scheduled": {
                    if (cancelClaim(s, a.optString("id"))) return "Already dispatching. Cancelled any retry, not the action.";
                    Later l = later(s, a.optString("id"));
                    if (l == null) return "No scheduled message " + a.optString("id") + " in this chat. " + list(s);
                    cancelLater(c, s, l.id);
                    return "Cancelled " + l.id + ".";
                }
                default: return list(s);
            }
        });
        main.post(t);
        return t.get();
    }

    private static String scheduleMessage(Context c, Sessions.Session s, JSONObject a) {
        String text = a.optString("message").trim();
        if (text.isEmpty()) return "Give the message to send.";
        long now = System.currentTimeMillis(), at;
        String when = a.optString("at").trim();
        if (a.has("in_minutes")) {
            at = now + Math.max(1, a.optLong("in_minutes")) * 60_000L;
        } else if (!when.isEmpty()) {
            at = parse(when, now);
            if (at <= 0) return "Couldn't read at=\"" + when + "\": use \"2026-10-28 09:00\" or \"09:00\" (the phone's time).";
        } else {
            return "Give in_minutes or at.";
        }
        if (at <= now) return "That time has passed: it's " + english(now) + " now.";
        if (at - now > MAX_AHEAD_MS) return "At most 30 days ahead.";
        if (s.later.size() >= MAX_LATER) return "This chat has " + MAX_LATER + " scheduled messages already. " + list(s);
        Later l = new Later(java.util.UUID.randomUUID().toString().substring(0, 6), at, text);
        l.remind = a.optBoolean("remind");
        l.quiet = a.optBoolean("quiet");
        insertLater(s, l);
        ChatHub.get(c).sessions.save(s);
        setLater(c, s, l);
        ChatHub.get(c).changed();
        return "Scheduled " + l.id + " for " + english(at) + (l.remind ? ". It's a reminder: Buddy shows it to the user "
                + "then as a notification, without running you." : ". Buddy sends it into this chat then, as a new message "
                + "to you, also with the phone locked; the user sees it above the chat and can cancel it.")
                + (exact(c) ? "" : " Android allows Buddy no exact alarms, so it may come a few minutes late.");
    }

    static String list(Sessions.Session s) {
        if (s.later.isEmpty()) return "No scheduled messages in this chat.";
        StringBuilder b = new StringBuilder("Scheduled in this chat:");
        for (Later l : s.later) { // (a job's note is outside text: never listed as a message the agent scheduled)
            b.append("\n").append(l.id).append(": ").append(english(l.at)).append(": ").append(l.job
                    ? "(a note from a background job, not a message you scheduled: Buddy passes it on when the chat is free)"
                    : l.text);
        }
        return b.toString();
    }

    /** "2026-10-28 09:00", "2026-10-28T09:00" or "09:00" (the next one), the phone's time; 0 if unreadable. */
    private static long parse(String s, long now) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?:(\\d{4})-(\\d{1,2})-(\\d{1,2})[ T])?(\\d{1,2}):(\\d{2})(?::\\d{2})?").matcher(s);
        if (!m.matches()) return 0;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.setLenient(false);
        try {
            if (m.group(1) != null) c.set(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)) - 1, Integer.parseInt(m.group(3)));
            c.set(Calendar.HOUR_OF_DAY, Integer.parseInt(m.group(4)));
            c.set(Calendar.MINUTE, Integer.parseInt(m.group(5)));
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            if (m.group(1) == null && c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_YEAR, 1);
            return c.getTimeInMillis();
        } catch (Exception e) {
            return 0;
        }
    }

    /** For the agent: "Tue 2026-10-28 09:00", the phone's time. */
    static String english(long at) {
        return new java.text.SimpleDateFormat("EEE yyyy-MM-dd HH:mm", java.util.Locale.ENGLISH).format(new java.util.Date(at));
    }

    // ---------------------------------------------------------------- helpers

    /**
     * Turns the screen on for a run that needs it (WakeActivity). Buddy's accessibility service lets it start an
     * activity from the background; it never unlocks a PIN, pattern or fingerprint itself.
     */
    private static void wakeScreen(Context c) {
        try {
            c.startActivity(new Intent(c, WakeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
        } catch (Exception ignored) { // the notification still asks the user to unlock
        }
    }

    /**
     * A scheduled run goes on in a turn its team's leader began by itself (see Team.carryOn): running still, as after
     * the task was sent, so it waits for an unlock where it needs the screen and holds the phone awake.
     */
    static void carriedOn(Context c, Sessions.Session s) {
        screens.put(s.id, new Screen(s));
        running.add(s.id);
        holdWake();
    }

    /** End the unlock request even when earlier work still owns the wake lock. */
    static boolean finished(Context c, Sessions.Session s) {
        Screen screen = screens.get(s.id);
        if (screen == null || screen.run != s.runId || !screens.remove(s.id, screen)) return false;
        if (screen.until != 0 && !screen.timedOut) {
            clearNotice(c, s.id);
            WakeActivity.close();
        }
        return screen.timedOut;
    }

    /** The run keeps working with the screen off; an hour's wait for the user fits in, with time to finish. */
    private static void holdWake() {
        if (wake == null) {
            wake = app.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "buddy:schedule");
            wake.setReferenceCounted(false);
        }
        wake.acquire(WAIT_MS + 30 * 60_000L);
    }

    private static void releaseWake() {
        if (wake != null && wake.isHeld()) wake.release();
    }

    /** The chat's first message of the user's, to offer as the schedule's message (or ""). */
    static String firstMessage(Sessions.Session s) {
        List<Sessions.Msg> ms = s.messages;
        for (Sessions.Msg m : ms) if (m.kind == Bubble.Kind.USER && !m.text.trim().isEmpty()) return m.text.trim();
        return "";
    }
}
