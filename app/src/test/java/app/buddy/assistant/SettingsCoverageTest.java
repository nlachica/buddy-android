package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** The settings 005 adds to buddy_settings: validation, card text and stale writes, without a phone. */
public class SettingsCoverageTest {
    private static final String CARD = "Change Buddy's setting %1$s\nNow: %2$s\nNew: %3$s";
    private static final String YES = "APPROVED by the user. Go ahead.";

    private static String edit(SettingsTool.Setting s, String v, SettingsTool.Asker asker) throws Exception {
        return SettingsTool.change(s, v, CARD, asker, Runnable::run);
    }

    private static void refused(SettingsTool.Setting s, String v) {
        try {
            s.check(v);
            throw new AssertionError(s.name + " " + v);
        } catch (IllegalArgumentException expected) {
            // refused
        }
    }

    // ---------------------------------------------------------------- Scalar choices

    @Test
    public void aScalarMatchesIgnoringCaseAndStoresTheChoicesSpelling() {
        AtomicReference<String> now = new AtomicReference<>("auto");
        String[][] devices = {{"auto", "7:Galaxy Buds2"}};
        SettingsTool.Scalar s = new SettingsTool.Scalar("audio_device", now::get, now::set, "", () -> devices[0]);
        assertEquals("7:Galaxy Buds2", s.check(" 7:galaxy buds2 "));
        assertEquals("auto", s.check("AUTO"));
        refused(s, "8:Other");
        assertTrue(s.read(), s.read().contains("auto, 7:Galaxy Buds2"));
    }

    @Test
    public void aScalarReadsItsChoicesWhenChecked() {
        String[][] saved = {{"default", "ustc"}};
        SettingsTool.Scalar s = new SettingsTool.Scalar("download_server", () -> "default", v -> { }, "", () -> saved[0]);
        refused(s, "custom");
        saved[0] = new String[]{"default", "ustc", "custom"};
        assertEquals("custom", s.check("Custom"));
        assertTrue(s.read(), s.read().contains("custom"));
    }

    @Test
    public void aScalarRefusalListsTheLiveChoices() {
        SettingsTool.Scalar s = new SettingsTool.Scalar("surface", () -> "black", v -> { }, "", "black", "live");
        try {
            s.check("purple");
            throw new AssertionError();
        } catch (IllegalArgumentException e) {
            assertEquals("surface takes: black, live", e.getMessage());
        }
        assertEquals("live", s.check("LIVE"));
    }

    private static SettingsTool.Setting named(String name) {
        SettingsTool.Setting s = SettingsTool.find(null, name);
        assertTrue(name, s != null);
        return s;
    }

    private static SettingsTool.Asker never() {
        return card -> {
            throw new AssertionError("no card: " + card);
        };
    }

    // ---------------------------------------------------------------- agents and models

    @Test
    public void theAgentsAndModelsScalarsExistAndRefuseABadShape() {
        for (String n : new String[]{"default_agent", "download_server"}) {
            assertTrue(n, SettingsTool.scalars(null).stream().anyMatch(x -> x.name.equals(n)));
        }
        refused(named("default_agent"), "nobody");
        assertEquals("[default, ustc, tuna, aliyun, yandex, mobinhost]", Arrays.toString(SettingsTool.mirrorIds(false)));
        assertEquals("custom", SettingsTool.mirrorIds(true)[6]);
    }

    private static List<String[]> options() {
        return Arrays.asList(new String[]{"", "Default"}, new String[]{"opus", "Opus"}, new String[]{null, "DeepSeek"},
                new String[]{"@ds/chat", "Chat"});
    }

    @Test
    public void aModelTakesDefaultAListedModelOrATypedName() {
        AtomicReference<String> now = new AtomicReference<>("");
        SettingsTool.Scalar m = SettingsTool.model("default_model/claude", SettingsCoverageTest::options, true, now::get, now::set, "");
        assertEquals("default", m.check("DEFAULT"));
        assertEquals("@ds/chat", m.check("@DS/chat"));
        assertEquals("opus", m.check("opus"));
        assertEquals("claude-x-5", m.check(" claude-x-5 "));
        refused(m, "@ds/other");
        refused(m, "two words");
        refused(m, "one\ntwo\nthree");
        refused(m, "one\r\ntwo\r\nthree");
        refused(m, "");
        refused(m, new String(new char[201]).replace('\0', 'a'));
        assertEquals("default", m.get());
        m.set("opus");
        assertEquals("opus", m.get());
        m.set("default");
        assertEquals("", now.get());
        assertTrue(m.read(), m.read().contains("DeepSeek:") && m.read().contains("@ds/chat — Chat"));
        SettingsTool.Scalar reviewer = SettingsTool.model("reviewer_model/claude", SettingsCoverageTest::options, false, now::get, now::set, "");
        refused(reviewer, "@ds/chat");
        refused(reviewer, "one\ntwo\nthree");
        assertEquals("opus", reviewer.check("opus"));
    }

    @Test
    public void aModelChecksTheScreensReadinessAfterItsShape() {
        SettingsTool.Scalar m = SettingsTool.model("default_model/grok", SettingsCoverageTest::options, true, () -> "", v -> { }, "");
        m.ready(v -> {
            throw new IllegalArgumentException("Grok isn't signed in");
        });
        refused(m, "two words"); // shape first
        try {
            m.check("opus");
            throw new AssertionError();
        } catch (IllegalArgumentException e) {
            assertEquals("Grok isn't signed in", e.getMessage());
        }
    }

    @Test
    public void aDefaultModelChangedElsewhereIsNotOverwritten() throws Exception {
        AtomicReference<String> now = new AtomicReference<>("");
        AtomicInteger sets = new AtomicInteger();
        SettingsTool.Scalar m = SettingsTool.model("default_model/claude", SettingsCoverageTest::options, true, now::get,
                v -> sets.incrementAndGet(), "");
        String r = edit(m, "opus", card -> {
            now.set("@ds/chat");
            return YES;
        });
        assertTrue(r, r.contains("changed while the card was open"));
        assertEquals(0, sets.get());
    }

    // ---------------------------------------------------------------- API key services

    private static final String SECRET_A = "https://u:p@h.example/v1?token=abc", SECRET_B = "https://sk-123.example";

    private static Providers.P service(String id, String name, String... models) throws Exception {
        Providers.P p = new Providers.P(id);
        p.name = name;
        p.openai = SECRET_A;
        p.anthropic = SECRET_B;
        p.models = new JSONArray();
        for (String m : models) p.models.put(new JSONObject().put("id", m).put("name", m.toUpperCase()));
        return p;
    }

    private static void noSecret(String text) {
        for (String bit : new String[]{"h.example", "token=abc", "u:p", "sk-123", "https://"}) {
            assertTrue(bit + " in " + text, !text.contains(bit));
        }
    }

    @Test
    public void aServiceIsLookedUpLiveAndRefusedWhenUnknown() throws Exception {
        Map<String, Providers.P> map = new HashMap<>();
        map.put("a", service("a", "Alpha", "m1", "m2"));
        AtomicInteger saves = new AtomicInteger();
        SettingsTool.Setting use = SettingsTool.service("zzz", "", map::get, p -> saves.incrementAndGet());
        try {
            use.check("off");
            throw new AssertionError();
        } catch (IllegalArgumentException e) {
            assertEquals("no such service zzz", e.getMessage());
        }
        try {
            use.set("off");
            throw new AssertionError();
        } catch (IllegalStateException e) {
            assertEquals(0, saves.get());
        }
        assertTrue(map.get("zzz") == null);
        SettingsTool.Setting models = SettingsTool.service("a", "models", map::get, p -> { });
        assertEquals("all", models.check("ALL"));
        assertEquals("m1,m2", models.check("m1, M2, m1"));
        refused(models, "zzz");
        refused(models, "");
        SettingsTool.Setting name = SettingsTool.service("a", "name", map::get, p -> { });
        assertEquals("Work", name.check("  Work  "));
        refused(name, "   ");
        refused(name, "two\nlines");
    }

    @Test
    public void aServiceCardShowsThePartAndNeverAnAddress() throws Exception {
        Map<String, Providers.P> map = new HashMap<>();
        map.put("a", service("a", "Alpha", "m1", "m2"));
        List<String> cards = new ArrayList<>();
        SettingsTool.Asker ok = card -> {
            cards.add(card);
            return YES;
        };
        assertEquals("Changed service/a/name: Alpha → Beta",
                edit(SettingsTool.service("a", "name", map::get, p -> { }), "Beta", ok));
        assertEquals("Changed service/a/models: all → m2", edit(SettingsTool.service("a", "models", map::get, p -> { }), "m2", ok));
        assertEquals("Changed service/a: on → off", edit(SettingsTool.service("a", "", map::get, p -> { }), "off", ok));
        assertTrue(map.get("a").off && map.get("a").name.equals("Beta") && map.get("a").shown.contains("m2"));
        for (String c : cards) noSecret(c);
        noSecret(SettingsTool.serviceLine(map.get("a")));
        assertEquals("service/a = off  (Beta; models shown: 1 of 2)", SettingsTool.serviceLine(map.get("a")));
        for (String part : new String[]{"", "name", "models"}) noSecret(SettingsTool.service("a", part, map::get, p -> { }).read());
        noSecret(edit(SettingsTool.service("a", "name", map::get, p -> { }), "Beta", never())); // Already
    }

    @Test
    public void aServiceNameWithControlCharactersNeverMovesAnAddressIntoAnotherPart() throws Exception {
        Map<String, Providers.P> map = new HashMap<>();
        map.put("a", service("a", "Work\u0000x\u0000y", "m1", "m2")); // as already stored
        for (String part : new String[]{"", "name", "models"}) {
            noSecret(SettingsTool.service("a", part, map::get, p -> { }).read());
        }
        assertTrue(SettingsTool.service("a", "models", map::get, p -> { }).read(), SettingsTool.service("a", "models", map::get, p -> { }).read().contains("= all"));
        refused(SettingsTool.service("a", "name", map::get, p -> { }), "Work\u0000x\u0000y");
        // a stale-write reply and a card show the part only
        String r = edit(SettingsTool.service("a", "models", map::get, p -> { }), "m1", card -> {
            noSecret(card);
            map.get("a").name = "Other\u0000x\u0000y";
            return YES;
        });
        assertTrue(r, r.contains("changed while the card was open"));
        noSecret(r);
    }

    @Test
    public void aServiceEditedRemovedOrReplacedDuringTheCardIsNotWritten() throws Exception {
        for (String part : new String[]{"", "name", "models"}) {
            String value = part.isEmpty() ? "off" : part.equals("name") ? "Beta" : "m1";
            AtomicInteger saves = new AtomicInteger();
            Map<String, Providers.P> map = new HashMap<>();
            map.put("a", service("a", "Alpha", "m1", "m2"));
            SettingsTool.Setting s = SettingsTool.service("a", part, map::get, p -> saves.incrementAndGet());
            // edited by the screen
            String r = edit(s, value, card -> {
                if (part.isEmpty()) map.get("a").off = true;
                else if (part.equals("name")) map.get("a").name = "Gamma";
                else map.get("a").shown.add("m2");
                return YES;
            });
            assertTrue(part + r, r.contains("changed while the card was open"));
            noSecret(r);
            // removed
            map.put("a", service("a", "Alpha", "m1", "m2"));
            r = edit(s, value, card -> {
                map.remove("a");
                return YES;
            });
            assertTrue(part + r, r.contains("changed while the card was open (now: (none))"));
            noSecret(r);
            assertTrue(map.isEmpty());
            // replaced by another service with the same id
            map.put("a", service("a", "Alpha", "m1", "m2"));
            r = edit(s, value, card -> {
                try {
                    Providers.P q = service("a", "Alpha", "m1", "m2");
                    q.openai = "https://other.example";
                    map.put("a", q);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                return YES;
            });
            assertTrue(part + r, r.startsWith("Not changed"));
            noSecret(r);
            assertEquals(0, saves.get());
        }
    }

    // ---------------------------------------------------------------- voice

    @Test
    public void theVoiceScalarsExistAndRefuseABadShape() {
        for (String n : new String[]{"voice_input", "voice_output", "chatgpt_voice", "audio_device", "voice_languages", "assist_mode",
                "live_agent", "live_continue", "pause_media"}) {
            assertTrue(n, SettingsTool.scalars(null).stream().anyMatch(x -> x.name.equals(n)));
        }
        refused(named("voice_input"), "siri");
        refused(named("voice_output"), "claude");
        refused(named("assist_mode"), "shout");
        refused(named("live_agent"), "nobody");
        refused(named("live_continue"), "maybe");
        refused(named("pause_media"), "maybe");
        assertEquals("live", named("assist_mode").check("LIVE"));
        assertEquals("on", named("live_continue").check("ON"));
        assertEquals("phone", named("voice_input").check(" Phone "));
    }

    @Test
    public void upstreamVoiceEndAndOnPhoneDeviceAreCovered() { // upstream 2.3.13/2.3.14 controls
        refused(named("voice_pause"), "4s");
        refused(named("voice_max"), "10m");
        refused(named("onphone_device"), "tpu");
        assertEquals("2s", named("voice_pause").check("2S"));
        assertEquals("none", named("voice_max").check("None"));
        assertEquals("cpu", named("onphone_device").check("CPU"));
    }

    @Test
    public void upstreamOnPhoneThinkIsCovered() { // upstream 2.3.15 control
        refused(named("onphone_think"), "auto");
        assertEquals("on", named("onphone_think").check("ON"));
    }

    @Test
    public void upstreamToolSwitchesSmsCodesAndFaceAnimAreCovered() { // upstream 2.3.17 controls
        assertTrue(SettingsTool.isTool("sms_list"));
        assertTrue(SettingsTool.isTool("phone_shell"));
        assertTrue(!SettingsTool.isTool("buddy_settings") && !SettingsTool.isTool("screen"));
        AtomicReference<String> now = new AtomicReference<>("on");
        SettingsTool.Scalar t = SettingsTool.toolSwitch("tool/call_log", "call_log", now::get, now::set, "on", "off");
        assertEquals("off", t.check("OFF"));
        refused(t, "settings");
        refused(SettingsTool.toolSwitch("tool/confirm", "confirm", now::get, now::set, "on", "off"), "off");
        refused(SettingsTool.toolSwitch("chat/c1/tool/ask", "ask", now::get, now::set, "on", "off", "settings"), "on");
        assertEquals("settings", SettingsTool.toolSwitch("chat/c1/tool/tap", "tap", now::get, now::set, "on", "off", "settings")
                .check("Settings"));
        assertEquals("settings (off)", SettingsTool.chatTool(null, false));
        assertEquals("on (Settings: off)", SettingsTool.chatTool(true, false)); // both in the snapshot: stale if Settings moves
        for (String n : new String[]{"tool/sms_list", "chat/c1/tool/call_log", "sms_codes"}) assertTrue(n, SettingsTool.keepsCard(n, false));
        assertEquals("on", named("sms_codes").check("On"));
        refused(named("face_anim"), "always");
    }

    @Test
    public void modelsOnThisPhoneAreNotAnApiKeyService() { // their own screen, as on API keys
        for (String n : new String[]{"service/onphone", "service/onphone/key", "service/onphone/name", "service/onphone/models"}) {
            assertTrue(n, SettingsTool.find(null, n) == null);
        }
    }

    @Test
    public void languagesAreListedTagsInTheirCanonicalCase() {
        assertEquals("fr-FR,en-US", SettingsTool.languages("fr-fr, en-US, fr-FR"));
        for (String bad : new String[]{"", " , ", "xx-XX", "en-US,xx-XX"}) {
            try {
                SettingsTool.languages(bad);
                throw new AssertionError(bad);
            } catch (IllegalArgumentException expected) {
                // refused
            }
        }
    }

    @Test
    public void voiceLanguagesCardShowsTheDefaultFirstAndRefusesAStaleWrite() throws Exception {
        AtomicReference<String> now = new AtomicReference<>("en-US,fr-FR");
        SettingsTool.Scalar s = SettingsTool.voiceLanguages(now::get, now::set);
        List<String> cards = new ArrayList<>();
        assertEquals("Changed voice_languages: en-US,fr-FR → fr-FR,en-US,de-DE", edit(s, "fr-fr,en-us,DE-de", card -> {
            cards.add(card);
            return YES;
        }));
        assertEquals("fr-FR,en-US,de-DE", now.get());
        assertTrue(cards.get(0), cards.get(0).contains("Now: en-US,fr-FR\nNew: fr-FR,en-US,de-DE"));
        String r = edit(s, "en-US", card -> {
            now.set("de-DE,fr-FR"); // the screen made another the default meanwhile
            return YES;
        });
        assertTrue(r, r.contains("changed while the card was open"));
        assertEquals("de-DE,fr-FR", now.get());
    }

    // ---------------------------------------------------------------- safety and approvals

    @Test
    public void theSafetyScalarsRefuseABadShapeAndWarnOnWhatTheyLower() {
        refused(named("reviewer"), "gpt");
        refused(named("builtin_risky_words"), "maybe");
        assertEquals("same", named("reviewer").check("SAME"));
        String[] card = named("builtin_risky_words").card("on", "off");
        assertTrue(card[1], card[1].contains("Send, Pay, Delete"));
        assertEquals("on", named("builtin_risky_words").card("off", "on")[1]);
    }

    @Test
    public void aButtonNameIsPackageOrStarThenTheLabel() {
        assertEquals("[null, Log out]", Arrays.toString(SettingsTool.buttonName("button/*/Log out")));
        assertEquals("[com.x, a/b]", Arrays.toString(SettingsTool.buttonName("button/com.x/a/b")));
        assertEquals(null, SettingsTool.buttonName("button/*/ "));
        assertEquals(null, SettingsTool.buttonName("button/bad pkg/x"));
        assertEquals(null, SettingsTool.buttonName("button/Pay"));
        assertEquals("button/com.x/a/b", new Lists().row("com.x", "a/b", null, true).name);
    }

    /** A button on ask|allow|none, kept in memory. */
    private static final class Lists {
        String now;

        SettingsTool.Scalar row(String pkg, String label, String app, boolean installed) {
            return SettingsTool.button(pkg, label, app, installed, () -> now, v -> now = v.isEmpty() ? null : v);
        }
    }

    @Test
    public void aButtonCardSaysWhatEachChoiceDoes() throws Exception {
        Lists l = new Lists();
        List<String> cards = new ArrayList<>();
        SettingsTool.Asker ok = card -> {
            cards.add(card);
            return YES;
        };
        edit(l.row(null, "Pay", null, false), "allow", ok);
        assertTrue(cards.get(0), cards.get(0).contains("Now: on neither list") && cards.get(0).contains("never ask")
                && cards.get(0).contains("“Pay”") && cards.get(0).contains("every app"));
        edit(l.row("com.bank", "Pay", "My Bank", true), "ask", ok);
        assertTrue(cards.get(1), cards.get(1).contains("always ask before an agent taps “Pay” in My Bank"));
        assertEquals("ask", l.now);
        edit(l.row("com.bank", "Pay", "My Bank", true), "", ok);
        assertTrue(cards.get(2), cards.get(2).contains("New: on neither list"));
        assertEquals(null, l.now);
        refused(l.row(null, "Pay", null, true), "maybe");
    }

    @Test
    public void aNewRuleNeedsTheAppButAnOrphanedOneCanBeMovedAndRemoved() throws Exception {
        Lists l = new Lists();
        refused(l.row("com.gone", "Pay", "com.gone", false), "allow");
        assertEquals("", l.row("com.gone", "Pay", "com.gone", false).check(""));
        l.now = "ask";
        assertEquals("allow", l.row("com.gone", "Pay", "Old Bank", false).check("allow"));
        List<String> cards = new ArrayList<>();
        assertTrue(edit(l.row("com.gone", "Pay", "Old Bank", false), "", card -> {
            cards.add(card);
            return YES;
        }).startsWith("Changed "));
        assertTrue(cards.get(0), cards.get(0).contains("in Old Bank"));
        assertEquals(null, l.now);
    }

    @Test
    public void aButtonMovedOrRemovedDuringTheCardIsNotWritten() throws Exception {
        Lists l = new Lists();
        l.now = "ask";
        String r = edit(l.row(null, "Pay", null, true), "allow", card -> {
            l.now = "allow";
            return YES;
        });
        assertTrue(r, r.contains("changed while the card was open"));
        l.now = "ask";
        r = edit(l.row(null, "Pay", null, true), "allow", card -> {
            l.now = null;
            return YES;
        });
        assertTrue(r, r.contains("changed while the card was open (now: (none))"));
        assertEquals(null, l.now);
    }

    // ---------------------------------------------------------------- background and appearance

    @Test
    public void theAccentIsAPresetWallpaperOrSixHexDigits() {
        assertEquals("ocean", SettingsTool.accent("Ocean"));
        assertEquals("ocean", SettingsTool.accent("#4f8bff"));
        assertEquals("ocean", SettingsTool.accent("4F8BFF"));
        assertEquals("#123ABC", SettingsTool.accent("#123abc"));
        assertEquals("wallpaper", SettingsTool.accent(" WALLPAPER "));
        for (String bad : new String[]{"#12345", "blue", "#GGGGGG", "", "#1234567"}) {
            try {
                SettingsTool.accent(bad);
                throw new AssertionError(bad);
            } catch (IllegalArgumentException expected) {
                // refused
            }
        }
        assertEquals("#010203", SettingsTool.accentName(0xFF010203));
        assertEquals("coral", SettingsTool.accentName(0xFFD97757));
    }

    @Test
    public void theAppearanceAndBrowserScalarsRefuseABadShape() {
        for (String n : new String[]{"background_browser", "accent", "surface", "face"}) {
            assertTrue(n, SettingsTool.scalars(null).stream().anyMatch(x -> x.name.equals(n)));
        }
        refused(named("surface"), "purple");
        refused(named("background_browser"), "maybe");
        refused(named("face"), "avatar");
        refused(named("accent"), "blue");
        assertEquals("black", named("surface").check("Black"));
        assertEquals("#123ABC", named("accent").check("#123abc"));
    }

    @Test
    public void heyBuddySensitivityTakesLowMediumHigh() { // 034
        assertTrue(SettingsTool.scalars(null).stream().anyMatch(x -> x.name.equals("hey_buddy_sensitivity")));
        assertEquals("high", named("hey_buddy_sensitivity").check("HIGH"));
        refused(named("hey_buddy_sensitivity"), "max");
        assertEquals("medium", Prefs.WAKE_SENSITIVITY_DEFAULT);
    }

    @Test
    public void heyBuddyTakesOnAndOffAndIsRefusedWhereItIsNotOffered() { // 032 T7
        assertTrue(SettingsTool.scalars(null).stream().anyMatch(x -> x.name.equals("hey_buddy")));
        assertEquals("off", named("hey_buddy").check("OFF"));
        refused(named("hey_buddy"), "maybe");
        refused(named("hey_buddy"), "on"); // JVM tests run as Android 0: not offered
        assertTrue("a fresh install listens", Prefs.WAKE_WORD_DEFAULT);
        SettingsTool.heyBuddyReady("on", true); // offered (Android 14+, GitHub build): "on" is accepted
        SettingsTool.heyBuddyReady("off", false);
        try {
            SettingsTool.heyBuddyReady("on", false);
            throw new AssertionError("on must be refused where it isn't offered");
        } catch (IllegalArgumentException expected) {
        }
    }

    // ---------------------------------------------------------------- chats

    @Test
    public void anAllowedAppCardSaysUntilWhen() throws Exception {
        AtomicReference<String> now = new AtomicReference<>("off");
        List<String> cards = new ArrayList<>();
        SettingsTool.Asker ok = card -> {
            cards.add(card);
            return YES;
        };
        edit(SettingsTool.allowedApp("c1", "com.chat", "Chatty", null, () -> false, now::get, now::set), "on", ok);
        assertTrue(cards.get(0), cards.get(0).contains("on: routine approvals in Chatty go ahead without asking until this chat's task ends"));
        assertTrue(cards.get(0), !cards.get(0).contains("scheduled"));
        now.set("off");
        edit(SettingsTool.allowedApp("c1", "com.chat", "Chatty", null, () -> true, now::get, now::set), "on", ok);
        assertTrue(cards.get(1), cards.get(1).contains("and in its scheduled runs"));
        assertEquals("chat/c1/allowed/com.chat", SettingsTool.allowedApp("c1", "com.chat", "Chatty", null, () -> false, now::get, now::set).name);
    }

    @Test
    public void anAppThatCantBeAllowedIsRefusedForOnButCanBeTakenOff() throws Exception {
        AtomicReference<String> now = new AtomicReference<>("on");
        SettingsTool.Scalar s = SettingsTool.allowedApp("c1", "com.bank", "Bank", "Bank can't be allowed without asking", () -> false, now::get, now::set);
        refused(s, "on");
        assertEquals("off", s.check("OFF"));
        refused(s, "maybe");
    }

    @Test
    public void aScheduleAddedWhileTheAllowedAppCardIsOpenIsNotWritten() throws Exception {
        AtomicReference<String> now = new AtomicReference<>("off");
        AtomicReference<Boolean> scheduled = new AtomicReference<>(false);
        AtomicInteger sets = new AtomicInteger();
        SettingsTool.Scalar s = SettingsTool.allowedApp("c1", "com.chat", "Chatty", null, scheduled::get, now::get, v -> sets.incrementAndGet());
        String r = edit(s, "on", card -> {
            assertTrue(card, !card.contains("scheduled"));
            scheduled.set(true);
            return YES;
        });
        assertTrue(r, r.contains("changed while the card was open"));
        assertEquals(0, sets.get());
        assertEquals("chat/c1/allowed/com.chat = off  (on, off)", s.read());
    }

    @Test
    public void anAllowedAppTurnedOnByTheScreenIsNotOverwritten() throws Exception {
        AtomicReference<String> now = new AtomicReference<>("off");
        AtomicInteger sets = new AtomicInteger();
        SettingsTool.Scalar s = SettingsTool.allowedApp("c1", "com.chat", "Chatty", null, () -> false, now::get, v -> sets.incrementAndGet());
        String r = edit(s, "on", card -> {
            now.set("on");
            return YES;
        });
        assertTrue(r, r.contains("changed while the card was open"));
        assertEquals(0, sets.get());
    }

    // ---------------------------------------------------------------- 038: official Buddy 2.9.0's settings

    private static SettingsTool.Setting of(List<SettingsTool.Setting> l, String name) {
        return l.stream().filter(x -> x.name.equals(name)).findFirst().get();
    }

    private static final SettingsTool.Asker APPROVE = card -> YES;
    private static final SettingsTool.Asker DENY = card -> "DENIED by the user.";

    @Test
    public void eachNewSwitchReadsChangesWithItsEffectAndStaysPutWhenDenied() throws Exception {
        android.content.Context c = FakePrefs.context();
        List<String> effects = new ArrayList<>();
        List<SettingsTool.Setting> l = SettingsTool.added(c, () -> true, effects::add);
        for (String n : new String[]{"bubble_hide_in_app", "assist_unlocked_only", "new_chat_default_agent", "quiet_install",
                "debug_lock", "mute_hidden", "background_restart", "other_devices", "glasses", "web_screens", "routines_hidden",
                "files_hidden", "rule_files"}) {
            if (n.equals("web_screens")) edit(of(l, "other_devices"), "on", APPROVE);
            SettingsTool.Setting s = of(l, n);
            String was = s.get(), other = was.equals("on") ? "off" : "on";
            if (n.equals("glasses")) assertEquals("off", was); // fresh preferences: the switch is off
            effects.clear();
            assertTrue(n, edit(s, other, DENY).startsWith("Not changed."));
            assertEquals(n, was, s.get());
            assertTrue(n, effects.isEmpty());
            assertEquals(n, "Changed " + n + ": " + was + " → " + other, edit(s, other, APPROVE));
            assertEquals(n, other, s.get());
            assertEquals(n, Arrays.asList(n), effects);
        }
    }

    @Test
    public void backgroundSwitchesNeedPairingToTurnOnAndWebScreensNeedOtherDevices() {
        android.content.Context c = FakePrefs.context();
        List<SettingsTool.Setting> l = SettingsTool.added(c, () -> false, n -> { });
        for (String n : new String[]{"quiet_install", "debug_lock", "mute_hidden", "background_restart"}) {
            refused(of(l, n), "on");
            assertEquals("off", of(l, n).check("off"));
        }
        refused(of(l, "web_screens"), "on");
    }

    @Test
    public void readingAloudAndThePhonesEngineAreSeparateAndDefaultClearsThePin() throws Exception {
        android.content.Context c = FakePrefs.context();
        List<String> effects = new ArrayList<>();
        List<SettingsTool.Setting> l = SettingsTool.added(c, () -> false, effects::add);
        refused(of(l, "voice_output"), "elevenlabs"); // no key
        Prefs.setTtsEngine(c, "com.example.tts");
        assertEquals("com.example.tts", of(l, "phone_speech_engine").get());
        Secrets.sp(c).edit().putString(ElevenLabs.KEY, "x").apply();
        edit(of(l, "voice_output"), "elevenlabs", APPROVE);
        assertEquals("elevenlabs", Prefs.speechEngine(c));
        assertEquals("com.example.tts", Prefs.ttsEngine(c));
        edit(of(l, "phone_speech_engine"), "default", APPROVE);
        assertEquals("", Prefs.ttsEngine(c));
        assertEquals("elevenlabs", Prefs.speechEngine(c));
        assertEquals(Arrays.asList("voice_output", "phone_speech_engine"), effects);
    }

    @Test
    public void leavingParakeetStopsIt() throws Exception {
        android.content.Context c = FakePrefs.context();
        List<String> effects = new ArrayList<>();
        SettingsTool.Setting s = of(SettingsTool.added(c, () -> false, effects::add), "voice_input");
        edit(s, "parakeet", APPROVE);
        assertTrue(effects.isEmpty());
        edit(s, "phone", DENY);
        assertEquals("parakeet", s.get());
        assertTrue(effects.isEmpty());
        edit(s, "phone", APPROVE);
        assertEquals(Arrays.asList("parakeet_stop"), effects);
    }

    @Test
    public void autoOrderPutsTheNamedAgentsFirst() throws Exception {
        android.content.Context c = FakePrefs.context();
        List<String> effects = new ArrayList<>();
        SettingsTool.Setting s = of(SettingsTool.added(c, () -> false, effects::add), "auto_order");
        String was = s.get();
        edit(s, "grok, agy", DENY);
        assertEquals(was, s.get());
        edit(s, "grok, agy", APPROVE);
        assertEquals("grok,agy,opencode,copilot,openrouter", s.get());
        assertEquals(Arrays.asList("auto_order"), effects);
        refused(s, "nobody");
        refused(s, "");
    }

    @Test
    public void theHiMemoChatSettingDefaultsToTheLastUsedChatAndKeepsItsCard() throws Exception {
        SettingsTool.Setting s = of(SettingsTool.added(FakePrefs.context(), () -> true, e -> { }), "glasses_chat");
        assertEquals("last_used", s.get());
        assertTrue(edit(s, "glasses", DENY).startsWith("Not changed."));
        assertEquals("last_used", s.get());
        assertEquals("Changed glasses_chat: last_used → glasses", edit(s, "glasses", APPROVE));
        assertEquals("glasses", s.get());
        refused(s, "newest");
        assertTrue("it decides what a Hi Memo key holder reaches", SettingsTool.keepsCard("glasses_chat", false));
    }

    @Test
    public void thePickersListTwoNineZerosAgents() {
        assertTrue(named("default_agent").allowed().endsWith("copilot, pi, vibe, muse"));
        assertTrue(named("live_agent").allowed().endsWith("grok, copilot, pi"));
        for (String n : new String[]{"other_devices", "glasses", "web_screens", "quiet_install", "rule_files", "assist_unlocked_only", "elevenlabs/key"}) {
            assertTrue(n, SettingsTool.keepsCard(n, false));
        }
        assertTrue(!SettingsTool.keepsCard("files_hidden", false));
    }

    @Test
    public void thePhoneCommandCardsAreSwitchesThatKeepTheirCard() throws Exception {
        for (String n : new String[]{"phone_commands_ask", "chat/c1/shell_ask"}) {
            assertTrue(n, SettingsTool.keepsCard(n, false));
            AtomicReference<String> now = new AtomicReference<>("on");
            SettingsTool.Setting s = SettingsTool.shellAsk(n, now::get, on -> now.set(on ? "on" : "off"));
            edit(s, "off", DENY);
            assertEquals("on", now.get());
            List<String> cards = new ArrayList<>();
            edit(s, "off", card -> {
                cards.add(card);
                return YES;
            });
            assertEquals("off", now.get());
            assertTrue(cards.get(0), cards.get(0).endsWith("New: off: phone commands then run without a card"));
            edit(s, "on", APPROVE);
            assertEquals("on", now.get());
            refused(s, "maybe");
        }
    }

    @Test
    public void aChatSwitchReadsChangesAndAsksTheRefusalAgainAtTheWrite() throws Exception {
        Sessions.Session ses = new Sessions.Session("c1", "opencode");
        AtomicInteger writes = new AtomicInteger();
        AtomicReference<String> no = new AtomicReference<>();
        SettingsTool.Setting s = SettingsTool.chatSwitch("c1", "keep_files", () -> ses, x -> x.keepFiles, (x, on) -> {
            x.keepFiles = on;
            writes.incrementAndGet();
        }, (x, on) -> no.get(), "");
        assertEquals("on", s.get());
        edit(s, "off", DENY);
        assertEquals(0, writes.get());
        assertEquals("Not changed: busy", edit(s, "off", card -> {
            no.set("busy"); // while the card is open
            return YES;
        }));
        assertEquals(0, writes.get());
        no.set(null);
        assertEquals("Changed chat/c1/keep_files: on → off", edit(s, "off", APPROVE));
        assertTrue(!ses.keepFiles);
        no.set("lite is only for a chat on OpenCode");
        assertEquals("Not changed: lite is only for a chat on OpenCode", edit(s, "on", never()));
    }

    @Test
    public void theTeamComesBackOnlyIfThereWasOneAndGoesOnlyWhenIdle() {
        Sessions.Session ses = new Sessions.Session("c1", "claude");
        assertTrue(SettingsTool.teamRefusal(ses, true, false) != null);
        ses.lastTeam = new Team();
        assertEquals(null, SettingsTool.teamRefusal(ses, true, false));
        assertTrue(SettingsTool.teamRefusal(ses, false, true) != null);
        assertEquals(null, SettingsTool.teamRefusal(ses, false, false));
    }

    @Test
    public void aChatMovesBetweenItsOwnFolderTheWorkspaceAndAProject() throws Exception {
        Sessions.Session ses = new Sessions.Session("c1", "claude");
        ses.wantsOwn = true;
        List<String> moves = new ArrayList<>();
        AtomicReference<String> busy = new AtomicReference<>();
        SettingsTool.Setting s = SettingsTool.chatFolder("c1", () -> ses, "flappy"::equals, rel -> {
            if (busy.get() != null) return busy.get();
            moves.add("to:" + rel);
            ses.folder = rel;
            ses.wantsOwn = ses.ownFolder = false;
            return null;
        }, () -> {
            moves.add("own");
            ses.wantsOwn = true;
            ses.folder = "";
            return null;
        });
        assertEquals("own", s.get()); // before the first message
        edit(s, "work/flappy/", DENY);
        assertTrue(moves.isEmpty());
        edit(s, "work/flappy", APPROVE);
        assertEquals("work/flappy", s.get());
        edit(s, "own", APPROVE);
        assertEquals("own", s.get());
        edit(s, "Workspace", APPROVE);
        assertEquals("workspace", s.get());
        assertEquals(Arrays.asList("to:flappy", "own", "to:"), moves);
        refused(s, "work/nowhere");
        refused(s, "flappy");
        busy.set("The agent is working.");
        assertEquals("Not changed: The agent is working.", edit(s, "work/flappy", APPROVE));
    }

    @Test
    public void aChatWithMessagesGoesBackToTheOwnFolderItHadAndIsToldTheChatAgain() throws Exception {
        Sessions.Session ses = new Sessions.Session("c1", "claude");
        ses.messages.add(new Sessions.Msg(Bubble.Kind.USER, "make a game"));
        ses.folder = ses.madeFolder = "chats/make-a-game";
        ses.ownFolder = true;
        SettingsTool.Setting s = SettingsTool.chatFolder("c1", () -> ses, "flappy"::equals, rel -> {
            ChatHub.toFolder(ses, rel); // what ChatHub.setFolder and setOwnFolder do to the chat
            return null;
        }, () -> {
            ChatHub.toOwnFolder(ses);
            return null;
        });
        edit(s, "work/flappy", APPROVE);
        assertEquals("flappy", ses.folder);
        assertTrue(ses.reseed && !ses.ownFolder);
        ses.reseed = false; // (the next run told it)
        edit(s, "own", APPROVE);
        assertEquals("chats/make-a-game", ses.folder);
        assertEquals("own", s.get());
        assertTrue(ses.reseed && ses.ownFolder && !ses.wantsOwn);
    }

    @Test
    public void autoAgentsTicksWhatIsNamed() throws Exception {
        Sessions.Session ses = new Sessions.Session("c1", "opencode");
        SettingsTool.Setting s = SettingsTool.autoAgents("c1", () -> ses, (g, on) -> {
            if (on) ses.autoOff.remove(g);
            else ses.autoOff.add(g);
        });
        String all = s.get();
        edit(s, "agy, opencode", DENY);
        assertEquals(all, s.get());
        edit(s, "agy, opencode", APPROVE);
        assertEquals("opencode,agy", s.get());
        refused(s, "claude");
    }

    @Test
    public void aListItemCanOnlyBeRemoved() throws Exception {
        AtomicReference<String> entry = new AtomicReference<>("saved");
        SettingsTool.Setting s = SettingsTool.item("routine/Good night", entry::get, () -> entry.set(null));
        assertEquals("routine/Good night = saved  (\"\" removes it)", s.read());
        refused(s, "off");
        edit(s, "", DENY);
        assertEquals("saved", entry.get());
        assertEquals("Changed routine/Good night: saved → (deleted)", edit(s, "", APPROVE));
        assertEquals(null, entry.get());
        assertEquals("Already routine/Good night = (none)", edit(s, "", never()));
    }

    @Test
    public void theElevenLabsVoiceIsPickedByNameOrIdAmongTheAccounts() throws Exception {
        AtomicReference<String[]> now = new AtomicReference<>(new String[]{"", ""});
        List<String[]> voices = Arrays.<String[]>asList(new String[]{"v1", "Rachel"}, new String[]{"v2", "Adam"});
        SettingsTool.Setting s = SettingsTool.elevenVoice(() -> voices, now::get, (i, n) -> now.set(new String[]{i, n}));
        edit(s, "adam", DENY);
        assertEquals("", now.get()[0]);
        assertEquals("Changed elevenlabs/voice: default → Adam (v2)", edit(s, "adam", APPROVE));
        assertEquals("v2", now.get()[0]);
        assertEquals("Adam", now.get()[1]); // (the screen shows the name)
        edit(s, "v1", APPROVE);
        assertEquals("Rachel (v1)", s.get());
        edit(s, "default", APPROVE);
        assertEquals("", now.get()[0]);
        refused(s, "Nobody");
    }

    @Test
    public void elevenLabsVoicesAreToldApartByTheirIds() throws Exception {
        AtomicReference<String[]> now = new AtomicReference<>(new String[]{"a1", "Alex"});
        List<String[]> voices = Arrays.<String[]>asList(new String[]{"a1", "Alex"}, new String[]{"a2", "Alex"},
                new String[]{"d9", "default"});
        SettingsTool.Setting s = SettingsTool.elevenVoice(() -> voices, now::get, (i, n) -> now.set(new String[]{i, n}));
        assertEquals("Changed elevenlabs/voice: Alex (a1) → Alex (a2)", edit(s, "a2", APPROVE));
        assertEquals("a2", now.get()[0]);
        edit(s, "d9", APPROVE); // a voice named default, by its id: not a reset
        assertEquals("d9", now.get()[0]);
        edit(s, "default", APPROVE);
        assertEquals("", now.get()[0]);
        // another voice of the same name picked on screen while the card is open
        assertTrue(edit(s, "a1", card -> {
            now.set(new String[]{"a2", "Alex"});
            return YES;
        }).startsWith("Not changed: elevenlabs/voice changed"));
        assertEquals("a2", now.get()[0]);
    }

    @Test
    public void aScheduleWithAnUnknownEventIsRefused() {
        SettingsTool.Setting s = SettingsTool.schedule(null, "c1");
        refused(s, "{\"text\":\"hi\",\"timed\":false,\"events\":[\"charger_on\",\"moon\"]}");
        assertTrue(s.check("{\"text\":\"hi\",\"timed\":false,\"events\":[\"charger_on\"],\"cap\":2}").contains("charger_on"));
    }

    /** keepsCard goes by the whole name, so a name the lookup reads more loosely would change without its card. */
    @Test
    public void aTrailingSlashNamesNoChatSetting() {
        for (String n : new String[]{"shell_ask", "approvals", "linux_tools", "tool/notify", "allowed/com.example"}) {
            for (String slash : new String[]{"/", "//"}) {
                assertNull(n + slash, SettingsTool.find(null, "chat/c1/" + n + slash));
            }
        }
        assertTrue(SettingsTool.keepsCard("chat/c1/shell_ask", false));
        assertTrue(SettingsTool.keepsCard("chat/c1/approvals", false));
    }

    // ---------------------------------------------------------------- 041: adding a computer

    private static SettingsTool.Setting computer(android.content.Context c, String name, boolean linux, AtomicInteger keys) {
        return SettingsTool.computer(c, name, () -> linux, () -> {
            keys.incrementAndGet();
            return "ssh-ed25519 AAAA buddy-phone";
        }, () -> "ssh-ed25519 AAAA buddy-phone");
    }

    @Test
    public void aComputerIsAddedAfterOneCardAndAnswersItsKeyLine() throws Exception {
        android.content.Context c = FakePrefs.context();
        AtomicInteger keys = new AtomicInteger();
        List<String> cards = new ArrayList<>();
        SettingsTool.Asker yes = card -> {
            cards.add(card);
            return YES;
        };
        String said = edit(computer(c, "N-MBP", true, keys), " n@mac.tail.ts.net:22 ", yes);
        assertEquals(1, cards.size());
        assertTrue(cards.get(0), cards.get(0).contains("Now: (none)\nNew: add n@mac.tail.ts.net; agents can then run "
                + "commands there, each on its own card except in chats set to Bypass"));
        assertTrue(said, said.contains("ssh-ed25519 AAAA buddy-phone") && said.contains("authorized_keys"));
        Computers.Computer m = Computers.all(c).get(0);
        assertEquals("N-MBP n@mac.tail.ts.net each", m.name + " " + m.where() + " " + m.mode);

        assertEquals("Already computer/n-mbp = n@mac.tail.ts.net",
                edit(computer(c, "n-mbp", true, keys), "n@mac.tail.ts.net", yes));
        edit(computer(c, "n-mbp", true, keys), "n@10.0.0.2:2222", yes);
        assertTrue(cards.get(1), cards.get(1).contains("Now: n@mac.tail.ts.net\nNew: n@10.0.0.2:2222"));
        assertEquals("a replacement keeps the name's spelling", "N-MBP", Computers.all(c).get(0).name);
        assertEquals(1, Computers.all(c).size());
        String read = computer(c, "n-mbp", true, keys).read();
        assertTrue(read, read.contains("n@10.0.0.2:2222") && read.contains("ssh-ed25519 AAAA buddy-phone"));
        assertFalse("the id is never shown", read.contains(Computers.all(c).get(0).id));
        edit(computer(c, "n-mbp", true, keys), "", yes);
        assertTrue(cards.get(2), cards.get(2).contains("Now: n@10.0.0.2:2222\nNew: (deleted)"));
        assertTrue(Computers.all(c).isEmpty());
    }

    @Test
    public void aComputerThatIsNotAddedLeavesNothingBehind() throws Exception {
        android.content.Context c = FakePrefs.context();
        AtomicInteger keys = new AtomicInteger();
        SettingsTool.Asker never = card -> {
            throw new AssertionError(card);
        };
        String said = edit(computer(c, "desk", true, keys), "n@desk", card -> "DENIED: no");
        assertTrue(said, said.startsWith("Not changed."));
        assertEquals(0, keys.get());
        assertTrue(edit(computer(c, "desk", false, keys), "n@desk", never).contains("isn't installed"));
        assertTrue(edit(computer(c, "desk", true, keys), "desk.local", never).contains("takes user@address"));
        assertTrue(edit(computer(c, "x".repeat(41), true, keys), "n@desk", never).contains("1 to 40"));
        assertTrue(edit(computer(c, "a\nb", true, keys), "n@desk", never).contains("1 to 40"));
        SettingsTool.Setting noKey = SettingsTool.computer(c, "desk", () -> true, () -> {
            throw new Exception("no key");
        }, () -> null);
        assertEquals("Not changed: no key", edit(noKey, "n@desk", card -> YES));
        assertTrue(Computers.all(c).isEmpty());

        said = edit(computer(c, "desk", true, keys), "n@desk", card -> {
            Computers.add(c, new Computers.Computer("z9", "desk", "other", "n", 22, "each"));
            return YES;
        });
        assertTrue(said, said.startsWith("Not changed: computer/desk changed while the card was open (now: n@other)"));
        assertEquals("other", Computers.all(c).get(0).host);
    }

    @Test
    public void anAddSaysChangedOnlyWhenTheComputerIsThere() throws Exception {
        android.content.Context c = FakePrefs.context();
        AtomicInteger keys = new AtomicInteger();
        String said = edit(computer(c, "mac", true, keys), "n@[mac:0]", card -> {
            throw new AssertionError(card);
        });
        assertTrue(said, said.startsWith("Not changed:"));
        assertTrue(Computers.all(c).isEmpty());
        edit(computer(c, "v6", true, keys), "n@[fd7a::1]:2222", card -> YES);
        Computers.Computer m = Computers.all(c).get(0);
        assertEquals("fd7a::1 2222 n@[fd7a::1]:2222", m.host + " " + m.port + " " + m.where());
    }

    @Test
    public void spacesAroundAComputersNameAreDropped() throws Exception {
        android.content.Context c = FakePrefs.context();
        edit(computer(c, " N-MBP ", true, new AtomicInteger()), "n@mac", card -> YES);
        assertEquals("N-MBP", Computers.find(c, " N-MBP").name);
    }

    @Test
    public void lettingAComputerInIsAnsweredOnThePhoneOnly() throws Exception {
        assertTrue(SettingsTool.phoneOnly("computer/desk", "n@desk"));
        assertFalse(SettingsTool.phoneOnly("computer/desk", " "));
        assertFalse(SettingsTool.phoneOnly("device/a", "x"));
        assertFalse("removing follows Bypass as before", SettingsTool.keepsCard("computer/desk", false));
        String tool = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                "src/main/java/app/buddy/assistant/SettingsTool.java")), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(tool.contains("phoneOnly(s.name, value)\n                ? WebDevices.askOnPhone(svc, card)"));
    }
}
