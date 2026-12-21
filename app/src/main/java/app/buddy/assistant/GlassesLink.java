package app.buddy.assistant;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.MILLISECONDS;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** MemoMind's OpenClaw Config. Only McpServer's local listener calls this, before its own token check. */
final class GlassesLink {
    static final String KEY = "glasses_key";
    private static final int MAX = 1024 * 1024, TICK = 30000;
    private static final String CHAT = "/v1/chat/completions";
    private static final long START = System.nanoTime();
    private static final Set<Connection> open = ConcurrentHashMap.newKeySet();
    private static final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "Glasses timeout");
        thread.setDaemon(true);
        return thread;
    });

    interface Reply {
        void text(String words);
        void end();
        boolean gone();
    }

    interface Asker {
        void ask(String text, Reply reply);
    }

    private final Supplier<String> key;
    private final Asker asker;
    private final Consumer<String> log;
    private final int deadline;
    private final Map<String, Answer> runs = new LinkedHashMap<>();

    GlassesLink(Supplier<String> key, Asker asker, Consumer<String> log, int deadline) {
        this.key = key;
        this.asker = asker;
        this.log = log;
        this.deadline = deadline;
    }

    static boolean takes(String method, String path, Map<String, String> headers) {
        return !path.startsWith(Relay.PATH) && !path.startsWith(McpServers.PATH)
                && ("websocket".equalsIgnoreCase(headers.get("upgrade"))
                || ("POST".equals(method) && path.endsWith("/chat/completions")));
    }

    static void closeAll() {
        for (Connection c : open) c.abort();
    }

    private static boolean matches(String key, String shown) {
        return key != null && !key.isEmpty() && shown != null
                && MessageDigest.isEqual(key.getBytes(UTF_8), shown.getBytes(UTF_8));
    }

    void serve(Socket socket, InputStream in, OutputStream out, String path, String query,
               Map<String, String> headers, Runnable known) {
        Connection c = new Connection(socket);
        open.add(c);
        try {
            String secret = key.get();
            if ("websocket".equalsIgnoreCase(headers.get("upgrade"))) {
                if (secret == null || secret.isEmpty()) unauthorized(out);
                else gateway(c, in, out, headers, known, secret);
            } else post(c, in, out, path, query, headers, known, secret);
        } catch (Exception ignored) {
            // Never forward a parser exception to McpServer's log. Android includes the input in its message.
        } finally {
            c.close();
            open.remove(c);
            if (c.request != 0) log.accept("hang-up " + elapsed(c.request) + " ms");
        }
    }

    private static void unauthorized(OutputStream out) throws IOException {
        McpServer.send(out, 401, "application/json", "{\"error\":\"unauthorized\"}");
    }

    private static final byte[] END = new byte[0];

    /** Producers never write or wait for room, even when a peer stops reading during the handshake. */
    private static final class Connection {
        final Socket socket;
        final ArrayBlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(256);
        volatile boolean gone;
        volatile long request;
        private int pending;

        Connection(Socket socket) {
            this.socket = socket;
        }

        synchronized void send(byte[] data) {
            if (gone) return;
            if (data.length > MAX - pending || !queue.offer(data)) abort();
            else pending += data.length;
        }

        synchronized void abort() {
            if (gone) return;
            gone = true;
            timer.execute(this::close);
        }

        void close() {
            gone = true;
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }

        void write(OutputStream out, InputStream http, boolean stream) {
            try {
                long ping = System.nanoTime();
                while (!gone) {
                    byte[] data = queue.poll(http == null ? TICK : 1000, MILLISECONDS);
                    if (data == END) return;
                    if (data != null) {
                        synchronized (this) {
                            pending -= data.length;
                        }
                    } else if (http == null) {
                        data = event("tick", obj("ts", System.currentTimeMillis()));
                    } else {
                        if (McpServer.gone(socket, http)) return;
                        if (!stream || elapsed(ping) < 10000) continue;
                        data = ": ping\n\n".getBytes(UTF_8);
                    }
                    out.write(data);
                    out.flush();
                    ping = System.nanoTime();
                }
            } catch (IOException | InterruptedException ignored) {
            } finally {
                close();
            }
        }
    }

    private static long elapsed(long start) {
        return (System.nanoTime() - start) / 1000000;
    }

    private static JSONObject obj(Object... fields) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i < fields.length; i += 2) o.put((String) fields[i], fields[i + 1]);
        } catch (JSONException impossible) {
            throw new IllegalArgumentException(impossible);
        }
        return o;
    }

    private JSONObject parse(String text) {
        try {
            org.json.JSONTokener tokens = new org.json.JSONTokener(text);
            JSONObject data = new JSONObject(tokens);
            if (tokens.nextClean() == 0) return data;
        } catch (JSONException | StackOverflowError ignored) {
        }
        log.accept("bad JSON, " + text.getBytes(UTF_8).length + " bytes");
        return null;
    }

    private static byte[] event(String name, JSONObject payload) {
        return WebSocket.text(obj("type", "event", "event", name, "payload", payload).toString());
    }

    private static byte[] response(Object id, boolean ok, JSONObject payload) {
        return WebSocket.text(obj("type", "res", "id", id, "ok", ok, ok ? "payload" : "error", payload).toString());
    }

    private static void refuse(Connection c, Object id, String reason) {
        JSONObject error = obj("code", "INVALID_REQUEST", "message", reason, "details",
                "protocol mismatch".equals(reason) ? obj("code", "PROTOCOL_MISMATCH") : null);
        c.send(response(id, false, error));
    }

    private void gateway(Connection c, InputStream in, OutputStream out, Map<String, String> headers,
                         Runnable known, String secret) throws Exception {
        String wsKey = headers.get("sec-websocket-key");
        if (wsKey == null || !wsKey.matches("[a-zA-Z0-9+/]{22}==")
                || !"13".equals(headers.get("sec-websocket-version"))) {
            McpServer.send(out, 400, null, null);
            return;
        }
        ScheduledFuture<?> cutoff = timer.schedule(c::close, deadline, MILLISECONDS);
        Thread writer = new Thread(() -> c.write(out, null, false), "Glasses writer");
        try {
            out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Accept: " + WebSocket.accept(wsKey) + "\r\n\r\n").getBytes(UTF_8));
            out.flush();
            writer.start();
            c.send(event("connect.challenge", obj("nonce", UUID.randomUUID().toString().replace("-", ""),
                    "ts", System.currentTimeMillis())));
            WebSocket ws = new WebSocket(in, c::send);
            boolean connected = false;
            while (!c.gone) {
                String text = ws.read(connected ? MAX : 65536);
                if (text == null || c.gone) break;
                JSONObject req = parse(text);
                Object id = req == null ? null : req.opt("id");
                String method = req == null ? "" : req.optString("method");
                JSONObject p = req == null ? null : req.optJSONObject("params");
                if (p == null) p = new JSONObject();
                if (id == null || !"req".equals(req.optString("type")) || (!connected && !"connect".equals(method))) {
                    refuse(c, id == null ? "" : id, "invalid request");
                    c.send(WebSocket.close(1008));
                    break;
                }
                if (!connected) {
                    if (!connect(c, id, p, secret)) break;
                    if (!cutoff.cancel(false) || c.gone) return;
                    c.socket.setSoTimeout(0);
                    known.run();
                    connected = true;
                } else if ("health".equals(method)) {
                    c.send(response(id, true, obj("ok", true)));
                } else if ("chat.send".equals(method)) {
                    chat(c, id, p);
                } else {
                    log.accept("unknown method " + (method.matches("[A-Za-z][A-Za-z0-9._]{0,31}") ? method : "?"));
                    refuse(c, id, "unknown method");
                }
            }
            // Give the writer a bounded chance to send the close frame before the socket goes away.
            c.send(END);
            writer.join(1000);
        } finally {
            cutoff.cancel(false);
            c.close();
            writer.interrupt();
            writer.join();
        }
    }

    private boolean connect(Connection c, Object id, JSONObject p, String secret) {
        JSONObject auth = p.optJSONObject("auth");
        if (auth == null) auth = new JSONObject();
        int min = p.optInt("minProtocol", 4), max = p.optInt("maxProtocol", 4);
        String role = p.optString("role", "operator");
        boolean valid = matches(secret, auth.optString("token"));
        int version = max >= 4 && min <= 4 ? 4 : max >= 3 && min <= 3 ? 3 : 0; // highest of 4, 3 inside the range
        log.accept("connect token=" + auth.has("token") + " deviceToken=" + auth.has("deviceToken")
                + " password=" + auth.has("password") + " device=" + p.has("device")
                + " role=" + ("operator".equals(role) || "node".equals(role) ? role : "other")
                + " range=" + min + "-" + max + (!valid ? " refused token" : version == 0 ? " refused protocol" : " accepted"));
        if (!valid || version == 0) {
            refuse(c, id, !valid ? "unauthorized" : "protocol mismatch");
            c.send(WebSocket.close(valid ? 1002 : 1008));
            return false;
        }
        JSONArray scopes = p.optJSONArray("scopes");
        JSONObject defaults = obj("defaultAgentId", "main", "mainKey", "main", "mainSessionKey", "agent:main:main");
        JSONObject snapshot = obj("presence", new JSONArray(), "health", obj(), "uptimeMs", elapsed(START),
                "stateVersion", obj("presence", 0, "health", 0), "sessionDefaults", defaults);
        c.send(response(id, true, obj("type", "hello-ok", "protocol", version,
                "server", obj("version", BuildInfo.VERSION, "connId", UUID.randomUUID().toString()),
                "features", obj("methods", new JSONArray().put("health").put("chat.send"),
                        "events", new JSONArray().put("connect.challenge").put("chat").put("tick")),
                "snapshot", snapshot, "auth", obj("role", role, "scopes", scopes == null ? new JSONArray() : scopes),
                "policy", obj("maxPayload", MAX, "maxBufferedBytes", MAX, "tickIntervalMs", TICK))));
        return true;
    }

    private void chat(Connection c, Object id, JSONObject p) {
        String run = p.optString("idempotencyKey", "");
        if (run.isEmpty()) run = UUID.randomUUID().toString();
        String session = p.optString("sessionKey", "agent:main:main");
        Answer answer;
        synchronized (runs) {
            answer = runs.get(run);
            log.accept("chat.send sessionKey=" + p.has("sessionKey") + " message=" + p.has("message")
                    + " idempotencyKey=" + p.has("idempotencyKey") + (answer == null ? " new" : " repeated"));
            if (answer != null) {
                answer.resume(c, id, session);
                return;
            }
            answer = new Answer(c, run, session, false);
            runs.put(run, answer);
            if (runs.size() > 20) runs.remove(runs.keySet().iterator().next());
            c.send(response(id, true, obj("runId", run, "status", "started")));
        }
        asker.ask(p.optString("message", "").trim(), answer);
    }

    private void post(Connection c, InputStream in, OutputStream out, String path, String query,
                      Map<String, String> headers, Runnable known, String secret) throws Exception {
        String auth = headers.get("authorization");
        boolean bearer = auth != null && auth.regionMatches(true, 0, "Bearer ", 0, 7);
        String flags = "POST " + (CHAT.equals(path) ? CHAT : "other path")
                + " auth=" + (auth == null ? "none" : bearer ? "bearer" : "other")
                + " queryToken=" + (query != null && query.matches("(?i)(.*&)?(access_)?token=.*"));
        if (!bearer || !matches(secret, auth.substring(7))) {
            log.accept(flags);
            unauthorized(out);
            return;
        }
        known.run();
        byte[] body;
        try {
            body = McpServer.readBody(in, headers, MAX);
        } catch (McpServer.TooLarge e) {
            McpServer.send(out, 413, null, null);
            return;
        } catch (NumberFormatException | IOException e) {
            log.accept("bad request body");
            McpServer.send(out, 400, null, null);
            return;
        }
        JSONObject request = parse(new String(body, UTF_8));
        if (request == null) {
            McpServer.send(out, 400, null, null);
            return;
        }
        boolean stream = request.optBoolean("stream");
        JSONArray messages = request.optJSONArray("messages");
        int count = messages == null ? 0 : messages.length();
        boolean system = false, user = false;
        Object content = null;
        for (int i = 0; i < count; i++) {
            JSONObject msg = messages.optJSONObject(i);
            if (msg == null) continue;
            String role = msg.optString("role");
            if ("system".equals(role)) system = true;
            if ("user".equals(role)) {
                user = true;
                content = msg.opt("content");
            }
        }
        log.accept(flags + " stream=" + stream + " messages=" + count + " system=" + system + " user=" + user
                + " content=" + (content instanceof String ? "string" : content instanceof JSONArray ? "parts" : "other")
                + " userField=" + request.has("user") + " sessionHeader=" + headers.containsKey("x-openclaw-session-key"));
        if (!user) {
            McpServer.send(out, 400, null, null);
            return;
        }
        StringBuilder words = new StringBuilder();
        if (content instanceof String) words.append(content);
        if (content instanceof JSONArray) {
            JSONArray parts = (JSONArray) content;
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                if (part != null && "text".equals(part.optString("type"))) words.append(part.optString("text")).append(' ');
            }
        }
        if (stream) {
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nCache-Control: no-cache\r\n"
                    + "Connection: close\r\n\r\n").getBytes(UTF_8));
            out.flush();
        }
        if (c.gone) return;
        Answer answer = new Answer(c, "chatcmpl-" + UUID.randomUUID(), null, stream);
        asker.ask(words.toString().trim(), answer);
        c.write(out, in, stream);
    }

    /** A retry moves the output of this turn atomically with its acknowledgement. */
    private final class Answer implements Reply {
        private final long start = System.nanoTime(), created = System.currentTimeMillis() / 1000;
        private final String run;
        private final boolean stream;
        private final StringBuilder all = new StringBuilder();
        private Connection client;
        private String session;
        private int seq;
        private boolean ended;

        Answer(Connection client, String run, String session, boolean stream) {
            this.client = client;
            client.request = start;
            this.run = run;
            this.session = session;
            this.stream = stream;
        }

        synchronized void resume(Connection c, Object id, String key) {
            session = key;
            c.send(response(id, true, obj("runId", run, "status", ended ? "ok" : "in_flight")));
            if (ended) c.send(chatEvent(null));
            else {
                client.request = 0;
                client = c;
                c.request = start;
            }
        }

        @Override public synchronized boolean gone() {
            return client == null || client.gone;
        }

        @Override public synchronized void text(String words) {
            if (ended || words.isEmpty()) return;
            if (all.length() == 0) log.accept("first text " + elapsed(start) + " ms");
            else words = "\n" + words;
            all.append(words);
            if (session != null) client.send(chatEvent(words));
            else if (stream) client.send(chunk(words));
        }

        @Override public synchronized void end() {
            if (ended) return;
            ended = true;
            log.accept("end " + elapsed(start) + " ms");
            if (session != null) client.send(chatEvent(null));
            else {
                if (stream) {
                    client.send(chunk(null));
                    client.send("data: [DONE]\n\n".getBytes(UTF_8));
                } else {
                    byte[] body = completion(obj("role", "assistant", "content", all.toString()), "stop").getBytes(UTF_8);
                    client.send(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "
                            + body.length + "\r\nConnection: close\r\n\r\n").getBytes(UTF_8));
                    client.send(body);
                }
                client.send(END);
            }
            if (client.request == start) client.request = 0;
            client = null;
        }

        private byte[] chatEvent(String delta) {
            JSONObject message = obj("role", "assistant", "timestamp", System.currentTimeMillis(),
                    "content", new JSONArray().put(obj("type", "text", "text", all.toString())));
            return event("chat", obj("runId", run, "sessionKey", session, "seq", ++seq,
                    "state", delta == null ? "final" : "delta", "deltaText", delta, "message", message));
        }

        private String completion(JSONObject message, Object finish) {
            JSONObject choice = obj("index", 0, stream ? "delta" : "message", message, "finish_reason", finish);
            return obj("id", run, "object", stream ? "chat.completion.chunk" : "chat.completion",
                    "created", created, "model", "openclaw/default", "choices", new JSONArray().put(choice)).toString();
        }

        private byte[] chunk(String words) {
            return ("data: " + completion(words == null ? obj() : obj("role", "assistant", "content", words),
                    words == null ? "stop" : JSONObject.NULL) + "\n\n").getBytes(UTF_8);
        }
    }

    static final int RETRY_MS = 10000;

    /** 065: one ask and its retries share the same reply from the start. Main thread only. */
    static final class Shared implements Reply {
        private final List<Reply> replies = new ArrayList<>();
        private final List<String> history = new ArrayList<>();
        private final String key;
        private final long at;
        private boolean ended;

        Shared(Reply first, String key, long at) {
            replies.add(first);
            this.key = key;
            this.at = at;
        }

        boolean join(Reply r, String key, long now) {
            if (ended || now - at > RETRY_MS || key.isEmpty() || !this.key.equals(key)) return false;
            for (String words : history) r.text(words);
            replies.add(r);
            return true;
        }

        @Override public void text(String words) {
            if (ended) return;
            history.add(words);
            for (Reply r : replies) r.text(words);
        }

        @Override public void end() {
            if (ended) return;
            ended = true;
            history.clear();
            for (Reply r : replies) r.end();
        }

        @Override public boolean gone() {
            for (Reply r : replies) if (!r.gone()) return false;
            return true;
        }
    }

    enum Phrase { NONE, WORKING, CARD, QUESTION, HANDOVER }
    enum End { RUNNING, QUEUED, ANSWERED, NO_REPLY }

    /** question: a voice question this turn hasn't said yet. */
    static Phrase phrase(long ms, boolean said, boolean card, boolean previousCard, boolean question) {
        if (ms >= 120000) return Phrase.HANDOVER;
        if (question) return Phrase.QUESTION;
        if (card && !previousCard) return Phrase.CARD;
        if (!said && ms >= 6000) return Phrase.WORKING;
        return Phrase.NONE;
    }

    /** The reply ends once the question is read, so MemoMind listens without hearing Buddy's own voice. */
    static boolean askOver(long ms, boolean speaking) {
        return ms >= 30000 || ms >= 2000 && !speaking;
    }

    static final int NONE = -1, UNCLEAR = -2, TYPED = -3, NOT_ASKED = -4;
    private static final String[] POSITIONS = {"first|1st", "second|2nd", "third|3rd", "fourth|4th"},
            NUMBERS = {"1|one", "2|two", "3|three", "4|four"};

    private static String plain(String words) {
        return " " + words.toLowerCase(Locale.ROOT).replaceAll("[\\p{Punct}¿¡。、！？，]+", " ")
                .replaceAll("\\s+", " ").trim() + " ";
    }

    /** 065: keep contractions together and treat other punctuation as word boundaries. */
    static List<String> words(String text) {
        List<String> words = new ArrayList<>();
        String lower = text.toLowerCase(Locale.ROOT).replace("'", "").replace("’", "");
        for (String word : lower.split("[^\\p{L}\\p{N}]+")) {
            if (!word.isEmpty()) words.add(word);
        }
        return words;
    }

    static String key(String text) {
        return String.join(" ", words(text));
    }

    static final int ECHO_WORDS = 3, ECHO_MS = 60000, WORD_MS = 400;

    /** Count each word once per occurrence, within one stretch of the reading. */
    static boolean echo(List<String> heard, List<String> spoken) {
        int n = heard.size(), window = n + n / 3 + 1;
        if (n < ECHO_WORDS || spoken.size() * 10 < n * 7) return false;
        Map<String, Integer> needed = new HashMap<>();
        for (String word : heard) needed.merge(word, 1, Integer::sum);
        int matches = 0;
        for (int i = 0; i < spoken.size(); i++) {
            if (i >= window) {
                String old = spoken.get(i - window);
                if (needed.containsKey(old) && needed.merge(old, 1, Integer::sum) > 0) matches--;
            }
            String word = spoken.get(i);
            if (needed.containsKey(word) && needed.merge(word, -1, Integer::sum) >= 0) matches++;
            if (matches * 10 >= n * 7) return true;
        }
        return false;
    }

    /** 065: recent glasses readings, each with its own estimated end. Main thread only. */
    static final class Said {
        private static final class Reading {
            final List<String> words;
            final long until;

            Reading(String text, long now) {
                words = words(text);
                until = now + ECHO_MS + WORD_MS * Math.min(words.size(), 600);
            }
        }

        private final List<Reading> readings = new ArrayList<>();

        void add(String text, long now) {
            readings.removeIf(r -> now > r.until);
            readings.add(new Reading(text, now));
        }

        boolean heard(List<String> heard, long now) {
            return heard(heard, now, null, null);
        }

        boolean heardAnswer(String text, long now, int pick, List<String> options, String template) {
            if (pick < 0) return heard(words(text), now);
            return alone(options, text) < 0 && heard(words(text), now, options.get(pick), template);
        }

        boolean heard(List<String> heard, long now, String label, String template) {
            readings.removeIf(r -> now > r.until);
            for (Reading r : readings) {
                if (!echo(heard, r.words)) continue;
                if (label == null || framed(heard, r.words, words(label), template)) return true;
            }
            return false;
        }

        /** A label in a sentence can be a real answer even when all its words were read out. */
        private static boolean framed(List<String> heard, List<String> spoken, List<String> label, String template) {
            if (label.isEmpty() || template == null) return false;
            int question = template.indexOf("%1$s"), options = template.indexOf("%2$s");
            if (question < 0 || options < question + 4) return false;
            for (String part : new String[]{template.substring(0, question), template.substring(question + 4, options)}) {
                List<String> marker = words(part);
                if (!marker.isEmpty() && outside(heard, label, marker) && outside(spoken, label, marker)) return true;
            }
            return false;
        }

        private static boolean outside(List<String> text, List<String> label, List<String> marker) {
            int at = Collections.indexOfSubList(text, label);
            return at >= 0 && (Collections.indexOfSubList(text.subList(0, at), marker) >= 0
                    || Collections.indexOfSubList(text.subList(at + label.size(), text.size()), marker) >= 0);
        }
    }

    private static final Said SAID = new Said();
    private static final Consumer<String> LOG = line -> Log.i("BuddyGlasses", line);

    static void spoke(String words) {
        SAID.add(words, SystemClock.elapsedRealtime());
    }

    static boolean echoed(List<String> heard, Reply r) {
        return dropEcho(SAID.heard(heard, SystemClock.elapsedRealtime()), r, LOG);
    }

    static boolean dropEcho(boolean match, Reply r, Consumer<String> log) {
        if (!match) return false;
        log.accept("echo dropped");
        r.end();
        return true;
    }

    /** A whole label or position only: "in two weeks" is not the second option. */
    static int alone(List<String> options, String words) {
        String heard = plain(words);
        int found = NONE; // the whole utterance: as written first ("5" beside "-5"), then without punctuation
        for (int i = 0; i < options.size(); i++) {
            if (!options.get(i).equalsIgnoreCase(words.trim())) continue;
            if (found != NONE) return UNCLEAR;
            found = i;
        }
        if (found != NONE) return found;
        for (int i = 0; i < options.size(); i++) {
            if (heard.trim().isEmpty() || !plain(options.get(i)).equals(heard)) continue;
            if (found != NONE) return UNCLEAR;
            found = i;
        }
        if (found != NONE) return found;
        for (int i = 0; i < options.size() && i < POSITIONS.length; i++) {
            if (heard.trim().matches("(the )?(" + POSITIONS[i] + ")( one| option)?|(number |option )?("
                    + NUMBERS[i] + ")")) return i;
        }
        return NONE;
    }

    /** The option that words pick, or NONE (the user's own answer) or UNCLEAR (two or more named). */
    static int choice(List<String> options, String words) {
        int found = alone(options, words);
        if (found != NONE) return found;
        String heard = plain(words);
        for (int i = 0; i < options.size(); i++) {
            String option = plain(options.get(i));
            if (option.trim().isEmpty() || !heard.contains(option)) continue;
            if (found != NONE) return UNCLEAR;
            found = i;
        }
        return found;
    }

    /**
     * What an utterance does to the card. asked: the card this turn said; shown: the voice question up now. NOT_ASKED
     * unless they are the very same card; else an option's index, TYPED or UNCLEAR.
     */
    static int answer(Object asked, Object shown, List<String> options, String words) {
        if (asked == null || asked != shown || options == null) return NOT_ASKED;
        int i = choice(options, words);
        return i == NONE ? TYPED : i;
    }

    /** Chats with a Hi Memo run: is its reply still live? Main thread only. */
    private static final Map<String, Boolean> RUNS = new HashMap<>();

    static void mark(String chat, Boolean live) {
        if (live == null) RUNS.remove(chat);
        else RUNS.put(chat, live);
    }

    static boolean says(String chat) {
        return Boolean.TRUE.equals(RUNS.get(chat));
    }

    static boolean runs(String chat) {
        return RUNS.containsKey(chat);
    }

    /**
     * In a Hi Memo run only a voice question (BuddyService.askTool) takes a spoken answer: an approval, an app's Trust
     * or another of Buddy's own questions waits for the phone. kept: the card saw such a run (Bubble.keepOnPhone).
     */
    static boolean phoneOnly(boolean kept, String chat, Object voiceCard) {
        return kept || runs(chat) && voiceCard == null;
    }

    static End end(boolean running, long autoWaitAt, boolean answered) {
        if (running) return End.RUNNING;
        if (autoWaitAt != 0) return End.QUEUED;
        return answered ? End.ANSWERED : End.NO_REPLY;
    }

    static boolean notifyPhone(End end, long ms, boolean handed, boolean gone) {
        return (end == End.ANSWERED || end == End.NO_REPLY) && (ms > 20000 || handed || gone);
    }

    /** A rule's, a "Check again" or a scheduled run has this chat: what it says isn't for the glasses. */
    static boolean outside(Sessions.Session ses) {
        return Triggers.outsideRun(ses.id) || ses.scheduledRun;
    }

    /**
     * The chat a new Hi Memo question goes to: the one the user last sent something in (ChatHub.counts). null means the
     * Glasses chat: the setting says so, there is none, or that one is busy (not the one before it). Never a helper's or
     * member's chat, an archived or incognito one, or one kept for a rule. live: see Helper.live.
     */
    static Sessions.Session target(boolean lastUsed, List<Sessions.Session> all, Predicate<String> kept,
                                   Predicate<Sessions.Session> live) {
        if (!lastUsed) return null;
        Sessions.Session last = null;
        for (Sessions.Session s : all) {
            if (s.usedAt > (last == null ? 0 : last.usedAt) && s.parent.isEmpty() && !s.archived && !s.incognito
                    && !kept.test(s.id)) last = s;
        }
        if (last == null || Team.working(all, last) || last.autoWaitAt != 0 || outside(last) || live.test(last)) return null;
        return last;
    }

    /** The saved Glasses chat, unless a new one is due: it is gone, or incognito (its history is never read out). */
    static Sessions.Session saved(Sessions.Session ses) {
        return ses == null || ses.incognito ? null : ses;
    }

    /**
     * Can't the Glasses chat take a question now? A new message would drop a request Auto has queued; a run that isn't
     * the user's would answer; or an earlier run's helper is still there, and its late answer would pass for this one.
     */
    static boolean refuses(Sessions.Session ses, boolean live) {
        return ses.autoWaitAt != 0 || outside(ses) || !ses.running && live;
    }

    /** Is msg part of the answer to the question? Not what a team member says to the user's own message to it. */
    static boolean forGlasses(Sessions.Msg msg) {
        return !msg.direct && (msg.kind == Bubble.Kind.BUDDY || msg.kind == Bubble.Kind.ERROR);
    }

    /**
     * Has something else taken the chat a Hi Memo turn listens to? A rule's or scheduled run, or (msg) a message the
     * user typed that starts a turn of its own, in an idle chat or a live one. A note to a working agent doesn't.
     */
    static boolean taken(Sessions.Session ses, Sessions.Msg msg) {
        return outside(ses) || msg.kind == Bubble.Kind.USER && (!ses.running || ChatHub.liveInput(ses));
    }

    /** The Glasses chat, made if there is none; null when it can't take a question now. */
    static Sessions.Session glassesChat(Context app, ChatHub hub) {
        Sessions.Session ses = saved(hub.sessions.find(Prefs.glassesChat(app)));
        if (ses == null) {
            ses = hub.sessions.create(Prefs.backend(app), false, Prefs.devMode(app));
            Prefs.setGlassesChat(app, ses.id);
            hub.rename(ses, app.getString(R.string.memo_chat));
            return ses;
        }
        return refuses(ses, Helper.live(app, ses.id)) ? null : ses;
    }

    static GlassesLink phone() {
        return Phone.link;
    }

    /** Only ask enters from a socket thread. */
    private static final class Phone implements Asker {
        static final GlassesLink link = new GlassesLink(() -> Secrets.get(BuddyApp.context(), KEY),
                new Phone(), LOG, 30000);
        private final Handler main = new Handler(Looper.getMainLooper());
        private final Context app = BuddyApp.context();
        /** By chat id: two chats can be answering at once, and each keeps its promise to notify. */
        private final Map<String, Turn> turns = new HashMap<>();
        /** The first send may itself make the last-used chat busy, changing target() for its retry. */
        private Turn latest;

        @Override public void ask(String text, Reply r) {
            main.post(() -> deliver(text, r));
        }

        private void deliver(String text, Reply r) {
            if (text.isEmpty() || BuddyService.get() == null) {
                r.text(app.getString(text.isEmpty() ? R.string.memo_empty : R.string.watch_buddy_off));
                r.end();
                return;
            }
            if (CoreMode.take(text, r)) return; // 054, before takesAnswer: in Core mode nothing answers another chat
            long now = SystemClock.elapsedRealtime();
            if (takesAnswer(text, r, now)) return;
            String key = key(text);
            if (latest != null && latest.reply.join(r, key, now)) {
                Log.i("BuddyGlasses", "retry joined");
                return;
            }
            if (echoed(words(text), r)) return;
            ChatHub hub = ChatHub.get(app);
            Sessions.Session ses = target("last_used".equals(Prefs.glassesTarget(app)), hub.sessions.all,
                    id -> Triggers.keptChat(app, id), s -> Helper.live(app, s.id));
            String where = "last used";
            if (ses == null) {
                where = "Glasses chat";
                ses = glassesChat(app, hub);
                if (ses == null) {
                    Log.i("BuddyGlasses", "refused");
                    r.text(app.getString(R.string.memo_busy));
                    r.end();
                    return;
                }
            }
            Log.i("BuddyGlasses", where);
            Turn before = turns.get(ses.id);
            if (before != null && before.reply.join(r, key, now)) {
                Log.i("BuddyGlasses", "retry joined");
                return;
            }
            if (before != null) hub.removeListener(before); // (this question is not a typed message that takes over)
            String refusal = hub.sendGlasses(ses, text);
            if (refusal != null) {
                if (before != null) hub.addListener(before);
                r.text(refusal);
                r.end();
                return;
            }
            if (before != null) before.release(); // a note to the running chat takes over its replies
            Turn turn = new Turn(ses, new Shared(r, key, now));
            turns.put(ses.id, turn);
            latest = turn;
            turn.listen(hub);
            Voice.warm(app); // 050: start the engine now, not when the reply is there
        }

        /** 052: true when text answers the question a turn here just said; nothing goes to the chat then. */
        private boolean takesAnswer(String text, Reply r, long now) {
            Bubble b = BuddyService.get().bubble();
            Object q = b == null ? null : b.voiceCard();
            Sessions.Session ses = q == null ? null : b.pendingChat();
            Turn before = ses == null ? null : turns.get(ses.id);
            List<String> options = before == null ? null : b.pendingOptions();
            int pick = answer(before == null ? null : before.asked, q, options, text);
            if (pick == NOT_ASKED) return false;
            if (before.reply.join(r, key(text), now)) {
                Log.i("BuddyGlasses", "retry joined");
                return true;
            }
            if (dropEcho(SAID.heardAnswer(text, now, pick, options, app.getString(R.string.voice_card_question)),
                    r, LOG)) return true;
            if (pick == UNCLEAR) { // text only: nothing spoken for MemoMind's microphone to hear
                Log.i("BuddyGlasses", "answer unclear");
                r.text(app.getString(R.string.memo_unclear, android.text.TextUtils.join(", ", options)));
                r.end();
                return true;
            }
            mark(ses.id, true); // live again before the pick shows a queued question, so the phone doesn't read it too
            String heard = pick == TYPED ? text : options.get(pick);
            if (pick == TYPED) {
                Log.i("BuddyGlasses", "answer typed " + text.trim().split("\\s+").length + " words");
                b.changeFromApp(text);
            } else {
                Log.i("BuddyGlasses", "answer option " + (pick + 1) + "/" + options.size());
                b.pickFromApp(heard);
            }
            String got = app.getString(R.string.memo_picked,
                    heard.length() > 80 ? heard.substring(0, 80) + "…" : heard); // so a mishearing is noticed
            Shared out = new Shared(r, key(text), now);
            out.text(got);
            Voice.speak(app, got, true);
            before.release(); // its reply has ended: the rest of the run goes on this one
            Turn turn = new Turn(ses, out);
            turns.put(ses.id, turn);
            latest = turn;
            turn.listen(ChatHub.get(app));
            return true;
        }

        /** One question in one chat, until its run ends. Main thread. */
        private final class Turn implements ChatHub.Listener, Runnable {
            private final Sessions.Session chat;
            private final Shared reply;
            private final long start = SystemClock.elapsedRealtime();
            private boolean said, answered, card, handed, done;
            /** 052: the question card this turn said (Bubble.voiceCard), and when. */
            private Object asked;
            private long askedAt;
            private PowerManager.WakeLock wake;

            Turn(Sessions.Session chat, Shared reply) {
                this.chat = chat;
                this.reply = reply;
            }

            void listen(ChatHub hub) {
                if (!chat.running) {
                    checkEnd(false);
                    return;
                }
                chat.watch = true;
                mark(chat.id, true);
                hub.addListener(this);
                wake = app.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "buddy:glasses");
                wake.acquire(15 * 60000L);
                main.postDelayed(this, 1000);
            }

            @Override public void onMessage(Sessions.Session ses, Sessions.Msg msg) {
                if (chat != ses || done) return;
                if (taken(ses, msg)) {
                    checkEnd(true);
                    return;
                }
                if (handed || !forGlasses(msg)) return;
                String words = Voice.spoken(app, msg.text.isEmpty() ? msg.label() : msg.text);
                if (words.isEmpty()) return;
                reply.text(words.length() > 3000 ? words.substring(0, 3000) + "…" : words);
                // MemoMind only shows OpenClaw replies; the glasses are a Bluetooth headset, so Buddy reads it there (046)
                // 050: in the phone's own voice, which starts at once; a cloud voice waits for a round trip
                if (msg.kind == Bubble.Kind.BUDDY) {
                    Log.i("BuddyGlasses", "speak");
                    Voice.speak(app, words, true, Glasses.tag(app, ses, msg));
                }
                answered = said = true;
            }

            @Override public void run() {
                BuddyService svc = BuddyService.get();
                Bubble b = svc == null ? null : svc.bubble();
                // shown, not only counted: the tool thread counts a card a moment before the bubble has it
                boolean waiting = BuddyService.cardWaiting(chat.id) && b != null && b.pendingConfirmText() != null;
                Object q = says(chat.id) && b != null && b.pendingChat() == chat ? b.voiceCard() : null;
                long now = SystemClock.elapsedRealtime();
                Phrase due = phrase(now - start, said, waiting, card, q != null && q != asked);
                card = waiting;
                if (due == Phrase.HANDOVER) {
                    reply.text(app.getString(R.string.memo_handover));
                    reply.end();
                    handed = true;
                    mark(chat.id, false);
                    return;
                }
                if (due == Phrase.QUESTION) {
                    Log.i("BuddyGlasses", "question");
                    // as written in the pane (two labels can clean up to the same one); speak cleans its own copy
                    String words = app.getString(R.string.voice_card_question, b.pendingConfirmText(),
                            android.text.TextUtils.join(", ", b.pendingOptions()));
                    reply.text(words);
                    Voice.speak(app, words, true);
                    asked = q;
                    askedAt = now;
                    said = true;
                } else {
                    if (due != Phrase.NONE) {
                        reply.text(app.getString(due == Phrase.CARD ? R.string.memo_card : R.string.memo_working));
                        said = true;
                    }
                    // MemoMind listens again once the reply ends; the turn stays to take the answer
                    if (asked != null && says(chat.id) && askOver(now - askedAt, Voice.isSpeaking())) {
                        Log.i("BuddyGlasses", "question reply end " + (now - askedAt) + " speaking=" + Voice.isSpeaking());
                        reply.end();
                        mark(chat.id, false);
                    }
                }
                main.postDelayed(this, 1000);
            }

            @Override public void onChatsChanged() {
                // 052: Incognito switched on: nothing more of this chat for the glasses, and no answer from them.
                // The run stays marked, so its approvals stay on the phone.
                if (!done && chat.incognito) {
                    asked = null;
                    if (!handed) {
                        handed = true;
                        reply.end();
                        mark(chat.id, false);
                        main.removeCallbacks(this);
                    }
                }
                // ChatHub may already have posted a follow-up for notes the agent missed.
                if (!done && (!chat.running || outside(chat) || ChatHub.get(app).sessions.find(chat.id) == null)) {
                    main.post(() -> checkEnd(false));
                }
            }

            /** over: something else has taken the chat (see taken), so this turn ends as if it had stopped. */
            private void checkEnd(boolean over) {
                if (done) return;
                boolean exists = ChatHub.get(app).sessions.find(chat.id) == chat;
                End state = end(exists && chat.running && !over && !outside(chat), exists ? chat.autoWaitAt : 0, answered);
                if (state == End.RUNNING) return;
                if (!handed && state != End.ANSWERED) {
                    reply.text(app.getString(state == End.QUEUED ? R.string.memo_queued : R.string.memo_no_reply,
                            chat.label()));
                }
                // (the glasses show notifications: none with an incognito chat's words)
                if (exists && !chat.incognito && notifyPhone(state, SystemClock.elapsedRealtime() - start,
                        handed, reply.gone())) {
                    KeepAwake.notifyEnded(app, chat);
                }
                release();
            }

            void release() {
                if (done) return;
                done = true;
                if (latest == this) latest = null;
                if (!handed) reply.end();
                main.removeCallbacks(this);
                ChatHub.get(app).removeListener(this);
                chat.watch = false;
                // a member may still wait on an approval after this: it stays by hand
                BuddyService svc = BuddyService.get();
                Bubble b = svc == null ? null : svc.bubble();
                if (b != null) b.keepOnPhone(chat.id);
                if (turns.remove(chat.id, this)) mark(chat.id, null);
                if (wake != null && wake.isHeld()) wake.release();
                wake = null;
            }
        }
    }
}
