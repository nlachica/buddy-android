package app.buddy.assistant;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

public class ReadQueueTest {
    private static final class FakeStream implements ReadQueue.Stream {
        final String node;
        final ReadQueue.Events ev;
        boolean closed, cancelled;

        FakeStream(String node, ReadQueue.Events ev) {
            this.node = node;
            this.ev = ev;
        }

        @Override public void pcm(byte[] b) {}
        @Override public void close() { closed = true; }
        @Override public void cancel() { cancelled = true; }
    }

    /** What the queue asked for, in order, as short strings; the test fires the callbacks. */
    private static final class Fake implements ReadQueue.Out {
        final List<String> log = new ArrayList<>();
        final List<Glasses.Reading> tags = new ArrayList<>();
        final List<Integer> bases = new ArrayList<>();
        final List<Consumer<String>> finds = new ArrayList<>();
        final List<FakeStream> streams = new ArrayList<>();
        final List<Runnable> chatgptFailed = new ArrayList<>(), ttsDone = new ArrayList<>(), timers = new ArrayList<>();
        GlassesTest.FakePhone phone;
        String id;

        @Override public long now() { return phone == null ? 1_000_000 : phone.time; }

        @Override public void find(Consumer<String> node) { log.add("find"); finds.add(node); }

        @Override
        public ReadQueue.Stream open(String node, ReadQueue.Events e) {
            FakeStream s = new FakeStream(node, e);
            streams.add(s);
            log.add("open " + node);
            return s;
        }

        @Override
        public void chatgpt(String text, ReadQueue.Stream s, Runnable failed) {
            log.add("chatgpt " + text);
            chatgptFailed.add(failed);
        }

        @Override
        public void tts(String text, ReadQueue.Stream s, Runnable done, Glasses.Reading reading, int base) {
            tags.add(reading);
            bases.add(base);
            log.add((s == null ? "phone " : "tts ") + text);
            ttsDone.add(done);
            if (phone != null && s == null)
                id = Voice.register(new Voice.Req(text, null, done, reading, base), "engine", phone);
        }

        @Override public void stopProducers(ReadQueue.Stream s, String why) {
            log.add("stopProducers");
            if (phone != null) Voice.dropRouted(why);
        }
        @Override public void after(long ms, Runnable r) { timers.add(r); }
        @Override public String notice() { return "NOTICE"; }
        @Override public boolean watchWins() { return watchWins; }
        @Override public boolean phoneBusy() { return phoneBusy; }
        @Override public void here(String text) { log.add("here " + text); }

        boolean watchWins = true, phoneBusy = false;
        void runWait() { timers.get(timers.size() - 1).run(); }

        Consumer<String> lastFind() { return finds.get(finds.size() - 1); }
        FakeStream lastStream() { return streams.get(streams.size() - 1); }
        Runnable lastDone() { return ttsDone.get(ttsDone.size() - 1); }
    }

    private final Fake f = new Fake();
    private final ReadQueue q = new ReadQueue(f);

    private GlassesTest.Display display() throws Exception {
        Glasses.logger = line -> {};
        GlassesTest.Display d = new GlassesTest.Display();
        f.phone = d.ph;
        f.watchWins = false;
        return d;
    }

    /** ChatHub can queue a read before the display listener has seen the message. */
    private Glasses.Reading queueFirst(GlassesTest.Display d, String text, int max) {
        Sessions.Msg msg = new Sessions.Msg(Bubble.Kind.BUDDY, text);
        d.chat.messages.add(msg);
        Glasses.Reading reading = new Glasses.Reading(msg, text);
        WatchVoice.enqueue(q, text, true, WatchVoice.voices(max != 0, false, false), max, reading);
        Glasses.shown = Glasses.heard(Glasses.shown, "g", d.chat, msg, d.ph.time);
        q.bind(msg);
        return reading;
    }

    private static void checkGrace(GlassesTest.Display d) {
        assertEquals(30_000, d.view().expiresIn);
        d.ph.time += 29_999;
        assertEquals(1, d.view().expiresIn);
        d.ph.time++;
        assertEquals("idle", d.view().state);
        assertEquals("", d.view().text);
    }

    @Test
    public void splitMemoSurvivesTheGapAndManualTakeoverInEitherListenerOrder() throws Exception {
        String text = "numbered line\n".repeat(360);
        for (boolean queuedFirst : new boolean[]{false, true}) {
            GlassesTest.Display d = display();
            if (queuedFirst) queueFirst(d, text, 4000);
            else WatchVoice.enqueue(q, text, true, WatchVoice.voices(true, true, true), 4000, d.add(text, text));
            String first = d.drawn();
            String id = f.id;
            d.ph.time += 70_000;
            Voice.range(id, 0, 1, Runnable::run);
            assertEquals("page", d.click(first));
            f.phoneBusy = true;
            Voice.end(id, queuedFirst ? "error" : null, Runnable::run);
            d.ph.time += 80_000;
            assertEquals("reply", d.view().state);
            assertEquals(-1, d.view().expiresIn);
            assertEquals(1, Glasses.shown.page);
            f.phoneBusy = false;
            f.runWait();
            assertFalse(id.equals(f.id));
            Voice.end(id, null, Runnable::run);
            Voice.range(f.id, 0, 1, Runnable::run);
            d.ph.time += 45_000;
            assertEquals(-1, d.view().expiresIn);
            Voice.end(f.id, null, Runnable::run);
            assertFalse(q.active());
            checkGrace(d);
            assertEquals("ignored", d.click(first));
        }
    }

    @Test
    public void queuedTypedSuffixOwnsTheHoldBeforeItStartsAndNeedsNoRanges() throws Exception {
        GlassesTest.Display d = display();
        queueFirst(d, "A", 0);
        String first = f.id;
        d.ph.time += 80_000;
        queueFirst(d, "B", 0);
        assertEquals("A\nB", d.view().text);
        assertEquals(first, f.id);
        Voice.end(first, null, Runnable::run);
        d.ph.time += 75_000;
        assertEquals("reply", d.view().state);
        assertEquals(-1, d.view().expiresIn);
        assertEquals(2, f.ttsDone.size());
        Voice.end(f.id, null, Runnable::run);
        checkGrace(d);
        assertFalse(q.active());
    }

    @Test
    public void aWatchdogInvalidatesOnlyItsPartAndTheLastTimeoutCannotBeUndone() throws Exception {
        String text = "x".repeat(4001);
        for (boolean finalTimeout : new boolean[]{true, false}) {
            GlassesTest.Display d = display();
            List<String> log = new ArrayList<>();
            Glasses.logger = log::add;
            queueFirst(d, text, 4000);
            int started = f.ttsDone.size();
            String first = f.id;
            d.ph.time += ReadQueue.READ_MAX_MS;
            f.runWait();
            Voice.end(first, null, Runnable::run);
            assertEquals(started + 1, f.ttsDone.size());
            assertTrue(q.active());
            assertEquals("reply", d.view().state);
            assertEquals(-1, d.view().expiresIn);
            assertEquals("[reading engine=engine ranges=false outcome=timeout]", log.toString());
            if (finalTimeout) {
                d.ph.time += ReadQueue.READ_MAX_MS;
                f.runWait();
            }
            Voice.end(f.id, null, Runnable::run);
            f.runWait();
            assertFalse(q.active());
            assertEquals(2, log.size());
            if (finalTimeout) {
                assertEquals("idle", d.view().state);
                assertEquals("timing outcome=timeout clock=60s", log.get(1));
            } else {
                assertEquals("timing outcome=phone clock=30s", log.get(1));
                checkGrace(d);
            }
        }
    }

    @Test
    public void stopReleasesActiveAndWaitingTagsEvenBeforeRegistration() throws Exception {
        for (String where : new String[]{"waiting", "active", "startup", "split"}) {
            GlassesTest.Display d = display();
            List<String> log = new ArrayList<>();
            Glasses.logger = log::add;
            f.phoneBusy = "startup".equals(where);
            if ("split".equals(where)) queueFirst(d, "a".repeat(5000), 4000);
            else queueFirst(d, "A", 0);
            if ("waiting".equals(where)) queueFirst(d, "B", 0);
            d.ph.time += f.phoneBusy ? 20_000 : 80_000;
            assertEquals(-1, d.view().expiresIn);
            q.stop();
            q.stop();
            f.runWait();
            if (!f.phoneBusy) Voice.end(f.id, null, Runnable::run);
            assertFalse(q.active());
            assertEquals(f.phoneBusy ? "reply" : "idle", d.view().state);
            if (f.phoneBusy) assertEquals(40_000, d.view().expiresIn);
            assertEquals("waiting".equals(where) ? 2 : 1, log.stream().filter(l -> l.startsWith("timing ")).count());
        }
    }

    @Test
    public void onlyLiveWatchPlaybackOrItsAudibleRetryCanConfirmTheEnd() throws Exception {
        for (String outcome : new String[]{"played", "refused", "broken"}) {
            GlassesTest.Display d = display();
            f.watchWins = true;
            queueFirst(d, "watch reply", 0);
            f.lastFind().accept("w");
            FakeStream stream = f.lastStream();
            f.lastDone().run();
            assertTrue(stream.closed);
            d.ph.time += 100_000;
            assertEquals("reply", d.view().state);
            assertEquals(-1, d.view().expiresIn);
            if ("broken".equals(outcome)) stream.ev.broken();
            if ("refused".equals(outcome)) {
                stream.ev.refused();
                stream.ev.played();
                d.ph.time += 45_000;
                assertEquals(-1, d.view().expiresIn);
                Voice.end(f.id, null, Runnable::run);
            }
            stream.ev.played();
            assertFalse(q.active());
            if ("broken".equals(outcome)) assertEquals("idle", d.view().state);
            else checkGrace(d);
        }
    }

    @Test
    public void aSynchronousInitFailureBeforeTheListenerCannotReserveTheAnswer() throws Exception {
        GlassesTest.Display d = display();
        Sessions.Msg msg = new Sessions.Msg(Bubble.Kind.BUDDY, "answer");
        d.chat.messages.add(msg);
        Glasses.Reading reading = new Glasses.Reading(msg, msg.text);
        f.phone = null; // fail engine startup before register()
        q.speak(msg.text, false, false, true, reading, 0);
        List<Runnable> main = new ArrayList<>();
        new Voice.Req(msg.text, null, f.lastDone(), reading, 0).failed(main::add);
        Glasses.shown = Glasses.heard(null, "g", d.chat, msg, d.ph.time);
        q.bind(msg);
        assertEquals(60_000, d.view().expiresIn);
        main.forEach(Runnable::run);
        assertFalse(q.active());
    }

    @Test
    public void aBadDiagnosticCannotStrandTheNextReadingOrItsCleanup() throws Exception {
        GlassesTest.Display d = display();
        Glasses.logger = line -> { throw new IllegalStateException(); };
        try {
            queueFirst(d, "one", 0);
            queueFirst(d, "two", 0);
            Voice.end(f.id, null, Runnable::run);
            assertEquals(2, f.ttsDone.size());
            d.ph.time += 80_000;
            q.stop();
            assertFalse(q.active());
            assertEquals("idle", d.view().state);
        } finally {
            Glasses.logger = line -> {};
        }
    }

    @Test
    public void cloudHandoffRestoresTheOriginalBudgetAndTerminalTagsCannotRebind() throws Exception {
        for (boolean chatgpt : new boolean[]{false, true}) {
            GlassesTest.Display d = display();
            List<String> log = new ArrayList<>();
            Glasses.logger = log::add;
            Glasses.Reading tag = d.add("private words", "private words");
            f.phoneBusy = true;
            WatchVoice.enqueue(q, tag.clean, true, WatchVoice.voices(false, chatgpt, !chatgpt), 0, tag);
            assertEquals(-1, d.view().expiresIn);
            d.ph.time += 25_000;
            f.phoneBusy = false;
            f.runWait();
            tag.bind(d.ph.time);
            assertFalse(q.active());
            assertEquals(35_000, d.view().expiresIn);
            assertEquals("[timing outcome=cloud clock=60s]", log.toString());
        }
    }

    @Test
    public void textsAreReadInOrderOneAtATime() {
        q.speak("a", false);
        q.speak("b", false);
        assertEquals("[find]", f.log.toString());
        f.lastFind().accept("w");
        f.lastDone().run();
        assertTrue(f.lastStream().closed);
        assertEquals(1, f.finds.size()); // b waits until a has settled
        f.lastStream().ev.played();
        assertEquals("[find, open w, tts a, find]", f.log.toString());
        f.lastFind().accept("w");
        assertEquals("tts b", f.log.get(f.log.size() - 1));
    }

    @Test
    public void aSecondTextWaitsForAColdEngine() {
        q.speak("a", false);
        q.speak("b", false);
        f.lastFind().accept("w"); // tts a is asked, and does not answer yet
        assertEquals(1, f.ttsDone.size());
        assertEquals(1, f.finds.size());
        f.lastDone().run();
        f.lastStream().ev.played();
        f.lastFind().accept("w");
        assertEquals("tts b", f.log.get(f.log.size() - 1));
    }

    @Test
    public void noWatchMeansTheNoticeThenTheReplyOnThePhone() {
        q.speak("a", false);
        f.lastFind().accept(null);
        assertEquals("[find, phone NOTICE]", f.log.toString());
        f.lastDone().run();
        assertEquals("phone a", f.log.get(f.log.size() - 1));
        f.lastDone().run();
        q.speak("b", false); // a second one in a row: no notice
        f.lastFind().accept(null);
        assertEquals("phone b", f.log.get(f.log.size() - 1));
        f.lastDone().run();
        // a reading the watch plays makes the notice due again
        q.speak("c", false);
        f.lastFind().accept("w");
        f.lastDone().run();
        f.lastStream().ev.played();
        q.speak("d", false);
        f.lastFind().accept(null);
        assertEquals("phone NOTICE", f.log.get(f.log.size() - 1));
    }

    @Test
    public void refusedGoesToThePhoneAfterStoppingTheProducers() {
        q.speak("a", false);
        f.lastFind().accept("w");
        f.lastStream().ev.refused();
        assertTrue(f.lastStream().cancelled);
        assertEquals("[find, open w, tts a, stopProducers, phone NOTICE]", f.log.toString());
    }

    @Test
    public void brokenAndPlayedDoNotReadOnThePhone() {
        q.speak("a", false);
        f.lastFind().accept("w");
        f.lastStream().ev.broken();
        assertEquals("[find, open w, tts a, stopProducers]", f.log.toString());
        assertFalse(q.active());
        q.speak("b", false);
        f.lastFind().accept("w");
        f.lastStream().ev.played();
        assertFalse(f.log.toString().contains("phone"));
        assertFalse(q.active());
    }

    @Test
    public void chatgptFailingBeforeItStartsFallsBackToThePhoneVoiceOnTheSameWatchOnce() {
        q.speak("a", true);
        f.lastFind().accept("w");
        FakeStream first = f.lastStream();
        assertEquals("chatgpt a", f.log.get(f.log.size() - 1));
        f.chatgptFailed.get(0).run();
        assertTrue(first.cancelled);
        assertEquals("[find, open w, chatgpt a, open w, tts a]", f.log.toString());
        first.ev.refused(); // the old stream's late event
        first.ev.played();
        assertEquals(5, f.log.size());
        f.lastStream().ev.refused(); // the second stream is refused: the phone, once, no loop
        assertEquals("[find, open w, chatgpt a, open w, tts a, stopProducers, phone NOTICE]", f.log.toString());
        assertEquals(2, f.streams.size());
    }

    @Test
    public void ttsDoneClosesTheStream() {
        q.speak("a", false);
        f.lastFind().accept("w");
        assertFalse(f.lastStream().closed);
        f.lastDone().run();
        assertTrue(f.lastStream().closed);
    }

    @Test
    public void theCapEndsAReadingAndLetsTheNextOneStart() {
        q.speak("a", false);
        q.speak("b", false);
        f.lastFind().accept("w");
        FakeStream s = f.lastStream();
        f.timers.get(0).run();
        assertTrue(s.cancelled);
        assertEquals("[find, open w, tts a, stopProducers, find]", f.log.toString()); // and b started
        assertEquals(2, f.finds.size());
        f.timers.get(0).run(); // the cap of a again, after it ended: nothing
        assertEquals(2, f.finds.size());
        assertTrue(q.active());
        s.ev.played(); // and a's late event does nothing
        assertEquals(2, f.finds.size());
    }

    @Test
    public void theCapAlsoCutsAReadingOnThePhone() {
        q.speak("a", false);
        f.lastFind().accept(null);
        f.timers.get(0).run();
        assertEquals("stopProducers", f.log.get(f.log.size() - 1));
        f.lastDone().run(); // the notice's late done does nothing
        assertEquals(1, f.ttsDone.size());
        assertFalse(q.active());
    }

    @Test
    public void stopDuringFindIgnoresTheLateNode() {
        q.speak("a", false);
        q.stop();
        assertFalse(q.active());
        f.lastFind().accept("w");
        assertEquals("[find, stopProducers]", f.log.toString()); // nothing opened
    }

    @Test
    public void stopDuringATtsCancelsAndIgnoresItsLateDone() {
        q.speak("a", false);
        f.lastFind().accept("w");
        FakeStream s = f.lastStream();
        q.stop();
        assertTrue(s.cancelled);
        assertEquals("stopProducers", f.log.get(f.log.size() - 1));
        f.lastDone().run();
        s.ev.refused();
        assertFalse(s.closed);
        assertEquals("[find, open w, tts a, stopProducers]", f.log.toString());
        assertFalse(q.active());
    }

    @Test
    public void stopThenANewTextStartsFreshAndOldCallbacksDoNothing() {
        q.speak("a", false);
        Consumer<String> oldFind = f.lastFind();
        q.stop();
        q.speak("b", false);
        assertEquals(2, f.finds.size());
        oldFind.accept("w"); // a's late node
        assertEquals("[find, stopProducers, find]", f.log.toString());
        f.timers.get(0).run(); // a's cap
        assertTrue(q.active());
        f.lastFind().accept("w");
        FakeStream s = f.lastStream();
        Runnable oldDone = f.lastDone();
        q.stop();
        q.speak("c", false);
        oldDone.run();
        s.ev.played();
        assertFalse(s.closed);
        assertEquals(3, f.finds.size()); // c's find, nothing else started
    }

    @Test
    public void activeFromSpeakUntilTheLastTextSettles() {
        assertFalse(q.active());
        q.speak("a", false);
        assertTrue(q.active());
        f.lastFind().accept("w");
        f.lastStream().ev.played();
        assertFalse(q.active());
    }

    // ---- 016: quiet readings (Watch not picked: Auto's step)

    @Test
    public void quietNoWatchReadsOnThePhoneWithNoNotice() {
        q.speak("a", false, true);
        q.speak("b", false, true);
        f.lastFind().accept(null);
        assertEquals("[find, phone a]", f.log.toString());
        assertEquals(1, f.finds.size()); // b's find waits for a's done
        f.lastDone().run();
        assertEquals("find", f.log.get(f.log.size() - 1));
    }

    @Test
    public void quietChatgptFallbackEndsAtOnce() {
        q.speak("a", true, true);
        q.speak("b", true, true);
        f.lastFind().accept(null);
        assertEquals("[find, here a, find]", f.log.toString());
    }

    @Test
    public void quietRefusedGoesToThePhoneQuietly() {
        q.speak("a", false, true);
        f.lastFind().accept("w");
        f.lastStream().ev.refused();
        assertEquals("[find, open w, tts a, stopProducers, phone a]", f.log.toString());
    }

    @Test
    public void quietWithAWatchPlaysOnIt() {
        q.speak("a", false, true);
        f.lastFind().accept("w");
        assertEquals("[find, open w, tts a]", f.log.toString());
    }

    @Test
    public void aQuietFallbackDoesNotUseUpTheNotice() {
        q.speak("a", false, true);
        f.lastFind().accept(null);
        f.lastDone().run();
        q.speak("b", false); // picked Watch, no node
        f.lastFind().accept(null);
        assertEquals("phone NOTICE", f.log.get(f.log.size() - 1));
    }

    @Test
    public void theRouteIsDecidedWhenTheReadingStarts() {
        q.speak("a", false, true);
        q.speak("b", false, true);
        f.lastFind().accept("w");
        f.lastDone().run();
        f.watchWins = false; // the buds came on while a played
        f.lastStream().ev.played();
        assertEquals("[find, open w, tts a, phone b]", f.log.toString()); // no find for b
    }

    @Test
    public void theRouteIsDecidedAgainWhenTheFindReturns() {
        q.speak("a", false, true);
        f.watchWins = false;
        f.lastFind().accept("w");
        assertEquals("[find, phone a]", f.log.toString());
    }

    @Test
    public void aQuietReadingWaitsWhileThePhoneSpeaks() {
        f.watchWins = false; // the buds are in
        q.speak("a", true, true);
        assertEquals("[here a]", f.log.toString());
        f.phoneBusy = true; // a's voice is still going
        f.watchWins = true; // the buds left
        q.speak("b", true, true);
        assertEquals("[here a]", f.log.toString());
        f.runWait();
        assertEquals("[here a]", f.log.toString());
        f.phoneBusy = false;
        f.runWait();
        assertEquals("[here a, find]", f.log.toString());
        f.lastFind().accept("w");
        assertEquals("[here a, find, open w, chatgpt b]", f.log.toString());
    }

    @Test
    public void aQuietReadingWaitingForThePhoneFollowsARouteThatChangesDuringTheWait() {
        f.phoneBusy = true;
        f.watchWins = false;
        q.speak("b", true, true);
        f.watchWins = true;
        f.phoneBusy = false;
        f.runWait();
        assertEquals("[find]", f.log.toString());
        f.lastFind().accept("w");
        assertEquals("[find, open w, chatgpt b]", f.log.toString());
    }

    @Test
    public void aQuietReadingThatStaysWithThePhoneReadsThereAfterTheWait() {
        f.phoneBusy = true;
        f.watchWins = false;
        q.speak("b", true, true);
        f.phoneBusy = false;
        f.runWait();
        assertEquals("[here b]", f.log.toString());
    }

    /** 047: the phone is "busy" while the glasses become the active headset; short readings wait, in order. */
    @Test
    public void quietReadingsWaitForTheGlassesInOrder() {
        f.watchWins = false;
        f.phoneBusy = true;
        q.speak("a", false, true);
        q.speak("b", false, true);
        f.runWait();
        assertEquals("[]", f.log.toString());
        f.phoneBusy = false;
        f.runWait();
        assertEquals("[phone a]", f.log.toString());
        f.phoneBusy = true; // the glasses were lost meanwhile: b waits again
        f.lastDone().run();
        assertEquals("[phone a]", f.log.toString());
        f.phoneBusy = false;
        f.runWait();
        assertEquals("[phone a, phone b]", f.log.toString());
    }

    @Test
    public void stopDuringTheGlassesWaitDropsTheReading() {
        f.watchWins = false;
        f.phoneBusy = true;
        q.speak("a", false, true);
        q.stop();
        f.phoneBusy = false;
        f.runWait();
        assertEquals("[stopProducers]", f.log.toString());
    }

    @Test
    public void aWatchThatWinsWhileWaitingButNotAfterIsOnePlaybackWithNoFind() {
        f.phoneBusy = true;
        f.watchWins = true;
        q.speak("a", false, true);
        f.watchWins = false; // the glasses are the active headset now
        f.phoneBusy = false;
        f.runWait();
        assertEquals("[phone a]", f.log.toString());
    }

    /** 047: a saved "watch" without a link is Auto's fallback: quiet, so no watch lookup (the F-Droid build has no link). */
    @Test
    public void aStaleWatchKeyWithNoLinkIsQuiet() {
        assertTrue(WatchVoice.quiet(false, "watch"));
        assertTrue(WatchVoice.quiet(false, ""));
        assertTrue(WatchVoice.quiet(true, ""));
        assertFalse(WatchVoice.quiet(true, "watch"));
        f.watchWins = false; // target() is "" with no link
        f.phoneBusy = true;
        q.speak("a", false, WatchVoice.quiet(false, "watch"));
        f.phoneBusy = false;
        f.runWait();
        assertEquals("[phone a]", f.log.toString());
        assertEquals(0, f.finds.size());
    }

    @Test
    public void thePhoneGettingBusyDuringTheFindWaitsAndAsksAgain() {
        q.speak("a", false, true);
        f.phoneBusy = true;
        f.lastFind().accept("w");
        assertEquals("[find]", f.log.toString());
        f.phoneBusy = false;
        f.runWait();
        assertEquals("[find, find]", f.log.toString());
        f.lastFind().accept("w");
        assertEquals("[find, find, open w, tts a]", f.log.toString());
    }

    @Test
    public void aPickedWatchIgnoresAPhoneThatIsBusy() {
        f.phoneBusy = true;
        q.speak("a", false);
        assertEquals("[find]", f.log.toString());
    }

    /** 038: ElevenLabs stays ElevenLabs when the reading goes to the phone (no watch: speaker or headset). */
    @Test
    public void aVoiceWithItsOwnPlayerIsUsedOnThePhone() {
        f.watchWins = false;
        q.speak("a", false, true, true);
        assertEquals("[here a]", f.log.toString());
        f.watchWins = true; // Auto would use a watch, but none answers
        q.speak("b", false, true, true);
        f.lastFind().accept(null);
        assertEquals("[here a, find, here b]", f.log.toString());
    }

    @Test
    public void aWatchGetsThePhoneVoiceForElevenLabs() {
        q.speak("a", false, true, true);
        f.lastFind().accept("w");
        assertEquals("[find, open w, tts a]", f.log.toString());
    }

    @Test
    public void thePhoneVoiceIsStillTheDefaultOnThePhone() {
        f.watchWins = false;
        q.speak("a", false, false, true);
        assertEquals("[phone a]", f.log.toString());
    }

    /** 050: glasses replies use the phone's engine; every other reading keeps the picked voice. */
    @Test
    public void onlyAPhoneVoiceReadingDropsThePickedVoice() {
        for (boolean[] s : new boolean[][]{{true, true}, {true, false}, {false, true}, {false, false}}) {
            assertArrayEquals(new boolean[]{false, false}, WatchVoice.voices(true, s[0], s[1]));
            assertArrayEquals(new boolean[]{s[0], s[0] || s[1]}, WatchVoice.voices(false, s[0], s[1]));
        }
    }

    @Test
    public void aGlassesReplyWaitsForACloudReadingThenThePhonesVoiceReadsIt() {
        boolean[] v = WatchVoice.voices(true, true, true); // the selection production uses, cloud voices picked
        f.watchWins = false;
        q.speak("a", true, true);
        assertEquals("[here a]", f.log.toString());
        f.phoneBusy = true;
        q.speak("g", v[0], v[1], true);
        assertEquals("[here a]", f.log.toString());
        f.phoneBusy = false;
        f.runWait();
        assertEquals("[here a, phone g]", f.log.toString());
    }

    @Test
    public void aReplyThatFitsOneRequestIsOnePart() {
        String text = "word ".repeat(700); // 3,500 characters
        assertEquals(Collections.singletonList(text), WatchVoice.chunks(text, 4000));
    }

    @Test
    public void aLongReplyIsReadInOrderedPartsCutBetweenWords() {
        String text = "word and more ".repeat(643); // 9,002 characters
        List<String> parts = WatchVoice.chunks(text, 4000);
        assertEquals(text, String.join("", parts));
        for (String p : parts) {
            assertTrue(p.length() <= 4000);
            assertTrue(p.endsWith(" ")); // no word is cut
        }
        f.watchWins = false;
        for (String p : parts) q.speak(p, false, false, true);
        for (int i = 0; i < parts.size(); i++) {
            assertEquals(i + 1, f.log.size()); // the next one only after this one is done
            assertEquals("phone " + parts.get(i), f.log.get(i));
            f.lastDone().run();
        }
        assertFalse(q.active());
    }

    @Test
    public void aLongWordIsCutButNeverInsideASurrogatePair() {
        String text = "x".repeat(3999) + "\uD83D\uDE00"; // the pair sits at 3999 and 4000
        assertEquals(4001, text.length());
        List<String> parts = WatchVoice.chunks(text, 4000);
        assertEquals(text, String.join("", parts));
        for (String p : parts) {
            assertTrue(p.length() <= 4000);
            assertFalse(Character.isHighSurrogate(p.charAt(p.length() - 1)));
        }
    }

    @Test
    public void onlyTheAudibleRetryGetsTheTagAfterAWatchRefusal() {
        Glasses.Reading tag = new Glasses.Reading(null, "reply");
        q.speak("reply", false, false, false, tag, 0);
        f.lastFind().accept("w");
        f.lastStream().ev.refused();
        f.lastDone().run();
        assertEquals("[find, open w, tts reply, stopProducers, phone NOTICE, phone reply]", f.log.toString());
        assertEquals(java.util.Arrays.asList(null, null, tag), f.tags);
        f.lastDone().run();
        f.watchWins = false;
        q.speak("cloud", true, true, true, new Glasses.Reading(null, "cloud"), 0);
        assertEquals("here cloud", f.log.get(f.log.size() - 1));
        assertEquals(3, f.tags.size());
    }

    @Test
    public void forcedChunksHaveExactUtf16BasesAndOrdinaryReadsAreUnsplit() {
        String text = "a".repeat(3999) + "😀" + " foo ".repeat(1500);
        Glasses.Reading tag = new Glasses.Reading(null, text);
        f.watchWins = false;
        WatchVoice.enqueue(q, text, true, WatchVoice.voices(true, true, true), 4000, tag);
        int base = 0;
        for (String part : WatchVoice.chunks(text, 4000)) {
            int i = f.tags.size() - 1;
            assertEquals(base, f.bases.get(i).intValue());
            assertEquals(tag, f.tags.get(i));
            assertEquals("phone " + part, f.log.get(i));
            base += part.length();
            f.lastDone().run();
        }
        assertEquals(text.length(), base);
        assertFalse(q.active());
        WatchVoice.enqueue(q, text, true, WatchVoice.voices(false, false, false), 0, tag);
        assertEquals("phone " + text, f.log.get(f.log.size() - 1));
        assertEquals(0, f.bases.get(f.bases.size() - 1).intValue());
        f.lastDone().run();
        assertFalse(q.active());
    }

    @Test
    public void watchdogAndStopAbandonTheReadingEvenBetweenChunks() {
        for (boolean stop : new boolean[]{false, true}) {
            Glasses.Reading tag = new Glasses.Reading(null, "part two");
            f.watchWins = false;
            q.speak("part ", false, false, true, tag, 0);
            Runnable late = f.lastDone();
            if (stop) q.stop();
            else f.runWait();
            assertEquals(stop ? "stopped" : "timeout", tag.reason);
            late.run();
            assertFalse(q.active());
        }
    }
}
