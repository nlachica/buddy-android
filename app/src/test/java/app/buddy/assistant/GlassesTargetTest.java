package app.buddy.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 049: which chat a Hi Memo question goes to. */
public class GlassesTargetTest {
    @Test
    public void onlyTheUsersOwnSendCountsAsUsingAChat() {
        assertTrue(ChatHub.counts(true, false, false, false, false));
        assertFalse("Buddy's own send (a team's kickoff)", ChatHub.counts(false, false, false, false, false));
        assertFalse("scheduled", ChatHub.counts(true, true, false, false, false));
        assertFalse("a rule's run", ChatHub.counts(true, false, true, false, false));
        assertFalse("the leader carrying on", ChatHub.counts(true, false, false, true, false));
        assertFalse("a Hi Memo question", ChatHub.counts(true, false, false, false, true));
    }
}
