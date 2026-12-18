package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** buddy_settings keys: reading a key file, masking, redaction. */
public class SettingsKeysTest {
    private static final String KEY = "ck_0123456789abcdefghijklmnopqrstuvwxyzA"; // 40 characters

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private File root() throws Exception {
        File r = Files.createTempDirectory(tmp.getRoot().toPath(), "linux").toFile();
        new File(r, "root").mkdirs();
        return r;
    }

    private static void write(File root, String path, String text) throws Exception {
        File f = new File(root, path);
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String refusal(File root, String path) {
        try {
            SettingsTool.keyFrom(root, path);
            throw new AssertionError("accepted " + path);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    // ---------------------------------------------------------------- keyFrom

    @Test
    public void keyFromReadsAbsoluteAndHomePathsAndTrims() throws Exception {
        File r = root();
        write(r, "root/k", KEY + "\n");
        assertEquals(KEY, SettingsTool.keyFrom(r, "/root/k"));
        assertEquals(KEY, SettingsTool.keyFrom(r, " ~/k "));
    }

    @Test
    public void keyFromRefusesWithoutEchoingPathOrContent() throws Exception {
        File r = root();
        File outside = tmp.newFile("outside");
        Files.write(outside.toPath(), "TOKEN-123\n".getBytes(StandardCharsets.UTF_8));
        Files.createSymbolicLink(new File(r, "root/abs").toPath(), outside.toPath());
        Files.createSymbolicLink(new File(r, "root/up").toPath(), new File("../../outside").toPath());
        new File(r, "root/dir").mkdirs();
        write(r, "root/two", KEY + "\nsecond\n");
        write(r, "root/empty", "  \n");
        write(r, "root/big", new String(new char[5000]).replace('\0', 'a'));
        write(r, "root/json", "{\"id\":\"1\",\"key\":\"composio\",\"value\":\"" + KEY + "\"}");
        write(r, "root/arr", "[\"" + KEY + "\"]");
        for (String path : new String[]{"relative/k", "sk-abc-secret-key-123", "/root/missing-sk-xyz", "/root/dir", "/root/abs",
                "/root/up", "/root/two", "/root/empty", "/root/big", "/root/json", "/root/arr", "", "/root/k\nx"}) {
            String m = refusal(r, path);
            for (String leak : new String[]{"sk-abc", "missing-sk", "TOKEN-123", KEY, "composio", "/root/"}) {
                assertFalse(path + " -> " + m, m.contains(leak));
            }
        }
    }

    // ---------------------------------------------------------------- mask, redact

    @Test
    public void maskShowsTheCredentialsLast4OnlyWhenLongAndItsLength() {
        assertEquals("…xyzA (40 characters)", SettingsTool.mask(KEY));
        assertEquals("(10 characters)", SettingsTool.mask("0123456789"));
        assertEquals("(3 characters)", SettingsTool.mask("x-consumer-api-key: abc"));
        assertEquals("(3 characters)", SettingsTool.mask("Authorization: Bearer abc"));
        assertEquals("(3 characters)", SettingsTool.mask("bearer abc"));
        assertEquals("…xyzA (40 characters)", SettingsTool.mask("x-consumer-api-key: " + KEY));
    }

    @Test
    public void redactRemovesKeyHeaderValueAndBareToken() {
        assertEquals("a … b", SettingsTool.redact("a " + KEY + " b", KEY));
        assertEquals("sent … ok", SettingsTool.redact("sent Bearer " + KEY + " ok", "Bearer " + KEY));
        assertEquals("x … y", SettingsTool.redact("x v123 y", "X-Api-Key: v123"));
        String out = SettingsTool.redact("bad Bearer abc and abc", "X-Token: Bearer abc");
        assertFalse(out, out.contains("abc"));
        assertEquals("bad … only", SettingsTool.redact("bad abc only", "Authorization: Bearer abc"));
    }

    @Test
    public void digestHidesTheKeyAndTellsKeysApart() {
        assertEquals("", SettingsTool.digest(null));
        assertEquals("", SettingsTool.digest(""));
        assertEquals(64, SettingsTool.digest(KEY).length());
        assertFalse(SettingsTool.digest(KEY).contains("ck_"));
        assertNotEquals(SettingsTool.digest(KEY), SettingsTool.digest(KEY + "x"));
    }

    // ---------------------------------------------------------------- KeySetting at the gate

    private static final String CARD = "Change Buddy's setting %1$s\nNow: %2$s\nNew: %3$s";
    private static final String YES = "APPROVED by the user. Go ahead.";
    private static final String OLD_URL = "https://old.example/sk-path-123/mcp";

    /** A map-backed record: what verify got, how often store ran. */
    private static final class Mem extends SettingsTool.KeySetting {
        String url = OLD_URL, stored;
        Exception verifyError;
        Runnable duringVerify = () -> { };
        final List<String> verified = new ArrayList<>();
        final List<String> stores = new ArrayList<>();

        Mem(File root, String file) {
            super("mcp/composio/key", "no MCP server composio", root, file);
        }

        @Override
        String target() {
            return url == null ? null : new JSONArray().put(url).toString();
        }

        @Override
        String saved() {
            return stored;
        }

        @Override
        void verify(JSONArray t, String key) throws Exception {
            verified.add(t.getString(0) + " " + key);
            duringVerify.run();
            if (verifyError != null) throw verifyError;
        }

        @Override
        String store(String key) {
            stores.add(key);
            stored = key.isEmpty() ? null : key;
            return " It lists 3 tools.";
        }
    }

    private static String change(Mem m, String value, List<String> cards, java.util.function.Supplier<String> answer) throws Exception {
        return SettingsTool.change(m, value, CARD, card -> {
            cards.add(card);
            return answer.get();
        }, Runnable::run);
    }

    private File withKey() throws Exception {
        File r = root();
        write(r, "root/k", KEY + "\n");
        return r;
    }

    @Test
    public void setAsksOneCardMasksTheKeyAndStoresIt() throws Exception {
        for (String had : new String[]{null, "old-key-0000000000"}) {
            Mem m = new Mem(withKey(), "~/k");
            m.stored = had;
            List<String> cards = new ArrayList<>();
            String r = change(m, "", cards, () -> YES);
            assertEquals(1, cards.size());
            assertTrue(cards.get(0), cards.get(0).contains("Now: " + (had == null ? "none" : "set")));
            assertTrue(cards.get(0), cards.get(0).contains("New: …xyzA (40 characters), from ~/k"));
            assertEquals(java.util.Collections.singletonList(KEY), m.stores);
            assertEquals(OLD_URL + " " + KEY, m.verified.get(0));
            assertEquals("Changed mcp/composio/key: " + (had == null ? "none" : "set") + " → …xyzA (40 characters), from ~/k It lists 3 tools.", r);
        }
    }

    @Test
    public void removeAsksOneCardAndReadsNoFile() throws Exception {
        Mem m = new Mem(new File("/nonexistent"), null);
        m.stored = "old-key-0000000000";
        List<String> cards = new ArrayList<>();
        assertEquals("Changed mcp/composio/key: set → none (the key is removed)", change(m, "", cards, () -> YES).replace(" It lists 3 tools.", ""));
        assertEquals(1, cards.size());
        assertEquals(java.util.Collections.singletonList(""), m.stores);
        assertTrue(m.verified.isEmpty());
        Mem none = new Mem(new File("/nonexistent"), null);
        String r = change(none, "", cards, () -> {
            throw new AssertionError("no card");
        });
        assertEquals("Not changed: mcp/composio/key: there is no key to remove", r);
    }

    @Test
    public void aDeniedKeyChangesAndSendsNothing() throws Exception {
        for (String answer : new String[]{"DENIED: no", "CHANGES REQUESTED: “x”", BuddyService.NOT_NOW, BuddyService.AUTO_APPROVED,
                BuddyService.RULE_APPROVED}) {
            Mem m = new Mem(withKey(), "~/k");
            List<String> cards = new ArrayList<>();
            assertTrue(answer, change(m, "", cards, () -> answer).startsWith("Not changed. "));
            assertEquals(1, cards.size());
            assertTrue(answer, m.verified.isEmpty() && m.stores.isEmpty());
        }
    }

    @Test
    public void theKeyGoesOnlyToTheCardsAddressAndAStaleWriteIsRefused() throws Exception {
        // the address is edited while the card is open
        Mem m = new Mem(withKey(), "~/k");
        String r = change(m, "", new ArrayList<>(), () -> {
            m.url = "https://new.example/mcp";
            return YES;
        });
        assertEquals(1, m.verified.size());
        assertTrue(m.verified.get(0), m.verified.get(0).startsWith(OLD_URL + " "));
        assertTrue(r, r.startsWith("Not changed: mcp/composio/key changed while the card was open"));
        assertTrue(m.stores.isEmpty());
        // ... or during verify
        Mem d = new Mem(withKey(), "~/k");
        d.duringVerify = () -> d.url = "https://new.example/mcp";
        r = change(d, "", new ArrayList<>(), () -> YES);
        assertTrue(d.verified.get(0), d.verified.get(0).startsWith(OLD_URL + " "));
        assertTrue(r, r.contains("changed while the card was open") && d.stores.isEmpty());
        // the saved key is swapped, or the record removed
        Mem k = new Mem(withKey(), "~/k");
        r = change(k, "", new ArrayList<>(), () -> {
            k.stored = "someone-elses-key";
            return YES;
        });
        assertTrue(r, r.contains("changed while the card was open") && k.stores.isEmpty());
        Mem g = new Mem(withKey(), "~/k");
        r = change(g, "", new ArrayList<>(), () -> {
            g.url = null;
            return YES;
        });
        assertTrue(r, r.contains("changed while the card was open (now: (none))") && g.stores.isEmpty());
    }

    @Test
    public void aFailedVerifyNeverShowsTheServersWordsOrTheStoredAddress() throws Exception {
        String[] words = {"400 at " + OLD_URL, "GET /sk-path-123/mcp failed", "unknown host old.example", "bad key " + KEY + " Bearer " + KEY};
        for (String w : words) {
            Mem m = new Mem(withKey(), "~/k");
            m.verifyError = new java.io.IOException(w);
            String r = change(m, "", new ArrayList<>(), () -> YES);
            assertTrue(r, r.startsWith("Not changed: mcp/composio/key: the server refused the key"));
            for (String leak : new String[]{"old.example", "sk-path-123", "https://", KEY, "400", "GET"}) assertFalse(w + " -> " + r, r.contains(leak));
            assertTrue(m.stores.isEmpty());
        }
    }

    @Test
    public void aLiteralKeyInValueIsRefusedUnreadAndUnrepeated() throws Exception {
        for (String file : new String[]{null, "~/k"}) {
            Mem m = new Mem(new File("/nonexistent"), file);
            String r = change(m, KEY, new ArrayList<>(), () -> {
                throw new AssertionError("no card");
            });
            assertTrue(r, r.startsWith("Not changed: mcp/composio/key takes its key from key_file"));
            assertFalse(r, r.contains("ck_") || r.contains("0123"));
        }
        Mem gone = new Mem(withKey(), "~/k");
        gone.url = null;
        assertEquals("Not changed: no MCP server composio", change(gone, "", new ArrayList<>(), () -> YES));
    }

    @Test
    public void noStringTheToolReturnsHoldsMoreThanTheLast4() throws Exception {
        for (String line : new String[]{"x-consumer-api-key: " + KEY, "Authorization: Bearer " + KEY, KEY}) {
            File r = root();
            write(r, "root/k", line);
            Mem m = new Mem(r, "~/k");
            m.stored = line;
            List<String> cards = new ArrayList<>();
            String all = m.read() + "\n" + m.line() + "\n" + m.view(m.get()) + "\n" + change(m, "", cards, () -> YES) + "\n" + String.join("\n", cards);
            all += "\n" + change(m, "", cards, () -> { // approved again: the same
                m.url = null;
                return YES;
            }) + String.join("\n", cards);
            for (String leak : new String[]{KEY.substring(0, 36), "ck_0123", "x-consumer-api-key", OLD_URL, "Bearer"}) {
                assertFalse(leak + " in: " + all, all.contains(leak));
            }
            assertTrue(all, all.contains("…xyzA (40 characters)"));
        }
    }

    // ---------------------------------------------------------------- a new MCP server with its key

    private static final String URL = "https://connect.composio.dev/mcp";

    @Test
    public void aNewServerWithAKeyShowsItMaskedOnOneCardAndADenialChangesNothing() throws Exception {
        for (String line : new String[]{KEY, "x-consumer-api-key: " + KEY}) {
            File r = root();
            write(r, "root/.config/composio/key", line + "\n");
            SettingsTool.Setting set = SettingsTool.mcp(null, "composio", null, false, r, "~/.config/composio/key");
            List<String> cards = new ArrayList<>();
            String reply = SettingsTool.change(set, URL, CARD, card -> {
                cards.add(card);
                return "DENIED: no";
            }, Runnable::run);
            assertEquals("Not changed. DENIED: no", reply);
            assertEquals(1, cards.size());
            assertEquals("Change Buddy's setting mcp/composio\nNow: (none)\nNew: add the server at " + URL
                    + " with the key …xyzA (40 characters), from ~/.config/composio/key", cards.get(0));
            assertEquals(null, McpServers.find("composio"));
        }
        assertEquals("x-consumer-api-key", McpServers.header("x-consumer-api-key: " + KEY)[0]);
        assertEquals(KEY, McpServers.header("x-consumer-api-key: " + KEY)[1]);
        String[] nn = SettingsTool.mcp(null, "composio", null, false, null, null).card(null, URL);
        assertEquals("add the server at " + URL + " (no key)", nn[1]);
    }

    @Test
    public void aKeyFileIsRefusedBeforeItIsReadWhenTheServerExistsOrTheAddressIsBad() throws Exception {
        McpServers.S s = new McpServers.S("notes");
        try {
            SettingsTool.mcp(null, "notes", s, true, new File("/nonexistent"), "~/k").check("on");
            throw new AssertionError("accepted");
        } catch (IllegalArgumentException e) {
            assertEquals("mcp/notes exists: set its key with mcp/notes/key", e.getMessage());
        }
        try {
            SettingsTool.mcp(null, "composio", null, false, new File("/nonexistent"), "~/k").check("ftp://x");
            throw new AssertionError("accepted");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().startsWith("the address must be https://"));
        }
    }

    // ---------------------------------------------------------------- linuxCaller

    @Test
    public void onlyCallersWhoCanReadLinuxMayPassAKeyFile() {
        Sessions.Session on = new Sessions.Session("aaa", "claude"), off = new Sessions.Session("bbb", "claude");
        on.dev = true;
        assertTrue(SettingsTool.linuxCaller(null, null));
        assertTrue(SettingsTool.linuxCaller("aaa", on));
        assertFalse(SettingsTool.linuxCaller("bbb", off));
        assertFalse(SettingsTool.linuxCaller("zzz", null));
    }

    @Test
    public void glassesKeyIsGeneratedOnlyAfterApprovalAndNeverShown() throws Exception {
        assertTrue(SettingsTool.keepsCard("glasses/key", false));
        assertEquals("glasses/key", SettingsTool.find(null, "glasses/key").name);
        String refused = new SettingsTool(null).call(new JSONObject().put("name", "glasses/key").put("key_file", "~/k"));
        assertTrue(refused.startsWith("key_file goes with"));

        List<String> calls = new ArrayList<>(), cards = new ArrayList<>();
        String[] saved = {null}, clip = {null};
        SettingsTool.Setting s = SettingsTool.glassesKey(() -> saved[0], key -> {
            calls.add("copy");
            clip[0] = key;
        }, key -> {
            calls.add("save");
            saved[0] = key.isEmpty() ? null : key;
        }, () -> calls.add("close"));
        SettingsTool.Asker yes = card -> {
            cards.add(card);
            return YES;
        };
        assertTrue(s.read().startsWith("glasses/key = none"));
        for (String v : Arrays.asList(KEY, " ", "NEW", "on")) {
            String r = SettingsTool.change(s, v, CARD, yes, Runnable::run);
            assertTrue(r.startsWith("Not changed:"));
            assertFalse(r.contains(KEY));
        }
        assertTrue(cards.isEmpty());
        assertEquals("Not changed. DENIED", SettingsTool.change(s, "new", CARD, c -> "DENIED", Runnable::run));
        assertTrue(calls.isEmpty());
        for (int i = 0; i < 2; i++) {
            String old = saved[0];
            String result = SettingsTool.change(s, "new", CARD, yes, Runnable::run);
            assertEquals(Arrays.asList("copy", "save", "close"), calls);
            calls.clear();
            assertTrue(saved[0].matches("[0-9a-f]{48}"));
            assertEquals(saved[0], clip[0]);
            assertNotEquals(old, saved[0]);
            assertTrue(s.read().startsWith("glasses/key = set"));
            assertTrue(result.contains("Access Token (SSE)") && result.contains("Gateway WS URL") && result.contains("SSE Chat URL"));
            for (String out : Arrays.asList(result, s.read(), cards.get(i))) {
                assertFalse(out.contains(saved[0]));
                if (old != null) assertFalse(out.contains(old));
            }
        }
        assertTrue(cards.get(0), cards.get(0).contains("the chat you used last") && cards.get(0).contains("also Bypass"));
        String removed = SettingsTool.change(s, "", CARD, yes, Runnable::run);
        assertEquals(Arrays.asList("save", "close"), calls);
        assertEquals(null, saved[0]);
        assertTrue(s.read().startsWith("glasses/key = none"));
        assertFalse(removed.contains(clip[0]) || cards.get(2).contains(clip[0]));
    }

    @Test
    public void glassesKeyChangedDuringApprovalCannotBeOverwritten() throws Exception {
        String[] saved = {KEY};
        SettingsTool.Setting s = SettingsTool.glassesKey(() -> saved[0],
                key -> { throw new AssertionError("copied"); }, key -> { throw new AssertionError("saved"); },
                () -> { throw new AssertionError("closed"); });
        String result = SettingsTool.change(s, "new", CARD, card -> {
            saved[0] = KEY + "2";
            return YES;
        }, Runnable::run);
        assertTrue(result.contains("changed while the card was open (now: set)"));
        assertFalse(result.contains(KEY));
    }

    @Test
    public void glassesKeyFailureLeavesTheOldKeyAndSocketsAlone() throws Exception {
        for (boolean copyFails : new boolean[]{true, false}) {
            String[] saved = {KEY}, clip = {null};
            SettingsTool.Setting s = SettingsTool.glassesKey(() -> saved[0], key -> {
                clip[0] = key;
                if (copyFails) throw new IllegalStateException(key);
            }, key -> {
                if (copyFails) throw new AssertionError("saved after a failed copy");
                throw new Exception(key);
            }, () -> { throw new AssertionError("closed after failure"); });
            String r = SettingsTool.change(s, "new", CARD, card -> YES, Runnable::run);
            assertTrue(r.startsWith("Not changed: Couldn't " + (copyFails ? "copy" : "save")));
            assertTrue(r.contains(copyFails ? "open connections still work" : "copied key won't work"));
            assertFalse(r.contains(clip[0]) || r.contains(KEY));
            assertEquals(KEY, saved[0]);
        }
    }

    @Test
    public void theElevenLabsKeyComesFromAFileIsNeverShownAndGoesWithAnEmptyValue() throws Exception {
        File r = root();
        write(r, "root/el", KEY);
        String[] saved = {null};
        SettingsTool.KeyStore store = k -> saved[0] = k.isEmpty() ? null : k;
        SettingsTool.Setting s = SettingsTool.elevenKey(() -> saved[0], store, r, "/root/el");
        List<String> cards = new ArrayList<>();
        assertTrue(SettingsTool.change(s, KEY, "%1$s %2$s %3$s", card -> "APPROVED", Runnable::run).startsWith("Not changed:"));
        assertEquals("Not changed. DENIED", SettingsTool.change(s, "", "%1$s %2$s %3$s", card -> {
            cards.add(card);
            return "DENIED";
        }, Runnable::run));
        assertEquals(null, saved[0]);
        String done = SettingsTool.change(s, "", "%1$s %2$s %3$s", card -> {
            cards.add(card);
            return "APPROVED by the user. Go ahead.";
        }, Runnable::run);
        assertEquals(KEY, saved[0]);
        SettingsTool.Setting remove = SettingsTool.elevenKey(() -> saved[0], store, r, null);
        assertTrue(remove.read().contains("= set"));
        String gone = SettingsTool.change(remove, "", "%1$s %2$s %3$s", card -> {
            cards.add(card);
            return "APPROVED by the user. Go ahead.";
        }, Runnable::run);
        assertEquals(null, saved[0]);
        assertTrue(remove.read().contains("= none"));
        for (String said : new String[]{done, gone, s.read(), String.join("\n", cards)}) assertFalse(said, said.contains(KEY));
    }
}
