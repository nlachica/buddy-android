package app.buddy.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real dispatcher, caller lookup and Recorder storage. No service startup, helper or UI. */
public class MemoRecorderDispatchTest {
    private static final String CHAT = "local", OTHER = "other";
    private static final String NOTE = "SYNTHETIC_NOTE_ONLY";
    private static final String REFUSED = "Recorder status unavailable.";
    private static final String BUSY = "BUSY: The phone is in private use.";
    private static final String REVOKED = "synthetic control revocation";
    private static final JSONObject SELECT = new JSONObject().put("memo_recorder", true);
    private static final String RESULT = "repeatable_range cards=2 resumed=0 sample_matches=0 pages=15 overlap=6"
            + " observed=[0,11) observed_stop reopened=[0,11) observed_stop matched=[0,11) owner_unknown=11"
            + " agreement=same/changed/unchecked missing=1/0/0 label_only=7/0/0 self_marker=1/0/0"
            + " voiceprint_marker=1/0/0 ambiguous=1/0/0 cleanup=ownership_unknown";

    private final Service svc = new Service();
    private final CoreMode.State core = new CoreMode.State(null);
    private Sessions.Session session;
    private MemoPhone phone;
    private Tools tools;

    // Called only by the dispatch JVM's Android stubs.
    public static String getString(int id) {
        if (id == R.string.core_busy) return "core busy";
        if (id == R.string.core_err_setup) return "unpaired";
        return null;
    }
    public static File getDataDirectory() { return new File(System.getProperty("java.io.tmpdir")); }

    private static class Service extends BuddyService {
        final Context prefs = FakePrefs.context();
        final File files = new File(System.getProperty("java.io.tmpdir"));
        boolean failCommit, revoked;
        Runnable duringCall;
        int activity;

        @Override public Context getApplicationContext() { return this; }
        @Override public File getFilesDir() { return files; }
        @Override public SharedPreferences getSharedPreferences(String name, int mode) {
            SharedPreferences p = prefs.getSharedPreferences(name, mode);
            if (!failCommit || !"memo_recorder".equals(name)) return p;
            // Like Android, expose the edited cache even when the release commit fails.
            return (SharedPreferences) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                if (!"edit".equals(method.getName())) return method.invoke(p, args);
                return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{SharedPreferences.Editor.class},
                        (editor, operation, values) -> {
                    if ("commit".equals(operation.getName())) {
                        failCommit = false;
                        return false;
                    }
                    operation.invoke(p.edit(), values);
                    return editor;
                });
            });
        }
        @Override String controlRevoked() {
            if (duringCall != null) duringCall.run();
            return revoked ? REVOKED : null;
        }
        @Override String awaitResume(String tool) { return null; }
        @Override void onToolActivity(String name, boolean background) { activity++; }
        @Override void runOnMain(Runnable r) {}
    }

    private final Map<Field, Object> saved = new LinkedHashMap<>();
    private Field bind(Class<?> type, String name, Object value) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        saved.put(field, field.get(null));
        field.set(null, value);
        return field;
    }

    @Test public void dispatch() throws Exception {
        try {
            Field context = bind(BuddyApp.class, "ctx", null);
            assertTrue(MemoPhone.holding()); // no storage, including on an inert build
            context.set(null, svc);
            bind(BuddyService.class, "instance", svc);
            bind(CoreMode.class, "state", core);
            bind(Class.forName(CoreMode.class.getName() + "$Phone"), "it", null);
            bind(ChatHub.class, "instance", null);
            Constructor<MemoPhone> constructor = MemoPhone.class.getDeclaredConstructor(BuddyService.class);
            constructor.setAccessible(true);
            phone = constructor.newInstance(svc);
            bind(MemoPhone.class, "instance", phone);
            // Load a synthetic current-format session so startup never schedules a chat save.
            File chats = new File(svc.files, "chats");
            assertTrue(chats.mkdir());
            Files.writeString(new File(chats, CHAT + ".json").toPath(),
                    new JSONObject().put("id", CHAT).put("dev", true).toString());
            Prefs.setDevMode(svc, true);
            ChatHub hub = ChatHub.get(svc);
            assertTrue(hub.devFor(null));
            session = hub.sessions.find(CHAT);
            session.running = true;
            Sessions.Session other = new Sessions.Session(OTHER, "claude");
            other.dev = other.running = true;
            hub.sessions.all.add(other);
            tools = new Tools(svc);
            McpServer.CALLER_CHAT.set(CHAT);
            session.notes.add(NOTE);
            status("idle", "none", "none", "none");
            restrictions();
            status("idle", "none", "none", "none");
            ordinary();
            exclusion();
            recovery();
        } finally {
            McpServer.CALLER_CHAT.remove();
            McpServer.CALLER_REMOTE.remove();
            Triggers.recheckEnded(id -> !CHAT.equals(id));
            for (Map.Entry<Field, Object> entry : saved.entrySet()) entry.getKey().set(null, entry.getValue());
        }
    }

    private void restricted(JSONObject args, String expected) throws Exception {
        int before = svc.activity;
        JSONObject reply = tools.call("device_status", args);
        assertEquals(1, reply.length());
        JSONArray parts = reply.getJSONArray("content");
        assertEquals(1, parts.length());
        JSONObject part = parts.getJSONObject(0);
        assertEquals(2, part.length());
        assertEquals("text", part.getString("type"));
        assertEquals(expected, part.getString("text"));
        assertEquals(before, svc.activity);
        assertEquals(Collections.singletonList(NOTE), session.notes);
    }

    private void status(String state, String attempt, String result, String reconciliation) throws Exception {
        String expected = "state=" + state + " attempt=" + attempt + "\nresult=" + result
                + "\nreconciliation=" + reconciliation;
        String about = MemoPhone.summary();
        assertEquals(expected, about);
        assertTrue(about.length() <= 2048 && about.matches("[ -~]+\n[ -~]+\n[ -~]+"));
        restricted(SELECT, MemoPhone.ELIGIBLE ? about : REFUSED);
    }

    private void restrictions() throws Exception {
        McpServer.CALLER_CHAT.remove();
        restricted(SELECT, REFUSED);
        McpServer.CALLER_CHAT.set("absent");
        restricted(SELECT, REFUSED);
        McpServer.CALLER_CHAT.set(CHAT);
        session.running = false;
        restricted(SELECT, REFUSED);
        session.running = true;
        session.outcome = "stopped";
        restricted(SELECT, REFUSED);
        session.outcome = null;
        session.parent = OTHER;
        restricted(SELECT, REFUSED);
        session.parent = "";
        McpServer.CALLER_REMOTE.set("remote");
        restricted(SELECT, REFUSED);
        McpServer.CALLER_REMOTE.remove();
        session.isolated = true;
        restricted(SELECT, REFUSED);
        session.isolated = false;
        Triggers.recheckStarted(CHAT);
        assertTrue(Triggers.outsideRun(CHAT));
        restricted(SELECT, REFUSED);
        Triggers.recheckEnded(id -> !CHAT.equals(id));
        session.dev = false;
        restricted(SELECT, REFUSED);
        session.dev = true;
        svc.revoked = true;
        restricted(SELECT, REFUSED);
        svc.revoked = false;
        session.tools.put("device_status", false);
        restricted(SELECT, REFUSED);
        session.tools.clear();
        for (Object bad : new Object[]{false, "true", JSONObject.NULL})
            restricted(new JSONObject().put("memo_recorder", bad), REFUSED);
        restricted(new JSONObject().put("unrelated", true), REFUSED);
        restricted(new JSONObject().put("memo_recorder", true).put("extra", "INPUT_CANARY"), REFUSED);
    }

    private void ordinary() throws Exception {
        for (int n = 2; n >= 1; n--) {
            JSONArray parts = tools.call("device_status", new JSONObject()).getJSONArray("content");
            assertEquals(n, parts.length());
            String details = parts.getJSONObject(0).getString("text");
            for (String field : new String[]{"Network: offline", "Local time: ", "Storage: ", "Device: ", ", Android "})
                assertTrue(details, details.contains(field));
            assertFalse(details.contains("state=") || details.contains(NOTE) || details.contains(REFUSED));
            if (n == 2) {
                String note = parts.getJSONObject(1).getString("text");
                assertTrue(note.endsWith("\n" + NOTE));
                assertEquals(note.indexOf(NOTE), note.lastIndexOf(NOTE));
            }
            assertTrue(session.notes.isEmpty());
        }
    }

    private static class ReplyReceived extends RuntimeException {}
    private void coreStart(boolean held) {
        assertEquals(!held, core.mayHold(CHAT));
        assertFalse(Background.setUp(svc));
        try {
            CoreMode.take("start core", new GlassesLink.Reply() {
                public void text(String words) {
                    assertEquals(held ? "core busy" : "unpaired", words);
                    throw new ReplyReceived(); // stop before speech
                }
                public boolean gone() { return false; }
                public void end() { fail(); }
            });
            fail("No Core response");
        } catch (ReplyReceived expected) {}
    }

    private void guarded(boolean held) throws Exception {
        svc.revoked = true; // after release stop immediately inside call0
        for (String chat : new String[]{CHAT, OTHER}) {
            McpServer.CALLER_CHAT.set(chat);
            for (String name : new String[]{"read_screen", "phone_shell", "clipboard_read", "clipboard_write",
                    "routine", "notifications", "reply_notification", "ask", "media"}) {
                JSONObject args = new JSONObject();
                if (name.equals("routine")) args.put("action", "run");
                JSONArray parts = tools.call(name, args).getJSONArray("content");
                assertEquals(name, 1, parts.length());
                assertEquals(name, held ? BUSY : REVOKED, parts.getJSONObject(0).getString("text"));
            }
        }
        McpServer.CALLER_CHAT.set(CHAT);
        svc.revoked = false;
        coreStart(held);
    }

    private void exclusion() throws Exception {
        assertTrue(phone.ready());
        assertTrue(CoreMode.holds(MemoCollector.KEY));
        assertTrue(phone.acquire());
        phone.releaseHold(false);
        coreStart(false);
        core.begin(OTHER, "start", 0);
        assertTrue(CoreMode.holding());
        assertFalse(phone.acquire());
        core.off();
        core.closing();
        core.closed(true);
        assertFalse(CoreMode.holding());
        svc.duringCall = () -> {
            assertFalse(phone.acquire());
            throw new IllegalStateException("synthetic failure");
        };
        try {
            tools.call("ask", new JSONObject());
            fail("Guarded dispatch skipped");
        } catch (IllegalStateException expected) {
            assertEquals("synthetic failure", expected.getMessage());
        } finally {
            svc.duringCall = null;
        }
        assertTrue(phone.acquire()); // counted tool unwound in finally
    }

    private class Recovery extends MemoRecorderTest.Phone {
        Recovery() { super(MemoPhone.ELIGIBLE); }
        public boolean ready() { return phone.ready(); }
        public boolean held() { return phone.held(); }
        public boolean acquire() { return phone.acquire(); }
        public void releaseHold(boolean reconciled) { assertTrue(reconciled); phone.releaseHold(true); }
        public void consume() { phone.consume(); }
        public void report(String result, boolean spent) { phone.report(result, spent); }
        public void reconciliation(String status) { phone.reconciliation(status); }
        public String call(String command) {
            assertEquals("list", command);
            return super.call(command);
        }
        public boolean elsewhere(int display) {
            assertEquals(-1, display);
            return super.elsewhere(display);
        }
        public boolean present(int display) { throw new AssertionError(); }
        public MemoCollector.Occupant occupant(int d) { throw new AssertionError(); }
        public MemoRecorderTest.Fake recorder(int d) { throw new AssertionError(); }
        public void gesture(MemoRecorder.Node target, MemoRecorder.Move move, Runnable check) {
            throw new AssertionError();
        }
    }

    private void recovery() throws Exception {
        Recovery p = new Recovery();
        session.notes.add(NOTE);
        p.consume();
        status("held", "current", "interrupted", "none");
        assertFalse(p.ready());
        p.report(RESULT, true);
        status("held", "current", RESULT, "none");
        restrictions();
        status("held", "current", RESULT, "none");
        guarded(true);
        assertTrue(CoreMode.hides(svc, 0));
        assertTrue(MemoPhone.suppressToast("other"));
        SharedPreferences prefs = svc.getSharedPreferences("memo_recorder", 0);
        prefs.edit().putString("result", "RAW_CANARY").putString("reconciliation", "RAW_CANARY").apply();
        status("held", "current", "unavailable", "unavailable");
        prefs.edit().putString("result", RESULT).remove("reconciliation").apply();

        p.driver.start();
        assertFalse(p.driver.request(true));
        for (String problem : new String[]{"mapped", "other", "commit", "clear"}) {
            p.mapping = problem.equals("mapped") ? MemoCollector.KEY + "=8" : "";
            p.fault = problem;
            svc.failCommit = problem.equals("commit");
            p.trace.clear();
            p.tick();
            assertEquals(problem.equals("mapped") ? Collections.singletonList("list")
                    : Arrays.asList("list", "windows"), p.trace);
            assertFalse(svc.failCommit);
            assertEquals(RESULT, prefs.getString("result", null));
            boolean held = !problem.equals("clear");
            assertEquals(held, p.held());
            assertEquals(held, prefs.getBoolean("held", false));
            assertEquals(held, p.task != null);
            status(held ? "held" : "idle", "current", RESULT,
                    !held ? "reconciled" : problem.equals("commit") ? "unavailable" : "ownership_unknown");
            if (!held) ordinary();
            guarded(held);
        }
        p.driver.unlocked();
        assertNull(p.task);
        assertTrue(phone.acquire()); // normal calls also left the count at zero
        phone.releaseHold(false);
    }
}
