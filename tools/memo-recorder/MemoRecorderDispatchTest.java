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
            Field installed = BuddyService.class.getDeclaredField("tools");
            installed.setAccessible(true);
            installed.set(svc, tools);
            McpServer.CALLER_CHAT.set(CHAT);
            session.notes.add(NOTE);
            status("idle", "none", "none", "none");
            restrictions();
            status("idle", "none", "none", "none");
            ordinary();
            exclusion();
            recovery();
            chat(other);
        } finally {
            McpServer.revoke(token);
            McpServer.forget(CHAT);
            McpServer.forget(OTHER);
            McpServer.CALLER_RUN.remove();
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
    private String token;
    private void begin(Sessions.Session caller) {
        caller.running = true;
        caller.outcome = null;
        caller.runId++;
        token = McpServer.grant(caller.id, false);
        McpServer.CALLER_CHAT.set(caller.id);
        McpServer.CALLER_RUN.set(token);
    }
    private void end(Sessions.Session caller, boolean handed) {
        McpServer.revoke(token);
        McpServer.CALLER_RUN.remove();
        McpServer.CALLER_CHAT.remove();
        caller.running = false;
        MemoPhone.runEnded(caller, handed);
    }

    // Script Android observations. Exercise the registered phone's session, hold and storage paths.
    private class ChatPhone extends MemoRecorderTest.Phone {
        boolean interrupt;
        String currentId;
        ChatPhone() throws Exception {
            super(MemoPhone.ELIGIBLE);
            Field field = MemoPhone.class.getDeclaredField("collector");
            field.setAccessible(true);
            field.set(phone, driver);
            driver.start();
        }
        public String conflict() {
            String reason = phone.sessionConflict();
            return reason != null ? reason : super.conflict();
        }
        public boolean ready() { return phone.ready(); }
        public boolean held() { return phone.held(); }
        public boolean acquire() { return phone.acquire() && super.acquire(); }
        public void releaseHold(boolean reconciled) {
            phone.releaseHold(reconciled);
            super.releaseHold(reconciled);
        }
        public void consume() {
            phone.consume();
            super.consume();
            if (currentId != null) {
                String running = driver.status(CHAT, currentId, true);
                assertTrue(running.endsWith("phase=running cancel=too_late"));
                assertFalse(running.contains("result="));
                assertTrue(driver.request(CHAT, 99, () -> false).endsWith("phase=running"));
            }
        }
        public void report(String diagnostic, boolean spent) {
            if (spent) assertFalse(phone.held());
            phone.report(diagnostic, spent);
            super.report(diagnostic, spent);
        }
        public void waitForPage() {
            super.waitForPage();
            if (interrupt) session.running = true;
        }
        public String call(String command) {
            if (command.contains("\t")) assertEquals(MemoCollector.KEY, command.split("\t")[1]);
            String answer = super.call(command);
            return command.equals("list") ? CHAT + "=5" + (answer.isEmpty() ? "" : " " + answer) : answer;
        }
    }

    private String call(JSONObject args) throws Exception {
        int before = svc.activity;
        JSONObject response = svc.callTool(MemoPhone.CHECK, args);
        assertEquals(1, response.length());
        JSONArray parts = response.getJSONArray("content");
        assertEquals(1, parts.length());
        JSONObject part = parts.getJSONObject(0);
        assertEquals(2, part.length());
        assertEquals("text", part.getString("type"));
        String text = part.getString("text");
        assertTrue(text.length() <= 2048);
        assertFalse(text.contains("CANARY") || text.contains(NOTE) || text.contains("Device: "));
        assertEquals(before, svc.activity);
        assertEquals(Collections.singletonList(NOTE), session.notes);
        return text;
    }

    private String action(String action, String id) throws Exception {
        return call(new JSONObject().put("action", action).put("request_id", id));
    }

    private JSONObject listed() throws Exception {
        JSONArray tools = svc.listTools();
        JSONObject found = null;
        for (int i = 0; i < tools.length(); i++) {
            JSONObject tool = tools.getJSONObject(i);
            if (MemoPhone.CHECK.equals(tool.getString("name"))) {
                assertNull(found);
                found = tool;
            }
        }
        return found;
    }

    private void denied() throws Exception {
        assertNull(listed());
        assertEquals(REFUSED, action("request", null));
    }

    private void discovery() throws Exception {
        int switches = 0;
        for (String[] group : ToolSwitch.GROUPS) for (String tool : group)
            if (MemoPhone.CHECK.equals(tool)) {
                assertEquals("info", group[0]);
                switches++;
            }
        assertEquals(MemoPhone.ELIGIBLE ? 1 : 0, switches);
        if (!MemoPhone.ELIGIBLE) {
            denied();
            assertEquals(REFUSED, action("status", UUID.randomUUID().toString()));
            return;
        }
        JSONObject schema = listed().getJSONObject("inputSchema");
        assertEquals("object", schema.getString("type"));
        assertFalse(schema.getBoolean("additionalProperties"));
        assertEquals("[\"action\"]", schema.getJSONArray("required").toString());
        JSONObject props = schema.getJSONObject("properties");
        assertEquals(2, props.length());
        assertEquals("string", props.getJSONObject("request_id").getString("type"));
        assertEquals("string", props.getJSONObject("action").getString("type"));
        assertEquals("[\"request\",\"status\",\"cancel\"]", props.getJSONObject("action").getJSONArray("enum").toString());
        session.backend = "opencode";
        session.lite = true;
        assertNull(listed());
        assertTrue(Lite.more(svc, new JSONObject().put("group", "info")).contains(MemoPhone.CHECK));
        assertNotNull(listed());
        Lite.CHANGED.remove();
        session.lite = null;
        session.backend = "codex";
        for (String name : new String[]{MemoPhone.CHECK, "device_status"}) {
            ToolSwitch.set(svc, name, false);
            denied();
            session.tools.put(name, true);
            assertNotNull(listed());
            ToolSwitch.set(svc, name, true);
            session.tools.put(name, false);
            denied();
            session.tools.clear();
        }
        session.dev = false;
        assertNull(listed());
        assertEquals("This check requires Linux tools in this chat.", action("request", null));
        assertEquals(REFUSED, call(new JSONObject()));
        session.dev = true;
        svc.revoked = true;
        denied();
        svc.revoked = false;
        session.running = false;
        denied();
        session.running = true;
        session.parent = OTHER;
        denied();
        session.parent = "";
        session.isolated = true;
        denied();
        session.isolated = false;
        session.outcome = "failed";
        denied();
        session.outcome = "stopped";
        denied();
        session.outcome = null;
        McpServer.CALLER_REMOTE.set("remote");
        denied();
        McpServer.CALLER_REMOTE.remove();
        Triggers.recheckStarted(CHAT);
        denied();
        Triggers.recheckEnded(id -> !CHAT.equals(id));
        McpServer.CALLER_CHAT.remove();
        denied();
        McpServer.CALLER_CHAT.set(Lite.WARM_ID);
        denied();
        McpServer.CALLER_CHAT.set(OTHER);
        denied();
        McpServer.CALLER_CHAT.set(CHAT);
        McpServer.CALLER_RUN.remove();
        denied();
        McpServer.CALLER_RUN.set(token);
        String stale = token;
        token = McpServer.grant(CHAT, false);
        denied(); // the older grant is still mapped
        McpServer.revoke(stale);
        McpServer.CALLER_RUN.set(token);
        McpServer.revoke(token);
        denied();
        token = McpServer.grant(CHAT, true);
        McpServer.CALLER_RUN.set(token);
        denied();
        McpServer.revoke(token);
        begin(session);
        assertNotNull(listed());

        assertEquals(REFUSED, call(null));
        assertEquals(REFUSED, call(new JSONObject()));
        assertEquals(REFUSED, call(SELECT));
        assertEquals(REFUSED, action("request", UUID.randomUUID().toString()));
        for (Object value : new Object[]{false, 1, JSONObject.NULL, "INPUT_CANARY", new JSONObject(), new JSONArray()}) {
            assertEquals(REFUSED, call(new JSONObject().put("action", value)));
            for (String action : new String[]{"status", "cancel"})
                assertEquals(REFUSED, call(new JSONObject().put("action", action).put("request_id", value)));
        }
        for (String action : new String[]{"status", "cancel"}) {
            assertEquals(REFUSED, action(action, null));
            assertEquals(REFUSED, action(action, "0-0-0-0-0"));
            assertEquals(REFUSED, call(new JSONObject().put("action", action)
                    .put("request_id", UUID.randomUUID().toString()).put("extra", true)));
        }
        for (String key : new String[]{"memo_recorder", "display", "chat", "package", "gesture"})
            assertEquals(REFUSED, call(new JSONObject().put("action", "request").put(key, "INPUT_CANARY")));
        restricted(new JSONObject().put("memo_recorder", true).put("action", "request"), REFUSED);
    }

    private void chat(Sessions.Session other) throws Exception {
        session.notes.add(NOTE);
        ChatPhone p = new ChatPhone();
        session.backend = "codex";
        session.approvals = Bypass.MODE;
        Prefs.setGlassesChat(svc, CHAT);
        Prefs.setAppSafety(svc, MemoCollector.APP, "trust");
        begin(session);
        assertTrue(McpServer.currentCaller(CHAT));
        assertFalse(McpServer.currentCaller(OTHER));
        discovery();
        assertNull(p.task);
        if (!MemoPhone.ELIGIBLE) return;
        assertEquals("phase=unavailable", action("request", null));
        Prefs.setBackgroundPaired(svc, true);
        assertEquals("phase=unavailable", action("request", null));
        session.background = true;
        session.approvals = "strict";
        assertEquals("phase=unavailable", action("request", null));
        session.approvals = Bypass.MODE;
        Prefs.setAppSafety(svc, MemoCollector.APP, "hard");
        assertEquals("phase=unavailable", action("request", null));
        Prefs.setAppSafety(svc, MemoCollector.APP, "trust");
        for (String tool : new String[]{"tap", "scroll", "open_app", "read_screen"}) {
            session.tools.put(tool, false);
            assertEquals("phase=unavailable", action("request", null));
            session.tools.clear();
        }
        Rules.Rule rule = new Rules.Rule();
        rule.pkg = MemoCollector.APP;
        Rules.put(svc, rule);
        Prefs.setRulesOn(svc, true);
        assertEquals("phase=unavailable", action("request", null));
        Rules.remove(svc, rule.id);
        Sessions.Session collision = new Sessions.Session(MemoCollector.KEY, "claude");
        ChatHub.get(svc).sessions.all.add(collision);
        assertEquals("phase=unavailable", action("request", null));
        ChatHub.get(svc).sessions.all.remove(collision);
        assertNull(p.task);
        assertTrue(p.trace.isEmpty());

        for (String reason : new String[]{"stopped", "failed", "handoff", "revoked", "policy"}) {
            String id = action("request", null).substring(11, 47);
            session.outcome = reason.equals("stopped") || reason.equals("failed") ? reason : null;
            end(session, reason.equals("handoff"));
            if (reason.equals("revoked")) MemoPhone.controlTaken();
            if (reason.equals("policy")) {
                session.tools.put("scroll", false);
                p.tick();
            }
            begin(session);
            assertTrue(action("status", id).contains("phase=cancelled"));
            session.tools.clear();
            assertNull(p.task);
            assertEquals(0, p.opens);
        }

        String cancelled = action("request", null).substring(11, 47);
        session.tools.put("tap", false);
        assertTrue(action("cancel", cancelled).contains("phase=cancelled"));
        session.tools.clear();
        assertNull(p.task);
        String pending = action("request", null);
        assertEquals("phase=unavailable", action("status", cancelled));
        assertEquals("phase=unavailable", action("cancel", UUID.randomUUID().toString()));
        status("pending", "current", RESULT, "none");
        String id = pending.substring(11, 47);
        p.currentId = id;
        assertEquals(pending, action("request", null));
        for (String word : new String[]{"finish this run", "90 seconds", "60 seconds", "30-second", "any chat", "status question"})
            assertTrue(pending.contains(word));
        assertFalse(action("status", id).contains("result="));
        String foreign = McpServer.grant(OTHER, false);
        McpServer.CALLER_CHAT.set(OTHER);
        McpServer.CALLER_RUN.set(foreign);
        assertEquals("phase=busy", action("request", null));
        assertEquals("phase=unavailable", action("cancel", id));
        assertEquals("phase=unavailable", action("status", id));
        McpServer.revoke(foreign);
        McpServer.CALLER_CHAT.set(CHAT);
        McpServer.CALLER_RUN.set(token);
        Runnable waiting = p.task;
        MemoPhone.unlocked();
        MemoPhone.runEnded(other, false);
        assertSame(waiting, p.task);
        assertEquals(300000, p.delay);
        assertTrue(p.trace.isEmpty());
        assertFalse(phone.manual(true));
        end(session, false);
        assertEquals(0, p.delay);
        p.tick();
        assertEquals(60000, p.delay);
        assertEquals(0, p.opens);
        other.running = false;
        TakeOver.BUSY.add(CHAT);
        try { assertEquals("busy", phone.sessionConflict()); }
        finally { TakeOver.BUSY.remove(CHAT); }
        Field live = bind(CodexLive.class, "ses", session);
        assertEquals("busy", phone.sessionConflict());
        live.set(null, null);
        p.fault = "other"; // unreadable or MemoMind window until the normal delayed close
        p.tick();
        assertEquals(60000, p.delay);
        assertEquals(0, p.opens);
        p.fault = "";
        p.tick();
        assertEquals(1, p.opens);
        assertEquals(1, p.closes);
        assertEquals(2, p.script.opened);
        assertNull(p.task);
        begin(session);
        String finished = action("status", id);
        assertTrue(finished, finished.contains("phase=finished\nresult=repeatable_range "));
        assertTrue(finished.contains(p.result));
        assertTrue(MemoPhone.summary().contains(p.result));
        assertTrue(action("cancel", id).contains("cancel=already_terminal"));
        String same = action("request", null).substring(11, 47);
        assertNotEquals(id, same);
        assertEquals("phase=unavailable", action("status", id));
        assertFalse(action("status", same).contains("result="));
        p.currentId = same;
        p.script = new MemoRecorderTest.Script();
        p.launched = false;
        end(session, false);
        p.tick();
        begin(session);
        assertEquals(finished.replace(id, same), action("status", same));
        end(session, false);

        // A different caller cannot use the saved chat's permissions, or be blocked by its overrides.
        begin(other);
        assertEquals("phase=unavailable", action("status", id));
        assertEquals("phase=unavailable", action("request", null));
        other.background = true;
        session.tools.put("tap", false);
        p.currentId = null;
        p.script = new MemoRecorderTest.Script();
        p.launched = false;
        p.interrupt = true;
        String second = action("request", null).substring(11, 47);
        assertNotEquals(id, second);
        end(other, false);
        p.tick();
        assertEquals(3, p.opens);
        assertEquals(3, p.closes);
        assertNull(p.task);
        begin(other);
        assertTrue(action("status", second).contains("result=busy "));
        assertEquals("phase=unavailable", action("status", same));
        end(other, false);
        session.running = false;
        assertTrue(phone.manual(true));
        p.tick(); // About returns to the saved chat, whose tap tool is still off
        assertEquals(3, p.opens);
        assertTrue(p.driver.pending());
        p.driver.cancelRequest(p.driver.pendingGeneration());
        begin(other);
        assertTrue(action("status", second).contains("result=busy "));
        end(other, false);
    }

}
