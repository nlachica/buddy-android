package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** 038: both ways of speaking drop a warm engine that is no longer the picked one. */
public class SpeechEngineTest {
    @Test
    public void aChangedOrClearedPinMakesTheWarmEngineStale() {
        assertFalse(Voice.engineStale("system.tts", "system.tts"));
        assertFalse(Voice.engineStale(null, null)); // the phone's default can't be read
        assertTrue(Voice.engineStale("system.tts", "picked.tts")); // another one picked
        assertTrue(Voice.engineStale("picked.tts", "system.tts")); // the pin cleared
    }

    // review F19: a pinned engine that doesn't start keeps the routed reply for the default one. (The restart itself
    // is a TextToSpeech, which JVM tests don't have: only what becomes of the waiting reading is checked here.)

    @Test
    public void aPinnedFailureKeepsTheReadingAndTheDefaultsFailureEndsItOnce() {
        int[] done = {0};
        Voice.Req r = new Voice.Req("hi", null, () -> done[0]++, null, 0);
        Voice.routedPending = r;
        assertTrue(Voice.retryOnDefault(true, Runnable::run));
        assertSame(r, Voice.routedPending); // the default engine's start takes it from here
        assertEquals(0, done[0]);
        assertFalse(Voice.retryOnDefault(false, Runnable::run));
        assertNull(Voice.routedPending);
        assertFalse(Voice.retryOnDefault(false, Runnable::run));
        assertEquals(1, done[0]);
    }

    private static final String TEXT = "1\n2\n3\n4\n5\n6\n7\n8\n9\n10\n11\n12\n13\n14\n15\nsecret";
    private static final int ROW_8 = TEXT.indexOf("8"), ROW_15 = TEXT.indexOf("15");

    @Test
    public void delayedCompletionUsesReceiptTimeEvenWithoutUsableRanges() throws Exception {
        for (boolean invalid : new boolean[]{false, true}) {
            GlassesTest.Display d = new GlassesTest.Display();
            Glasses.Reading tag = d.narrate(TEXT);
            Glasses.logger = line -> {};
            String first = d.drawn();
            List<Runnable> main = new ArrayList<>();
            int[] done = {0};
            String id = Voice.register(new Voice.Req(TEXT, null, () -> done[0]++, tag, 0), "engine", d.ph);
            d.ph.time += 90_000;
            if (invalid) Voice.range(id, 0, TEXT.length() + 1, Runnable::run);
            Voice.end(id, null, main::add);
            d.ph.time += 12_000;
            Voice.end(id, null, main::add);
            Voice.range(id, ROW_8, ROW_8 + 1, main::add);
            assertEquals(18_000, d.view().expiresIn);
            assertEquals(0, done[0]);
            if (invalid) {
                d.ph.time += 18_000;
                assertEquals("ignored", d.click(first));
                assertEquals("idle", d.view().state);
            } else {
                assertEquals("page", d.click(first));
                assertEquals(30_000, d.view().expiresIn);
            }
            main.forEach(Runnable::run);
            assertEquals(1, done[0]);
            assertEquals(invalid ? -1 : 30_000, d.view().expiresIn);
            assertEquals(invalid ? "idle" : "reply", d.view().state);
        }
    }

    @Test
    public void firstClaimWinsBetweenFinalReceiptAndDropWithoutAdvancingAStaleQueue() throws Exception {
        for (boolean receiptFirst : new boolean[]{true, false}) {
            GlassesTest.Display d = new GlassesTest.Display();
            Glasses.Reading tag = d.narrate(TEXT);
            List<String> log = new ArrayList<>();
            Glasses.logger = log::add;
            List<Runnable> main = new ArrayList<>();
            String id = Voice.register(new Voice.Req(TEXT, null, () -> {
                throw new AssertionError("advanced after drop");
            }, tag, 0), "engine", d.ph);
            d.ph.time += 90_000;
            if (receiptFirst) Voice.end(id, null, main::add);
            Voice.dropRouted();
            d.ph.time += 12_000;
            Voice.end(id, null, main::add);
            main.forEach(Runnable::run);
            assertEquals(receiptFirst ? "reply" : "idle", d.view().state);
            assertEquals(receiptFirst ? 18_000 : -1, d.view().expiresIn);
            assertEquals("[timing outcome=" + (receiptFirst ? "phone clock=30s" : "dropped clock=60s")
                    + ", reading engine=engine ranges=false outcome=dropped]", log.toString());
        }
    }

    @Test
    public void pendingPostCannotExtendACoveredOrAlreadyExpiredAnswer() throws Exception {
        for (boolean card : new boolean[]{true, false}) {
            GlassesTest.Display d = new GlassesTest.Display();
            Glasses.Reading tag = d.narrate(TEXT);
            Glasses.logger = line -> {};
            List<Runnable> main = new ArrayList<>();
            String id = Voice.register(new Voice.Req(TEXT, null, () -> {}, tag, 0), "engine", d.ph);
            Voice.end(id, null, main::add);
            d.ph.time += 10_000;
            if (card) d.settle(true);
            d.ph.time += 50_000;
            if (card) d.settle(false);
            else d.add("new", "new");
            main.forEach(Runnable::run);
            assertEquals(card ? 20_000 : 60_000, d.view().expiresIn);
            assertEquals(card ? 0 : 1, Glasses.shown.earliest);
        }
    }

    @Test
    public void onlyAFinalFailureReleasesTheHoldIncludingFailedEngineStartup() throws Exception {
        for (String failure : new String[]{"engine failed", "error", "rejected", "stopped", "dropped"}) {
            GlassesTest.Display d = new GlassesTest.Display();
            Glasses.Reading tag = d.narrate(TEXT);
            Glasses.logger = line -> {};
            int[] advances = {0};
            for (int base : new int[]{0, ROW_8}) {
                String part = base == 0 ? TEXT.substring(0, ROW_8) : TEXT.substring(ROW_8);
                Voice.Req r = new Voice.Req(part, null, () -> advances[0]++, tag, base);
                d.ph.time += 70_000;
                if ("engine failed".equals(failure)) {
                    Voice.routedPending = r;
                    Voice.retryOnDefault(false, Runnable::run);
                } else {
                    String id = Voice.register(r, "engine", d.ph);
                    if ("dropped".equals(failure)) Voice.dropRouted();
                    else Voice.end(id, failure, Runnable::run);
                    Voice.end(id, null, Runnable::run);
                }
                assertEquals(base == 0 ? "reply" : "idle", d.view().state);
            }
            assertEquals("dropped".equals(failure) ? 0 : 2, advances[0]);
        }
    }

    @Test
    public void onlyLiveValidAudibleRangesMovePagesAcrossPartsAndLogOnce() throws Exception {
        GlassesTest.Display d = new GlassesTest.Display();
        Glasses.Reading tag = d.add(TEXT, TEXT);
        List<String> log = new ArrayList<>();
        Glasses.logger = log::add;
        int[] done = {0};
        Runnable next = () -> done[0]++;
        Voice.Req one = new Voice.Req(TEXT.substring(0, ROW_15), null, next, tag, 0);
        Voice.routedPending = one;
        Voice.retryOnDefault(true, Runnable::run);
        assertSame(one, Voice.routedPending);
        Voice.routedPending = null;
        String id = Voice.register(one, "example.tts", d.ph);
        d.drawn();
        Voice.range("buddy-1", ROW_8, ROW_8 + 2, Runnable::run);
        Voice.range(id, -1, 1, Runnable::run);
        Voice.range(id, ROW_8, ROW_8, Runnable::run);
        Voice.range(id, ROW_8 + 2, ROW_8, Runnable::run);
        Voice.range(id, ROW_8, ROW_15 + 1, Runnable::run);
        assertEquals(-1, tag.last);
        Voice.range(id, ROW_8 - 2, ROW_8 + 2, Runnable::run);
        assertEquals(0, Glasses.shown.page);
        Voice.range(id, ROW_8, ROW_8 + 1, Runnable::run);
        Voice.range(id, ROW_8, ROW_8 + 1, Runnable::run);
        Voice.range(id, 0, 1, Runnable::run);
        assertEquals(ROW_8, tag.last);
        assertEquals(1, Glasses.shown.page);
        Voice.end(id, null, Runnable::run);
        Voice.end(id, "error", Runnable::run);
        assertEquals(1, done[0]);
        assertTrue(log.isEmpty());
        d.drawn();
        String two = Voice.register(new Voice.Req(TEXT.substring(ROW_15), null, next, tag, ROW_15), "example.tts", d.ph);
        Voice.range(id, ROW_8 + 2, ROW_8 + 3, Runnable::run);
        assertEquals(ROW_8, tag.last);
        Voice.range(two, 0, 1, Runnable::run);
        assertEquals(ROW_15, tag.last);
        assertEquals(2, Glasses.shown.page);
        Voice.end(two, null, Runnable::run);
        assertEquals(2, done[0]);
        assertEquals("[timing outcome=phone clock=30s, reading engine=example.tts ranges=true outcome=followed]", log.toString());
    }

    @Test
    public void stopErrorDropAndRejectionInvalidateEvenPostedProgress() throws Exception {
        for (String failure : new String[]{"stopped", "error", "dropped", "rejected"}) {
            GlassesTest.Display d = new GlassesTest.Display();
            Glasses.Reading tag = d.add(TEXT, TEXT);
            List<String> log = new ArrayList<>();
            Glasses.logger = log::add;
            d.drawn();
            List<Runnable> main = new ArrayList<>();
            int[] done = {0};
            Voice.Req r = new Voice.Req(TEXT, null, () -> done[0]++, tag, 0);
            String id = Voice.register(r, null, d.ph);
            Voice.range(id, ROW_8, ROW_8 + 1, main::add);
            if ("dropped".equals(failure)) Voice.dropRouted();
            else Voice.end(id, failure, main::add);
            Voice.end(id, null, main::add);
            Voice.range(id, ROW_8 + 2, ROW_8 + 3, main::add);
            main.forEach(Runnable::run);
            assertEquals(0, Glasses.shown.page);
            assertEquals("dropped".equals(failure) ? 0 : 1, done[0]);
            assertEquals("[timing outcome=" + failure + " clock=60s, reading engine=unknown ranges=true outcome="
                    + failure + "]", log.toString());
            assertEquals("page", d.click(d.drawn()));
        }
    }

    @Test
    public void aSilentOrUnusablePartCannotBeSkippedByLaterProgress() throws Exception {
        for (boolean invalid : new boolean[]{false, true}) {
            GlassesTest.Display d = new GlassesTest.Display();
            Glasses.Reading tag = d.add(TEXT, TEXT);
            List<String> log = new ArrayList<>();
            Glasses.logger = log::add;
            d.drawn();
            Voice.Req first = new Voice.Req(TEXT.substring(0, ROW_8), null, () -> {}, tag, 0);
            String id = Voice.register(first, "engine", d.ph);
            if (invalid) Voice.range(id, 0, 100, Runnable::run);
            Voice.end(id, null, Runnable::run);
            String later = Voice.register(new Voice.Req(TEXT.substring(ROW_8), null, () -> {}, tag, ROW_8), "engine", d.ph);
            Voice.range(later, 0, 2, Runnable::run);
            Voice.end(later, null, Runnable::run);
            assertEquals(0, Glasses.shown.page);
            assertEquals("[timing outcome=phone clock=30s, reading engine=engine ranges=true outcome="
                    + (invalid ? "unusable ranges" : "no ranges") + "]", log.toString());
        }
    }

    @Test
    public void noRangesOnTheWholeReadingIsReportedWithoutAnyText() throws Exception {
        GlassesTest.Display d = new GlassesTest.Display();
        Glasses.Reading tag = d.add(TEXT, TEXT);
        List<String> log = new ArrayList<>();
        Glasses.logger = log::add;
        String id = Voice.register(new Voice.Req(TEXT, null, () -> {}, tag, 0), "engine", d.ph);
        Voice.end(id, null, Runnable::run);
        assertEquals("[timing outcome=phone clock=30s, reading engine=engine ranges=false outcome=no ranges]", log.toString());
        assertEquals(0, Glasses.shown.page);
        assertEquals("page", d.click(d.drawn()));
    }

    @Test
    public void aRealChunkCutKeepsTheExactBoundaryBeyondTheOpenClawLimit() throws Exception {
        GlassesTest.Display d = new GlassesTest.Display();
        String rows = TEXT.substring(0, ROW_8 - 1);
        String text = rows + " ".repeat(3999 - rows.length()) + "\n😀8\n9";
        Glasses.Reading tag = d.add(text, text);
        List<String> log = new ArrayList<>();
        Glasses.logger = log::add;
        d.drawn();
        List<String> parts = WatchVoice.chunks(text, 4000);
        assertEquals(2, parts.size());
        int base = parts.get(0).length();
        assertEquals(4000, base);
        String id = Voice.register(new Voice.Req(parts.get(0), null, () -> {}, tag, 0), "engine", d.ph);
        Voice.range(id, rows.length() - 1, rows.length(), Runnable::run);
        Voice.end(id, null, Runnable::run);
        assertTrue(log.isEmpty());
        id = Voice.register(new Voice.Req(parts.get(1), null, () -> {}, tag, base), "engine", d.ph);
        Voice.range(id, 0, 2, Runnable::run);
        assertEquals(0, Glasses.shown.page);
        Voice.range(id, 2, 3, Runnable::run);
        assertEquals(1, Glasses.shown.page);
        Voice.end(id, null, Runnable::run);
        assertEquals("[timing outcome=phone clock=30s, reading engine=engine ranges=true outcome=followed]", log.toString());
    }

    @Test
    public void directAndUntaggedRequestsAndDroppedStartupHaveNoPlaybackAuthority() throws Exception {
        GlassesTest.Display d = new GlassesTest.Display();
        Glasses.Reading tag = d.add(TEXT, TEXT);
        d.drawn();
        String notice = Voice.register(new Voice.Req(TEXT, null, () -> {}, null, 0), "engine", null);
        Voice.range(notice, ROW_8, ROW_8 + 1, Runnable::run);
        Voice.range("buddy-123", ROW_8, ROW_8 + 1, Runnable::run);
        Voice.end("buddy-123", null, Runnable::run);
        Voice.end(notice, null, Runnable::run);
        assertEquals(60_000, d.view().expiresIn);
        Glasses.logger = line -> {};
        Voice.Req waiting = new Voice.Req(TEXT, null, () -> {}, tag, 0);
        Voice.routedPending = waiting;
        Voice.dropRouted();
        assertNull(Voice.register(waiting, "engine", d.ph));
        assertEquals(0, Glasses.shown.page);
        assertEquals(-1, tag.last);
    }
}
