package app.buddy.assistant;

import android.content.Context;
import android.util.Log;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;
import org.json.JSONObject;

/**
 * 039: the MemoMind glasses as a front end. A plugin in the MemoMind app (glasses/ in the repo) polls /glasses/state on
 * McpServer's loopback port and draws it; a click on the glasses posts /glasses/event, which starts a voice turn as
 * "hey buddy" does. Local only (McpServer routes it before anything remote), off unless the setting is on, and a token
 * the plugin gets by a pairing card on the phone. The token lives in memory only, as long as the listener: see forget().
 * 051: the replies shown are the Glasses chat's (Prefs.glassesChat) and no other chat's, whole turns, typed or spoken.
 *
 * The decisions are plain Java, so GlassesTest runs them: {@link #handle} on a {@link Phone}, {@link #view} on a
 * {@link Look}, {@link #tap} on a {@link Talk}. {@link Real} is the Android side.
 */
final class Glasses {
    private Glasses() {
    }

    private static final String TAG = "BuddyGlasses";
    /** The click that starts a turn. The plugin has the same constant (glasses/plugin/buddy.js, TALK). */
    static final String TALK_EVENT = "button", TALK_ACTION = "single";
    /** How long a reply stays on the glasses after its run ends, and a "didn't catch that". */
    static final long REPLY_MS = 60_000, AFTER_SPEECH_MS = 30_000, NOTE_MS = 10_000;
    /** Preview limit in UTF-16 units for legacy replies, cards and notes. */
    static final int MAX_TEXT = 280;
    /** Estimated rows and columns for the 580×260 body. Reserve four Studio line pitches for device wrapping. */
    static final int PAGE_LINES = 8, LINE_CHARS = 30;
    /** A poll answers after this long at the latest; a test shortens it. */
    static long pollMs = 25_000;
    /** Looks at what is shown at most this often. */
    static final long LOOK_GAP_MS = 300;

    private static final java.util.regex.Pattern ORIGIN = java.util.regex.Pattern.compile("http://(127\\.0\\.0\\.1|localhost):[0-9]{1,5}");
    private static final java.util.regex.Pattern CODE = java.util.regex.Pattern.compile("[0-9]{6}");

    // ---------------------------------------------------------------- the seams

    /** What the phone shows now, as plain values. Built on the main thread by {@link Real#look}. */
    static final class Look {
        boolean listening, running, incognito, cardHidden;
        /** The waiting card's text (from any chat), or null. */
        String card;
        /**
         * The Glasses chat's answer (made plain unless incognito; "" when it can't be drawn) and when its
         * {@link #REPLY_MS} began. running is that chat's Thinking.
         */
        String reply = "";
        long replyAt;
        long deadline; // paged live reply only, -1 while awaiting playback
        /** 051: the reply's page on the glasses, when it was turned to (0: never), and which answer it is. */
        int page;
        List<String> pages;
        boolean revealed;
        long turnedAt;
        Sessions.Msg key;
        /** A "didn't catch that" and when. */
        String note;
        long noteAt;
    }

    /** What a click does with the microphone and the chat. */
    interface Talk {
        /** Buddy already listens, Live voice is on, or the phone is in a call. */
        boolean busy();

        /** Starts listening; null when started, else why not. */
        String listen(Voice.Listener l);

        /** The listening was cut off: the words are kept as a draft, not sent. True when kept. */
        boolean draft(String text);

        /** Sends the words like "hey buddy" does (the reply is read aloud). An error message, or null. */
        String send(String text);
    }

    interface Phone {
        boolean on();

        /** What is shown now. Called on main. */
        Look look();

        default long now() { return System.currentTimeMillis(); }

        Talk talk();

        /** The pairing card, with its code; true when it was approved. gone: the pairing is revoked or the caller left. */
        boolean ask(String code, BooleanSupplier gone) throws InterruptedException;

        /** Runs on the main thread; null when it didn't (timed out, threw). */
        <T> T onMain(Callable<T> block);
    }

    // ---------------------------------------------------------------- state: switch, token, change signal

    private static final Object lock = new Object();
    private static long ticks;
    /** Raised by forget() or re-pair: a pairing or a poll that began before it is over. */
    private static volatile int generation;
    private static volatile String token;
    private static volatile boolean connected, paged;
    private static long serial;
    private static String sent, echo, retry;

    private static final java.util.concurrent.atomic.AtomicBoolean pairing = new java.util.concurrent.atomic.AtomicBoolean();
    /** The text of the last pairing card: Bubble.speakCard leaves it alone (it would open the microphone for a stranger). */
    static volatile String cardText;
    /** A "didn't catch that" for the glasses, and when it was said. */
    static volatile String note;
    static volatile long noteAt;

    /** 051: the answer on the glasses, and where the reader is in it. Written on the main thread only. */
    static final class Shown {
        /** The answer's last message, compared by identity: the same words asked twice are two answers. */
        final Sessions.Msg key;
        /** When its {@link #REPLY_MS} began, and when its page was last turned (0: never). */
        long at, turnedAt;
        /** Its {@link #REPLY_MS} have not begun: the turn is still going, or it ended behind a card. */
        boolean pending;
        /** Since when a card covers it (0: none does). */
        long coveredAt;
        int page;
        /** An error that came to an idle chat: by itself (a send that failed), unless it ended a run ({@code cut}). */
        boolean idleError, privateAnswer;
        /** The answer's text made plain, once. */
        String plain;
        final List<Sessions.Msg> turn = new ArrayList<>();
        List<String> pages;
        int[] ends; // cumulative letters and digits in each rendered message
        int earliest, speaking = -1, completed;
        String manual, guarded;
        long finalEcho = -1;

        // Playback can continue after page following stops, even across a silent append.
        Reading reading;
        long playedAt;
        boolean silentSuffix;

        void reconcile() {
            if (reading != null && reading.receivedAt != 0) reading.ended(reading.receivedAt, "phone");
        }

        long deadline() {
            reconcile();
            if (reading != null) return -1;
            long ordinary = Math.max(at, turnedAt) + REPLY_MS;
            if (playedAt == 0) return ordinary;
            long spoken = playedAt + AFTER_SPEECH_MS;
            return silentSuffix ? Math.max(ordinary, spoken) : spoken;
        }

        boolean expired(long now) {
            long by = deadline();
            return !pending && by != -1 && (coveredAt == 0 ? now : coveredAt) >= by;
        }

        void reveal(long now) {
            pending = false;
            at = now;
            if (playedAt != 0) playedAt = now;
        }

        boolean matches(List<Sessions.Msg> answers) {
            int start = answers.size() - turn.size();
            return start >= 0 && !turn.isEmpty() && key == answers.get(answers.size() - 1)
                    && turn.equals(answers.subList(start, answers.size()));
        }

        void render(UnaryOperator<String> render) {
            boolean alone = idleError && !key.cut;
            plain = render.apply(alone ? key.text : answer(turn));
            pages = pages(plain);
            ends = new int[turn.size()];
            if (alone) return;
            // Whole-turn markdown can render differently across message boundaries. Never guess those spans.
            int pos = 0, count = 0;
            for (int i = 0; i < turn.size(); i++) {
                String body = turn.size() == 1 ? plain : render.apply(turn.get(i).text);
                for (int j = nextLetter(body, 0); j < body.length();) {
                    pos = nextLetter(plain, pos);
                    int c = body.codePointAt(j);
                    if (pos == plain.length() || plain.codePointAt(pos) != c) return;
                    pos += Character.charCount(c);
                    j = nextLetter(body, j + Character.charCount(c));
                    count++;
                }
                ends[i] = count;
            }
            if (nextLetter(plain, pos) < plain.length()) ends[ends.length - 1] = 0;
        }

        Shown(Sessions.Msg key, long at, boolean pending) {
            serial++;
            this.key = key;
            this.at = at;
            this.pending = pending;
        }
    }

    static volatile Shown shown;

    static boolean on(Context c) {
        return c.getApplicationContext().getSharedPreferences("glasses", Context.MODE_PRIVATE).getBoolean("on", false);
    }

    static void setOn(Context c, boolean on) {
        c.getApplicationContext().getSharedPreferences("glasses", Context.MODE_PRIVATE).edit().putBoolean("on", on).apply();
        if (!on) forget();
        changed();
    }

    static boolean paired() {
        return token != null;
    }

    /** Something the glasses show may have changed: waiting polls look again. */
    static void changed() {
        synchronized (lock) {
            ticks++;
            lock.notifyAll();
        }
    }

    /** The token is gone and every waiting poll ends: switching off, a new pairing, McpServer binding or stopping. */
    static void forget() {
        synchronized (lock) {
            reset(null);
        }
    }

    /** Under lock. A new pairing sees only messages heard after its first poll. */
    private static void reset(String next) {
        generation++;
        connected = paged = false;
        shown = null;
        note = sent = echo = retry = null;
        token = next;
        ticks++;
        lock.notifyAll();
    }

    static boolean isPairCard(String text) {
        String mine = cardText;
        return mine != null && text != null && text.contains(mine);
    }

    // ---------------------------------------------------------------- which answer (051)

    /** A turn whose result is in (a background job keeps its process alive) shows its reply, not Thinking. */
    static boolean thinking(Sessions.Session s) {
        return s.running && !s.turnOver;
    }

    private static boolean answers(Sessions.Msg m) {
        return GlassesLink.forGlasses(m) && !m.text.trim().isEmpty();
    }

    /** Speech can be dispatched before heard(). Only tag the actual saved chat's live reply. */
    static Sessions.Msg tag(Context c, Sessions.Session ses, Sessions.Msg msg) {
        return paged && paired() && !ses.incognito && msg.kind == Bubble.Kind.BUDDY && answers(msg)
                && ses.id.equals(Prefs.glassesChat(c)) ? msg : null;
    }

    /** An intervening schedule has its own answer, even across queued text and late member reports. */
    private static List<Sessions.Msg> turnAnswers(List<Sessions.Msg> messages) {
        List<Sessions.Msg> out = new ArrayList<>();
        boolean isolated = false;
        for (Sessions.Msg m : messages) {
            if (m.kind == Bubble.Kind.USER) {
                if (m.isolated && !m.scheduled) continue; // queued for the next turn
                out.clear();
                isolated = m.isolated;
            } else if (m.turn && isolated) {
                out.clear();
                isolated = false;
            } else if (answers(m)) {
                if (isolated && !m.from.isEmpty()) continue;
                if (m.isolated != isolated) out.clear();
                isolated = m.isolated;
                out.add(m);
            }
        }
        return out;
    }

    /** The whole reply: every answer message of the turn, a blank line between them. */
    static String answer(List<Sessions.Msg> messages) {
        StringBuilder b = new StringBuilder();
        for (Sessions.Msg m : turnAnswers(messages)) b.append(b.length() == 0 ? "" : "\n\n").append(m.text);
        return b.toString();
    }

    /** A chat got a message: what {@link #shown} becomes. Only the Glasses chat's count. */
    static Shown heard(Shown s, String glassesChat, Sessions.Session ses, Sessions.Msg msg, long now) {
        if (glassesChat == null || !glassesChat.equals(ses.id)) return s;
        if (msg.kind == Bubble.Kind.USER) return msg.isolated && !msg.scheduled ? s : null; // a new question: the old pages are gone
        if (!answers(msg)) return s;
        List<Sessions.Msg> turn = turnAnswers(ses.messages);
        if (turn.isEmpty() || turn.get(turn.size() - 1) != msg) return s;
        Shown next = new Shown(msg, now, thinking(ses));
        next.privateAnswer = ses.incognito;
        if (s != null) {
            if (s.matches(turn.subList(0, turn.size() - 1))) {
                next.turn.addAll(s.turn);
                next.privateAnswer |= s.privateAnswer;
                if (s.expired(now)) next.earliest = s.turn.size();
                else {
                    next.page = s.page;
                    next.manual = s.manual;
                    next.earliest = s.earliest;
                    next.speaking = s.speaking;
                    next.completed = s.completed;
                    if (!next.privateAnswer) next.reading = s.reading;
                }
            }
        }
        next.turn.add(msg); // never prepend messages from before this pairing
        // shortcut: an error Auto held back and adds after its run shows by itself too; mark it in ChatHub if that matters
        next.idleError = msg.kind == Bubble.Kind.ERROR && !ses.running;
        return next;
    }

    /**
     * The reply's clock: it runs only while the reply can be seen, so not while its chat thinks (ses: the Glasses chat)
     * and not while a card from any chat is drawn in its place. A card never brings an expired reply back.
     */
    static void settle(Shown s, Sessions.Session ses, boolean card, long now) {
        if (s == null || ses == null) return;
        s.reconcile();
        if (card) {
            sent = echo = retry = null;
            if (s.speaking >= 0) s.manual = "covered";
        }
        if (s.pending) {
            if (thinking(ses) || card) return;
            s.reveal(now);
        } else if (card) {
            if (s.coveredAt == 0 && !s.expired(now)) s.coveredAt = now;
        } else if (s.coveredAt != 0) { // back on the same page, with the time it had left
            long covered = now - s.coveredAt;
            s.at += covered;
            if (s.turnedAt != 0) s.turnedAt += covered;
            if (s.playedAt != 0) s.playedAt += now - Math.max(s.coveredAt, s.playedAt);
            s.coveredAt = 0;
        }
    }

    /** The Glasses chat into the look (which has its card already). plain: the markdown made plain, Android code. */
    static void fill(Look l, Sessions.Session ses, Shown s, UnaryOperator<String> plain, long now) {
        if (ses != null) {
            l.running = thinking(ses);
            l.incognito = ses.incognito;
        }
        if (s == null) return;
        if (ses == null || !s.matches(turnAnswers(ses.messages))) {
            if (shown == s) shown = null;
            return;
        }
        l.replyAt = s.at;
        l.page = s.page;
        l.turnedAt = s.turnedAt;
        l.key = s.key;
        if (l.incognito || s.privateAnswer) {
            l.incognito = s.privateAnswer = true;
            s.manual = "private";
            s.reading = null;
            s.playedAt = 0;
            s.plain = null;
            s.pages = null;
            l.reply = "private"; // view sends only the placeholder
            return;
        }
        if (s.plain == null && (!l.running || paged) && l.card == null && !s.expired(now)) s.render(plain);
        l.deadline = s.deadline();
        if (s.plain != null) {
            l.reply = s.plain;
            l.pages = s.pages;
            l.revealed = !s.pending && s.pages.size() > 1;
        }
    }

    // ---------------------------------------------------------------- following an audible phone reading (056)

    /** Only the live message and this pairing can claim a page. All changes below run on main. */
    static final class Reading {
        final Sessions.Msg msg;
        final int epoch = generation;
        final String clean;
        int last = -1;
        private Sessions.Msg mapped;
        private int[] starts;
        private int page, limit, lastPage;
        private boolean complete;
        String reason, engine;
        volatile boolean ranges;
        boolean logged;
        private boolean bound, terminal;
        volatile long receivedAt; // final audible onDone, published before its main-thread post

        Reading(Sessions.Msg msg, String clean) {
            this.msg = msg;
            this.clean = clean;
        }

        boolean lastPart(int base, String part) {
            return base + part.length() == clean.length();
        }

        void bind(long now) {
            Shown s = shown;
            if (bound || terminal || s == null || s.key != msg || s.privateAnswer || index(s) < 0 || s.expired(now)) return;
            bound = true;
            s.reading = this;
            changed();
        }

        /** Main thread. Zero restores the ordinary reveal/turn clock. */
        void ended(long playbackAt, String outcome) {
            if (terminal) return;
            terminal = true;
            Shown s = shown;
            boolean owner = s != null && s.reading == this && epoch == generation;
            boolean live = owner && paged && paired() && !s.privateAnswer;
            if (owner) {
                s.reading = null;
                if (live) {
                    s.playedAt = playbackAt;
                    s.silentSuffix = s.key != msg;
                }
                changed();
            }
            String clock = bound && !live ? "retired" : playbackAt == 0 ? "60s" : "30s";
            readingLog("timing outcome=" + outcome + " clock=" + clock);
        }

        private int index(Shown s) {
            if (s == null || epoch != generation || !paged || !paired()) return -1;
            int i = s.turn.indexOf(msg);
            return i < s.earliest || i < s.speaking ? -1 : i;
        }

        /** Walk the display once per key. Only whole matching pages get a speech offset. */
        private void align(Shown s, int index) {
            mapped = s.key;
            starts = new int[s.pages.size()];
            java.util.Arrays.fill(starts, -1);
            int from = index == 0 ? 0 : s.ends[index - 1], to = s.ends[index];
            int count = 0, pos = 0;
            complete = false;
            page = lastPage = -1;
            limit = 0;
            if (to <= from) return;
            for (int i = 0; i < s.pages.size() && count < to; i++) {
                String body = s.pages.get(i);
                int first = -1, before = count;
                for (int j = 0; j < body.length() && count < to;) {
                    int c = body.codePointAt(j);
                    j += Character.charCount(c);
                    if (!Character.isLetterOrDigit(c) || count++ < from) continue;
                    pos = nextLetter(clean, pos);
                    if (pos == clean.length() || clean.codePointAt(pos) != c) return;
                    if (first < 0) first = pos;
                    pos += Character.charCount(c);
                }
                if (count == before) return; // no speech anchor for this page
                if (count == to && nextLetter(clean, pos) != clean.length()) return;
                if (first >= 0) {
                    if (lastPage < 0) page = i - 1;
                    lastPage = i;
                    starts[i] = first;
                    limit = pos;
                }
            }
            complete = count == to;
        }

        void range(Phone ph, int start) {
            if (reason != null || start <= last || start < 0 || start >= clean.length()) return;
            last = start;
            if (epoch != generation || !paged || !ph.on()) {
                reason = "disconnected";
                return;
            }
            Look l = ph.look();
            Shown s = shown;
            int i = index(s);
            if (i < 0 || l == null || s.key != l.key || l.incognito) {
                reason = "stale";
                return;
            }
            long now = ph.now();
            s.speaking = i;
            if (s.expired(now)) reason = "expired";
            else if (l.listening || l.card != null || l.note != null && now - l.noteAt < NOTE_MS) manual("covered");
            else if (s.pages != null) {
                if (mapped != s.key) align(s, i);
                while (page < lastPage && starts[page + 1] <= start) page++;
                if (page < 0 || starts[page] < 0 || start >= limit && !complete) {
                    if (!complete && start >= limit) manual("unmatched");
                    return;
                }
                if (s.pending && msg == s.key && s.pages.size() > 1) {
                    s.reveal(now);
                    sent = echo = null; // an echo of Thinking cannot acknowledge the first page
                    changed();
                }
                if (s.pending) return;
                if (s.manual != null) reason = s.manual;
                else if (i > s.completed || page > s.page + 1) manual("gap");
                else if (page == s.page + 1 && echo != null && echo.equals(view(l, true, now).v)) {
                    s.page++;
                    s.turnedAt = now;
                    echo = null;
                    if (s.page == s.pages.size() - 1) {
                        l.page = s.page;
                        s.guarded = view(l, true, now).v;
                    }
                    changed();
                }
            }
        }

        void manual(String why) {
            if (reason == null) reason = why;
            Shown s = shown;
            if (index(s) >= 0 && s.manual == null) s.manual = reason;
        }

        void finish(String failure) {
            if (logged) return;
            logged = true;
            if (failure != null) manual(failure);
            else finished();
            readingLog("reading engine=" + (engine == null ? "unknown" : engine) + " ranges=" + ranges
                    + " outcome=" + (reason == null ? "followed" : reason));
        }

        void finished() {
            Shown s = shown;
            int i = index(s);
            if (i < 0) {
                if (reason == null) reason = "stale";
                return;
            }
            if (s.manual != null) reason = s.manual;
            if (reason != null || !complete) manual("unmatched");
            else if (page < lastPage) manual("coarse ranges");
            else if (s.page < lastPage) manual("draw pending");
            else if (i == s.completed) s.completed++;
            else manual("gap");
        }
    }

    private static int nextLetter(String text, int at) {
        while (at < text.length() && !Character.isLetterOrDigit(text.codePointAt(at)))
            at += Character.charCount(text.codePointAt(at));
        return at;
    }

    // ---------------------------------------------------------------- what is shown

    static final class View {
        final String state, text, v;
        /** A page of a reply that says "click for more". Its v starts with "p" (a hash is hex, so no other v does). */
        final boolean more;
        /** How many pages the reply has, when it is drawn as pages (else 0). */
        int pages;
        /** Milliseconds until what is shown changes by itself (a reply or note expires), or -1. */
        final long expiresIn;

        View(String state, String text, long expiresIn) {
            this(state, text, expiresIn, false);
        }

        View(String state, String text, long expiresIn, boolean more) {
            this.state = state;
            this.text = text;
            this.expiresIn = expiresIn;
            this.more = more;
            this.v = (more ? "p" : "") + hash(generation + "/" + serial + "/" + state + "\n" + text);
        }
    }

    /**
     * What the glasses show, by priority: listening, waiting, thinking, note, reply, idle. A card from the phone only or an
     * incognito chat gives no text, nor does an incognito chat's reply: that stays on the phone.
     */
    static View view(Look l, long now) {
        return view(l, false, now);
    }

    /** pages: the plugin asked for them (051, 0.1.1 and up); else a long reply is cut at {@link #MAX_TEXT}. */
    static View view(Look l, boolean pages, long now) {
        if (l.listening) return new View("listening", "", -1);
        if (l.card != null) return new View("waiting", l.cardHidden ? "Waiting on the phone" : clip(l.card), -1);
        if (l.running && !(pages && l.revealed)) return new View("thinking", "", -1);
        if (l.note != null && now - l.noteAt < NOTE_MS) return new View("note", clip(l.note), l.noteAt + NOTE_MS - now);
        long by = pages && l.deadline != 0 ? l.deadline : Math.max(l.replyAt, l.turnedAt) + REPLY_MS;
        if (l.reply.isEmpty() || by != -1 && now >= by) return new View("idle", "", -1);
        long left = by == -1 ? -1 : by - now;
        if (l.incognito) return new View("reply", "The reply is on the phone", left);
        if (!pages) return new View("reply", clip(l.reply), left);
        List<String> p = l.pages != null ? l.pages : pages(l.reply);
        if (p.size() == 1) return new View("reply", p.get(0), left);
        int i = Math.min(l.page, p.size() - 1);
        boolean more = i < p.size() - 1;
        View w = new View("reply", (i + 1) + "/" + p.size() + (more ? " - click for more\n" : " - end\n") + p.get(i), left, more);
        w.pages = p.size();
        return w;
    }

    /**
     * A reply as the glasses' pages, blank lines dropped: one page when it fits in {@link #PAGE_LINES} rows, else pages
     * one row shorter, which leaves a row for the count. A word is cut only where it crosses a page end.
     */
    static List<String> pages(String text) {
        text = text.replace('\0', '\uFFFD'); // The glasses bridge ends its label at NUL.
        List<String> p = pages(text, PAGE_LINES);
        return p.size() == 1 ? p : pages(text, PAGE_LINES - 1);
    }

    private static List<String> pages(String text, int rows) {
        List<String> pages = new ArrayList<>();
        StringBuilder page = new StringBuilder();
        int row = 0, col = 0; // rows begun on this page, columns used in the last one
        for (String line : text.split("\n")) {
            boolean first = true;
            for (String word : line.trim().split("\\s+")) {
                if (word.isEmpty()) continue;
                int width = 0;
                for (int i = 0; i < word.length(); i += Character.charCount(word.codePointAt(i))) width += columns(word.codePointAt(i));
                boolean fits = !first && col + 1 + width <= LINE_CHARS;
                String gap = first ? "\n" : " ";
                if (fits) col++;
                else col = LINE_CHARS; // full: the word's first character begins a row
                for (int i = 0; i < word.length(); i += Character.charCount(word.codePointAt(i))) {
                    int c = word.codePointAt(i), w = columns(c);
                    if (col + w > LINE_CHARS && !(fits && i == 0)) {
                        if (row == rows) {
                            pages.add(page.toString());
                            page.setLength(0);
                            row = 0;
                        }
                        row++;
                        col = 0;
                    }
                    if (i == 0 && page.length() > 0) page.append(gap);
                    page.appendCodePoint(c);
                    col += w;
                }
                first = false;
            }
        }
        pages.add(page.toString());
        return pages;
    }

    /** CJK, full-width forms and emoji take two columns. */
    private static int columns(int codePoint) {
        return codePoint >= 0x1100 ? 2 : 1;
    }

    static String clip(String s) {
        String t = s.trim();
        return t.length() <= MAX_TEXT ? t : t.substring(0, MAX_TEXT - 1).trim() + "…";
    }

    private static String hash(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 8; i++) b.append(String.format("%02x", h[i]));
            return b.toString();
        } catch (Exception e) {
            return s;
        }
    }

    // ---------------------------------------------------------------- the click

    /** The click: a turn starts, or why not. {result, reason}. Main thread. */
    static String[] tap(Talk t) {
        if (t.busy()) return new String[]{"busy", null};
        final boolean[] ended = {false};
        Voice.Listener l = new Voice.Listener() {
            @Override
            public void onPartial(String text) {
            }

            @Override
            public void onFinal(String text) {
                ended[0] = true;
                if (text == null || text.trim().isEmpty()) {
                    say("I didn't catch that");
                } else if (t.draft(text)) {
                    log("cut off, kept as a draft");
                } else {
                    String e = t.send(text);
                    log(e == null ? "heard, sent" : "heard, not sent: " + e);
                    if (e != null) say(e);
                }
            }

            @Override
            public void onNothing(String message) {
                ended[0] = true;
                log("heard nothing");
                say("I didn't catch that");
            }

            @Override
            public void onEnd(String message) {
                ended[0] = true;
                log("ended: " + message);
                say(message == null || message.isEmpty() ? "I didn't catch that" : message);
            }
        };
        String err = t.listen(l);
        if (err != null) return new String[]{"failed", err};
        if (ended[0]) return new String[]{"failed", "listening ended at once"};
        return new String[]{"listening", null};
    }

    /** The log line (never the words); a test replaces it, as Android's Log isn't there. */
    static java.util.function.Consumer<String> logger = line -> Log.i(TAG, line);

    private static void log(String line) {
        logger.accept(line);
    }

    static void readingLog(String line) {
        try {
            log(line);
        } catch (RuntimeException ignored) {
            // A diagnostic must never prevent the next reading or producer cleanup.
        }
    }

    private static void say(String text) {
        Shown s = shown;
        if (s != null && s.speaking >= 0) s.manual = "covered";
        sent = echo = retry = null;
        note = text;
        noteAt = System.currentTimeMillis();
        changed();
    }

    static String turn(View w, String v) {
        if (!w.v.equals(v)) return "ignored";
        return w.more ? "page" : "talk";
    }

    private static void observe(View w) {
        if (!w.v.equals(sent)) sent = echo = null;
        if (!w.v.equals(retry)) retry = null;
    }

    /** Use the fresh view in this pairing's poll mode, in the same main-thread call as the action. */
    private static String[] press(Look l, String v, Talk t, long now) {
        View w = view(l, paged, now);
        observe(w);
        if (v.isEmpty() && w.v.equals(retry)) v = retry;
        String what = turn(w, v);
        if ("talk".equals(what)) {
            Shown s = shown;
            if (paged && s != null && w.v.equals(s.guarded) && (s.finalEcho < 0 || now - s.finalEcho < 1500))
                return new String[]{"ignored", null};
            retry = null;
            String[] result = tap(t);
            if (paged && "failed".equals(result[0]) && ("idle".equals(w.state) || "note".equals(w.state)
                    || "reply".equals(w.state))) retry = w.v;
            return result;
        }
        Shown s = shown;
        if (!"page".equals(what) || s == null || s.key != l.key) return new String[]{"ignored", null};
        s.manual = "tap";
        s.page = l.page + 1;
        s.turnedAt = now;
        if (s.playedAt != 0 && !s.silentSuffix) s.playedAt = now;
        changed();
        return new String[]{"page", null, " " + (s.page + 1) + "/" + w.pages};
    }

    // ---------------------------------------------------------------- the calls

    static final class Reply {
        final int code;
        final Map<String, String> headers;
        final String body;

        Reply(int code, Map<String, String> headers, String body) {
            this.code = code;
            this.headers = headers;
            this.body = body;
        }
    }

    private static Reply json(int code, String origin, JSONObject o) {
        return new Reply(code, origin == null ? new LinkedHashMap<String, String>() : cors(origin), o.toString());
    }

    private static Reply error(int code, String origin, String why) {
        try {
            return json(code, origin, new JSONObject().put("error", why));
        } catch (org.json.JSONException e) {
            return new Reply(code, new LinkedHashMap<String, String>(), "{}");
        }
    }

    private static Map<String, String> cors(String origin) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Access-Control-Allow-Origin", origin);
        h.put("Access-Control-Allow-Headers", "authorization, content-type");
        h.put("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        h.put("Access-Control-Allow-Private-Network", "true");
        h.put("Access-Control-Max-Age", "600");
        h.put("Vary", "Origin");
        return h;
    }

    static boolean tokenOk(String auth) {
        String mine = token;
        if (mine == null || auth == null || !auth.startsWith("Bearer ")) return false;
        return MessageDigest.isEqual(auth.substring(7).trim().getBytes(StandardCharsets.UTF_8), mine.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * One call to /glasses/*. Order: a foreign Origin gets 403 and no CORS headers; the preflight is answered even when
     * the switch is off (else the page sees a network error, not "off"); off gives 403; the token gives 401, except
     * for pairing.
     */
    static Reply handle(String method, String path, String query, String auth, String origin, byte[] body, Phone ph) {
        if (origin == null || !ORIGIN.matcher(origin).matches()) return error(403, null, "origin");
        if ("OPTIONS".equals(method)) return new Reply(204, cors(origin), "");
        if (!ph.on()) return error(403, origin, "off");
        try {
            if ("/glasses/pair".equals(path) && "POST".equals(method)) return pair(origin, body, ph);
            if (!tokenOk(auth)) return error(401, origin, "token");
            if ("/glasses/state".equals(path) && "GET".equals(method)) {
                boolean pages = "1".equals(WebDevices.param(query, "pages"));
                return state(origin, auth, WebDevices.param(query, "v"), pages, ph);
            }
            if ("/glasses/event".equals(path) && "POST".equals(method)) return event(origin, auth, body, ph);
            return error(404, origin, "not found");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return error(503, origin, "interrupted");
        } catch (Exception e) {
            return error(400, origin, "bad request");
        }
    }

    /** A pairing: the plugin's code, a card on the phone with the same code, and the token once it is approved. */
    private static Reply pair(String origin, byte[] body, Phone ph) throws Exception {
        String code = new JSONObject(new String(body, StandardCharsets.UTF_8)).optString("code");
        if (!CODE.matcher(code).matches()) return error(400, origin, "code");
        if (!pairing.compareAndSet(false, true)) return error(409, origin, "busy");
        try {
            final int g = generation;
            boolean yes = ph.ask(code, () -> g != generation);
            byte[] b = new byte[32];
            new SecureRandom().nextBytes(b);
            StringBuilder t = new StringBuilder("gl-");
            for (byte x : b) t.append(String.format("%02x", x));
            synchronized (lock) { // atomic with forget(); the old token stays until here, and its polls wake on the change
                if (!yes || g != generation || !ph.on()) return error(403, origin, "denied");
                reset(t.toString());
            }
            return json(200, origin, new JSONObject().put("token", t.toString()));
        } finally {
            pairing.set(false);
        }
    }

    /** The long poll: the state once it differs from v, or the same after pollMs. */
    private static Reply state(String origin, String auth, String v, boolean pages, Phone ph) throws Exception {
        final int g = generation;
        final long by = System.currentTimeMillis() + pollMs;
        long last = 0;
        View w;
        while (true) {
            if (g != generation || !ph.on() || !tokenOk(auth)) return !ph.on() ? error(403, origin, "off") : error(401, origin, "token");
            long now = System.currentTimeMillis();
            long seen;
            synchronized (lock) {
                seen = ticks;
            }
            if (now - last < LOOK_GAP_MS) Thread.sleep(LOOK_GAP_MS - (now - last));
            final boolean first = last == 0;
            last = System.currentTimeMillis();
            w = ph.onMain(() -> {
                if (g != generation || !ph.on() || !tokenOk(auth)) return null;
                if (first) synchronized (lock) {
                    if (g != generation) return null;
                    connected = true;
                    if (pages != paged || v == null || v.isEmpty()) sent = echo = retry = null;
                    paged = pages;
                }
                Look l = ph.look();
                if (l == null || g != generation) return null;
                View current = view(l, pages, ph.now());
                observe(current);
                if (first && pages && current.v.equals(sent) && current.v.equals(v)) {
                    echo = v;
                    Shown s = shown;
                    if (s != null && v.equals(s.guarded) && s.finalEcho < 0) s.finalEcho = ph.now();
                }
                if (pages && !current.v.equals(v)) sent = current.v;
                return current;
            });
            if (w == null || !w.v.equals(v)) break;
            long ms = by - last;
            if (w.expiresIn >= 0) ms = Math.min(ms, w.expiresIn + 5);
            if (ms <= 0) break;
            synchronized (lock) {
                if (ticks == seen) lock.wait(ms);
            }
        }
        if (g != generation || !tokenOk(auth)) return error(401, origin, "token"); // revoked while it waited: no text
        if (!ph.on()) return error(403, origin, "off");
        if (w == null) return error(503, origin, "busy"); // the main thread never answered
        return json(200, origin, new JSONObject().put("v", w.v).put("state", w.state).put("text", w.text));
    }

    /**
     * The glasses' own events: the talk click turns a page or starts a turn (see {@link #turn}), everything else is
     * ignored (phase 2: nod and shake).
     */
    private static Reply event(String origin, String auth, byte[] body, Phone ph) throws Exception {
        JSONObject in = new JSONObject(new String(body, StandardCharsets.UTF_8));
        String result = "ignored", reason = null;
        if (TALK_EVENT.equals(in.optString("event")) && TALK_ACTION.equals(in.optString("action"))) {
            final int g = generation;
            if (!(in.opt("v") instanceof String)) return json(200, origin, new JSONObject().put("result", result));
            final String v = in.getString("v");
            String[] r = ph.onMain(() -> {
                if (g != generation || !connected || !ph.on() || !tokenOk(auth)) return new String[]{"ignored", null};
                Look l = ph.look();
                if (l == null || g != generation || !ph.on() || !tokenOk(auth)) return new String[]{"ignored", null};
                return press(l, v, ph.talk(), ph.now());
            });
            if (r == null) r = new String[]{"failed", "Buddy didn't answer"};
            result = r[0];
            reason = r[1];
            log("click: " + result + (r.length > 2 ? r[2] : "") + (reason == null ? "" : " (" + reason + ")"));
        }
        JSONObject o = new JSONObject().put("result", result);
        if (reason != null) o.put("reason", reason);
        return json(200, origin, o);
    }

    // ---------------------------------------------------------------- the phone

    static final class Real implements Phone {
        private static boolean following;
        private final Context c;

        Real(Context c) {
            this.c = c.getApplicationContext();
        }

        @Override
        public boolean on() {
            return Glasses.on(c);
        }

        @Override
        public Look look() {
            if (!following) { // the chats' changes wake the polls (once; here, on the main thread)
                following = true;
                ChatHub.get(c).addListener(new ChatHub.Listener() {
                    @Override
                    public void onChatsChanged() {
                        settle(); // a turn ended, or a card opened or closed
                        changed();
                    }
                    @Override
                    public void onMessage(Sessions.Session ses, Sessions.Msg msg) {
                        synchronized (lock) {
                            if (!connected || !paired()) return;
                            Shown previous = shown;
                            shown = heard(previous, Prefs.glassesChat(c), ses, msg, now());
                            if (shown != null && shown != previous) WatchVoice.bind(msg);
                        }
                        changed();
                    }
                });
            }
            Look l = new Look();
            l.listening = Voice.listening();
            BuddyService svc = BuddyService.get();
            Bubble b = svc == null ? null : svc.bubble();
            if (b != null) {
                l.card = b.pendingConfirmText();
                l.cardHidden = l.card != null && WebDevices.hidden(b);
            }
            settle(); // for a change that reached no listener
            fill(l, glassesSession(), shown, Ui::linkText, System.currentTimeMillis());
            l.note = note;
            l.noteAt = noteAt;
            Shown s = shown;
            if (s != null && s.speaking >= 0 && (l.listening || l.note != null && now() - l.noteAt < NOTE_MS))
                s.manual = "covered";
            return l;
        }

        private Sessions.Session glassesSession() {
            return ChatHub.get(c).sessions.find(Prefs.glassesChat(c));
        }

        /** {@link Glasses#settle} on the phone: the Glasses chat and whether the bubble has a card. Main thread. */
        private void settle() {
            BuddyService svc = BuddyService.get();
            Bubble b = svc == null ? null : svc.bubble();
            Sessions.Session ses = glassesSession();
            Shown s = shown;
            if (s == null) return;
            if (ses == null || ses.messages.lastIndexOf(s.key) < 0) {
                shown = null;
                return;
            }
            if (ses.incognito) s.privateAnswer = true;
            Glasses.settle(s, ses, b != null && b.pendingConfirmText() != null, System.currentTimeMillis());
        }

        @Override
        public Talk talk() {
            return new Talk() {
                @Override
                public boolean busy() {
                    BuddyService svc = BuddyService.get();
                    return Voice.listening() || CodexLive.on() || (svc != null && svc.autoPauser().callNow());
                }

                @Override
                public String listen(Voice.Listener l) {
                    BuddyService svc = BuddyService.get();
                    Bubble b = svc == null ? null : svc.bubble();
                    if (b == null) return "Buddy's accessibility service isn't running";
                    if (!AudioRoute.picksInput(svc)) HeadsetMic.start(svc); // the glasses' microphone, as for a headset button
                    String err = b.talk(l);
                    if (err == null) diagnose();
                    return err;
                }

                /** Screen and lock now, and 1.5 s on whether Android silenced a recording while the turn is still open. No words. */
                private void diagnose() {
                    android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
                    android.app.KeyguardManager km = (android.app.KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
                    log("turn: screen on=" + pm.isInteractive() + ", locked=" + km.isKeyguardLocked());
                    new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                        if (!Voice.listening()) return;
                        try {
                            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                            java.util.List<android.media.AudioRecordingConfiguration> rec = am.getActiveRecordingConfigurations();
                            if (rec.isEmpty()) {
                                log("turn +1.5s: no active recording listed (sample unavailable)");
                                return;
                            }
                            int silenced = 0;
                            for (android.media.AudioRecordingConfiguration r : rec) if (r.isClientSilenced()) silenced++;
                            log("turn +1.5s: recordings=" + rec.size() + ", silenced=" + silenced);
                        } catch (RuntimeException e) {
                            log("turn +1.5s: sample unavailable");
                        }
                    }, 1500);
                }

                @Override
                public boolean draft(String text) {
                    if (!Voice.takeInterrupted()) return false;
                    BuddyService svc = BuddyService.get();
                    Bubble b = svc == null ? null : svc.bubble();
                    if (b != null) b.keepInBox(text);
                    return true;
                }

                @Override
                public String send(String text) {
                    return ChatHub.get(c).sendTalk(text, true);
                }
            };
        }

        @Override
        public boolean ask(String code, BooleanSupplier gone) throws InterruptedException {
            BuddyService svc = BuddyService.get();
            if (svc == null) return false;
            String text = c.getString(R.string.glasses_card_pair, code.substring(0, 3) + " " + code.substring(3));
            cardText = text;
            // the card closes when the request's socket does, or when the pairing is revoked
            final BooleanSupplier socket = McpServer.CALLER_GONE.get();
            McpServer.CALLER_GONE.set(() -> gone.getAsBoolean() || (socket != null && socket.getAsBoolean()));
            try {
                return WebDevices.askOnPhone(svc, text).startsWith("APPROVED");
            } finally {
                McpServer.CALLER_GONE.set(socket);
            }
        }

        @Override
        public <T> T onMain(Callable<T> block) {
            return WebDevices.onMain(block);
        }
    }
}
