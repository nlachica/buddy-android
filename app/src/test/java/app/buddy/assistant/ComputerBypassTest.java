package app.buddy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** 042: run_on_computer follows the chat's approval mode. */
public class ComputerBypassTest {
    private int cards, runs;

    /** Tools.computerRun with what BuddyService.askConfirm does stood in: the card is counted, not shown. */
    private String run(String command, String mode, boolean ruleRun, boolean yes) throws Exception {
        cards = 0;
        runs = 0;
        return Tools.computerRun(command, bypass -> {
            if (Bypass.skips(bypass, mode, ruleRun)) return BuddyService.BYPASSED;
            cards++;
            return yes ? "APPROVED" : "DENIED: no";
        }, () -> {
            runs++;
            return "output";
        });
    }

    private void counts(int expectedCards, int expectedRuns, String about) {
        assertEquals(about, expectedCards, cards);
        assertEquals(about, expectedRuns, runs);
    }

    @Test
    public void bypassRunsWithoutACard() throws Exception {
        assertEquals("output", run("git status", "bypass", false, false));
        counts(0, 1, "bypass");
    }

    @Test
    public void theOtherModesCardAndADenyRunsNothing() throws Exception {
        for (String mode : new String[]{"", "routine", "strict"}) {
            assertEquals("output", run("git status", mode, false, true));
            counts(1, 1, mode);
            assertEquals("Not run. DENIED: no", run("git status", mode, false, false));
            counts(1, 0, mode);
        }
    }

    @Test
    public void secretsAndMoneyStillAskInBypass() throws Exception {
        for (String command : new String[]{"cat ~/.ssh/id_ed25519", "gh auth token", "cat .env", "echo payment"}) {
            run(command, "bypass", false, false);
            counts(1, 0, command);
            run(command, "bypass", false, true);
            counts(1, 1, command);
        }
    }

    @Test
    public void aRulesRunAsksEvenInBypass() throws Exception {
        run("git status", "bypass", true, false);
        counts(1, 0, "rule run");
    }

    /** The wiring the stand-ins above replace, read from the source. */
    @Test
    public void runOnComputerRefusesRulesFirstAndPassesBypassOn() throws Exception {
        File f = new File("src/main/java/app/buddy/assistant/Tools.java");
        if (!f.isFile()) f = new File("app/" + f.getPath());
        String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        String body = s.substring(s.indexOf("private String runOnComputer("));
        body = body.substring(0, body.indexOf("\n    }\n"));
        int refused = body.indexOf("if (outsideRun()) return"), ran = body.indexOf("computerRun(");
        assertTrue(body, refused >= 0 && ran > refused);
        assertTrue(body, body.contains("bypass -> svc.askConfirm(") && body.contains("command), false, bypass)"));
    }
}
