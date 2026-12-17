package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** A removal card removes what it was asked about, not what took its name meanwhile (038, review F18). */
public class SettingsReplacedEntryTest {

    /** The card is approved after the user, or another agent, did meanwhile. */
    private static String remove(SettingsTool.Setting s, Meanwhile meanwhile) throws Exception {
        return remove(s, "saved", meanwhile);
    }

    private static String remove(SettingsTool.Setting s, String shown, Meanwhile meanwhile) throws Exception {
        return SettingsTool.change(s, "", "%s: %s -> %s", card -> {
            assertTrue(card, card.endsWith(shown + " -> (deleted)")); // neither an id nor a routine's steps
            try {
                meanwhile.run();
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            return "APPROVED by the user.";
        }, Runnable::run);
    }

    private interface Meanwhile {
        void run() throws Exception;
    }

    private static JSONArray steps(String app) throws Exception {
        return new JSONArray().put(new JSONObject().put("action", "open_app").put("app", app));
    }

    @Test
    public void aRoutineSavedAnewStays() throws Exception {
        Context c = FakePrefs.context();
        assertNull(Routines.save(c, "Night", "", steps("Clock"), false));
        String said = remove(SettingsTool.routine(c, "Night"), () -> assertNull(Routines.save(c, "Night", "", steps("Maps"), true)));
        assertTrue(said, said.startsWith("Not changed: routine/Night changed while the card was open (now: saved)"));
        assertTrue(Routines.find(c, "Night") != null);
    }

    @Test
    public void aRunMeanwhileIsNoChange() throws Exception {
        Context c = FakePrefs.context();
        assertNull(Routines.save(c, "Night", "", steps("Clock"), false));
        remove(SettingsTool.routine(c, "Night"), () -> Routines.ran(c, "Night", 0));
        assertNull(Routines.find(c, "Night"));
    }

    @Test
    public void aComputerConnectedAnewStays() throws Exception {
        Context c = FakePrefs.context();
        Computers.add(c, new Computers.Computer("a1", "desk", "one.local", "n", 22, "each"));
        String said = remove(SettingsTool.computer(c, "desk"), "n@one.local",
                () -> Computers.add(c, new Computers.Computer("b2", "desk", "two.local", "n", 22, "each")));
        assertTrue(said, said.startsWith("Not changed: computer/desk changed while the card was open"));
        assertEquals("b2", Computers.all(c).get(0).id);
        remove(SettingsTool.computer(c, "desk"), "n@two.local", () -> { });
        assertTrue(Computers.all(c).isEmpty());
    }
}
