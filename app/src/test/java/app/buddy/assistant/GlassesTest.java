package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/** 039: the glasses endpoint's decisions, without a phone: what is shown, who may ask, and what a click does. */
public class GlassesTest {
    private static final String ORIGIN = "http://127.0.0.1:34017";

    private static final class FakeTalk implements Glasses.Talk {
        boolean busy, cutOff;
        String listenError, sendError;
        boolean endAtOnce;
        int started;
        Voice.Listener listener;
        final List<String> sent = new ArrayList<>(), drafts = new ArrayList<>();

        @Override
        public boolean busy() {
            return busy;
        }

        @Override
        public String listen(Voice.Listener l) {
            if (listenError != null) return listenError;
            started++;
            listener = l;
            if (endAtOnce) l.onEnd("gone");
            return null;
        }

        @Override
        public boolean draft(String text) {
            if (!cutOff) return false;
            drafts.add(text);
            return true;
        }

        @Override
        public String send(String text) {
            sent.add(text);
            return sendError;
        }
    }

    static final class FakePhone implements Glasses.Phone {
        boolean on = true, approve = true, mainAnswers = true;
        Glasses.Look look = new Glasses.Look();
        final FakeTalk talk = new FakeTalk();
        final List<String> asked = new ArrayList<>();
        Runnable whileAsking, beforeMain;
        long time;
        Sessions.Session live;

        @Override public long now() { return time == 0 ? System.currentTimeMillis() : time; }

        @Override
        public boolean on() {
            return on;
        }

        @Override
        public Glasses.Look look() {
            if (live != null) {
                Glasses.Look l = seen(live, look.card, now());
                l.cardHidden = look.cardHidden;
                l.listening = look.listening;
                l.note = look.note;
                l.noteAt = look.noteAt;
                return l;
            }
            Glasses.Shown s = Glasses.shown; // a page turn shows in the next look, as with Real
            if (look != null && s != null && s.key == look.key) {
                look.page = s.page;
                look.turnedAt = s.turnedAt;
            }
            return look;
        }

        @Override
        public Glasses.Talk talk() {
            return talk;
        }

        @Override
        public boolean ask(String code, BooleanSupplier gone) {
            asked.add(code);
            if (whileAsking != null) whileAsking.run();
            return approve;
        }

        @Override
        public <T> T onMain(Callable<T> block) {
            if (!mainAnswers) return null;
            try {
                if (beforeMain != null) beforeMain.run();
                return block.call();
            } catch (Exception e) {
                return null;
            }
        }
    }

    @Before
    public void fresh() {
        Glasses.logger = line -> { };
        Glasses.forget();
        Glasses.note = null;
        Glasses.noteAt = 0;
        Glasses.shown = null;
        Glasses.pollMs = 25_000;
    }

    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static Glasses.Reply call(FakePhone ph, String method, String path, String query, String token, String origin, String body) {
        return Glasses.handle(method, path, query, token == null ? null : "Bearer " + token, origin, b(body == null ? "" : body), ph);
    }

    private static String pairUp(FakePhone ph) throws Exception {
        Glasses.Reply r = call(ph, "POST", "/glasses/pair", null, null, ORIGIN, "{\"code\":\"123456\"}");
        assertEquals(r.body, 200, r.code);
        return new JSONObject(r.body).getString("token");
    }

    private static String click(FakePhone ph, String token, String json) throws Exception {
        Glasses.Reply r = call(ph, "POST", "/glasses/event", null, token, ORIGIN, json);
        assertEquals(200, r.code);
        return r.body;
    }

    private static final String TALK = "{\"event\":\"button\",\"action\":\"single\",\"v\":\"x\"}";

    private static String issuedTalk(FakePhone ph, String token) throws Exception {
        return new JSONObject(TALK).put("v", state(ph, token, "v=&pages=1").getString("v")).toString();
    }

    // ---------------------------------------------------------------- what is shown

    private static Glasses.Look reply(String text, long at) {
        Glasses.Look l = new Glasses.Look();
        l.reply = text;
        l.replyAt = at;
        return l;
    }

    @Test
    public void eachStateAndItsPriority() {
        long now = 1_000_000;
        Glasses.Look l = reply("It is three.", now - 1000);
        assertEquals("reply", Glasses.view(l, now).state);
        assertEquals("It is three.", Glasses.view(l, now).text);
        assertEquals("idle", Glasses.view(new Glasses.Look(), now).state);
        l.note = "I didn't catch that";
        l.noteAt = now - 1000;
        assertEquals("note", Glasses.view(l, now).state); // above the reply
        l.running = true;
        assertEquals("thinking", Glasses.view(l, now).state);
        l.card = "Send the mail?";
        assertEquals("waiting", Glasses.view(l, now).state);
        assertEquals("Send the mail?", Glasses.view(l, now).text);
        l.listening = true;
        assertEquals("listening", Glasses.view(l, now).state);
        assertEquals("", Glasses.view(l, now).text);
    }

    @Test
    public void aHiddenCardAndAnIncognitoReplyGiveNoText() {
        long now = 1_000_000;
        Glasses.Look l = new Glasses.Look();
        l.card = "Pay 40 euros to Sam?";
        l.cardHidden = true;
        assertEquals("waiting", Glasses.view(l, now).state);
        assertEquals("Waiting on the phone", Glasses.view(l, now).text);
        Glasses.Look r = reply("My secret answer", now);
        r.incognito = true;
        assertEquals("reply", Glasses.view(r, now).state);
        assertFalse(Glasses.view(r, now).text.contains("secret"));
    }

    @Test
    public void aLongTextIsCutToTheLimit() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < Glasses.MAX_TEXT + 50; i++) s.append('a');
        String shown = Glasses.view(reply(s.toString(), 1000), 1000).text;
        assertEquals(Glasses.MAX_TEXT, shown.length());
        assertTrue(shown.endsWith("…"));
        String exact = s.substring(0, Glasses.MAX_TEXT);
        assertEquals(exact, Glasses.view(reply(exact, 1000), 1000).text);
    }

    @Test
    public void aReplyAndANoteExpire() {
        long at = 5_000_000;
        Glasses.View v = Glasses.view(reply("Hi", at), at + 10);
        assertEquals("reply", v.state);
        assertEquals(Glasses.REPLY_MS - 10, v.expiresIn);
        assertEquals("reply", Glasses.view(reply("Hi", at), at + Glasses.REPLY_MS - 1).state);
        assertEquals("idle", Glasses.view(reply("Hi", at), at + Glasses.REPLY_MS).state);
        Glasses.Look n = new Glasses.Look();
        n.note = "I didn't catch that";
        n.noteAt = at;
        assertEquals("note", Glasses.view(n, at + Glasses.NOTE_MS - 1).state);
        assertEquals("idle", Glasses.view(n, at + Glasses.NOTE_MS).state);
    }

    @Test
    public void sameContentSameVersionChangedContentAnother() {
        Glasses.View a = Glasses.view(reply("Hi", 1000), 2000), same = Glasses.view(reply("Hi", 1000), 9000),
                other = Glasses.view(reply("Hello", 1000), 2000);
        assertEquals(a.v, same.v); // time passing doesn't redraw
        assertNotEquals(a.v, other.v);
        assertNotEquals(a.v, Glasses.view(new Glasses.Look(), 2000).v);
    }

    // ---------------------------------------------------------------- who may ask

    @Test
    public void offAnswersOnlyThePreflight() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        ph.on = false;
        Glasses.Reply pre = call(ph, "OPTIONS", "/glasses/state", null, null, ORIGIN, null);
        assertEquals(204, pre.code);
        assertEquals(ORIGIN, pre.headers.get("Access-Control-Allow-Origin"));
        assertEquals("", pre.body);
        int cards = ph.asked.size();
        for (String[] c : new String[][]{{"GET", "/glasses/state"}, {"POST", "/glasses/event"}, {"POST", "/glasses/pair"}}) {
            Glasses.Reply r = call(ph, c[0], c[1], null, token, ORIGIN, "{\"code\":\"123456\"}");
            assertEquals(c[1], 403, r.code);
            assertEquals("off", new JSONObject(r.body).getString("error"));
            assertEquals(c[1], ORIGIN, r.headers.get("Access-Control-Allow-Origin")); // the page can read why
        }
        assertEquals(cards, ph.asked.size());
        assertEquals(0, ph.talk.started);
    }

    @Test
    public void aForeignOriginGets403WithoutCorsHeaders() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        for (String o : new String[]{null, "https://evil.example", "http://127.0.0.1.evil.example:80", "http://127.0.0.1", "https://abc.plugin.invalid"}) {
            Glasses.Reply r = call(ph, "GET", "/glasses/state", "v=", token, o, null);
            assertEquals(String.valueOf(o), 403, r.code);
            assertTrue(r.headers.isEmpty());
            assertEquals(403, call(ph, "OPTIONS", "/glasses/state", null, null, o, null).code);
        }
    }

    @Test
    public void noTokenOrAWrongOneIs401AndReadable() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        for (String t : new String[]{null, "", "gl-nope", token + "x"}) {
            Glasses.Reply r = call(ph, "GET", "/glasses/state", "v=", t, ORIGIN, null);
            assertEquals(String.valueOf(t), 401, r.code);
            assertEquals(ORIGIN, r.headers.get("Access-Control-Allow-Origin"));
            assertEquals(401, call(ph, "POST", "/glasses/event", null, t, ORIGIN, TALK).code);
        }
        assertEquals(0, ph.talk.started);
    }

    // ---------------------------------------------------------------- pairing

    @Test
    public void onlySixAsciiDigitsMakeACard() throws Exception {
        FakePhone ph = new FakePhone();
        for (String code : new String[]{"12345", "1234567", "12345a", "١٢٣٤٥٦", "", "12 456"}) {
            Glasses.Reply r = call(ph, "POST", "/glasses/pair", null, null, ORIGIN, "{\"code\":\"" + code + "\"}");
            assertEquals(code, 400, r.code);
        }
        assertEquals(400, call(ph, "POST", "/glasses/pair", null, null, ORIGIN, "not json").code);
        assertTrue(ph.asked.isEmpty());
    }

    @Test
    public void aDeniedCardGivesNoToken() throws Exception {
        FakePhone ph = new FakePhone();
        ph.approve = false;
        Glasses.Reply r = call(ph, "POST", "/glasses/pair", null, null, ORIGIN, "{\"code\":\"123456\"}");
        assertEquals(403, r.code);
        assertFalse(r.body.contains("token\":\"gl"));
        assertFalse(Glasses.paired());
        assertEquals(401, call(ph, "GET", "/glasses/state", "v=", "gl-anything", ORIGIN, null).code);
    }

    @Test
    public void switchedOffAndOnWhileTheCardWaitsThenApprovedGivesNoToken() throws Exception {
        FakePhone ph = new FakePhone();
        ph.whileAsking = Glasses::forget; // what setOn(false) does
        Glasses.Reply r = call(ph, "POST", "/glasses/pair", null, null, ORIGIN, "{\"code\":\"123456\"}");
        assertEquals(403, r.code);
        assertFalse(Glasses.paired());
    }

    @Test
    public void aNewPairingEndsTheOldToken() throws Exception {
        FakePhone ph = new FakePhone();
        String first = pairUp(ph);
        String second = pairUp(ph);
        assertNotEquals(first, second);
        assertEquals(401, call(ph, "GET", "/glasses/state", "v=", first, ORIGIN, null).code);
        assertEquals(200, call(ph, "GET", "/glasses/state", "v=", second, ORIGIN, null).code);
    }

    @Test
    public void afterForgetTheOldTokenReadsAndRecordsNothing() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        Glasses.forget(); // bind and stop
        assertEquals(401, call(ph, "GET", "/glasses/state", "v=", token, ORIGIN, null).code);
        assertEquals(401, call(ph, "POST", "/glasses/event", null, token, ORIGIN, TALK).code);
        assertEquals(0, ph.talk.started);
        assertNull(Glasses.note);
    }

    @Test
    public void aDeniedReplacementKeepsTheWorkingPairing() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        ph.approve = false;
        assertEquals(403, call(ph, "POST", "/glasses/pair", null, null, ORIGIN, "{\"code\":\"654321\"}").code);
        assertTrue(Glasses.paired());
        assertEquals(200, call(ph, "GET", "/glasses/state", "v=", token, ORIGIN, null).code);
    }

    @Test
    public void revokedWhileAReplacementWaitsGivesNoToken() throws Exception {
        FakePhone ph = new FakePhone();
        pairUp(ph);
        ph.whileAsking = Glasses::forget;
        assertEquals(403, call(ph, "POST", "/glasses/pair", null, null, ORIGIN, "{\"code\":\"654321\"}").code);
        assertFalse(Glasses.paired());
    }

    @Test
    public void thePairingCardIsRecognisedByItsText() {
        Glasses.cardText = "Pair the glasses? 123 456";
        assertTrue(Glasses.isPairCard("Pair the glasses? 123 456"));
        assertFalse(Glasses.isPairCard("Pay 5 euro to Anna? 123 456"));
        assertFalse(Glasses.isPairCard(null));
        Glasses.cardText = null;
    }

    // ---------------------------------------------------------------- the long poll

    @Test
    public void aPollAnswersAtOnceWhenItDiffersAndAfterTheWaitWhenItDoesNot() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        ph.look = reply("Hi", System.currentTimeMillis());
        Glasses.Reply first = call(ph, "GET", "/glasses/state", "v=", token, ORIGIN, null);
        JSONObject o = new JSONObject(first.body);
        assertEquals("reply", o.getString("state"));
        assertEquals("Hi", o.getString("text"));
        Glasses.pollMs = 400;
        long t0 = System.currentTimeMillis();
        Glasses.Reply again = call(ph, "GET", "/glasses/state", "v=" + o.getString("v"), token, ORIGIN, null);
        assertEquals(o.getString("v"), new JSONObject(again.body).getString("v"));
        assertTrue(System.currentTimeMillis() - t0 >= 350);
    }

    private static Thread poll(FakePhone ph, String token, String v, AtomicReference<Glasses.Reply> out) {
        Thread t = new Thread(() -> out.set(call(ph, "GET", "/glasses/state", "v=" + v, token, ORIGIN, null)));
        t.start();
        return t;
    }

    @Test
    public void changedContentEndsTheWait() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        Glasses.pollMs = 10_000;
        String v = new JSONObject(call(ph, "GET", "/glasses/state", "v=", token, ORIGIN, null).body).getString("v");
        AtomicReference<Glasses.Reply> out = new AtomicReference<>();
        Thread t = poll(ph, token, v, out);
        Thread.sleep(400);
        assertNull(out.get());
        ph.look = reply("Done", System.currentTimeMillis());
        Glasses.changed();
        t.join(5000);
        assertEquals("Done", new JSONObject(out.get().body).getString("text"));
    }

    @Test
    public void switchingOffOrANewPairingEndsAWaitingPollWithNoText() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        ph.look = reply("Secret words", System.currentTimeMillis());
        Glasses.pollMs = 10_000;
        String v = new JSONObject(call(ph, "GET", "/glasses/state", "v=", token, ORIGIN, null).body).getString("v");
        AtomicReference<Glasses.Reply> off = new AtomicReference<>();
        Thread t = poll(ph, token, v, off);
        Thread.sleep(400);
        ph.on = false;
        Glasses.forget(); // setOn(false)
        t.join(5000);
        assertEquals(403, off.get().code);
        assertFalse(off.get().body.contains("Secret"));

        ph.on = true;
        String again = pairUp(ph);
        ph.look = reply("More secret words", System.currentTimeMillis());
        AtomicReference<Glasses.Reply> repaired = new AtomicReference<>();
        Thread t2 = poll(ph, again, v, repaired);
        t2.join(2000); // differs from v: answers at once, with the new token
        assertEquals(200, repaired.get().code);
        v = new JSONObject(repaired.get().body).getString("v");
        AtomicReference<Glasses.Reply> old = new AtomicReference<>();
        Thread t3 = poll(ph, again, v, old);
        Thread.sleep(400);
        pairUp(ph); // a new pairing
        t3.join(5000);
        assertEquals(401, old.get().code);
        assertFalse(old.get().body.contains("secret"));
    }

    @Test
    public void timeoutChecksAgainEvenWithoutAChangeSignal() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        answered(ph, "private");
        String v = state(ph, token, "v=&pages=1").getString("v");
        Glasses.pollMs = 50;
        int[] calls = {0};
        ph.beforeMain = () -> {
            if (++calls[0] == 2) ph.look.listening = true;
        };
        JSONObject after = state(ph, token, "v=" + v + "&pages=1");
        assertEquals("listening", after.getString("state"));
        assertEquals("", after.getString("text"));
    }

    @Test
    public void aMainThreadThatNeverAnswersIs503NotAnIdleScreen() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        ph.look = null;
        Glasses.pollMs = 400;
        assertEquals(503, call(ph, "GET", "/glasses/state", "v=", token, ORIGIN, null).code);
    }

    // ---------------------------------------------------------------- the click

    @Test
    public void theTalkClickStartsOneListeningAndItsWordsAreSentOnce() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        String talk = issuedTalk(ph, token);
        assertEquals("{\"result\":\"listening\"}", click(ph, token, talk));
        assertEquals(1, ph.talk.started);
        ph.talk.listener.onFinal("what time is it");
        assertEquals(java.util.Arrays.asList("what time is it"), ph.talk.sent);
        assertNull(Glasses.note);
    }

    @Test
    public void whenBusyNothingStartsOrStops() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        String talk = issuedTalk(ph, token);
        ph.talk.busy = true;
        assertEquals("{\"result\":\"busy\"}", click(ph, token, talk));
        assertEquals(0, ph.talk.started);
    }

    @Test
    public void aStartErrorIsFailedWithItsReason() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        String talk = issuedTalk(ph, token);
        ph.talk.listenError = "Buddy needs the microphone.";
        JSONObject o = new JSONObject(click(ph, token, talk));
        assertEquals("failed", o.getString("result"));
        assertEquals("Buddy needs the microphone.", o.getString("reason"));
        ph.talk.listenError = null;
        ph.talk.endAtOnce = true; // listening ended before listen returned
        assertEquals("failed", new JSONObject(click(ph, token, talk)).getString("result"));
        ph.talk.endAtOnce = false;
        ph.mainAnswers = false; // the main thread never ran it
        assertEquals("failed", new JSONObject(click(ph, token, talk)).getString("result"));
    }

    @Test
    public void nothingHeardAnErrorOrACutOffSendNothing() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        String talk = issuedTalk(ph, token);
        click(ph, token, talk);
        ph.talk.listener.onNothing(null);
        assertTrue(ph.talk.sent.isEmpty());
        assertEquals("I didn't catch that", Glasses.note);

        Glasses.note = null;
        click(ph, token, talk);
        ph.talk.listener.onEnd("The recognizer stopped");
        assertTrue(ph.talk.sent.isEmpty());
        assertEquals("The recognizer stopped", Glasses.note);

        Glasses.note = null;
        ph.talk.cutOff = true;
        click(ph, token, talk);
        ph.talk.listener.onFinal("half a sentence");
        assertTrue(ph.talk.sent.isEmpty());
        assertEquals(java.util.Arrays.asList("half a sentence"), ph.talk.drafts);
        assertNull(Glasses.note);
    }

    @Test
    public void aSendErrorShowsAsANote() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        String talk = issuedTalk(ph, token);
        ph.talk.sendError = "No agent is signed in";
        click(ph, token, talk);
        ph.talk.listener.onFinal("hello");
        assertEquals("No agent is signed in", Glasses.note);
    }

    @Test
    public void everyOtherEventIsIgnored() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        for (String json : new String[]{"{\"event\":\"button\",\"action\":\"double\"}", "{\"event\":\"button\",\"action\":\"release\"}",
                "{\"event\":\"imuGesture\",\"action\":\"nod\"}", "{\"event\":\"button\"}", "{}"}) {
            assertEquals(json, "{\"result\":\"ignored\"}", click(ph, token, json));
        }
        assertEquals(400, call(ph, "POST", "/glasses/event", null, token, ORIGIN, "junk").code);
        assertEquals(0, ph.talk.started);
    }

    // ---------------------------------------------------------------- 051: pages

    /** n lines "1", "2", ... : n rows. */
    private static String lines(int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 1; i <= n; i++) b.append(i).append('\n');
        return b.toString().trim();
    }

    private static final String TWO_PAGES = lines(14), THREE_PAGES = lines(21);
    private static final int ROW_8 = THREE_PAGES.indexOf("8"), ROW_15 = THREE_PAGES.indexOf("15");

    private static String times(String s, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(s);
        return b.toString();
    }

    @Test
    public void aShortReplyIsOnePageAndALongOneIsSplitByRows() {
        assertEquals(Arrays.asList(lines(8)), Glasses.pages(lines(8)));
        assertEquals(Arrays.asList("aa bb\ncc"), Glasses.pages("aa   bb\n\n\ncc")); // blank lines take no row
        assertEquals(Arrays.asList(lines(7), "8\n9\n10\n11\n12\n13\n14", "15\n16\n17\n18\n19\n20\n21"), Glasses.pages(THREE_PAGES));
    }

    private static final String CHECKPOINT = "Checkpoint one. Your phone should now be locked. ";

    @Test
    public void checkpointProseKeepsEveryWordOnFewerPages() {
        // fork.13 took six and ten pages respectively on these inputs.
        checkProse(CHECKPOINT.repeat(12).trim(), 173, 168, 173, 70);
        checkProse((CHECKPOINT + "Checkpoint two. Read this sentence to the end and then tap once. "
                + "Checkpoint three. The next marker should appear exactly once. ").repeat(6).trim(),
                191, 186, 189, 183, 196, 105);
    }

    private static void checkProse(String text, int... lengths) {
        List<String> bodies = Glasses.pages(text);
        assertEquals(lengths.length, bodies.size());
        assertEquals(text, String.join(" ", bodies));
        Glasses.Look l = reply(text, T);
        for (int i = 0; i < lengths.length; i++) {
            assertEquals(lengths[i], bodies.get(i).length());
            l.page = i;
            Glasses.View v = Glasses.view(l, true, T);
            boolean more = i + 1 < lengths.length;
            String hint = (i + 1) + "/" + lengths.length + (more ? " - click for more" : " - end");
            assertEquals(hint + "\n" + bodies.get(i), v.text);
            assertEquals(more, v.v.startsWith("p"));
        }
    }

    @Test
    public void oneMoreRowReservesTheCountOnEveryPage() {
        String second = "8\n9\n10\n11\n12\n13\n14";
        assertEquals(Arrays.asList(lines(7), "8\n9"), Glasses.pages(lines(9)));
        assertEquals(Arrays.asList(lines(7), second), Glasses.pages(lines(14)));
        assertEquals(Arrays.asList(lines(7), second, "15"), Glasses.pages(lines(15)));
        assertEquals(Arrays.asList("one\ntwo\nthree\nfour\nfive\nsix"),
                Glasses.pages("one\n\ntwo\n\nthree\n\nfour\n\nfive\n\nsix"));
        assertEquals(Arrays.asList("Wait, what?\nYes!\n" + lines(5), "next paragraph.\nend"),
                Glasses.pages(" Wait,  what?\r\n\r\nYes!\r\n" + lines(5) + "\n\nnext\tparagraph.\nend"));
    }

    @Test
    public void exactColumnLimitsAndWideCharactersLeaveNoEmptyPage() {
        for (int n : new int[]{150, 151, 239, 240}) {
            String w = "W".repeat(n);
            assertEquals(Arrays.asList(w), Glasses.pages(w));
        }
        assertEquals(Arrays.asList("W".repeat(210), "W".repeat(31)), Glasses.pages("W".repeat(241)));
        assertEquals(Arrays.asList("A" + "W".repeat(209), "W".repeat(30) + "Z"),
                Glasses.pages("A" + "W".repeat(239) + "Z"));
        assertEquals(Arrays.asList("a".repeat(210), "a".repeat(210)), Glasses.pages("a".repeat(420)));
        for (String c : new String[]{"界", "😀"}) {
            for (int n : new int[]{76, 120}) assertEquals(Arrays.asList(c.repeat(n)), Glasses.pages(c.repeat(n)));
            assertEquals(Arrays.asList(c.repeat(105), c.repeat(16)), Glasses.pages(c.repeat(121)));
            String first = lines(6) + "\n" + "a".repeat(29);
            String rest = c + "b".repeat(30);
            assertEquals(Arrays.asList(first, rest), Glasses.pages(first + rest));
        }
    }

    @Test
    public void aFullBodyStillHasRoomForTheCountAsItGainsDigits() {
        String body = "W".repeat(210);
        for (int n : new int[]{9, 10, 99, 100}) {
            Glasses.Look l = reply(body.repeat(n), T);
            for (int i : new int[]{1, n - 1, n}) {
                l.page = i - 1;
                Glasses.View v = Glasses.view(l, true, T);
                String hint = i + "/" + n + (i < n ? " - click for more" : " - end");
                assertTrue(hint.length() <= 30);
                assertEquals(hint + "\n" + body, v.text);
                assertEquals(n, v.pages);
                assertEquals(i < n, v.v.startsWith("p"));
            }
        }
        String imitation = "1/2 - click for more\none";
        Glasses.View single = Glasses.view(reply(imitation, T), true, T);
        assertEquals(imitation, single.text);
        assertFalse(single.v.startsWith("p"));
    }

    @Test
    public void aBridgeTerminatorCannotHideTheRestOfThePage() {
        Glasses.Look l = reply(lines(8) + "\nA\0Z", T);
        l.page = 1;
        assertEquals("2/2 - end\n8\nA\uFFFDZ", Glasses.view(l, true, T).text);
    }

    @Test
    public void noWordIsLostAndNoPageIsTooLong() {
        String text = times("word ", 400).trim();
        List<String> words = new ArrayList<>();
        for (String page : Glasses.pages(text)) {
            assertTrue(page, page.length() <= 210);
            words.addAll(Arrays.asList(page.split("\\s+")));
        }
        assertEquals(Arrays.asList(text.split(" ")), words);
    }

    @Test
    public void aLongWordIsCutOnlyAtAPageEnd() {
        String hundred = times("0123456789", 10), threeHundred = times("0123456789", 30);
        assertEquals(Arrays.asList(hundred), Glasses.pages(hundred));
        assertEquals(Arrays.asList(threeHundred.substring(0, 210), threeHundred.substring(210)), Glasses.pages(threeHundred));
        for (String token : new String[]{"a" + "😀".repeat(121), "https://example.org/" + "path/".repeat(100) + "?a=1&b=2",
                "e\u0301".repeat(211), "👩‍💻".repeat(80)}) {
            List<String> pages = Glasses.pages(token);
            assertTrue(pages.size() > 1);
            for (String page : pages) {
                assertFalse(page.isEmpty());
                assertFalse(Character.isLowSurrogate(page.charAt(0)));
                assertFalse(Character.isHighSurrogate(page.charAt(page.length() - 1)));
            }
            assertEquals(token, String.join("", pages));
        }
    }

    @Test
    public void wideCharactersCountTwice() {
        String line = times("\uFF21", 16); // 32 columns: two rows
        String three = line + "\n" + line + "\n" + line;
        assertEquals(Arrays.asList(three + "\n" + line.substring(0, 15), line.substring(15) + "\n" + line),
                Glasses.pages(times(line + "\n", 5)));
    }

    @Test
    public void thePageCountIsTheFirstLineAndOnlyAPageWithMoreAsksForAClick() {
        long now = 1_000_000;
        Glasses.Look l = reply(THREE_PAGES, now);
        Glasses.View first = Glasses.view(l, true, now);
        assertEquals("1/3 - click for more\n" + lines(7), first.text);
        assertTrue(first.v.startsWith("p"));
        l.page = 2;
        Glasses.View last = Glasses.view(l, true, now);
        assertEquals("3/3 - end\n15\n16\n17\n18\n19\n20\n21", last.text);
        assertFalse(last.v.startsWith("p"));
        l.page = 7; // beyond the pages: the last one
        assertEquals(last.text, Glasses.view(l, true, now).text);
        assertEquals("Hi", Glasses.view(reply("Hi", now), true, now).text);
    }

    @Test
    public void aPageTurnRestartsTheSixtySeconds() {
        long at = 5_000_000;
        Glasses.Look l = reply(THREE_PAGES, at);
        l.page = 1;
        l.turnedAt = at + 50_000;
        Glasses.View v = Glasses.view(l, true, at + 70_000);
        assertEquals("reply", v.state);
        assertEquals(40_000, v.expiresIn);
        assertEquals("idle", Glasses.view(l, true, at + 110_000).state);
    }

    @Test
    public void anIncognitoReplyHasNoPagesAndItsClickTalks() {
        long now = 1_000_000;
        Glasses.Look l = reply(times("secret ", 300), now);
        l.incognito = true;
        Glasses.View v = Glasses.view(l, true, now);
        assertEquals("The reply is on the phone", v.text);
        assertEquals("talk", Glasses.turn(Glasses.view(l, true, now), v.v));
    }

    /** The phone shows a fresh answer of the Glasses chat. */
    private static void answered(FakePhone ph, String text) {
        long now = ph.now();
        ph.look = reply(text, now);
        ph.look.key = new Sessions.Msg(Bubble.Kind.BUDDY, text);
        Glasses.shown = new Glasses.Shown(ph.look.key, now, false);
    }

    private static JSONObject state(FakePhone ph, String token, String query) throws Exception {
        Glasses.Reply r = call(ph, "GET", "/glasses/state", query, token, ORIGIN, null);
        assertEquals(r.body, 200, r.code);
        return new JSONObject(r.body);
    }

    private static String clickOn(FakePhone ph, String token, String v) throws Exception {
        return new JSONObject(click(ph, token, "{\"event\":\"button\",\"action\":\"single\",\"v\":\"" + v + "\"}"))
                .getString("result");
    }

    @Test
    public void onlyAPluginThatAsksGetsPages() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        answered(ph, times("word ", 400));
        for (String query : new String[]{"v=", "v=&pages=0"}) {
            JSONObject o = state(ph, token, query);
            assertEquals("reply", o.getString("state"));
            assertEquals(280, o.getString("text").length());
            assertTrue(o.getString("text").endsWith("…"));
            assertFalse(o.getString("text").contains("click for more"));
            assertFalse(o.getString("v").startsWith("p"));
        }
        assertEquals("listening", clickOn(ph, token, state(ph, token, "v=").getString("v")));
        assertEquals(1, ph.talk.started);
        assertEquals(0, Glasses.shown.page);
        assertTrue(state(ph, token, "v=&pages=1").getString("text").startsWith("1/10 - click for more\n"));
    }

    @Test
    public void aClickTurnsThePageAndTalksAfterTheLast() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        List<String> logged = new ArrayList<>();
        Glasses.logger = logged::add;
        answered(ph, THREE_PAGES);
        String v1 = state(ph, token, "v=&pages=1").getString("v");
        assertEquals("{\"result\":\"page\"}", click(ph, token, "{\"event\":\"button\",\"action\":\"single\",\"v\":\"" + v1 + "\"}"));
        assertEquals(Arrays.asList("click: page 2/3"), logged);
        JSONObject two = state(ph, token, "v=" + v1 + "&pages=1");
        assertEquals("2/3 - click for more\n8\n9\n10\n11\n12\n13\n14", two.getString("text"));
        assertEquals("ignored", clickOn(ph, token, v1)); // a double press
        assertEquals(1, Glasses.shown.page);
        assertEquals("page", clickOn(ph, token, two.getString("v")));
        JSONObject three = state(ph, token, "v=" + two.getString("v") + "&pages=1");
        assertEquals("3/3 - end\n15\n16\n17\n18\n19\n20\n21", three.getString("text"));
        assertEquals("ignored", clickOn(ph, token, two.getString("v"))); // a click made before the last page was drawn
        assertEquals(0, ph.talk.started);
        assertEquals("listening", clickOn(ph, token, three.getString("v")));
        assertEquals(1, ph.talk.started);
    }

    @Test
    public void aClickForAPageThatIsGoneNeverOpensTheMicrophone() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        answered(ph, THREE_PAGES);
        String v1 = state(ph, token, "v=&pages=1").getString("v");
        ph.look.replyAt -= Glasses.REPLY_MS + 1; // expired
        assertEquals("ignored", clickOn(ph, token, v1));
        ph.look.replyAt += Glasses.REPLY_MS + 1;
        ph.look.card = "Send the mail?";
        assertEquals("ignored", clickOn(ph, token, v1));
        answered(ph, lines(20)); // a new reply
        assertEquals("ignored", clickOn(ph, token, v1));
        assertEquals(0, ph.talk.started);
        assertEquals(0, Glasses.shown.page);
        assertEquals("ignored", clickOn(ph, token, "0123456789abcdef"));
        assertEquals(0, ph.talk.started);
        assertEquals(0, Glasses.shown.page);
    }

    @Test
    public void onlyAnExplicitEmptyClickCanRetryTheSameFailedStart() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        String idle = state(ph, token, "v=&pages=1").getString("v");
        assertEquals("ignored", clickOn(ph, token, ""));
        ph.talk.listenError = "failed";
        assertEquals("failed", clickOn(ph, token, idle));
        for (String suffix : new String[]{"", ",\"v\":null", ",\"v\":42"})
            assertEquals("{\"result\":\"ignored\"}", click(ph, token, "{\"event\":\"button\",\"action\":\"single\"" + suffix + "}"));
        assertEquals("failed", clickOn(ph, token, ""));
        ph.talk.listenError = null;
        assertEquals("listening", clickOn(ph, token, ""));
        assertEquals("ignored", clickOn(ph, token, ""));
        ph.talk.listenError = "failed";
        assertEquals("failed", clickOn(ph, token, idle));
        state(ph, token, "v=&pages=1");
        assertEquals("ignored", clickOn(ph, token, ""));
        assertEquals("failed", clickOn(ph, token, idle));
        answered(ph, THREE_PAGES);
        ph.talk.listenError = null;
        assertEquals("ignored", clickOn(ph, token, ""));
        assertEquals(0, Glasses.shown.page);
        assertEquals(1, ph.talk.started);
    }

    @Test
    public void aFreshLookRejectsStaleVersionsEvenWhenWordsRepeat() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        String idle = state(ph, token, "v=&pages=1").getString("v");
        answered(ph, "same");
        String end = state(ph, token, "v=&pages=1").getString("v");
        ph.beforeMain = () -> answered(ph, "same");
        assertEquals("ignored", clickOn(ph, token, end));
        ph.beforeMain = null;
        ph.look.replyAt -= Glasses.REPLY_MS;
        assertEquals("ignored", clickOn(ph, token, idle));
        answered(ph, THREE_PAGES);
        String first = state(ph, token, "v=&pages=1").getString("v");
        ph.beforeMain = () -> ph.look.card = "covered";
        assertEquals("ignored", clickOn(ph, token, first));
        ph.beforeMain = null;
        answered(ph, THREE_PAGES);
        assertEquals("ignored", clickOn(ph, token, first));
        assertEquals(0, Glasses.shown.page);
        token = pairUp(ph);
        assertNull(Glasses.shown);
        ph.look = new Glasses.Look();
        assertNotEquals(idle, state(ph, token, "v=&pages=1").getString("v"));
        assertEquals("ignored", clickOn(ph, token, idle));
        assertEquals(0, ph.talk.started);
    }

    // ---------------------------------------------------------------- 051: the Glasses chat, the whole turn, the clock

    private static final long T = 1_000_000;

    private static Sessions.Session chat(String id) {
        return new Sessions.Session(id, "claude");
    }

    private static Sessions.Msg msg(Bubble.Kind kind, String text) {
        return new Sessions.Msg(kind, text);
    }

    /** The message arrives in the chat and the listener hears it, "g" being the Glasses chat. */
    private static Sessions.Msg say(Sessions.Session s, Bubble.Kind kind, String text, long at) {
        Sessions.Msg m = msg(kind, text);
        s.messages.add(m);
        Glasses.shown = Glasses.heard(Glasses.shown, "g", s, m, at);
        return m;
    }

    /** The look of the Glasses chat, as Real builds it. */
    private static Glasses.Look seen(Sessions.Session s, String card, long now) {
        Glasses.Look l = new Glasses.Look();
        l.card = card;
        Glasses.fill(l, s, Glasses.shown, x -> x, now);
        return l;
    }

    private static Glasses.View draw(Sessions.Session s, long now) {
        return Glasses.view(seen(s, null, now), true, now);
    }

    // 056: exercise the same live look, range handler and poll echo as the phone.
    static final class Display {
        final FakePhone ph = new FakePhone();
        final Sessions.Session chat = chat("g");
        final String token;

        Display() throws Exception {
            ph.time = T;
            ph.live = chat;
            token = pairUp(ph);
            Glasses.pollMs = 0;
            poll("");
        }

        Glasses.Reading add(String text, String clean) {
            return new Glasses.Reading(say(chat, Bubble.Kind.BUDDY, text, ph.time), clean);
        }

        Glasses.Reading narrate(String text) {
            Glasses.Reading r = add(text, text);
            r.bind(ph.time);
            return r;
        }

        Glasses.View view() {
            return Glasses.view(ph.look(), true, ph.time);
        }

        void settle(boolean card) {
            ph.look.card = card ? "approval" : null;
            Glasses.settle(Glasses.shown, chat, card, ph.time);
        }

        String poll(String v) throws Exception {
            return state(ph, token, "pages=1&v=" + v).getString("v");
        }

        String drawn() throws Exception {
            String v = poll("");
            assertEquals(v, poll(v));
            return v;
        }

        String click(String v) throws Exception {
            return clickOn(ph, token, v);
        }
    }

    @Test
    public void onlyAcceptedPostSpeechTurnsRefreshThirtySeconds() throws Exception {
        Display d = new Display();
        Glasses.Reading r = d.narrate(THREE_PAGES);
        String first = d.drawn();
        d.ph.time += 75_000;
        assertEquals("page", d.click(first));
        d.ph.time += 65_000;
        String second = d.drawn();
        assertEquals(-1, d.view().expiresIn);
        assertEquals("idle", Glasses.view(d.ph.look(), false, d.ph.time).state);
        r.ended(d.ph.time, "phone");
        d.ph.time += 20_000;
        assertEquals(second, d.drawn());
        assertEquals("ignored", d.click(first));
        assertEquals(10_000, d.view().expiresIn);
        assertEquals("page", d.click(second));
        d.ph.time += 29_999;
        assertEquals(1, d.view().expiresIn);
        String last = d.drawn();
        d.ph.time++;
        assertEquals("ignored", d.click(last));
        assertEquals(0, d.ph.talk.started);
        assertEquals("idle", d.view().state);
        assertEquals("", d.view().text);
    }

    @Test
    public void timingAloneWakesTheUnchangedPollToObserveExpiry() throws Exception {
        Display d = new Display();
        Glasses.Reading r = d.narrate("answer");
        String v = d.drawn();
        Glasses.pollMs = 10_000;
        d.ph.beforeMain = () -> {
            r.ended(d.ph.time, "phone"); // after the poll took its change counter, same text and version
            d.ph.beforeMain = () -> d.ph.time += 30_000;
        };
        AtomicReference<Glasses.Reply> out = new AtomicReference<>();
        Thread waiting = poll(d.ph, d.token, v + "&pages=1", out);
        waiting.join(3000);
        assertFalse(waiting.isAlive());
        JSONObject idle = new JSONObject(out.get().body);
        assertEquals("idle", idle.getString("state"));
        assertEquals("", idle.getString("text"));
    }

    @Test
    public void approvalPausesOnlyTheLivePartOfTheSpokenBudget() throws Exception {
        for (int offset : new int[]{-10_000, 10_000, 30_000}) {
            Display d = new Display();
            Glasses.Reading r = d.narrate("answer");
            d.ph.time += 80_000;
            if (offset >= 0) r.ended(d.ph.time, "phone");
            d.ph.time += offset;
            d.ph.look.cardHidden = true;
            d.settle(true);
            assertEquals("Waiting on the phone", d.view().text);
            if (offset < 0) {
                d.ph.time -= offset;
                r.ended(d.ph.time, "phone");
            }
            d.ph.time += 90_000;
            d.settle(true);
            d.settle(false);
            d.settle(false);
            if (offset == 30_000) {
                assertEquals("idle", d.view().state);
                continue;
            }
            long left = 30_000 - Math.max(0, offset);
            assertEquals(left, d.view().expiresIn);
            d.ph.time += 1000;
            d.settle(true);
            d.ph.time += 80_000;
            d.settle(false);
            assertEquals(left - 1000, d.view().expiresIn);
        }
    }

    @Test
    public void pendingCompletionWaitsForRevealOrALiveAppendButEarlyRevealNeverRestarts() throws Exception {
        for (boolean append : new boolean[]{false, true}) {
            Display d = new Display();
            d.chat.running = true;
            d.narrate("A").ended(d.ph.time, "phone");
            d.ph.time += 45_000;
            assertEquals("thinking", d.view().state);
            if (append) d.add("B", "B");
            assertEquals(0, Glasses.shown.earliest);
            d.settle(append);
            d.chat.running = false;
            d.settle(append);
            if (append) d.ph.time += 50_000;
            d.settle(false);
            assertEquals(append ? "A\nB" : "A", d.view().text);
            assertEquals(append ? 60_000 : 30_000, d.view().expiresIn);
            d.ph.time += 30_000;
            if (!append) assertEquals("idle", d.view().state);
        }
        Display d = new Display();
        d.chat.running = true;
        Glasses.Reading r = d.narrate(TWO_PAGES);
        r.range(d.ph, 0);
        d.drawn();
        r.range(d.ph, ROW_8);
        r.ended(d.ph.time, "phone");
        assertEquals(1, Glasses.shown.page);
        d.ph.time += 30_000;
        d.chat.running = false;
        d.settle(false);
        assertEquals("idle", d.view().state);
        d.add("next", "next");
        assertEquals(1, Glasses.shown.earliest);
        assertEquals(0, Glasses.shown.page);
        assertEquals(60_000, d.view().expiresIn);
    }

    @Test
    public void silentSuffixGetsTheLaterDeadlineAndKeepsOrdinaryPageTurns() throws Exception {
        for (long delay : new long[]{10_000, 90_000}) {
            Display d = new Display();
            Glasses.Reading a = d.narrate(THREE_PAGES);
            assertEquals("page", d.click(d.drawn()));
            d.ph.time += 80_000;
            d.add("B", "B");
            assertEquals(1, Glasses.shown.page);
            assertEquals("tap", Glasses.shown.manual);
            d.ph.time += delay;
            assertEquals(-1, d.view().expiresIn);
            a.ended(d.ph.time, "phone");
            assertEquals(delay == 10_000 ? 50_000 : 30_000, d.view().expiresIn);
            assertEquals("page", d.click(d.drawn()));
            assertEquals(60_000, d.view().expiresIn);
        }
    }

    @Test
    public void oldPlaybackCannotClaimANewAnswerOrAPrivateOrRemovedOne() throws Exception {
        for (String change : new String[]{"append", "replace", "private", "removed", "forget", "pair"}) {
            Display d = new Display();
            Glasses.Reading a = d.narrate("same");
            d.ph.time += 10_000;
            switch (change) {
                case "append": d.narrate("same"); break;
                case "replace": say(d.chat, Bubble.Kind.USER, "new", d.ph.time); d.add("same", "same"); break;
                case "private": d.chat.incognito = true; d.view(); d.chat.incognito = false; break;
                case "removed": d.chat.messages.clear(); d.view(); break;
                case "forget": Glasses.forget(); break;
                case "pair": pairUp(d.ph); break;
            }
            a.ended(d.ph.time, "phone");
            a.bind(d.ph.time);
            switch (change) {
                case "append": assertEquals(-1, d.view().expiresIn); break;
                case "replace": assertEquals(60_000, d.view().expiresIn); break;
                case "private":
                    assertEquals("The reply is on the phone", d.view().text);
                    assertEquals(50_000, d.view().expiresIn);
                    break;
                default: assertEquals("idle", d.view().state);
            }
        }
    }

    @Test
    public void anAppendCannotExposeTextFromBeforePairingOrAnIncognitoAnswer() throws Exception {
        Display d = new Display();
        d.chat.messages.add(msg(Bubble.Kind.BUDDY, "before pairing"));
        d.add("live", "live");
        assertEquals("live", draw(d.chat, T).text);
        d.chat.incognito = true;
        say(d.chat, Bubble.Kind.BUDDY, "private", T);
        d.chat.incognito = false;
        d.add("after", "after");
        assertEquals("The reply is on the phone", draw(d.chat, T).text);
        assertNull(Glasses.shown.plain);
    }

    @Test
    public void theTagPrecedesTheDisplayListenerAndNeedsTheDedicatedPublicChatAndPagedPairing() throws Exception {
        Display d = new Display();
        android.content.Context c = FakePrefs.context();
        Sessions.Msg m = msg(Bubble.Kind.BUDDY, TWO_PAGES);
        d.chat.messages.add(m);
        assertNull(Glasses.tag(c, d.chat, m));
        Prefs.setGlassesChat(c, "g");
        assertNull(Glasses.tag(c, chat("other"), m));
        assertNull(Glasses.tag(c, d.chat, msg(Bubble.Kind.ERROR, "error")));
        assertNull(Glasses.tag(c, d.chat, msg(Bubble.Kind.BUDDY, " ")));
        d.chat.incognito = true;
        assertNull(Glasses.tag(c, d.chat, m));
        d.chat.incognito = false;
        m.direct = true;
        assertNull(Glasses.tag(c, d.chat, m));
        m.direct = false;
        Glasses.Reading tag = new Glasses.Reading(Glasses.tag(c, d.chat, m), m.text);
        assertEquals(m, tag.msg);
        assertNull(Glasses.shown);
        Glasses.shown = Glasses.heard(null, "g", d.chat, m, T);
        d.drawn();
        tag.range(d.ph, ROW_8);
        assertEquals(1, Glasses.shown.page);
        state(d.ph, d.token, "v="); // legacy
        assertNull(Glasses.tag(c, d.chat, m));
        d.drawn();
        Glasses.forget();
        assertNull(Glasses.tag(c, d.chat, m));
    }

    @Test
    public void bothCleanupPathsFollowTheLabelAndStopBeforeOmittedCodeOrABareUrl() throws Exception {
        for (boolean memo : new boolean[]{true, false}) {
            String markdown = "one\ntwo\nthree\n- same\n* same\nsnake_case\n---\n| name | value |\n| --- | --- |\n| A | 1 |\n"
                    + "[label](https://example.org)\nrepeat\nfive\nsix\nseven\n";
            String plain = "one\ntwo\nthree\n• same\n• same\nsnake_case\n――――――\nname value\nA 1\nlabel\nrepeat\nfive\nsix\nseven\n";
            String extra = memo ? "```\nsecretCode\n```" : "https://example.org";
            String clean = Voice.spoken(markdown + extra + "\nsuffix", "code omitted", "link");
            if (memo) clean = Voice.spoken(clean, "code omitted", "link");
            assertTrue(clean.contains("snakecase"));
            assertTrue(clean.contains("label"));
            assertFalse(clean.contains("example.org"));
            assertFalse(clean.contains("secretCode"));
            Display d = new Display();
            Glasses.Reading r = d.add(plain + (memo ? "secretCode" : extra) + "\nsuffix", clean);
            d.drawn();
            r.range(d.ph, clean.indexOf("name"));
            assertEquals(1, Glasses.shown.page);
            d.drawn();
            r.range(d.ph, clean.indexOf("suffix"));
            assertEquals(1, Glasses.shown.page);
            assertEquals("page", d.click(d.drawn()));
            assertTrue(draw(d.chat, T).text.contains(memo ? "secretCode" : extra));
        }
    }

    @Test
    public void onlyAStartOnTheNextDrawnBoundaryTurnsAndWakesThePoll() throws Exception {
        Display d = new Display();
        Glasses.Reading r = d.add(THREE_PAGES, THREE_PAGES);
        String first = d.drawn();
        r.range(d.ph, ROW_8 - 1);
        assertEquals(0, Glasses.shown.page);
        Glasses.pollMs = 10_000;
        AtomicReference<Glasses.Reply> out = new AtomicReference<>();
        Thread waiting = poll(d.ph, d.token, first + "&pages=1", out);
        Thread.sleep(350);
        assertNull(out.get());
        r.range(d.ph, ROW_8);
        waiting.join(3000);
        JSONObject second = new JSONObject(out.get().body);
        assertEquals("2/3 - click for more\n8\n9\n10\n11\n12\n13\n14", second.getString("text"));
        assertEquals("ignored", d.click(first));
        r.range(d.ph, ROW_8);
        r.range(d.ph, 0);
        r.range(d.ph, ROW_15); // no second draw echo yet
        assertEquals(1, Glasses.shown.page);
        Glasses.pollMs = 0;
        d.poll(second.getString("v"));
        r.range(d.ph, ROW_15 + 1);
        assertEquals(2, Glasses.shown.page);
        assertEquals(0, d.ph.talk.started);
    }

    @Test
    public void aMissingDrawAtTheEndOfSpeechLeavesThePageForATap() throws Exception {
        Display d = new Display();
        Glasses.Reading r = d.add(TWO_PAGES, TWO_PAGES);
        String first = d.poll("");
        r.range(d.ph, ROW_8);
        r.finished();
        assertEquals("draw pending", r.reason);
        assertEquals(first, d.poll(first));
        assertEquals(0, Glasses.shown.page);
        assertEquals("page", d.click(first));
        assertEquals(0, d.ph.talk.started);
    }

    @Test
    public void narrationFollowsEachEchoedPageOnceAtItsFirstSpokenOffset() throws Exception {
        checkTurns(THREE_PAGES, 14, 33);
        checkTurns(CHECKPOINT.repeat(12).trim(), 174, 343, 517);
    }

    private static void checkTurns(String text, int... starts) throws Exception {
        Display d = new Display();
        Glasses.Reading r = d.add(text, text);
        d.drawn();
        for (int i = 0; i < starts.length; i++) {
            int at = starts[i];
            r.range(d.ph, at - 1);
            assertEquals(i, Glasses.shown.page);
            r.range(d.ph, at);
            assertEquals(i + 1, Glasses.shown.page);
            d.drawn();
            r.range(d.ph, at);
            r.range(d.ph, at - 1);
            r.range(d.ph, at + 1);
            assertEquals(i + 1, Glasses.shown.page);
        }
        assertEquals(0, d.ph.talk.started);
    }

    @Test
    public void eightRowsWaitForTheRunToEndAndAnAppendInvalidatesTheTalkClick() throws Exception {
        Display d = new Display();
        d.chat.running = true;
        Glasses.Reading r = d.add(lines(8), lines(8));
        r.range(d.ph, ROW_8);
        assertEquals("thinking", draw(d.chat, T).state);
        d.chat.running = false;
        Glasses.settle(Glasses.shown, d.chat, false, T);
        assertEquals(lines(8), draw(d.chat, T).text);
        String single = d.drawn();
        assertEquals("listening", d.click(single));

        Display silent = new Display();
        say(silent.chat, Bubble.Kind.BUDDY, lines(8), T);
        String old = silent.drawn();
        say(silent.chat, Bubble.Kind.BUDDY, "9", T);
        assertEquals("ignored", silent.click(old));
        assertEquals("1/2 - click for more\n" + lines(7), draw(silent.chat, T).text);
        assertEquals("page", silent.click(silent.drawn()));
        assertEquals("2/2 - end\n8\n9", draw(silent.chat, T).text);
        assertEquals(-1, Glasses.shown.speaking);
        assertEquals(0, silent.ph.talk.started);
    }

    @Test
    public void slowFinalDrawGuardsOnlyUntil1500AfterItsFirstEcho() throws Exception {
        Display d = new Display();
        Glasses.Reading r = d.add(TWO_PAGES, TWO_PAGES);
        String first = d.drawn();
        r.range(d.ph, ROW_8);
        String end = d.poll(first);
        d.ph.time += 6000;
        assertEquals("ignored", d.click(first));
        assertEquals("ignored", d.click(end));
        assertEquals("ignored", d.click(""));
        Glasses.pollMs = 10_000;
        AtomicReference<Glasses.Reply> out = new AtomicReference<>();
        Thread waiting = poll(d.ph, d.token, end + "&pages=1", out);
        Thread.sleep(350);
        assertNull(out.get());
        d.ph.time += 1499;
        Glasses.pollMs = 0;
        d.poll(end);
        assertEquals("ignored", d.click(end));
        assertEquals(0, d.ph.talk.started);
        d.ph.time++;
        assertEquals("listening", d.click(end));
        assertEquals(1, d.ph.talk.started);
        d.ph.look.listening = true;
        Glasses.changed();
        waiting.join(3000);
        assertEquals("listening", new JSONObject(out.get().body).getString("state"));
    }

    @Test
    public void manualTakeoverLastsThroughAppendAndManualEndsStillTalk() throws Exception {
        Display d = new Display();
        Glasses.Reading r = d.add(THREE_PAGES, THREE_PAGES);
        assertEquals("page", d.click(d.drawn()));
        r.range(d.ph, ROW_15);
        assertEquals(1, Glasses.shown.page);
        Glasses.Reading more = d.add("22\n23", "22\n23");
        assertEquals(1, Glasses.shown.page);
        more.range(d.ph, 0);
        assertEquals("tap", more.reason);
        assertEquals("page", d.click(d.drawn()));
        assertEquals("page", d.click(d.drawn()));
        assertEquals("listening", d.click(d.drawn()));
        say(d.chat, Bubble.Kind.USER, "new", T);
        d.add("short", "short").range(d.ph, 0);
        assertEquals("listening", d.click(d.drawn()));
        assertEquals(2, d.ph.talk.started);
    }

    @Test
    public void skippedPagesCoversAndExpiryNeverCatchUpOrResurrect() throws Exception {
        for (String why : new String[]{"gap", "card", "note", "listening", "expired", "private", "detached", "off", "repair"}) {
            Display d = new Display();
            Glasses.Reading r = d.add(THREE_PAGES, THREE_PAGES);
            String first = d.drawn();
            r.range(d.ph, 0);
            switch (why) {
                case "card": d.ph.look.card = "hidden"; d.ph.look.cardHidden = true; break;
                case "note": d.ph.look.note = "note"; d.ph.look.noteAt = T; break;
                case "listening": d.ph.look.listening = true; break;
                case "expired": d.ph.time += Glasses.REPLY_MS; break;
                case "private": d.chat.incognito = true; break;
                case "detached": d.chat.messages.clear(); break;
                case "off": d.ph.on = false; break;
                case "repair": pairUp(d.ph); break;
            }
            r.range(d.ph, why.equals("gap") ? ROW_15 : ROW_8);
            d.ph.look = new Glasses.Look();
            d.ph.on = true;
            d.chat.incognito = false;
            r.range(d.ph, why.equals("gap") ? ROW_15 + 1 : ROW_8 + 2);
            assertTrue(why, Glasses.shown == null || Glasses.shown.page == 0);
            if (why.equals("expired")) {
                assertEquals("ignored", d.click(first));
                assertEquals("idle", state(d.ph, d.token, "pages=1&v=").getString("state"));
            }
            assertEquals(0, d.ph.talk.started);
        }
    }

    @Test
    public void thinkingAndReconnectNeedANewPageEchoAndReplacementRejectsOldRanges() throws Exception {
        Display d = new Display();
        d.chat.running = true;
        Glasses.Reading old = d.add(TWO_PAGES, TWO_PAGES);
        d.drawn(); // Thinking
        old.range(d.ph, ROW_8);
        assertEquals(0, Glasses.shown.page);
        String first = d.drawn();
        assertEquals(first, d.poll("")); // same-token reconnect forgets the old echo
        old.range(d.ph, ROW_8 + 2);
        assertEquals(0, Glasses.shown.page);
        d.poll(first);
        say(d.chat, Bubble.Kind.USER, "repeat", T);
        d.chat.running = false;
        d.add(TWO_PAGES, TWO_PAGES);
        assertNotEquals(first, d.drawn());
        old.range(d.ph, ROW_8 + 4);
        assertEquals(0, Glasses.shown.page);
        assertEquals("ignored", d.click(first));
        assertEquals(0, d.ph.talk.started);
    }

    @Test
    public void earlyRevealAndExpiredAppendHaveIndependentClocks() throws Exception {
        for (boolean early : new boolean[]{false, true}) {
            Display d = new Display();
            d.chat.running = true;
            Glasses.Reading first = d.add(TWO_PAGES, TWO_PAGES);
            assertEquals("thinking", draw(d.chat, T).state);
            first.range(d.ph, 0);
            d.drawn();
            first.range(d.ph, ROW_8);
            assertEquals(1, Glasses.shown.page);
            d.ph.time += Glasses.REPLY_MS + 1;
            Glasses.Reading last = d.add("the end", "the end");
            first.range(d.ph, ROW_8 + 2);
            assertEquals("thinking", draw(d.chat, d.ph.time).state);
            assertEquals(0, Glasses.shown.page);
            if (early) {
                last.range(d.ph, 0);
                assertEquals(Glasses.REPLY_MS, draw(d.chat, d.ph.time).expiresIn);
            }
            d.ph.time += 3000;
            d.chat.running = false;
            Glasses.settle(Glasses.shown, d.chat, false, d.ph.time);
            Glasses.View v = draw(d.chat, d.ph.time);
            assertEquals(Glasses.REPLY_MS - (early ? 3000 : 0), v.expiresIn);
            assertTrue(v.text.startsWith("1/3"));
            assertEquals("page", d.click(d.drawn()));
            assertEquals("page", d.click(d.drawn()));
            assertEquals("3/3 - end\nthe end", draw(d.chat, d.ph.time).text);
        }
    }

    @Test
    public void queuedMessagesStayInTheirSpansAndNeverCrossAnUnspokenGap() throws Exception {
        Display d = new Display();
        Glasses.Reading a = d.add(TWO_PAGES, TWO_PAGES);
        Glasses.Reading b = d.add(TWO_PAGES, TWO_PAGES);
        d.drawn();
        a.range(d.ph, ROW_8);
        assertEquals(1, Glasses.shown.page);
        a.finished();
        d.drawn();
        b.range(d.ph, 0);
        assertEquals(2, Glasses.shown.page);
        a.range(d.ph, ROW_8 + 2);
        assertEquals("stale", a.reason);
        d.drawn();
        b.range(d.ph, ROW_8);
        assertEquals(3, Glasses.shown.page);
        b.finished();
        say(d.chat, Bubble.Kind.ERROR, "unspoken", T);
        Glasses.Reading c = d.add(TWO_PAGES, TWO_PAGES);
        d.drawn();
        c.range(d.ph, 0);
        assertEquals("gap", c.reason);
        assertEquals(3, Glasses.shown.page);
    }

    @Test
    public void mappingUsesUnicodeLettersAndDigitsAndTheOriginalUtf16Offsets() throws Exception {
        String plain = "one\ntwo\nthree\n• same\n• same\nsnake_case\n――――――\n表\nlabel\nsame\nend";
        String clean = "one\ntwo\nthree\n- same\n same\nsnakecase\n---\n😀表\nlabel\n---\nsame\nend";
        Display d = new Display();
        Glasses.Reading r = d.add(plain, clean);
        d.drawn();
        r.range(d.ph, clean.indexOf("表") - 2);
        assertEquals(0, Glasses.shown.page);
        r.range(d.ph, clean.indexOf("表"));
        assertEquals(1, Glasses.shown.page);
        say(d.chat, Bubble.Kind.USER, "next", T);
        String split = times("𐐀", 121);
        r = d.add(split, split);
        d.drawn();
        r.range(d.ph, 208);
        assertEquals(0, Glasses.shown.page);
        r.range(d.ph, 210);
        assertEquals(1, Glasses.shown.page);
    }

    @Test
    public void aSubstitutionOrAnchorlessPageStopsBeforeTheFirstIncompletePage() throws Exception {
        for (String missing : new String[]{"https://example.org", "int value = 0", "!\n!\n!\n!\n!\n!\n!"}) {
            Display d = new Display();
            String prefix = TWO_PAGES + "\n";
            String body = missing.startsWith("!") ? missing : "same\n" + missing;
            String clean = prefix + (missing.startsWith("!") ? "" : "same\nlink\n") + TWO_PAGES;
            Glasses.Reading r = d.add(prefix + body + "\n" + TWO_PAGES, clean);
            d.drawn();
            r.range(d.ph, ROW_8);
            assertEquals(1, Glasses.shown.page);
            d.drawn();
            r.range(d.ph, prefix.length());
            r.range(d.ph, clean.length() - 1);
            assertEquals(1, Glasses.shown.page);
            assertEquals("page", d.click(d.drawn()));
            assertTrue(draw(d.chat, T).text.contains(missing));
        }
    }

    @Test
    public void onlyTheGlassesChatIsShown() {
        Sessions.Session other = chat("o");
        other.running = true;
        Sessions.Msg m = msg(Bubble.Kind.BUDDY, "Elsewhere");
        other.messages.add(m);
        assertNull(Glasses.heard(null, null, other, m, T)); // no Glasses chat was ever made
        assertNull(Glasses.heard(null, "deleted", other, m, T));
        assertNull(Glasses.heard(null, "g", other, m, T));
        assertEquals("idle", draw(null, T).state); // find() gave no chat
    }

    @Test
    public void theReplyIsTheWholeTurnTypedOrSpoken() {
        Sessions.Session s = chat("g");
        s.running = true;
        s.turnOver = true; // its result is in
        say(s, Bubble.Kind.USER, "question", T);
        say(s, Bubble.Kind.BUDDY, "a", T);
        say(s, Bubble.Kind.STEP, "tapped", T);
        say(s, Bubble.Kind.BUDDY, "b", T);
        say(s, Bubble.Kind.ERROR, "e", T);
        Sessions.Msg direct = msg(Bubble.Kind.BUDDY, "a member's");
        direct.direct = true;
        s.messages.add(direct);
        Glasses.shown = Glasses.heard(Glasses.shown, "g", s, direct, T);
        say(s, Bubble.Kind.NOTE, "agent switched", T);
        assertEquals("a\n\nb\n\ne", Glasses.answer(s.messages));
        assertEquals("a\nb\ne", draw(s, T).text);
        assertEquals("a\n\nb\n\ne", Glasses.view(seen(s, null, T), T).text);
        say(s, Bubble.Kind.USER, "another", T);
        assertEquals("", Glasses.answer(s.messages));
        assertEquals("idle", draw(s, T).state);
    }

    @Test
    public void aFailedSendIsShownByItselfARunsErrorWithItsTurn() {
        for (boolean restarted : new boolean[]{false, true}) {
            Glasses.shown = null;
            Sessions.Session s = chat("g");
            say(s, Bubble.Kind.USER, "question", T);
            say(s, Bubble.Kind.BUDDY, "old answer", T);
            if (restarted) Glasses.shown = null;
            say(s, Bubble.Kind.ERROR, "couldn't send", T + 120_000);
            assertEquals("couldn't send", draw(s, T + 120_000).text);
        }
        Sessions.Session s = chat("g");
        s.running = true;
        say(s, Bubble.Kind.USER, "question", T);
        say(s, Bubble.Kind.BUDDY, "a", T);
        say(s, Bubble.Kind.ERROR, "e", T);
        s.running = false;
        Glasses.settle(Glasses.shown, s, false, T);
        assertEquals("a\ne", draw(s, T).text);
        say(s, Bubble.Kind.ERROR, "the run failed", T).cut = true; // as ChatHub.failRun: not running, marked after
        assertEquals("a\ne\nthe run failed", draw(s, T).text);
    }

    @Test
    public void thinkingUntilTheResultIsIn() {
        Sessions.Session s = chat("g");
        s.running = true;
        say(s, Bubble.Kind.USER, "question", T);
        say(s, Bubble.Kind.BUDDY, "answer", T);
        assertEquals("thinking", draw(s, T).state);
        s.turnOver = true; // a background job keeps the process alive
        Glasses.settle(Glasses.shown, s, false, T);
        assertEquals("answer", draw(s, T).text);
        s.turnOver = false;
        say(s, Bubble.Kind.USER, "more", T);
        assertEquals("thinking", draw(s, T).state);
        assertEquals("", draw(s, T).text);
    }

    @Test
    public void theSameAnswerAgainStartsAtPageOneAndHistoryNeverShows() {
        Sessions.Session s = chat("g");
        say(s, Bubble.Kind.USER, "count", T);
        say(s, Bubble.Kind.BUDDY, THREE_PAGES, T);
        Glasses.shown.page = 2;
        say(s, Bubble.Kind.USER, "count", T);
        say(s, Bubble.Kind.BUDDY, THREE_PAGES, T);
        assertEquals(0, Glasses.shown.page);
        assertTrue(draw(s, T).text.startsWith("1/3 - click for more\n"));
        say(s, Bubble.Kind.NOTE, "agent switched", T + 120_000);
        assertEquals("idle", draw(s, T + 120_000).state);
        Glasses.shown = null; // Buddy restarted: the answer is in the chat, but was not heard
        assertEquals("idle", draw(s, T).state);
    }

    @Test
    public void theSixtySecondsBeginWhenTheTurnEnds() {
        for (boolean backgroundJob : new boolean[]{true, false}) {
            Glasses.shown = null;
            Sessions.Session s = chat("g");
            s.running = true;
            say(s, Bubble.Kind.USER, "question", T);
            say(s, Bubble.Kind.BUDDY, "a", T);
            say(s, Bubble.Kind.STEP, "a long step", T + 1000);
            Glasses.settle(Glasses.shown, s, false, T + 30_000);
            assertEquals("thinking", draw(s, T + 30_000).state);
            assertTrue(Glasses.shown.pending);
            s.turnOver = backgroundJob;
            s.running = backgroundJob;
            Glasses.settle(Glasses.shown, s, false, T + 91_000);
            Glasses.View v = draw(s, T + 91_000);
            assertEquals("reply", v.state);
            assertEquals(60_000, v.expiresIn);
            Glasses.settle(Glasses.shown, s, false, T + 121_000);
            say(s, Bubble.Kind.NOTE, "note", T + 121_000);
            assertEquals(30_000, draw(s, T + 121_000).expiresIn);
            assertEquals("idle", draw(s, T + 152_000).state);
        }
        Sessions.Session s = chat("g");
        say(s, Bubble.Kind.BUDDY, "late", T);
        assertFalse(Glasses.shown.pending);
    }

    @Test
    public void aTurnThatEndsBehindACardBeginsWhenTheCardGoes() {
        Sessions.Session s = chat("g");
        s.running = true;
        say(s, Bubble.Kind.USER, "count", T);
        say(s, Bubble.Kind.BUDDY, THREE_PAGES, T);
        Glasses.settle(Glasses.shown, s, true, T + 5_000);
        s.running = false;
        Glasses.settle(Glasses.shown, s, true, T + 10_000);
        assertTrue(Glasses.shown.pending);
        assertEquals("waiting", Glasses.view(seen(s, "Send?", T + 10_000), true, T + 10_000).state);
        Glasses.settle(Glasses.shown, s, false, T + 100_000);
        Glasses.View v = draw(s, T + 100_000);
        assertEquals("reply", v.state);
        assertTrue(v.text.startsWith("1/3 - click for more\n"));
        assertEquals(60_000, v.expiresIn);
        assertEquals("idle", draw(s, T + 160_000).state);
    }

    @Test
    public void aCardOverALiveReplyStopsItsClock() throws Exception {
        Display d = new Display();
        Glasses.Reading r = d.add(THREE_PAGES, THREE_PAGES);
        d.drawn();
        d.ph.time += 10_000;
        r.range(d.ph, ROW_8);
        String second = d.drawn();
        d.ph.time += 10_000;
        d.ph.look.card = "private approval";
        d.ph.look.cardHidden = true;
        Glasses.settle(Glasses.shown, d.chat, true, d.ph.time);
        JSONObject card = state(d.ph, d.token, "pages=1&v=" + second);
        assertEquals("waiting", card.getString("state"));
        assertEquals("Waiting on the phone", card.getString("text"));
        assertEquals("ignored", d.click(second));
        d.ph.time += 90_000;
        Glasses.settle(Glasses.shown, d.chat, true, d.ph.time);
        d.ph.look.card = null;
        Glasses.settle(Glasses.shown, d.chat, false, d.ph.time);
        Glasses.settle(Glasses.shown, d.chat, false, d.ph.time);
        assertEquals(second, d.drawn());
        assertEquals(50_000, draw(d.chat, d.ph.time).expiresIn);
        r.range(d.ph, ROW_15);
        assertEquals("covered", r.reason);
        assertEquals(1, Glasses.shown.page);
        assertEquals("page", d.click(second));
        assertEquals(0, d.ph.talk.started);
    }

    @Test
    public void aCardNeverBringsAnExpiredReplyBack() {
        Sessions.Session s = chat("g");
        say(s, Bubble.Kind.BUDDY, "old", T);
        Glasses.settle(Glasses.shown, s, true, T + 70_000);
        Glasses.settle(Glasses.shown, s, false, T + 160_000);
        assertEquals(0, Glasses.shown.coveredAt);
        assertEquals("idle", draw(s, T + 160_000).state);
    }

    @Test
    public void aPollHeldOnACardAnswersTheFirstPageOnceItIsGone() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        long now = System.currentTimeMillis();
        Sessions.Session s = chat("g");
        say(s, Bubble.Kind.BUDDY, THREE_PAGES, now);
        Glasses.settle(Glasses.shown, s, true, now);
        ph.look = seen(s, "Send?", now);
        Glasses.pollMs = 10_000;
        String v = state(ph, token, "v=&pages=1").getString("v");
        AtomicReference<Glasses.Reply> out = new AtomicReference<>();
        Thread t = poll(ph, token, v + "&pages=1", out);
        Thread.sleep(400);
        assertNull(out.get());
        Glasses.settle(Glasses.shown, s, false, System.currentTimeMillis());
        ph.look = seen(s, null, System.currentTimeMillis());
        Glasses.changed();
        t.join(5000);
        assertTrue(new JSONObject(out.get().body).getString("text").startsWith("1/3 - click for more\n"));
    }

    @Test
    public void anIncognitoGlassesChatShowsNoWords() throws Exception {
        FakePhone ph = new FakePhone();
        String token = pairUp(ph);
        long now = System.currentTimeMillis();
        Sessions.Session s = chat("g");
        s.incognito = true;
        say(s, Bubble.Kind.BUDDY, times("secret ", 300), now);
        ph.look = seen(s, null, now);
        JSONObject o = state(ph, token, "v=&pages=1");
        assertEquals("The reply is on the phone", o.getString("text"));
        assertEquals("listening", clickOn(ph, token, o.getString("v")));
    }

    @Test
    public void anAnswerIsMadePlainOnceAndOnlyWhenDrawn() {
        List<String> converted = new ArrayList<>();
        Sessions.Session s = chat("g");
        say(s, Bubble.Kind.BUDDY, "**bold**", T);
        java.util.function.UnaryOperator<String> plain = x -> {
            converted.add(x);
            return "bold";
        };
        s.incognito = true;
        Glasses.fill(new Glasses.Look(), s, Glasses.shown, plain, T);
        s.incognito = false;
        assertEquals("The reply is on the phone", draw(s, T).text);
        say(s, Bubble.Kind.USER, "new", T);
        say(s, Bubble.Kind.BUDDY, "**bold**", T);
        s.running = true;
        Glasses.fill(new Glasses.Look(), s, Glasses.shown, plain, T);
        s.running = false;
        Glasses.Look covered = new Glasses.Look();
        covered.card = "Send?";
        Glasses.fill(covered, s, Glasses.shown, plain, T);
        Glasses.fill(new Glasses.Look(), s, Glasses.shown, plain, T + 60_000);
        assertTrue(converted.isEmpty());
        for (int i = 0; i < 3; i++) {
            Glasses.Look l = new Glasses.Look();
            Glasses.fill(l, s, Glasses.shown, plain, T);
            assertEquals("bold", l.reply);
        }
        assertEquals(Arrays.asList("**bold**"), converted);
    }

    @Test public void anIsolatedAnswerStaysTogetherAcrossQueuedTextAndMemberReports() {
        Sessions.Session s = chat("g");
        Sessions.Msg task = msg(Bubble.Kind.USER, "scheduled");
        task.scheduled = task.isolated = true;
        Sessions.Msg first = msg(Bubble.Kind.BUDDY, "one"), second = msg(Bubble.Kind.BUDDY, "two");
        Sessions.Msg queued = msg(Bubble.Kind.USER, "follow-up");
        first.isolated = second.isolated = queued.isolated = true;
        Sessions.Msg early = msg(Bubble.Kind.BUDDY, "early"), late = msg(Bubble.Kind.BUDDY, "late");
        early.from = late.from = "worker";
        for (Sessions.Msg m : Arrays.asList(task, first, early, queued, second, late)) {
            s.messages.add(m);
            Glasses.shown = Glasses.heard(Glasses.shown, "g", s, m, T);
        }
        assertEquals("one\n\ntwo", Glasses.answer(s.messages));
        assertEquals(Arrays.asList(first, second), Glasses.shown.turn);
        say(s, Bubble.Kind.BUDDY, "follow-up answer", T);
        assertEquals("follow-up answer", Glasses.answer(s.messages));
        s.messages.clear();
        Sessions.Msg carry = msg(Bubble.Kind.NOTE, "carrying on");
        carry.turn = true;
        s.messages.addAll(Arrays.asList(task, first, late, carry, early));
        say(s, Bubble.Kind.BUDDY, "ordinary team answer", T);
        assertEquals("early\n\nordinary team answer", Glasses.answer(s.messages));
    }
}
