package app.buddy.assistant;

import static app.buddy.assistant.WebSocketTest.client;
import static app.buddy.assistant.WebSocketTest.server;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

public class GlassesLinkTest {
    private static final String KEY = "0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final String PATH = "/v1/chat/completions";
    private static final String SEND = "{\"type\":\"req\",\"id\":\"2\",\"method\":\"chat.send\",\"params\":{"
            + "\"sessionKey\":\"sess\",\"message\":\"secret speech\",\"idempotencyKey\":\"run\"}}";
    private final List<Peer> peers = new ArrayList<>();
    private final List<String> logs = new CopyOnWriteArrayList<>(), asks = new CopyOnWriteArrayList<>();
    private String saved = KEY;
    private volatile GlassesLink.Reply reply;
    private int deadline = 5000;
    private GlassesLink link;

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1 && b != '\n') if (b != '\r') bytes.write(b);
        return bytes.toString("UTF-8");
    }

    private static Map<String, String> upgrade() {
        Map<String, String> h = new HashMap<>();
        h.put("upgrade", "WebSocket");
        h.put("sec-websocket-key", "dGhlIHNhbXBsZSBub25jZQ==");
        h.put("sec-websocket-version", "13");
        return h;
    }

    /** McpServer has read the headers. The streams, deadlines and disconnects are real TCP. */
    private final class Peer {
        final Socket phone, app;
        final InputStream in;
        final OutputStream out;
        final Thread reader;
        final CountDownLatch blocked = new CountDownLatch(1);
        volatile boolean known, stall, fail;
        volatile Thread writer;
        volatile Throwable error;
        final String head;

        Peer(Map<String, String> headers, String body) throws Exception {
            if (link == null) link = new GlassesLink(() -> saved, (text, r) -> {
                asks.add(text);
                reply = r;
                if (body != null) {
                    r.text("one");
                    r.text("two");
                    r.end();
                }
            }, logs::add, deadline);
            try (ServerSocket listener = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
                app = new Socket(listener.getInetAddress(), listener.getLocalPort());
                phone = listener.accept();
            }
            peers.add(this);
            app.setSoTimeout(5000);
            phone.setSoTimeout(deadline == 5000 ? 200 : 30000);
            phone.setSendBufferSize(2048);
            app.setReceiveBufferSize(2048);
            in = new BufferedInputStream(app.getInputStream());
            out = app.getOutputStream();
            OutputStream wire = phone.getOutputStream();
            OutputStream sink = new OutputStream() {
                @Override public void write(int b) throws IOException { wire.write(b); }
                @Override public void write(byte[] b) throws IOException {
                    if (Thread.currentThread() != reader) writer = Thread.currentThread();
                    if (fail) throw new IOException("write failed");
                    if (stall) {
                        blocked.countDown();
                        while (!phone.isClosed()) {
                            try {
                                Thread.sleep(5);
                            } catch (InterruptedException ignored) {
                            }
                        }
                        throw new IOException("closed");
                    }
                    wire.write(b);
                }
            };
            reader = new Thread(() -> {
                try {
                    link.serve(phone, new BufferedInputStream(phone.getInputStream()), sink, PATH, "token=private",
                            headers, () -> known = true);
                } catch (Throwable t) {
                    error = t;
                }
            });
            reader.start();
            if (body != null && !body.isEmpty()) out.write(body.getBytes(UTF_8));
            StringBuilder header = new StringBuilder();
            String h;
            while (!(h = line(in)).isEmpty()) header.append(h).append('\n');
            head = header.toString();
        }

        JSONObject frame() throws Exception {
            String text = new String(server(in, 1), UTF_8);
            assertFalse(text.contains(KEY));
            return new JSONObject(text);
        }

        void send(String text) throws Exception {
            out.write(client(129, text.getBytes(UTF_8)));
        }

        void closed(int code) throws Exception {
            assertArrayEquals(new byte[]{(byte) (code >> 8), (byte) code}, server(in, 8));
            finished();
        }

        void finished() throws Exception {
            reader.join(3500);
            assertFalse("reader still alive", reader.isAlive());
            assertTrue("writer still alive", writer == null || !writer.isAlive());
            assertNull(error);
            assertTrue(phone.isClosed());
        }

        JSONObject connect(int min, int max, String key) throws Exception {
            send("{\"type\":\"req\",\"id\":\"1\",\"method\":\"connect\",\"params\":{\"minProtocol\":" + min
                    + ",\"maxProtocol\":" + max + ",\"auth\":{\"token\":\"" + key
                    + "\"},\"role\":\"node\",\"scopes\":[\"operator.read\"],\"device\":{}}}");
            return frame();
        }
    }

    @After public void cleanup() throws Exception {
        for (Peer p : peers) {
            p.app.close();
            p.finished();
        }
        for (String secret : Arrays.asList(KEY, "private", "secret speech", "MARKER", "sess-id")) {
            assertFalse(logs.toString().contains(secret));
        }
    }

    private Peer ws() throws Exception {
        Peer p = new Peer(upgrade(), null);
        assertTrue(p.head.startsWith("HTTP/1.1 101 "));
        assertTrue(p.head.contains(WebSocket.accept(upgrade().get("sec-websocket-key"))));
        JSONObject challenge = p.frame();
        assertEquals("connect.challenge", challenge.getString("event"));
        assertTrue(challenge.getJSONObject("payload").getString("nonce").matches("[a-f0-9]+"));
        assertTrue(challenge.getJSONObject("payload").getLong("ts") > 0);
        return p;
    }

    private Peer connected() throws Exception {
        Peer p = ws();
        assertTrue(p.connect(3, 4, KEY).getBoolean("ok"));
        return p;
    }

    @Test public void handshakeHealthUnknownAndProtocolRange() throws Exception {
        for (int min = 3; min <= 4; min++) {
            Peer p = ws();
            JSONObject hello = p.connect(min, min + 1, KEY).getJSONObject("payload");
            assertEquals("hello-ok", hello.getString("type"));
            assertEquals(4, hello.getInt("protocol"));
            assertTrue(hello.getJSONObject("server").has("version"));
            assertTrue(hello.getJSONObject("server").has("connId"));
            assertEquals(2, hello.getJSONObject("features").getJSONArray("methods").length());
            assertEquals(3, hello.getJSONObject("features").getJSONArray("events").length());
            JSONObject snapshot = hello.getJSONObject("snapshot");
            assertTrue(snapshot.has("health") && snapshot.has("presence") && snapshot.has("uptimeMs"));
            assertEquals(0, snapshot.getJSONObject("stateVersion").getInt("presence"));
            assertEquals("agent:main:main", snapshot.getJSONObject("sessionDefaults").getString("mainSessionKey"));
            assertEquals("node", hello.getJSONObject("auth").getString("role"));
            assertFalse(hello.getJSONObject("auth").has("deviceToken"));
            assertEquals("operator.read", hello.getJSONObject("auth").getJSONArray("scopes").getString(0));
            assertEquals(30000, hello.getJSONObject("policy").getInt("tickIntervalMs"));
            assertEquals(1048576, hello.getJSONObject("policy").getInt("maxPayload"));
            assertEquals(1048576, hello.getJSONObject("policy").getInt("maxBufferedBytes"));
            p.send("{\"type\":\"req\",\"id\":\"h\",\"method\":\"health\"}");
            assertTrue(p.frame().getJSONObject("payload").getBoolean("ok"));
            assertTrue(p.known);
            for (String method : Arrays.asList("more.info", "secret speech", KEY)) {
                p.send("{\"type\":\"req\",\"id\":\"u\",\"method\":\"" + method + "\"}");
                assertEquals("INVALID_REQUEST", p.frame().getJSONObject("error").getString("code"));
                assertEquals("unknown method " + (method.equals("more.info") ? method : "?"), logs.get(logs.size() - 1));
            }
        }
        for (int[] range : new int[][]{{5, 5}, {1, 2}}) {
            Peer p = ws();
            JSONObject error = p.connect(range[0], range[1], KEY).getJSONObject("error");
            assertEquals("protocol mismatch", error.getString("message"));
            assertEquals("PROTOCOL_MISMATCH", error.getJSONObject("details").getString("code"));
            p.closed(1002);
        }
    }

    @Test public void protocol3OnlyAppGetsProtocol3AndHighestWins() throws Exception {
        for (int[] range : new int[][]{{3, 3}, {4, 4}, {1, 9}}) {
            Peer p = ws();
            JSONObject hello = p.connect(range[0], range[1], KEY).getJSONObject("payload");
            assertEquals("hello-ok", hello.getString("type"));
            assertEquals(range[0] == 3 && range[1] == 3 ? 3 : 4, hello.getInt("protocol"));
        }
        Peer p = ws();
        assertEquals("unauthorized", p.connect(3, 3, "wrong").getJSONObject("error").getString("message"));
        p.closed(1008);
    }

    private static void ack(Peer p, String status) throws Exception {
        p.send(SEND);
        JSONObject ack = p.frame().getJSONObject("payload");
        assertEquals("run", ack.getString("runId"));
        assertEquals(status, ack.getString("status"));
    }

    private static void event(Peer p, String state, int seq, String all) throws Exception {
        JSONObject frame = p.frame();
        assertEquals("chat", frame.getString("event"));
        JSONObject data = frame.getJSONObject("payload");
        assertEquals(seq, data.getInt("seq"));
        assertEquals("run", data.getString("runId"));
        assertEquals("sess", data.getString("sessionKey"));
        assertEquals(state, data.getString("state"));
        if ("delta".equals(state)) assertTrue(all.endsWith(data.getString("deltaText")));
        assertEquals(all, data.getJSONObject("message").getJSONArray("content").getJSONObject(0).getString("text"));
    }

    private GlassesLink.Reply answer() throws Exception {
        for (int i = 0; reply == null && i < 200; i++) Thread.sleep(10);
        assertNotNull(reply);
        return reply;
    }

    @Test public void quietConnectionRetriesAndReplay() throws Exception {
        Peer p = ws();
        assertTrue(p.connect(4, 4, KEY).getBoolean("ok"));
        Thread.sleep(1000);
        ack(p, "started");
        answer().text("one");
        event(p, "delta", 1, "one");
        Peer second = connected();
        ack(second, "in_flight");
        p.app.close();
        p.finished();
        assertFalse(reply.gone());
        reply.text("two");
        reply.end();
        event(second, "delta", 2, "one\ntwo");
        event(second, "final", 3, "one\ntwo");
        Peer third = connected();
        ack(third, "ok");
        event(third, "final", 4, "one\ntwo");
        assertEquals(Arrays.asList("secret speech"), asks);
        GlassesLink.closeAll();
        third.finished();
        second.finished();
    }

    @Test public void absoluteDeadlineEvenDuringDripOrStuckPong() throws Exception {
        deadline = 600;
        Peer idle = ws(), drip = ws(), stuck = ws();
        stuck.stall = true;
        stuck.out.write(client(137, new byte[0]));
        assertTrue(stuck.blocked.await(2, TimeUnit.SECONDS));
        byte[] bytes = client(129, new byte[300]);
        for (int i = 0; i < 30 && !drip.phone.isClosed(); i++) {
            try { drip.out.write(bytes[i]); } catch (IOException closed) { break; }
            Thread.sleep(40);
        }
        drip.finished();
        idle.finished();
        stuck.finished();
        assertTrue(asks.isEmpty());
    }

    @Test public void blockedWriterOverflowBeforeAndAfterConnect() throws Exception {
        deadline = 20000;
        Peer p = ws();
        p.stall = true;
        byte[] ping = client(137, new byte[0]);
        p.out.write(ping);
        assertTrue(p.blocked.await(2, TimeUnit.SECONDS));
        ByteArrayOutputStream flood = new ByteArrayOutputStream();
        for (int i = 0; i < 260; i++) flood.write(ping);
        p.out.write(flood.toByteArray());
        p.finished();
        Peer q = connected();
        ack(q, "started");
        q.stall = true;
        answer().text("one");
        assertTrue(q.blocked.await(2, TimeUnit.SECONDS));
        String message = new String(new char[3000]).replace('\0', 'a');
        long start = System.nanoTime();
        for (int i = 0; i < 30; i++) reply.text(message);
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) < 2000);
        q.finished();
        assertTrue(reply.gone());
    }

    @Test public void realPeerNeverReadsAndFailedWriteEndsReader() throws Exception {
        Peer p = connected();
        byte[] ping = client(137, new byte[125]);
        ByteArrayOutputStream flood = new ByteArrayOutputStream();
        for (int i = 0; i < 2000; i++) flood.write(ping);
        try { p.out.write(flood.toByteArray()); } catch (IOException closed) { /* closed during write */ }
        p.finished();
        Peer q = connected();
        ack(q, "started");
        q.fail = true;
        answer().text("fail");
        q.finished();
        assertTrue(reply.gone());
        assertTrue(logs.toString().contains("hang-up"));
    }

    private String post(String body, String auth, String length, boolean session) throws Exception {
        Map<String, String> h = new HashMap<>();
        if (auth != null) h.put("authorization", "Bearer " + auth);
        if (session) h.put("x-openclaw-session-key", "sess-id");
        h.put("content-length", length == null ? String.valueOf(body.getBytes(UTF_8).length) : length);
        Peer p = new Peer(h, body);
        StringBuilder response = new StringBuilder(p.head).append('\n');
        int b;
        while ((b = p.in.read()) != -1) response.append((char) b);
        p.finished();
        assertFalse(response.toString().contains(KEY));
        return response.toString();
    }

    @Test public void postStreamingAndPlainUseOnlyLastUser() throws Exception {
        String response = post("{\"stream\":true,\"user\":\"private\",\"messages\":[{\"role\":\"system\",\"content\":\"private\"},"
                + "{\"role\":\"user\",\"content\":\"old\"},{\"role\":\"user\",\"content\":[{\"type\":\"text\",\"text\":\"secret\"},"
                + "{\"type\":\"image\",\"text\":\"ignored\"},{\"type\":\"text\",\"text\":\"speech\"}]}]}", KEY, null, true);
        assertTrue(response.contains("Content-Type: text/event-stream"));
        String[] events = response.substring(response.indexOf("\n\n") + 2).split("\n\n");
        assertEquals(4, events.length);
        for (int i = 0; i < 3; i++) {
            assertTrue(events[i].startsWith("data: "));
            JSONObject choice = new JSONObject(events[i].substring(6)).getJSONArray("choices").getJSONObject(0);
            if (i < 2) assertEquals(i == 0 ? "one" : "\ntwo", choice.getJSONObject("delta").getString("content"));
            else assertEquals("stop", choice.getString("finish_reason"));
        }
        assertEquals("data: [DONE]", events[3]);
        assertTrue(logs.get(0).contains("stream=true messages=3 system=true user=true content=parts userField=true sessionHeader=true"));
        logs.clear();
        response = post("{\"messages\":[{\"role\":\"user\",\"content\":\"next\"}]}", KEY, null, false);
        assertTrue(response.contains("Content-Type: application/json"));
        JSONObject choice = new JSONObject(response.substring(response.indexOf("\n\n") + 2)).getJSONArray("choices").getJSONObject(0);
        assertEquals("one\ntwo", choice.getJSONObject("message").getString("content"));
        assertTrue(logs.get(0).contains("stream=false messages=1 system=false user=true content=string userField=false sessionHeader=false"));
        assertEquals(Arrays.asList("secret speech", "next"), asks);
    }

    @Test public void pathsAuthAndLimits() throws Exception {
        Map<String, String> h = new HashMap<>();
        for (String path : Arrays.asList("/mcp", "/event", "/llm/a/chat/completions", "/mcpx/b/chat/completions")) {
            assertFalse(GlassesLink.takes("POST", path, h));
        }
        assertTrue(GlassesLink.takes("POST", PATH, h));
        assertTrue(GlassesLink.takes("GET", "/", upgrade()));
        assertFalse(GlassesLink.takes("GET", PATH, h));
        for (String wrong : new String[]{null, "buddy-token", "run-token"}) {
            assertTrue(post("", wrong, "5000", false).startsWith("HTTP/1.1 401 "));
        }
        Peer p = ws();
        p.send(SEND);
        assertFalse(p.frame().getBoolean("ok"));
        p.closed(1008);
        p = ws();
        assertFalse(p.connect(4, 4, "wrong").getBoolean("ok"));
        p.closed(1008);
        assertFalse(p.known);
        assertTrue(post("{\"messages\":[]}", KEY, null, false).startsWith("HTTP/1.1 400 "));
        assertTrue(post(new String(new char[1048577]), KEY, null, false).startsWith("HTTP/1.1 413 "));
        saved = null;
        assertTrue(post("", KEY, null, false).startsWith("HTTP/1.1 401 "));
        assertTrue(new Peer(upgrade(), null).head.startsWith("HTTP/1.1 401 "));
        assertTrue(asks.isEmpty());
    }

    @Test public void malformedInputNeverReachesServerLog() throws Exception {
        for (boolean connected : new boolean[]{false, true}) {
            Peer p = connected ? connected() : ws();
            String bad = connected ? SEND.replace("secret speech", "MARKER") : "{\"auth\":{\"token\":\"MARKER\"";
            if (connected) bad = bad.substring(0, bad.length() - 1);
            logs.clear();
            p.send(bad);
            assertEquals("INVALID_REQUEST", p.frame().getJSONObject("error").getString("code"));
            p.closed(1008);
            assertEquals(Arrays.asList("bad JSON, " + bad.length() + " bytes"), logs);
        }
        logs.clear();
        assertTrue(post("{\"MARKER\":", KEY, null, false).startsWith("HTTP/1.1 400 "));
        assertEquals(Arrays.asList("bad JSON, 10 bytes"), logs);
        logs.clear();
        assertTrue(post("", KEY, "MARKER", false).startsWith("HTTP/1.1 400 "));
        assertEquals(Arrays.asList("bad request body"), logs);
        assertTrue(asks.isEmpty());
    }

    static final class Recording implements GlassesLink.Reply {
        final List<String> texts = new ArrayList<>();
        int ends;
        boolean gone;

        @Override public void text(String words) { texts.add(words); }
        @Override public void end() { ends++; }
        @Override public boolean gone() { return gone; }
    }

    @Test public void aRetryGetsProgressAndTheSameSingleReading() {
        for (long now : new long[]{1400, 10000}) {
            Recording first = new Recording(), retry = new Recording();
            List<GlassesLink.Shared> sends = new ArrayList<>();
            GlassesLink.Shared out = new GlassesLink.Shared(first, GlassesLink.key("Show the sky-map."), 0);
            sends.add(out);
            out.text("one");
            String key = GlassesLink.key("  show the SKY MAP  ");
            if (!out.join(retry, key, now)) sends.add(new GlassesLink.Shared(retry, key, now));
            assertEquals(Arrays.asList("one"), retry.texts);
            int readings = 0;
            for (GlassesLink.Shared sent : sends) {
                sent.text("two");
                readings++;
                sent.end();
                sent.text("late");
                sent.end();
            }
            assertEquals(1, sends.size());
            assertEquals(1, readings);
            assertEquals(Arrays.asList("one", "two"), first.texts);
            assertEquals(first.texts, retry.texts);
            assertEquals(1, first.ends);
            assertEquals(1, retry.ends);
        }
    }

    @Test public void aJoinDoesNotExtendTheWindowAndGoneNeedsEveryStream() {
        Recording first = new Recording(), retry = new Recording(), late = new Recording();
        GlassesLink.Shared out = new GlassesLink.Shared(first, "sky", 500);
        first.gone = true;
        assertTrue(out.gone());
        out.text("one");
        assertTrue(out.join(retry, "sky", 10500));
        assertFalse(out.gone());
        assertFalse(out.join(late, "sky", 10501));
        retry.gone = true;
        assertTrue(out.gone());
        out.end();
        assertEquals(1, first.ends);
        assertEquals(1, retry.ends);
        assertTrue(late.texts.isEmpty());
        assertEquals(0, late.ends);
    }

    @Test public void emptyKeysNeverJoin() {
        Recording retry = new Recording();
        GlassesLink.Shared out = new GlassesLink.Shared(new Recording(), GlassesLink.key("?!"), 0);
        assertFalse(out.join(retry, GlassesLink.key("..."), 1));
        out.end();
        assertEquals(0, retry.ends);
    }

    @Test public void aRetriedPickGetsTheAcknowledgementToo() {
        Recording first = new Recording(), retry = new Recording();
        GlassesLink.Shared out = new GlassesLink.Shared(first, GlassesLink.key("Yes."), 0);
        out.text("Got it: Yes.");
        assertTrue(out.join(retry, "yes", 1400));
        out.text("Done.");
        out.end();
        assertEquals(Arrays.asList("Got it: Yes.", "Done."), first.texts);
        assertEquals(first.texts, retry.texts);
        assertEquals(1, first.ends);
        assertEquals(1, retry.ends);
    }

    @Test public void aClosedQuestionCannotJoinButStillTakesAnAnswer() {
        Recording next = new Recording();
        GlassesLink.Shared out = new GlassesLink.Shared(new Recording(), "choose", 0);
        Object card = new Object();
        out.text("Red or blue?");
        out.end();
        assertFalse(out.join(next, "choose", 2000));
        assertTrue(next.texts.isEmpty());
        assertEquals(0, next.ends);
        assertEquals(1, GlassesLink.answer(card, card, Arrays.asList("Red", "Blue"), "blue"));
    }

    /** Stand in for Phone's Android listeners and ChatHub, using the real target and join decisions. */
    private static final class Chats {
        final Sessions.Session last = new Sessions.Session("last", "claude");
        final Map<String, GlassesLink.Shared> turns = new HashMap<>();
        GlassesLink.Shared latest;
        int sends;

        Chats() {
            last.usedAt = 1;
        }

        Recording ask(String text, long now) {
            Recording r = new Recording();
            String key = GlassesLink.key(text);
            if (latest != null && latest.join(r, key, now)) return r;
            Sessions.Session target = GlassesLink.target(true, Arrays.asList(last), id -> false, s -> false);
            String id = target == null ? "glasses" : target.id;
            GlassesLink.Shared before = turns.get(id);
            if (before != null && before.join(r, key, now)) return r;
            sends++;
            if (before != null) before.end();
            latest = new GlassesLink.Shared(r, key, now);
            turns.put(id, latest);
            return r;
        }
    }

    @Test public void aBusyLastChatStillGetsItsRetry() {
        Chats chats = new Chats();
        Recording first = chats.ask("Blue", 0);
        chats.last.running = true;
        Recording retry = chats.ask("blue!", 1400);
        assertEquals(1, chats.sends);
        chats.turns.get("last").text("sky");
        assertEquals(Arrays.asList("sky"), first.texts);
        assertEquals(first.texts, retry.texts);
    }

    @Test public void aRetryAfterAnotherAskJoinsTheResolvedChat() {
        Chats chats = new Chats();
        chats.last.running = true;
        Recording a = chats.ask("Blue", 0);
        chats.last.running = false;
        Recording b = chats.ask("Green", 4000);
        chats.last.running = true;
        Recording c = chats.ask("Blue", 6000);
        assertEquals(2, chats.sends);
        assertEquals(0, a.ends);
        assertEquals(0, b.ends);
        chats.turns.get("glasses").text("sky");
        assertEquals(Arrays.asList("sky"), a.texts);
        assertEquals(a.texts, c.texts);
        assertTrue(b.texts.isEmpty());
    }

    @Test public void differentLateAndEndedAsksStartFresh() {
        for (String reason : new String[]{"different", "late", "ended"}) {
            Chats chats = new Chats();
            Recording first = chats.ask("Blue", 0);
            chats.latest.text("sky");
            Recording retry = null;
            if (reason.equals("late")) retry = chats.ask("Blue", 10000);
            if (reason.equals("ended")) chats.latest.end();
            Recording next = chats.ask(reason.equals("different") ? "Green" : "Blue", retry == null ? 1400 : 10001);
            assertEquals(reason, 2, chats.sends);
            assertEquals(1, first.ends);
            if (retry != null) assertEquals(1, retry.ends);
            assertEquals(0, next.ends);
            chats.latest.text("new");
            assertEquals(Arrays.asList("new"), next.texts);
            assertEquals(Arrays.asList("sky"), first.texts);
        }
    }

    @Test public void theSamePickInAnotherChatDoesNotStealTheReply() {
        Recording a = new Recording(), b = new Recording(), retry = new Recording();
        GlassesLink.Shared first = new GlassesLink.Shared(a, "yes", 0);
        Object card = new Object();
        assertEquals(0, GlassesLink.answer(card, card, Arrays.asList("Yes", "No"), "yes"));
        GlassesLink.Shared second = new GlassesLink.Shared(b, "yes", 5000);
        second.text("second");
        assertTrue(second.join(retry, "yes", 6400));
        first.text("first");
        second.end();
        assertEquals(Arrays.asList("first"), a.texts);
        assertEquals(0, a.ends);
        assertEquals(Arrays.asList("second"), b.texts);
        assertEquals(b.texts, retry.texts);
        assertEquals(1, retry.ends);
    }

    @Test public void progressCardAndHandover() {
        assertEquals(GlassesLink.Phrase.NONE, GlassesLink.phrase(5000, false, false, false, false));
        assertEquals(GlassesLink.Phrase.WORKING, GlassesLink.phrase(6000, false, false, false, false));
        assertEquals(GlassesLink.Phrase.NONE, GlassesLink.phrase(6000, true, false, false, false));
        assertEquals(GlassesLink.Phrase.CARD, GlassesLink.phrase(6000, false, true, false, false));
        assertEquals(GlassesLink.Phrase.NONE, GlassesLink.phrase(7000, true, true, true, false));
        assertEquals(GlassesLink.Phrase.NONE, GlassesLink.phrase(8000, true, false, true, false));
        assertEquals(GlassesLink.Phrase.CARD, GlassesLink.phrase(9000, true, true, false, false));
        assertEquals(GlassesLink.Phrase.NONE, GlassesLink.phrase(119000, true, false, false, false));
        assertEquals(GlassesLink.Phrase.WORKING, GlassesLink.phrase(119000, false, false, false, false));
        for (boolean said : new boolean[]{false, true}) {
            assertEquals(GlassesLink.Phrase.HANDOVER, GlassesLink.phrase(120000, said, true, false, false));
        }
    }

    @Test public void aFreshVoiceQuestionIsSaid() {
        assertEquals(GlassesLink.Phrase.QUESTION, GlassesLink.phrase(1000, false, true, false, true));
        // queued behind another card, then shown: the turn had already counted a card
        assertEquals(GlassesLink.Phrase.QUESTION, GlassesLink.phrase(9000, true, true, true, true));
        assertEquals(GlassesLink.Phrase.HANDOVER, GlassesLink.phrase(120000, true, true, true, true));
    }

    @Test public void theReplyEndsOnceTheQuestionIsRead() {
        assertFalse(GlassesLink.askOver(1900, false));
        assertFalse(GlassesLink.askOver(5000, true));
        assertTrue(GlassesLink.askOver(2000, false));
        assertTrue(GlassesLink.askOver(30000, true));
    }

    private static int choice(String words, String... options) {
        return GlassesLink.choice(Arrays.asList(options), words);
    }

    @Test public void retryKeysIgnoreCaseSpacingAndPunctuation() {
        assertEquals(Arrays.asList("thats", "île", "42", "東京"), GlassesLink.words("  That’s ÎLE…42—東京!"));
        assertEquals("thats blue green", GlassesLink.key("That's  BLUE-\tgreen…"));
        assertEquals(GlassesLink.key("That’s blue green"), GlassesLink.key("THAT'S BLUE-GREEN!"));
        assertTrue(GlassesLink.words("").isEmpty());
        assertEquals("", GlassesLink.key("  …!? ’ "));
    }

    private static boolean echo(String heard, String spoken) {
        return GlassesLink.echo(GlassesLink.words(heard), GlassesLink.words(spoken));
    }

    @Test public void anEchoNeedsThreeWordsAndSeventyPercentOverlap() {
        String reading = "I'll find the blue kite pattern and show the instructions.";
        assertTrue(echo("I’ll find the new kite pattern…", reading));
        assertFalse(echo("What's the weather tomorrow?", reading));
        assertFalse(echo("Yeah.", "Yeah, the sky is clear."));
        assertFalse(echo("kite pattern", reading));
        assertFalse(echo("That's right", "That’s right, the sky is clear."));
        String ten = "one two three four five six seven eight nine ten";
        assertTrue(echo(ten, "one two three four five six seven"));
        assertFalse(echo(ten, "one two three four five six other words"));
        assertFalse(echo("blue blue kite", "blue kite pattern"));
        assertTrue(echo("blue blue kite", "blue blue blue red green kite"));
    }

    @Test public void matchesMustBeCloseTogetherInOneReading() {
        String gap = String.join(" ", Collections.nCopies(30, "cloud"));
        assertFalse(echo("show the next map and zoom in", "show the next " + gap + " map and " + gap + " zoom in"));
        assertTrue(echo("show the next map", gap + " show the next map " + gap));
        GlassesLink.Said said = new GlassesLink.Said();
        List<String> heard = GlassesLink.words("see the stars");
        assertFalse(said.heard(heard, 0));
        said.add("We can see", 1);
        said.add("The stars shine", 2);
        assertFalse(said.heard(heard, 3));
        said.add("We can see the stars", 4);
        assertTrue(said.heard(heard, 5));
    }

    @Test public void eachReadingExpiresOneMinuteAfterItsEstimatedDurationUpToFourMinutes() {
        for (int size : new int[]{600, 900}) {
            GlassesLink.Said said = new GlassesLink.Said();
            said.add(String.join(" ", Collections.nCopies(size, "blue")), 0);
            said.add("see the stars", 100);
            assertTrue(said.heard(GlassesLink.words("see the stars"), 61300));
            assertFalse(said.heard(GlassesLink.words("see the stars"), 61301));
            assertTrue(said.heard(GlassesLink.words("blue blue blue"), 300000));
            assertFalse(said.heard(GlassesLink.words("blue blue blue"), 300001));
        }
    }

    private static final String QUESTION = "Buddy asks: %1$s Options: %2$s";

    static void checkDrop(boolean match, boolean expected) {
        Recording r = new Recording();
        List<String> log = new ArrayList<>();
        assertEquals(expected, GlassesLink.dropEcho(match, r, log::add));
        assertEquals(expected ? 1 : 0, r.ends);
        assertTrue(r.texts.isEmpty());
        assertEquals(expected ? Arrays.asList("echo dropped") : Collections.emptyList(), log);
    }

    private static void card(String reading, List<String> options, String text, int expected, boolean drop) {
        Object card = new Object();
        GlassesLink.Said said = new GlassesLink.Said();
        said.add(reading, 0);
        int pick = GlassesLink.answer(card, card, options, text);
        assertEquals(text, expected, pick);
        checkDrop(said.heardAnswer(text, 1000, pick, options, QUESTION), drop);
    }

    @Test public void aCardKeepsGenuinePicksButDropsItsOwnQuestionAndClips() {
        List<String> yes = Arrays.asList("Yes", "No");
        String question = "Buddy asks: Send it? Options: Yes, No";
        for (String text : new String[]{"Yes", "Yes please", "Yes, send it", "Options: Yes"}) {
            card(question, yes, text, 0, false);
        }
        card(question, yes, "yes or no", GlassesLink.UNCLEAR, false);
        card(question, yes, question, GlassesLink.UNCLEAR, true);
        card(question, yes, "Buddy asks: Send it? Options: Yes", 0, true);
        card(question, yes, "Buddy asks: Send it? Yes", 0, true);
        List<String> send = Arrays.asList("Send now", "Cancel");
        String action = "Buddy asks: Send the drawing? Options: Send now, Cancel";
        card(action, send, "Options: Send now", 0, true);
        card(action, send, "Send now", 0, false);
        card(action, send, "Send now please", 0, false);
        List<String> kite = Arrays.asList("Show the blue kite", "Cancel");
        String show = "Buddy asks: Which action? Options: Show the blue kite, Cancel";
        card(show, kite, "Show the blue kite", 0, false);
        card(show, kite, "Show the blue kite please", 0, false);
        String day = "Buddy asks: Keep the first one or the second one? Options: Monday, Tuesday";
        card(day, Arrays.asList("Monday", "Tuesday"), "the second one", 1, false);
        card(day, Arrays.asList("Monday", "Tuesday"), "Tuesday please", 1, false);
    }

    @Test public void typedAndUnclearEchoesNeedNoFraming() {
        List<String> options = Arrays.asList("Yes", "No");
        card("Draw a kite today", options, "draw a kite today", GlassesLink.TYPED, true);
        card("Draw a kite today", options, "paint a cloud instead", GlassesLink.TYPED, false);
        card("Yes and no", options, "yes and no", GlassesLink.UNCLEAR, true);
    }

    @Test public void eitherLocalizedPhraseCanIdentifyAClippedQuestion() {
        GlassesLink.Said said = new GlassesLink.Said();
        String template = "Buddy fragt: %1$s Optionen: %2$s";
        String label = "Jetzt senden";
        said.add("Buddy fragt: Senden? Optionen: Jetzt senden, Abbrechen", 0);
        assertTrue(said.heard(GlassesLink.words("OPTIONEN, jetzt senden!"), 1, label, template));
        assertTrue(said.heard(GlassesLink.words("Buddy fragt jetzt senden"), 1, label, template));
        assertFalse(said.heard(GlassesLink.words("Jetzt senden bitte"), 1, label, template));
        assertFalse(said.heard(GlassesLink.words("Optionen jetzt senden"), 1, label, QUESTION));
    }

    @Test public void framingMustBeOutsideTheLabelAndInTheMatchingReading() {
        GlassesLink.Said said = new GlassesLink.Said();
        String label = "Show the blue kite";
        List<String> heard = GlassesLink.words("Options: " + label);
        said.add(label, 0);
        said.add("Options: Yes, No", 0);
        assertTrue(said.heard(heard, 1));
        assertFalse(said.heard(heard, 1, label, QUESTION));
        said.add("Options: " + label, 2);
        assertTrue(said.heard(heard, 3, label, QUESTION));
        assertFalse(said.heard(heard, 3, label, "%1$s %2$s"));
        assertFalse(said.heard(heard, 3, label, "Options: %2$s"));
        assertFalse(said.heard(heard, 3, "Other", QUESTION));
        assertFalse(said.heard(heard, 62003, label, QUESTION));
        said.add("Buddy asks: Which action? Options: Show options now, Cancel", 63000);
        assertFalse(said.heard(GlassesLink.words("Show options now please"), 63001, "Show options now", QUESTION));
        said.add("Buddy asks: Yes", 63000);
        assertFalse(said.heard(GlassesLink.words("Buddy Yes asks"), 63001, "Yes", QUESTION));
    }

    @Test public void onlyWholeLabelsAndPositionsCountAlone() {
        List<String> days = Arrays.asList("Monday", "Tuesday", "Friday");
        for (String second : new String[]{"Tuesday", "tuesday!", "the second one", "number two", "option 2"}) {
            assertEquals(second, 1, GlassesLink.alone(days, second));
        }
        assertEquals(GlassesLink.NONE, GlassesLink.alone(days, "Tuesday please"));
        assertEquals(GlassesLink.NONE, GlassesLink.alone(days, "in two weeks"));
        assertEquals(0, GlassesLink.alone(Arrays.asList("Two", "One"), "two"));
        assertEquals(1, GlassesLink.alone(Arrays.asList("-5", "5"), "5"));
        assertEquals(GlassesLink.UNCLEAR, GlassesLink.alone(Arrays.asList("-5", "5"), "5."));
    }

    @Test public void aSpokenAnswerPicksAnOption() {
        assertEquals(0, choice("Yes.", "Yes", "No"));
        String[] days = {"Monday", "Tuesday", "Friday"};
        for (String second : new String[]{"the second one", "number two", "option 2", "2", "second"}) {
            assertEquals(second, 1, choice(second, days));
        }
        assertEquals(0, choice("the first one", days));
        assertEquals(0, choice("one", days));
        assertEquals(1, choice("Tuesday please", days));
        for (String own : new String[]{"in two weeks", "at 2 pm", "next Thursday", "I'd take the second one",
                "the fourth one"}) {
            assertEquals(own, GlassesLink.NONE, choice(own, days));
        }
        assertEquals(GlassesLink.UNCLEAR, choice("Buddy asks send it options yes no", "Yes", "No"));
        assertEquals(GlassesLink.UNCLEAR, choice("yes or no", "Yes", "No"));
        assertEquals(1, choice("the second one", "One", "Two"));
        assertEquals(0, choice("one", "One", "Two"));
        assertEquals(1, choice("two", "One", "Two"));
        assertEquals(0, choice("two", "Two", "One"));
        assertEquals(1, choice("B please", "A", "B"));
        assertEquals(1, choice("b", "A", "B"));
        assertEquals(1, choice("5", "-5", "5"));
        assertEquals(0, choice("-5", "-5", "5"));
        assertEquals(GlassesLink.UNCLEAR, choice("5.", "-5", "5"));
        assertEquals(GlassesLink.UNCLEAR, choice("yes", "Yes!", "Yes?"));
        assertEquals(GlassesLink.NONE, choice("...", "?", "No"));
    }

    @Test public void onlyTheCardThatWasSaidIsAnswered() {
        Object card = new Object();
        List<String> options = Arrays.asList("Yes", "No");
        assertEquals(0, GlassesLink.answer(card, card, options, "yes"));
        assertEquals(GlassesLink.TYPED, GlassesLink.answer(card, card, options, "maybe"));
        assertEquals(GlassesLink.TYPED, GlassesLink.answer(card, card, options, "in two weeks"));
        assertEquals(GlassesLink.UNCLEAR, GlassesLink.answer(card, card, options, "yes or no"));
        for (String words : new String[]{"yes", "approve", "deny", "the first one", "go ahead and send it to them"}) {
            // no voice question up (an approval, Buddy's own question, a screen step), none said, a replacement card
            assertEquals(GlassesLink.NOT_ASKED, GlassesLink.answer(card, null, options, words));
            assertEquals(GlassesLink.NOT_ASKED, GlassesLink.answer(null, null, options, words));
            assertEquals(GlassesLink.NOT_ASKED, GlassesLink.answer(null, card, options, words));
            assertEquals(GlassesLink.NOT_ASKED, GlassesLink.answer(card, new Object(), options, words));
            assertEquals(GlassesLink.NOT_ASKED, GlassesLink.answer(card, card, null, words));
        }
    }

    @Test public void aHiMemoRunIsLiveUntilItsReplyEnds() {
        assertFalse(GlassesLink.says("run"));
        assertFalse(GlassesLink.runs("run"));
        assertFalse(GlassesLink.says(null));
        assertFalse(GlassesLink.runs(null));
        GlassesLink.mark("run", true);
        assertTrue(GlassesLink.says("run"));
        assertTrue(GlassesLink.runs("run"));
        assertFalse(GlassesLink.runs("other"));
        GlassesLink.mark("run", false); // handed over, or ended after a question
        assertFalse(GlassesLink.says("run"));
        assertTrue(GlassesLink.runs("run"));
        GlassesLink.mark("run", true); // a voice answer's new turn
        assertTrue(GlassesLink.says("run"));
        GlassesLink.mark("run", null);
        assertFalse(GlassesLink.runs("run"));
    }

    @Test public void queuedNowOrAfterARunLeavesNotificationToChatHub() {
        for (boolean answered : new boolean[]{false, true}) {
            assertEquals(GlassesLink.End.RUNNING, GlassesLink.end(true, 0, answered));
            GlassesLink.End queued = GlassesLink.end(false, 1, answered);
            assertEquals(GlassesLink.End.QUEUED, queued);
            assertFalse(GlassesLink.notifyPhone(queued, 0, false, false));
            assertFalse(GlassesLink.notifyPhone(queued, 130000, true, true));
            GlassesLink.End done = GlassesLink.end(false, 0, answered);
            assertEquals(answered ? GlassesLink.End.ANSWERED : GlassesLink.End.NO_REPLY, done);
            assertFalse(GlassesLink.notifyPhone(done, 20000, false, false));
            assertTrue(GlassesLink.notifyPhone(done, 20001, false, false));
            assertTrue(GlassesLink.notifyPhone(done, 1, true, false));
            assertTrue(GlassesLink.notifyPhone(done, 1, false, true));
        }
    }

    private static String source(String name) throws IOException {
        return new String(Files.readAllBytes(new File("src/main/java/app/buddy/assistant/" + name).toPath()), UTF_8);
    }

    private static void inOrder(String source, String... steps) {
        int from = 0;
        for (String step : steps) {
            int at = source.indexOf(step, from);
            assertTrue(step, at >= 0);
            from = at + step.length();
        }
    }

    @Test public void retriesReturnBeforeSendingSpeakingOrChangingCards() throws IOException {
        String link = source("GlassesLink.java").replaceAll("\\s+", " ");
        String deliver = link.substring(link.indexOf("private void deliver("), link.indexOf("private boolean takesAnswer("));
        String joined = " { Log.i(\"BuddyGlasses\", \"retry joined\"); return; }";
        inOrder(deliver, "if (CoreMode.take(text, r)) return;", "if (takesAnswer(text, r, now)) return;",
                "String key = key(text);", "latest.reply.join(r, key, now))" + joined,
                "if (echoed(words(text), r)) return;", "target(", "glassesChat(",
                "Turn before = turns.get(ses.id);", "before.reply.join(r, key, now))" + joined,
                "hub.removeListener(before)", "hub.sendGlasses(ses, text)", "if (refusal != null) {",
                "hub.addListener(before)", "r.end(); return; }", "before.release();",
                "new Turn(ses, new Shared(r, key, now))", "turns.put(ses.id, turn); latest = turn;", "turn.listen(");
        assertEquals(deliver.indexOf("before.release()"), deliver.lastIndexOf("before.release()"));
        String take = link.substring(link.indexOf("private boolean takesAnswer("), link.indexOf("private final class Turn "));
        inOrder(take, "b.pendingChat()", "turns.get(ses.id)", "int pick = answer(", "if (pick == NOT_ASKED) return false;",
                "before.reply.join(r, key(text), now)) { Log.i(\"BuddyGlasses\", \"retry joined\"); return true; }",
                "if (dropEcho(SAID.heardAnswer(text, now, pick, options, app.getString(R.string.voice_card_question)), r, LOG)) return true;",
                "if (pick == UNCLEAR)", "mark(ses.id, true)", "b.changeFromApp(", "b.pickFromApp(",
                "Shared out = new Shared(r, key(text), now);", "out.text(got);", "Voice.speak(app, got, true);",
                "before.release();", "new Turn(ses, out)", "turns.put(ses.id, turn); latest = turn;", "turn.listen(");
        assertEquals(take.indexOf(".join(r,"), take.lastIndexOf(".join(r,"));
        assertFalse(take.contains("r.text(got)"));
        assertEquals(take.indexOf("out.text(got)"), take.lastIndexOf("out.text(got)"));
        assertFalse(link.substring(link.indexOf("class Shared "), link.indexOf("enum Phrase ")).contains("Voice."));
        inOrder(link, "void release() {", "if (latest == this) latest = null;", "if (!handed) reply.end();");
    }

    @Test public void coreGuardsEveryActionButAlwaysSettlesAndLetsNormalInputThrough() throws IOException {
        String core = source("CoreMode.java").replaceAll("\\s+", " ");
        String take = core.substring(core.indexOf("boolean take(Command c,"), core.indexOf("private void enter("));
        inOrder(take, "Route route = s.take(c, SystemClock.elapsedRealtime()); boolean expired = s.expired; s.expired = false;",
                "if (route == Route.NORMAL || !GlassesLink.echoed(GlassesLink.words(text), r)) { switch (route) {",
                "case NORMAL: if (expired)", "r.text(app.getString(R.string.core_off));",
                "Voice.speak(app, app.getString(R.string.core_off), true); } break;",
                "case ENTER: enter(r);", "case TURN: run(s.held(), r, text);", "case EXIT:", "s.off();", "cut.end();",
                "case BUSY: say(r,", "default: say(r, app.getString(route == Route.SAY_ON ? R.string.core_on : R.string.core_off));",
                "} } settleNow(); return route != Route.NORMAL;");
        assertEquals(take.indexOf("return "), take.lastIndexOf("return "));
        inOrder(core, "if (MemoCollector.KEY.equals(chat)) return true;", "if (MemoPhone.holding()) return true;",
                "boolean mayHold(String chat)", "return !MemoPhone.holding() &&", "private void enter(",
                "synchronized (MemoPhone.class) { if (MemoPhone.holding()) say(r, app.getString(R.string.core_busy)); else enterIdle(r); }",
                "private void enterIdle(", "!s.mayHold(ses.id)", "run(ses.id, r, null);", "private void run(",
                "int op = s.begin(chat, r, at);");
        assertTrue(source("MemoPhone.java").contains("holding() || CoreMode.holding()) return false;"));
    }

    @Test public void onlyAdmittedGlassesReadingsEnterTheEchoHistory() throws IOException {
        String voice = source("Voice.java").replaceAll("\\s+", " ");
        inOrder(voice, "static void speak(Context c, String text, boolean phoneVoice, Sessions.Msg reply) {",
                "Looper.myLooper() != android.os.Looper.getMainLooper()", "ends.post(() -> speak(app, text, phoneVoice, reply)); return;",
                "if (listening()) return; String clean = spoken(c, text); if (clean.isEmpty()) return;",
                "lastSaid = text; if (phoneVoice) GlassesLink.spoke(clean); SpeechPause.begin(c); AudioRoute.use(c);",
                "if (phoneVoice || AudioRoute.waiting(c)", "WatchVoice.speak(c, clean,");
        assertEquals(voice.indexOf("GlassesLink.spoke("), voice.lastIndexOf("GlassesLink.spoke("));
        String link = source("GlassesLink.java").replaceAll("\\s+", " ");
        inOrder(link, "line -> Log.i(\"BuddyGlasses\", line)", "SAID.add(words, SystemClock.elapsedRealtime());",
                "return dropEcho(SAID.heard(heard, SystemClock.elapsedRealtime()), r, LOG);",
                "if (!match) return false; log.accept(\"echo dropped\"); r.end(); return true; }");
        assertEquals(link.indexOf("echo dropped"), link.lastIndexOf("echo dropped"));
        inOrder(link, "Voice.speak(app, got, true);", "Voice.speak(app, words, true, Glasses.tag(app, ses, msg));",
                "Voice.speak(app, words, true);");
        String coreOff = "Voice.speak(app, app.getString(R.string.core_off), true);";
        inOrder(source("CoreMode.java"), coreOff, coreOff, "Voice.speak(app, words, true);");
    }

    /** Only the ask tool marks a voice question: never first use (Trust), the takeover reminder or the pairing code. */
    @Test public void onlyTheAskToolRaisesAVoiceQuestion() throws IOException {
        int calls = 0;
        for (File file : new File("src/main/java/app/buddy/assistant").listFiles()) {
            calls += source(file.getName()).split("\\.askTool\\(", -1).length - 1;
        }
        assertEquals(1, calls);
        String tools = source("Tools.java");
        int ask = tools.indexOf("case \"ask\":");
        String body = tools.substring(ask, tools.indexOf("case \"", ask + 10));
        assertTrue(body.contains("svc.askTool("));
    }

    /**
     * A first-use (Trust) prompt waits in a Hi Memo turn and an option is spoken: it is not a voice question, so
     * neither the next Hi Memo utterance nor a Live call answers it, and both send the user to the phone.
     */
    @Test public void aSpokenOptionNeverAnswersAPermissionPrompt() throws IOException {
        List<String> options = Arrays.asList("Hard", "Trust"); // "second" is Trust
        assertEquals(1, GlassesLink.choice(options, "second"));
        GlassesLink.mark("memo", true);
        try {
            Object voiceCard = null; // only askTool's cards are one: see onlyTheAskToolRaisesAVoiceQuestion
            // Hi Memo: nothing is answered, and the turn says "needs your OK on the phone"
            assertEquals(GlassesLink.NOT_ASKED, GlassesLink.answer(null, voiceCard, options, "second"));
            assertEquals(GlassesLink.Phrase.CARD, GlassesLink.phrase(1000, false, true, false, false));
            // Live, also once the reply has ended
            assertTrue(GlassesLink.phoneOnly(false, "memo", voiceCard));
            GlassesLink.mark("memo", false);
            assertTrue(GlassesLink.phoneOnly(false, "memo", voiceCard));
            assertFalse(GlassesLink.phoneOnly(false, "memo", new Object())); // the agent's own question
            assertFalse(GlassesLink.phoneOnly(false, "other", voiceCard)); // a chat without a Hi Memo run: as before
        } finally {
            GlassesLink.mark("memo", null);
        }
        // and CodexLive asks before it could pick, type or approve
        String live = source("CodexLive.java");
        String card = live.substring(live.indexOf("private static boolean answerCard("));
        int guard = card.indexOf("if (GlassesLink.phoneOnly(b.keptOnPhone(), s.id, b.voiceCard())) {");
        assertTrue(guard > 0);
        String refusal = card.substring(guard, card.indexOf("}", guard));
        assertTrue(refusal.contains("on the phone's screen") && refusal.contains("return true;"));
        for (String answers : new String[]{"if (options != null)", "b.pickFromApp(", "b.changeFromApp(",
                "b.answerFromApp("}) {
            assertTrue(answers, card.indexOf(answers) > guard);
        }
    }

    /** A member's approval still waits when the leader's turn is released: it stays on the phone. */
    @Test public void anApprovalFromAHiMemoRunStaysOnThePhoneAfterIt() throws IOException {
        GlassesLink.mark("lead", true);
        GlassesLink.mark("lead", null);
        assertTrue(GlassesLink.phoneOnly(true, "lead", null));
        assertFalse(GlassesLink.phoneOnly(false, "other", null)); // control: another chat's approval, as before
        String link = source("GlassesLink.java");
        String release = link.substring(link.indexOf("void release() {"));
        int keep = release.indexOf("b.keepOnPhone(chat.id)");
        assertTrue(keep > 0 && keep < release.indexOf("mark(chat.id, null)"));
        String bubble = source("Bubble.java");
        assertTrue(bubble.contains("shownCard.phone = true") && bubble.contains("for (Card c : queued) if (chat.equals"));
        assertTrue(bubble.contains("Prefs.voiceCards(svc) && !byHand(card)"));
        assertEquals(3, bubble.split("byHand\\(card\\)", -1).length - 1); // speakCard, listening, and what it heard
    }

    /** Highlights that can't be read must not leave a screen step looking like a plain question. */
    @Test public void unreadableHighlightsAreRefused() throws Exception {
        assertTrue(Tools.badMarks("12"));
        assertTrue(Tools.badMarks(new JSONArray("[\"12\"]")));
        assertFalse(Tools.badMarks(new JSONArray("[{\"element\":12}]"))); // a screen step
        assertFalse(Tools.badMarks(new JSONArray("[12]")));
        assertFalse(Tools.badMarks(new JSONArray())); // an ordinary question
        assertFalse(Tools.badMarks(null));
        assertFalse(Tools.badMarks(JSONObject.NULL));
        String tools = source("Tools.java");
        assertTrue(tools.indexOf("if (badMarks(a.opt(\"highlight\"))") < tools.indexOf("svc.askTool("));
    }

    /** The answered turn is live again before the pick, which shows (and would read) a queued question. */
    @Test public void aQueuedQuestionIsLeftToTheNewReply() throws IOException {
        String link = source("GlassesLink.java");
        String take = link.substring(link.indexOf("private boolean takesAnswer("));
        int live = take.indexOf("mark(ses.id, true)");
        assertTrue(live > 0 && live < take.indexOf("b.changeFromApp(") && live < take.indexOf("b.pickFromApp("));
    }

    /** Incognito switched on, before a question or after it was read: the turn lets go, the approval guard stays. */
    @Test public void incognitoEndsTheGlassesPartOfARun() throws IOException {
        List<String> options = Arrays.asList("Yes", "No");
        Object card = new Object();
        GlassesLink.mark("private", true);
        try {
            assertEquals(GlassesLink.UNCLEAR, GlassesLink.answer(card, card, options, "yes or no")); // control: normal
            GlassesLink.mark("private", false);
            assertFalse(GlassesLink.says("private")); // a later question isn't a voice question
            assertTrue(GlassesLink.phoneOnly(false, "private", null));
            for (String words : new String[]{"yes", "yes or no"}) { // the question it read is forgotten
                assertEquals(GlassesLink.NOT_ASKED, GlassesLink.answer(null, card, options, words));
            }
        } finally {
            GlassesLink.mark("private", null);
        }
        String link = source("GlassesLink.java");
        String changed = link.substring(link.indexOf("public void onChatsChanged() {"));
        changed = changed.substring(changed.indexOf("if (!done && chat.incognito) {"), changed.indexOf("main.post("));
        for (String step : new String[]{"asked = null;", "handed = true;", "reply.end();", "mark(chat.id, false);",
                "main.removeCallbacks(this);"}) {
            assertTrue(step, changed.contains(step));
        }
        assertTrue(link.contains("if (handed || !forGlasses(msg)) return;")); // handed: nothing more is forwarded
        assertTrue(link.contains("exists && !chat.incognito && notifyPhone("));
    }

    /** foo_bar and foobar clean up to the same word: the pane gets the labels as written. */
    @Test public void theTextPaneKeepsTheLabelsAsWritten() throws IOException {
        assertTrue(source("GlassesLink.java").contains("String words = app.getString(R.string.voice_card_question,"));
    }

    @Test public void onlyTheTwoExistingReplyReadsAreTaggedAndOnlyOpenClawIsClipped() throws IOException {
        String link = source("GlassesLink.java");
        int words = link.indexOf("String words = Voice.spoken(app, msg.text");
        int clip = link.indexOf("reply.text(words.length() > 3000", words);
        int gate = link.indexOf("if (msg.kind == Bubble.Kind.BUDDY)", clip);
        int read = link.indexOf("Voice.speak(app, words, true, Glasses.tag(app, ses, msg))", gate);
        assertTrue(words > 0 && words < clip && clip < gate && gate < read);
        assertEquals(link.indexOf("Glasses.tag("), link.lastIndexOf("Glasses.tag("));
        assertFalse(source("CoreMode.java").contains("Glasses.tag("));
        String hub = source("ChatHub.java");
        int spoken = hub.indexOf("(Prefs.speakReplies(app) || ses.spokenRun)");
        int ordinary = hub.indexOf("Voice.speak(app, text, false, Glasses.tag(app, ses, m))", spoken);
        assertTrue(spoken > 0 && ordinary > spoken && hub.indexOf("l.onMessage(ses, m)", spoken) > ordinary);
        assertTrue(hub.substring(spoken, ordinary).contains("!ses.watch"));
        String voice = source("Voice.java");
        int queue = voice.indexOf("if (phoneVoice || AudioRoute.waiting(c) || link || WatchVoice.active())");
        int tag = voice.indexOf("new Glasses.Reading(reply, clean)", queue);
        int fallback = voice.indexOf("} else {", tag);
        int direct = voice.indexOf("here(c, clean)", fallback);
        assertTrue(queue > 0 && tag > queue && fallback > tag && direct > fallback);
        assertTrue(voice.substring(fallback, direct).contains("if (reply != null) Glasses.readingLog(\"timing outcome=direct clock=60s\")"));
        assertTrue(voice.contains("tts.speak(text, TextToSpeech.QUEUE_ADD, new Bundle(), \"buddy-\""));
    }
}
