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
