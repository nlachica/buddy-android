package app.buddy.assistant;

import static org.junit.Assert.*;

import java.util.HashMap;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class AgentSwitchModelsTest {
    private Map<String, String[][]> live, saved;

    @Before @SuppressWarnings("unchecked") public void catalogues() throws Exception {
        java.lang.reflect.Field field = Models.class.getDeclaredField("live");
        field.setAccessible(true);
        live = (Map<String, String[][]>) field.get(null);
        saved = new HashMap<>(live);
        Models.set("claude", "[[\"claude-one\",\"Claude One\",\"low,high\"]]");
        Models.set("codex", "[[\"codex-one\",\"Codex One\",\"\"]]");
    }

    @After public void restoreCatalogues() {
        live.clear();
        live.putAll(saved);
    }

    @Test public void freshIdleSwitchReadsCodexDefaults() {
        Sessions.Session s = new Sessions.Session("a", "codex");
        assertSame(s, Models.forDisplay(s));
        assertEquals("", s.model);
        assertEquals("", s.effort);
        assertEquals("", s.actualModel);
        assertEquals("codex-one", Models.example(s.backend));
        assertTrue(Models.has(s.backend, "codex-one"));
        assertFalse(Models.has(s.backend, "claude-one"));
        assertEquals("codex", ChatUsage.key(s));
    }

    @Test public void queuedModelReplacesRunningLabel() {
        Sessions.Session s = new Sessions.Session("a", "claude");
        s.running = true;
        s.model = "claude-old";
        s.nextAgent = "codex";
        s.nextModel = "codex-new";
        assertEquals("codex-new", Models.shownModel(s));
    }

    @Test public void agentOnlyPickPreviewsDefaultsThroughTheDelay() {
        Sessions.Session s = new Sessions.Session("a", "claude");
        s.title = "Project";
        s.lite = true;
        s.running = s.auto = true;
        s.model = "claude-one";
        s.effort = "high";
        s.actualModel = "claude-actual";
        s.ctxUsed = 80;
        s.ctxWindow = 100;
        s.nextAgent = "codex";
        for (boolean running : new boolean[]{true, false}) {
            s.running = running;
            Sessions.Session next = Models.forDisplay(s);
            assertSame(next, Models.forDisplay(next));
            assertEquals(s.id, next.id);
            assertEquals(s.title, next.title);
            assertEquals("codex", next.backend);
            assertEquals("codex", ChatUsage.key(next));
            assertEquals("codex-one", Models.example(next.backend));
            assertEquals("", next.model);
            assertEquals("", next.effort);
            assertEquals("", next.actualModel);
            assertEquals(-1, Models.contextPercent(next));
            assertFalse(Auto.applies(null, next));
            assertEquals("claude", s.backend);
            assertEquals("claude-one", Models.effective(s));
            assertEquals("high", s.effort);
            assertEquals("claude-actual", s.actualModel);
            assertEquals(80, Models.contextPercent(s));
            assertTrue(s.auto);
            assertNull(s.nextModel);
        }

        s.nextAgent = "opencode";
        Sessions.Session replacement = Models.forDisplay(s);
        assertEquals("opencode", replacement.backend);
        assertTrue(Lite.on(replacement));
        s.nextAgent = "";
        assertSame(s, Models.forDisplay(s));
        assertEquals("Claude One", Models.shownModel(s));
    }

    @Test public void queuedModelWithNoEffortHidesClaudeLevels() {
        Sessions.Session s = new Sessions.Session("a", "claude");
        s.model = "claude-one";
        s.nextAgent = "codex";
        s.nextModel = "codex-one";
        assertNull(Models.efforts(s));
        assertEquals("Codex One", Models.shownModel(s));
        s.nextModel = "";
        assertEquals("", Models.forDisplay(s).model);
        assertEquals("", s.nextModel);
    }
}
