package app.buddy.assistant;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.media.AudioDeviceInfo;
import android.media.AudioManager;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.function.IntPredicate;

public class AudioRouteTest {
    private static final int SPEAKER = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, SCO = AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            A2DP = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP;

    @Test
    public void headsetTypes() {
        for (int t : new int[]{AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET, A2DP, AudioDeviceInfo.TYPE_HEARING_AID, 26, 27}) {
            assertTrue("type " + t, AudioRoute.headset(t));
        }
        for (int t : new int[]{SCO, SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, 24 /* SPEAKER_SAFE */,
                AudioDeviceInfo.TYPE_TELEPHONY, AudioDeviceInfo.TYPE_REMOTE_SUBMIX}) {
            assertFalse("type " + t, AudioRoute.headset(t));
        }
    }

    @Test
    public void headsetIn() {
        assertEquals(AudioRoute.NONE, AudioRoute.headsetIn(new int[]{SPEAKER}, new int[]{SPEAKER, SCO, A2DP}));
        assertEquals(0, AudioRoute.headsetIn(new int[]{A2DP}, new int[]{A2DP, A2DP}));
        assertEquals(1, AudioRoute.headsetIn(new int[]{SPEAKER, A2DP}, new int[]{SPEAKER}));
        assertEquals(AudioRoute.NONE, AudioRoute.headsetIn(null, new int[]{SPEAKER, SCO}));
        assertEquals(AudioRoute.UNNAMED, AudioRoute.headsetIn(new int[0], new int[]{SPEAKER, A2DP}));
        assertEquals(AudioRoute.UNNAMED, AudioRoute.headsetIn(null, new int[]{A2DP}));
    }

    @Test
    public void autoOrder() {
        assertEquals("", AudioRoute.pick("", false, true, true));       // headset beats watch
        assertEquals("watch", AudioRoute.pick("", false, false, true));  // no headset: watch
        assertEquals("", AudioRoute.pick("", false, false, false));      // speaker, or F-Droid
    }

    @Test
    public void pickedDevice() {
        String ls2 = "7:LS2 FreeCom";
        assertEquals("", AudioRoute.pick(ls2, false, true, true));        // away: Android's headset
        assertEquals("watch", AudioRoute.pick(ls2, false, false, true));  // away, no headset: watch
        assertEquals(ls2, AudioRoute.pick(ls2, true, true, true));        // here beats a headset
        assertEquals("watch", AudioRoute.pick("watch", true, true, true));
        assertEquals("", AudioRoute.pick("watch", false, false, false));  // stale "watch", build without the link
    }

    @Test
    public void settingsReadSurvivesAPickThatVanishedBetweenQueries() {
        String[][] gone = {{"", "Auto"}};
        String[][] here = {{"", "Auto"}, {"7:FreeCom", "FreeCom"}};
        assertEquals("FreeCom", SettingsTool.audioNow("7:FreeCom", "7:FreeCom", here, "speaker"));
        assertEquals("auto \u2192 speaker (FreeCom isn't connected)", SettingsTool.audioNow("7:FreeCom", "7:FreeCom", gone, "speaker"));
        assertEquals("auto \u2192 speaker", SettingsTool.audioNow("", "", gone, "speaker"));
    }

    private static final int EARPIECE = AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, WIRED = AudioDeviceInfo.TYPE_WIRED_HEADSET;

    private static int live(int[] comm, String[] cn, int[] out, String[] on, String... refused) {
        return AudioRoute.liveDevice("", comm, cn, out, on, new HashSet<>(java.util.Arrays.asList(refused)));
    }

    @Test
    public void liveDevice() {
        int[] comm = {EARPIECE, SPEAKER, SCO, SCO};
        String[] cn = {"Earpiece", "Speaker", "Watch4", "Buds2"};
        // the watch's SCO alone isn't a headset
        assertEquals(1, live(new int[]{EARPIECE, SPEAKER, SCO}, new String[]{"Earpiece", "Speaker", "Watch4"},
                new int[]{SPEAKER}, new String[]{"Speaker"}));
        // buds: a SCO named like a connected media headset
        int[] out = {SPEAKER, A2DP};
        String[] on = {"Speaker", "Buds2"};
        assertEquals(3, live(comm, cn, out, on));
        assertEquals(1, live(comm, cn, out, on, SCO + ":Buds2"));
        // no call profile: no buds SCO in comm
        assertEquals(1, live(new int[]{EARPIECE, SPEAKER}, new String[]{"Earpiece", "Speaker"}, new int[]{A2DP}, new String[]{"Buds2"}));
        assertEquals(2, live(new int[]{EARPIECE, SPEAKER, WIRED}, new String[]{"Earpiece", "Speaker", "Headset"},
                new int[]{SPEAKER, WIRED}, new String[]{"Speaker", "Headset"}));
        // the earpiece is never chosen
        assertEquals(AudioRoute.NONE, live(new int[]{EARPIECE}, new String[]{"Earpiece"}, new int[]{SPEAKER}, new String[]{"Speaker"}));
    }

    private static final String LS2 = "7:LS2 Freecom";

    @Test
    public void aSavedDeviceThatIsConnectedIsChosenFirst() {
        Set<String> none = new HashSet<>();
        int[] out = {SPEAKER};
        String[] on = {"Speaker"};
        // the watch-like SCO has no media output: only the pick makes it a device
        int[] comm = {EARPIECE, SPEAKER, SCO};
        String[] cn = {"Earpiece", "Speaker", "LS2 Freecom"};
        assertEquals(2, AudioRoute.liveDevice(LS2, comm, cn, out, on, none));
        assertEquals(1, AudioRoute.liveDevice("", comm, cn, out, on, none));
        // away: the speaker, or a headset's call device
        assertEquals(1, AudioRoute.liveDevice(LS2, new int[]{EARPIECE, SPEAKER}, new String[]{"Earpiece", "Speaker"}, out, on, none));
        assertEquals(2, AudioRoute.liveDevice(LS2, new int[]{EARPIECE, SPEAKER, WIRED}, new String[]{"Earpiece", "Speaker", "Headset"},
                new int[]{SPEAKER, WIRED}, new String[]{"Speaker", "Headset"}, none));
        // the pick beats a headset; a pick the speaker is the speaker
        int[] comm2 = {EARPIECE, SPEAKER, SCO, SCO};
        String[] cn2 = {"Earpiece", "Speaker", "Buds2", "LS2 Freecom"};
        int[] out2 = {SPEAKER, A2DP};
        String[] on2 = {"Speaker", "Buds2"};
        assertEquals(3, AudioRoute.liveDevice(LS2, comm2, cn2, out2, on2, none));
        assertEquals(1, AudioRoute.liveDevice("2:Speaker", comm2, cn2, out2, on2, none));
        // a refused pick falls to the headset, then the speaker
        assertEquals(2, AudioRoute.liveDevice(LS2, comm2, cn2, out2, on2, new HashSet<>(java.util.Arrays.asList(LS2))));
        // the earpiece is never chosen, even when it is the pick
        assertEquals(1, AudioRoute.liveDevice("1:Earpiece", new int[]{EARPIECE, SPEAKER}, new String[]{"Earpiece", "Speaker"}, out, on, none));
        assertEquals(AudioRoute.NONE, AudioRoute.liveDevice("1:Earpiece", new int[]{EARPIECE}, new String[]{"Earpiece"}, out, on, none));
    }

    @Test
    public void aPickThatRefusesIsTriedOnceThenAPickThatLeavesIsTriedAgainWhenBack() {
        int[] comm = {EARPIECE, SPEAKER, SCO};
        String[] cn = {"Earpiece", "Speaker", "LS2 Freecom"};
        int[] out = {SPEAKER};
        String[] on = {"Speaker"};
        java.util.List<Integer> calls = new java.util.ArrayList<>();
        Set<String> refused = new HashSet<>();
        // refusal: LS2, then the speaker; the earpiece's index (0) never
        assertEquals(1, AudioRoute.liveAttempt(LS2, comm, cn, out, on, refused, j -> {
            calls.add(j);
            return j == 1;
        }));
        assertEquals(java.util.Arrays.asList(2, 1), calls);
        assertTrue(refused.contains(LS2));
        calls.clear();
        // still listed: LS2 isn't offered to apply again
        assertEquals(1, AudioRoute.liveAttempt(LS2, comm, cn, out, on, refused, j -> {
            calls.add(j);
            return true;
        }));
        assertEquals(java.util.Arrays.asList(1), calls);
        // it leaves (a slip refused it as it went), and the refusal goes with it; back, it is tried again
        refused.clear();
        refused.add(LS2);
        assertEquals(1, AudioRoute.liveAttempt(LS2, new int[]{EARPIECE, SPEAKER}, new String[]{"Earpiece", "Speaker"}, out, on, refused, j -> true));
        assertTrue(refused.isEmpty());
        assertEquals(2, AudioRoute.liveAttempt(LS2, comm, cn, out, on, refused, j -> true));
    }

    @Test
    public void liveRule() {
        assertTrue(AudioRoute.liveRule(AudioManager.MODE_NORMAL, true));
        assertTrue(AudioRoute.liveRule(AudioManager.MODE_IN_COMMUNICATION, true));
        assertFalse(AudioRoute.liveRule(AudioManager.MODE_IN_CALL, true));
        assertFalse(AudioRoute.liveRule(AudioManager.MODE_RINGTONE, true));
        assertFalse(AudioRoute.liveRule(AudioManager.MODE_IN_COMMUNICATION, false));
    }

    @Test
    public void liveAttempt() {
        int[] comm = {EARPIECE, SPEAKER, SCO};
        String[] cn = {"Earpiece", "Speaker", "Buds2"};
        int[] out = {SPEAKER, A2DP};
        String[] on = {"Speaker", "Buds2"};
        java.util.List<Integer> calls = new java.util.ArrayList<>();
        IntPredicate never = j -> {
            calls.add(j);
            return false;
        };
        Set<String> refused = new HashSet<>();
        assertEquals(AudioRoute.NONE, AudioRoute.liveAttempt("", comm, cn, out, on, refused, never));
        assertEquals(java.util.Arrays.asList(2, 1), calls); // the buds, then the speaker
        assertEquals(2, refused.size());
        calls.clear();
        assertEquals(AudioRoute.NONE, AudioRoute.liveAttempt("", comm, cn, out, on, refused, never)); // kept: nothing retried
        assertTrue(calls.isEmpty());
        calls.clear();
        refused.clear();
        assertEquals(AudioRoute.NONE, AudioRoute.liveAttempt("", new int[]{EARPIECE, SPEAKER}, new String[]{"Earpiece", "Speaker"},
                new int[]{SPEAKER}, new String[]{"Speaker"}, refused, never));
        assertEquals(java.util.Arrays.asList(1), calls); // the earpiece's index is never applied
        refused.clear();
        assertEquals(1, AudioRoute.liveAttempt("", comm, cn, out, on, refused, j -> j == 1));
        assertEquals(1, refused.size());
        assertTrue(refused.contains(SCO + ":Buds2"));
    }

    @Test
    public void livePick() {
        // the connected outputs only: a routed {SPEAKER} answer that hides buds in a call isn't an input here
        assertEquals("", AudioRoute.livePick("", false, new int[]{SPEAKER, A2DP}, true));
        assertEquals("watch", AudioRoute.livePick("", false, new int[]{SPEAKER, SCO}, true));
        assertEquals("watch", AudioRoute.livePick("watch", true, new int[]{SPEAKER, A2DP}, true));
        assertEquals("2:Speaker", AudioRoute.livePick("2:Speaker", true, new int[]{SPEAKER}, true));
    }

    @Test
    public void slipped() {
        assertFalse(AudioRoute.slipped("2:Speaker", "1:Earpiece", 1999, 2000));
        assertFalse(AudioRoute.slipped("2:Speaker", "2:Speaker", 5000, 2000));
        assertTrue(AudioRoute.slipped("2:Speaker", "1:Earpiece", 2000, 2000));
        assertTrue(AudioRoute.slipped("2:Speaker", null, 2000, 2000));
        assertFalse(AudioRoute.slipped(null, "1:Earpiece", 5000, 2000));
    }

    @Test
    public void aHeadsetNotSeenYetGetsTimeToConnect() { // round 1 F3
        String ls2 = "7:LS2 Freecom";
        String speaker = "2:Speaker", earpiece = "1:Earpiece";
        assertTrue(AudioRoute.grace(ls2, false, speaker) > 3000);
        assertEquals(2000, AudioRoute.grace(ls2, true, earpiece)); // once seen, a loss is a slip after 2 s
        assertEquals(2000, AudioRoute.grace("2:Speaker", false, earpiece)); // the speaker keeps its 2 s
        // LS2 reports itself after 3 s with the speaker active meanwhile: not a slip
        assertFalse(AudioRoute.slipped(ls2, speaker, 3000, AudioRoute.grace(ls2, false, speaker)));
        assertTrue(AudioRoute.slipped(ls2, earpiece, 3000, AudioRoute.grace(ls2, true, earpiece)));
        // round 2 F2: still connecting at 10 s is not a slip; the full 30 s window with no link is
        assertFalse(AudioRoute.slipped(ls2, "2:Speaker", 10_000, AudioRoute.grace(ls2, false, "2:Speaker")));
        assertFalse(AudioRoute.slipped(ls2, "2:Speaker", 29_999, AudioRoute.grace(ls2, false, "2:Speaker")));
        assertTrue(AudioRoute.slipped(ls2, "2:Speaker", 30_000, AudioRoute.grace(ls2, false, "2:Speaker"))); // a link that never comes
    }

    @Test
    public void aHeadsetPendingWhileTheEarpieceIsReportedFallsBackToTheSpeaker() { // round 3 F1
        String ls2 = "7:LS2 Freecom", earpiece = "1:Earpiece";
        long g = AudioRoute.grace(ls2, false, earpiece);
        assertEquals(5000, g); // 031: not 0, LS2's link took 2.7 s
        assertFalse(AudioRoute.slipped(ls2, earpiece, 4999, g));
        assertTrue(AudioRoute.slipped(ls2, earpiece, 5000, g)); // a link that never comes: the speaker
        assertTrue(AudioRoute.refuseSlip(ls2, false)); // LS2 refused, so liveAttempt takes the speaker
        Set<String> refused = new HashSet<>();
        refused.add(ls2);
        int[] comm = {EARPIECE, SPEAKER, 7};
        String[] cn = {"Earpiece", "SM-G990W", "LS2 Freecom"};
        assertEquals(1, AudioRoute.liveAttempt("7:LS2 Freecom", comm, cn, new int[]{SPEAKER}, new String[]{"SM-G990W"},
                refused, j -> true));
    }

    @Test
    public void aConfirmedHeadsetSurvivesAOnePollLoss() { // 031 round 2 F2
        long from = 0; // the apply
        from = AudioRoute.lossFrom(LS2, LS2, from, 2730);
        assertEquals(2730, from);
        String earpiece = "1:SM-G990W";
        from = AudioRoute.lossFrom(LS2, earpiece, from, 3030);
        assertEquals(2730, from);
        assertFalse(AudioRoute.slipped(LS2, earpiece, 3030 - from, AudioRoute.grace(LS2, true, earpiece)));
        from = AudioRoute.lossFrom(LS2, LS2, from, 3330);
        assertEquals(3330, from);
        assertTrue(AudioRoute.slipped(LS2, earpiece, 5330 - from, AudioRoute.grace(LS2, true, earpiece)));
        assertEquals(0, AudioRoute.lossFrom("2:SM-G990W", "2:SM-G990W", 0, 5000)); // the speaker keeps its apply clock
        assertEquals(7, AudioRoute.lossFrom(null, LS2, 7, 5000));
    }

    @Test
    public void aRefusedHeadsetThatConnectsLateIsTriedAgainNotTheSpeaker() { // 031 orchestrator amendment (the 2.99 fight)
        Set<String> refused = new HashSet<>();
        refused.add(LS2);
        assertFalse(AudioRoute.unrefuse(refused, "1:SM-G990W")); // the earpiece reported: nothing changes
        assertFalse(AudioRoute.unrefuse(refused, null));
        assertTrue(refused.contains(LS2));
        assertTrue(AudioRoute.unrefuse(refused, LS2)); // Android reports LS2 as the device
        assertFalse(AudioRoute.unrefuse(refused, LS2));
        assertTrue(refused.isEmpty());
        java.util.List<Integer> calls = new java.util.ArrayList<>();
        assertEquals(2, AudioRoute.liveAttempt("", new int[]{EARPIECE, SPEAKER, SCO}, new String[]{"SM-G990W", "SM-G990W", "LS2 Freecom"},
                new int[]{SPEAKER, A2DP}, new String[]{"SM-G990W", "LS2 Freecom"}, refused, j -> {
                    calls.add(j);
                    return true;
                }));
        assertEquals(java.util.Arrays.asList(2), calls);
    }

    @Test
    public void theLs2ConnectingWhileTheEarpieceIsReportedIsNotRefused() { // 031: live-ls2.log 0.26 -> 2.99, 7.59 -> 8.44
        String earpiece = "1:SM-G990W";
        // applied; Android reports the earpiece while the SCO connects
        assertFalse(AudioRoute.slipped(LS2, earpiece, 300, AudioRoute.grace(LS2, false, earpiece)));
        assertFalse(AudioRoute.slipped(LS2, earpiece, 2400, AudioRoute.grace(LS2, false, earpiece)));
        // then it reports LS2: seen, holds
        assertFalse(AudioRoute.slipped(LS2, LS2, 2730, AudioRoute.grace(LS2, true, LS2)));
        // page connect: applied again, unseen again; the earpiece is reported 850 ms later, then LS2
        assertFalse(AudioRoute.slipped(LS2, earpiece, 850, AudioRoute.grace(LS2, false, earpiece)));
        assertFalse(AudioRoute.slipped(LS2, LS2, 2000, AudioRoute.grace(LS2, true, LS2)));
        // liveAttempt keeps LS2 and tries nothing else
        java.util.List<Integer> calls = new java.util.ArrayList<>();
        assertEquals(2, AudioRoute.liveAttempt("", new int[]{EARPIECE, SPEAKER, SCO}, new String[]{"SM-G990W", "SM-G990W", "LS2 Freecom"},
                new int[]{SPEAKER, A2DP}, new String[]{"SM-G990W", "LS2 Freecom"}, new HashSet<>(), j -> {
                    calls.add(j);
                    return true;
                }));
        assertEquals(java.util.Arrays.asList(2), calls);
    }

    @Test
    public void aLateHeadsetKeepsTheSpeakerEligibleForTheNextFallback() throws Exception { // code review rounds 1-2 F1/F3: live()'s own hand-back
        String speaker = "2:SM-G990W";
        int[] comm = {EARPIECE, SPEAKER, SCO};
        String[] cn = {"SM-G990W", "SM-G990W", "LS2 Freecom"};
        int[] out = {SPEAKER, A2DP};
        String[] on = {"SM-G990W", "LS2 Freecom"};
        java.lang.reflect.Field fa = AudioRoute.class.getDeclaredField("applied"), fs = AudioRoute.class.getDeclaredField("speakerSlipped"),
                fr = AudioRoute.class.getDeclaredField("liveRefused");
        fa.setAccessible(true);
        fs.setAccessible(true);
        fr.setAccessible(true);
        @SuppressWarnings("unchecked") Set<String> refused = (Set<String>) fr.get(null);
        try {
            // LS2 refused at 5 s, the speaker slipped once (the earpiece still reported), applied again
            refused.add(LS2);
            fa.set(null, speaker);
            fs.setBoolean(null, true);
            AudioRoute.handBack(LS2); // the next report is LS2
            assertNull(fa.get(null));
            assertFalse(fs.getBoolean(null));
            assertTrue(refused.isEmpty());
            assertEquals(2, AudioRoute.liveAttempt("", comm, cn, out, on, refused, j -> true)); // LS2
            // LS2 goes away, Android reports the earpiece: the speaker is tried and the call goes on
            assertEquals(1, AudioRoute.liveAttempt("", new int[]{EARPIECE, SPEAKER}, new String[]{"SM-G990W", "SM-G990W"},
                    new int[]{SPEAKER}, new String[]{"SM-G990W"}, refused, j -> true));
            assertFalse(AudioRoute.refuseSlip(speaker, fs.getBoolean(null))); // and its first slip is still applied again
        } finally {
            refused.clear();
            fa.set(null, null);
            fs.setBoolean(null, false);
        }
    }

    private static final int[] COMM = {EARPIECE, SPEAKER, SCO, SCO}, OUT = {SPEAKER, A2DP};
    private static final String[] COMM_N = {"SM-G990W", "SM-G990W", "LS2 Freecom", "Galaxy Watch4"}, OUT_N = {"SM-G990W", "LS2 Freecom"};

    @Test
    public void autoWhileDictatingUsesTheHeadsetsCallLink() { // 031
        assertEquals(LS2, AudioRoute.want("", true, COMM, COMM_N, OUT, OUT_N));
        assertEquals("", AudioRoute.want("", false, COMM, COMM_N, OUT, OUT_N)); // F2: capture over, transcript awaited
        assertEquals("", AudioRoute.want("watch", true, COMM, COMM_N, OUT, OUT_N));
        assertEquals("2:SM-G990W", AudioRoute.want("2:SM-G990W", true, COMM, COMM_N, OUT, OUT_N));
        assertEquals(LS2, AudioRoute.want(LS2, true, COMM, COMM_N, OUT, OUT_N));
        assertEquals(LS2, AudioRoute.want(LS2, false, COMM, COMM_N, OUT, OUT_N));
        // no media output for LS2: never the watch's SCO, never the earpiece
        assertEquals("", AudioRoute.want("", true, COMM, COMM_N, new int[]{SPEAKER}, new String[]{"SM-G990W"}));
        // a wired headset keeps Android's routing
        assertEquals("", AudioRoute.want("", true, new int[]{EARPIECE, SPEAKER, WIRED}, new String[]{"SM-G990W", "SM-G990W", "Headset"},
                new int[]{SPEAKER, WIRED}, new String[]{"SM-G990W", "Headset"}));
    }

    @Test
    public void autoOrderPutsTheHeadsetBeforeTheWatchAndNeverTheEarpiece() { // 031
        assertEquals(2, AudioRoute.liveDevice("", COMM, COMM_N, OUT, OUT_N, new HashSet<>())); // LS2, not the watch's SCO
        assertEquals(1, AudioRoute.liveDevice("", COMM, COMM_N, new int[]{SPEAKER}, new String[]{"SM-G990W"}, new HashSet<>())); // speaker
        assertEquals(AudioRoute.NONE, AudioRoute.liveDevice("", new int[]{EARPIECE}, new String[]{"SM-G990W"}, OUT, OUT_N, new HashSet<>()));
        assertEquals("", AudioRoute.pick("", false, true, true));     // read aloud: the headset
        assertEquals("watch", AudioRoute.pick("", false, false, true)); // then the watch
        assertEquals("", AudioRoute.pick("", false, false, false));     // then the speaker
        assertEquals(LS2, AudioRoute.want("", true, COMM, COMM_N, OUT, OUT_N)); // dictation: the headset's mic
    }

    // 047: once the glasses are the active headset, Android lists them alone and today's rules do the rest
    private static final int[] GCOMM = {EARPIECE, SPEAKER, SCO, SCO}, GOUT = {SPEAKER, A2DP};
    private static final String[] GCOMM_N = {"SM-G990W", "SM-G990W", "MemoMind One-DFB3", "Galaxy Watch4"},
            GOUT_N = {"SM-G990W", "MemoMind One-DFB3"};

    @Test
    public void withTheGlassesAsTheOnlyBluetoothHeadsetEveryPathFindsThem() {
        assertEquals("", AudioRoute.pick("", false, true, true)); // read aloud: Android's media link, not the watch
        assertEquals("", AudioRoute.livePick("", false, GOUT, true));
        assertEquals(2, AudioRoute.liveDevice("", GCOMM, GCOMM_N, GOUT, GOUT_N, new HashSet<>()));
        assertEquals("7:MemoMind One-DFB3", AudioRoute.want("", true, GCOMM, GCOMM_N, GOUT, GOUT_N));
    }

    @Test
    public void afterAFailedSwitchOnlyTheArctisIsListedAndWins() {
        String[] cn = {"SM-G990W", "SM-G990W", "Arctis Pro Wireless", "Galaxy Watch4"}, on = {"SM-G990W", "Arctis Pro Wireless"};
        assertEquals(2, AudioRoute.liveDevice("", GCOMM, cn, GOUT, on, new HashSet<>()));
        assertEquals("7:Arctis Pro Wireless", AudioRoute.want("", true, GCOMM, cn, GOUT, on));
    }

    @Test
    public void settingsNowStaysTheCurrentRoute() {
        String[][] gone = {{"", "Auto"}};
        assertEquals("auto \u2192 Arctis Pro Wireless (LS2 Freecom isn't connected)",
                SettingsTool.audioNow("7:LS2 Freecom", "", gone, "Arctis Pro Wireless"));
        assertEquals("auto \u2192 Arctis Pro Wireless", SettingsTool.audioNow("", "", gone, "Arctis Pro Wireless")); // switch timed out
    }

    @Test
    public void aSpeakerThatNeverTakesTheRouteEndsTheCall() { // round 1 F2
        assertTrue(AudioRoute.refuseSlip("7:LS2 Freecom", false));
        assertFalse(AudioRoute.refuseSlip("2:SM-G990W", false)); // the first slip: applied again
        assertTrue(AudioRoute.refuseSlip("2:SM-G990W", true)); // the second with no sighting between
        Set<String> refused = new HashSet<>();
        refused.add("2:SM-G990W");
        int[] comm = {EARPIECE, SPEAKER};
        String[] cn = {"Earpiece", "SM-G990W"};
        int[] out = {SPEAKER};
        String[] on = {"SM-G990W"};
        assertEquals(AudioRoute.NONE, AudioRoute.liveAttempt("", comm, cn, out, on, refused, j -> {
            assertNotEquals(0, j); // never the earpiece
            return true;
        }));
    }

    @Test
    public void aPickIsOnOnlyWhenAndroidReportsIt() { // round 1 F1
        assertFalse(AudioRoute.pickOn("7:LS2 Freecom", "7:LS2 Freecom", "2:Speaker")); // accepted, speaker still active
        assertFalse(AudioRoute.pickOn("7:LS2 Freecom", "7:LS2 Freecom", null));
        assertFalse(AudioRoute.pickOn("7:LS2 Freecom", null, "7:LS2 Freecom"));
        assertTrue(AudioRoute.pickOn("7:LS2 Freecom", "7:LS2 Freecom", "7:LS2 Freecom"));
    }

    // 035: the media volume follows the call volume in a speaker call
    private static int step(boolean speaker, int now, int call, int[] st) {
        return AudioRoute.mediaStep(speaker, now, call, AudioRoute.mediaFor(call, 15, 15), st);
    }

    private static int[] st(int saved, int set, int from, int seen) {
        return new int[]{saved, set, from, seen};
    }

    @Test
    public void mediaForScalesAndIsNeverZero() {
        assertEquals(15, AudioRoute.mediaFor(15, 15, 15));
        assertEquals(8, AudioRoute.mediaFor(8, 15, 15));
        assertEquals(1, AudioRoute.mediaFor(1, 15, 15));
        assertEquals(15, AudioRoute.mediaFor(7, 7, 15));
        assertEquals(9, AudioRoute.mediaFor(4, 7, 15));
        assertEquals(3, AudioRoute.mediaFor(1, 7, 15));
        assertEquals(1, AudioRoute.mediaFor(0, 15, 15));
    }

    @Test
    public void mediaOnlyOnTheSpeakerAlone() {
        assertTrue(AudioRoute.mediaOnSpeaker(new int[]{SPEAKER}));
        assertFalse(AudioRoute.mediaOnSpeaker(new int[]{AudioDeviceInfo.TYPE_BUILTIN_EARPIECE}));
        assertFalse(AudioRoute.mediaOnSpeaker(new int[]{A2DP}));
        assertFalse(AudioRoute.mediaOnSpeaker(new int[]{SPEAKER, A2DP}));
        assertFalse(AudioRoute.mediaOnSpeaker(new int[0]));
        assertFalse(AudioRoute.mediaOnSpeaker(null)); // below API 33
    }

    @Test
    public void aNormalCallTakesFollowsAndGivesBack() {
        int[] s = AudioRoute.noMedia();
        assertEquals(15, step(true, 6, 15, s));
        assertEquals(6, s[AudioRoute.SAVED]);
        assertEquals(-1, step(true, 15, 15, s));
        assertEquals(-1, step(true, 15, 15, s));
        assertEquals(13, step(true, 15, 13, s));
        assertEquals(6, step(false, 13, 13, s));
        assertEquals(-1, s[AudioRoute.SAVED]);
        assertEquals(-1, step(false, 6, 13, s)); // nothing saved, nothing written
    }

    @Test
    public void aLevelSetByHandInTheCallIsKept() {
        int[] s = AudioRoute.noMedia();
        step(true, 6, 15, s);
        assertEquals(-1, step(true, 10, 15, s)); // he moved Media: no write
        assertEquals(10, s[AudioRoute.SAVED]);
        assertEquals(14, step(true, 10, 14, s));
        assertEquals(10, step(false, 14, 14, s));
    }

    @Test
    public void aRestartAfterACrash() {
        assertEquals(6, step(false, 15, 15, st(6, 15, -1, -1))); // still Buddy's level
        int[] s = st(6, 15, -1, -1);
        assertEquals(-1, step(false, 3, 15, s)); // his newer level stays
        assertEquals(-1, s[AudioRoute.SAVED]);
        s = st(6, 15, -1, -1);
        assertEquals(15, step(true, 3, 15, s)); // a speaker call takes from his level
        assertEquals(3, s[AudioRoute.SAVED]);
        assertEquals(3, step(false, 15, 15, s));
    }

    @Test
    public void killedAroundTheTake() {
        int[] s = st(6, 15, 6, -1); // the write may not have reached Android
        assertEquals(6, step(false, 6, 15, s)); // it didn't: written back, no change
        assertEquals(-1, s[AudioRoute.SAVED]);
        assertEquals(6, step(false, 15, 15, st(6, 15, 6, -1))); // it did
        s = st(6, 15, 6, -1);
        assertEquals(15, step(true, 6, 15, s));
        assertEquals(6, s[AudioRoute.SAVED]);
    }

    @Test
    public void killedAroundAKeyWrite() {
        assertEquals(6, step(false, 15, 13, st(6, 13, 15, -1)));
        assertEquals(6, step(false, 13, 13, st(6, 13, 15, -1)));
        int[] s = st(6, 13, 15, -1);
        assertEquals(-1, step(false, 3, 13, s));
        assertEquals(-1, s[AudioRoute.SAVED]);
    }

    @Test
    public void aMutedMediaIsLeftAlone() {
        int[] s = AudioRoute.noMedia();
        assertEquals(-1, step(true, 0, 15, s));
        assertEquals(-1, s[AudioRoute.SAVED]);
        assertEquals(15, step(true, 6, 15, s)); // unmuted mid-call: take
        assertEquals(6, s[AudioRoute.SAVED]);
        int[] taken = s.clone();
        assertEquals(-1, step(true, 0, 15, s));
        assertEquals(-1, step(true, 0, 13, s)); // a key while muted
        assertEquals(-1, step(false, 0, 13, s)); // hang-up while muted
        assertArrayEquals(taken, s);
        assertEquals(6, step(false, 15, 13, s)); // a later session
        s = taken.clone();
        assertEquals(-1, step(false, 4, 13, s));
        assertEquals(-1, s[AudioRoute.SAVED]);
    }

    @Test
    public void theWatchTakingTheVoiceGivesTheLevelBack() {
        int[] s = AudioRoute.noMedia();
        step(true, 6, 15, s);
        assertEquals(6, step(false, 15, 15, s));
        assertEquals(15, step(true, 6, 15, s));
    }

    /** 035: Android and the disk as the tests script them. */
    private static class FakeVol implements AudioRoute.Vol {
        boolean commitOk = true, speaker = true, applies = true;
        int level, writes;
        Runnable onFirstSave;
        final java.util.List<String> saves = new java.util.ArrayList<>();

        public boolean save(int saved, int set, int from) {
            saves.add(saved + "," + set + "," + from);
            if (saves.size() == 1 && onFirstSave != null) onFirstSave.run();
            return commitOk;
        }

        public boolean at(int l) {
            return speaker && level == l;
        }

        public void put(int l) {
            writes++;
            if (applies) level = l;
        }
    }

    private static boolean change(boolean speakerCall, int now, int call, int[] old, FakeVol v) {
        int[] n = old.clone();
        int w = step(speakerCall, now, call, n);
        return AudioRoute.change(speakerCall, now, w, old, n, v);
    }

    @Test
    public void aTakeCommitsBeforeItWrites() {
        FakeVol v = new FakeVol();
        v.level = 6;
        assertTrue(change(true, 6, 15, AudioRoute.noMedia(), v));
        assertEquals(1, v.writes);
        assertEquals("6,15,6", v.saves.get(0));
        assertEquals(15, v.level);
    }

    @Test
    public void aFailedCommitWritesNothing() {
        FakeVol v = new FakeVol();
        v.level = 6;
        v.commitOk = false;
        assertFalse(change(true, 6, 15, AudioRoute.noMedia(), v));
        assertEquals(0, v.writes);
    }

    @Test
    public void aHeadsetTakingMediaDuringTheCommitWritesNothingAndKeepsTheOldRecord() {
        FakeVol v = new FakeVol();
        v.level = 6;
        v.onFirstSave = () -> v.speaker = false;
        int[] old = st(4, 6, -1, 15);
        assertFalse(change(true, 6, 13, old, v));
        assertEquals(0, v.writes);
        assertEquals("4,6,-1", v.saves.get(v.saves.size() - 1)); // the old record is back on disk
    }

    @Test
    public void aMuteDuringTheCommitWritesNothing() {
        FakeVol v = new FakeVol();
        v.level = 0; // Android reads a muted stream as not at 6
        assertFalse(change(true, 6, 15, AudioRoute.noMedia(), v));
        assertEquals(0, v.writes);
    }

    @Test
    public void aHandoffAtHangUpKeepsTheSpeakersRecord() {
        FakeVol v = new FakeVol();
        v.level = 7; // LS2's index, read after the first route query saw the speaker
        v.speaker = false;
        assertFalse(change(false, 7, 15, st(6, 15, -1, 15), v)); // would drop the record as "he moved Media"
        assertEquals(0, v.writes);
    }

    @Test
    public void anIgnoredRestoreKeepsTheRecord() {
        FakeVol v = new FakeVol();
        v.level = 15;
        v.applies = false;
        assertFalse(change(false, 15, 15, st(6, 15, -1, 15), v));
        assertEquals(1, v.writes);
        v.applies = true;
        assertTrue(change(false, 15, 15, st(6, 15, -1, 15), v)); // the next tick
        assertEquals(6, v.level);
    }

    /** A tick as follow() runs it: keeps n when a write was made but not seen to apply. */
    private static int[] tick(boolean speakerCall, int now, int call, int[] rec, FakeVol v) {
        int[] n = rec.clone();
        int w = step(speakerCall, now, call, n);
        return AudioRoute.change(speakerCall, now, w, rec, n, v) || n[AudioRoute.FROM] >= 0 ? n : rec;
    }

    @Test
    public void aHeadsetRightAfterTheTakeKeepsTheRecordThroughTheHangUp() {
        int[] rec = AudioRoute.noMedia();
        // the write lands, then the headset connects before the check
        FakeVol h = new FakeVol() {
            public void put(int l) {
                super.put(l);
                speaker = writes > 1;
            }
        };
        h.level = 6;
        rec = tick(true, 6, 15, rec, h);
        assertEquals(1, h.writes);
        assertEquals(6, rec[AudioRoute.SAVED]);
        assertEquals(6, rec[AudioRoute.FROM]);
        h.speaker = true; // headset gone, still in the call: Media reads 15, the take is not repeated
        rec = tick(true, 15, 15, rec, h);
        assertEquals(6, rec[AudioRoute.SAVED]);
        assertEquals(1, h.writes);
        rec = tick(false, 15, 15, rec, h); // hang-up
        assertEquals(6, h.level);
        assertEquals(-1, rec[AudioRoute.SAVED]);
    }

    @Test
    public void anIgnoredTakeIsWrittenAgain() {
        FakeVol v = new FakeVol();
        v.level = 6;
        v.applies = false;
        int[] rec = tick(true, 6, 15, AudioRoute.noMedia(), v);
        assertEquals(1, v.writes);
        v.applies = true;
        rec = tick(true, 6, 15, rec, v); // no key since, but it never applied
        assertEquals(2, v.writes);
        assertEquals(15, v.level);
        assertEquals(6, rec[AudioRoute.SAVED]);
        assertEquals(-1, rec[AudioRoute.FROM]);
    }

    @Test
    public void aConfirmationReadThatThrowsKeepsTheRecordAndEndsAtTheSavedLevel() {
        int[] rec = AudioRoute.noMedia();
        FakeVol v = new FakeVol() {
            boolean thrown;

            public boolean at(int l) {
                if (writes == 1 && !thrown) { // the first read after the write
                    thrown = true;
                    throw new IllegalStateException("audio service died");
                }
                return super.at(l);
            }
        };
        v.level = 6;
        rec = tick(true, 6, 15, rec, v);
        assertEquals(15, v.level); // the write landed
        assertEquals(6, rec[AudioRoute.SAVED]); // and the record is kept
        rec = tick(true, 15, 15, rec, v); // the next tick must not take 15 as the start
        assertEquals(6, rec[AudioRoute.SAVED]);
        rec = tick(false, 15, 15, rec, v); // hang-up
        assertEquals(6, v.level);
    }

    @Test
    public void autoWaitingForTheGlassesLetsGoOfBuddysOwnOldLinkOnly() {
        assertTrue(AudioRoute.releasing("Arctis", false, false, "")); // Arctis pick, then Auto
        assertFalse(AudioRoute.releasing(null, false, false, "")); // nothing of ours
        assertFalse(AudioRoute.releasing("Arctis", true, false, "")); // another app's call
        assertFalse(AudioRoute.releasing("Arctis", false, true, "")); // a live call
        assertFalse(AudioRoute.releasing("Arctis", false, false, "Arctis")); // still wanted
    }

    @Test
    public void nearbyMissingOnlyForAutoWithASignOfGlasses() {
        String[] none = {"Phone", "Arctis"}, glasses = {"Phone", "MemoMind One-DFB3"};
        assertTrue(AudioRoute.nearbyMissing(true, false, true, none)); // Buddy's glasses switch or a Hi Memo key
        assertTrue(AudioRoute.nearbyMissing(true, false, false, glasses)); // a listed MemoMind device
        assertFalse(AudioRoute.nearbyMissing(true, true, true, glasses)); // allowed
        assertFalse(AudioRoute.nearbyMissing(false, false, true, glasses)); // a pick is in effect
        assertFalse(AudioRoute.nearbyMissing(true, false, false, none)); // no sign of glasses
    }
}
