# Plan review: 051-glasses-full-replies
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.3-astra)
F1 [major] Missing Glasses chat exposes another chat - The fallback and its test (plan.md:27-31,124) explicitly select the current chat when the saved ID is unset or deleted (Prefs.java:31-33, Sessions.java:492-497). That puts unrelated replies on the HUD despite brief.md:25, including immediately after deleting the Glasses chat. -> Return no reply when the saved chat is absent. Test both cases with a fresh reply in another current chat, preserve the incognito placeholder, and update the guide accordingly.
F2 [major] A finished turn can stay behind Thinking until it expires - The plan equates a running session with an unfinished turn (plan.md:29-30,124). ChatHub.java:2221-2225,2521-2523 explicitly supports a completed result with a background job keeping the process alive. Glasses.java:160 hides the answer for that entire time, potentially over 60 seconds. -> Use the existing turnOver signal when deciding Thinking. Test a result while running remains true, followed by a new live turn.
F3 [major] Repeated answers skip pages and unrelated notes revive expired replies - Turned matches by text alone (plan.md:60-64), so asking for the same long list again after reaching its end starts on the last page with no way back. Session.updated advances on every message, including an agent-switch note (Sessions.java:542-554, ChatHub.java:1116), so even an old answer reconstructed from history can reappear. -> Bind paging and expiry to a specific completed answer in the selected chat. Use a stable answer identity and completion time independent of later notes, and test identical successive answers and a NOTE after expiry.
F4 [major] The fit check can pass while text is lost - The plan rejoins estimated rows and tests them with the same estimator (plan.md:48-58,126). The plugin writes a fixed 580 by 260 box (glasses/plugin/plugin.js:21-22). The plan already predicts wide text will overflow (plan.md:152-154), and splitting a 60-digit ruler at 30 then inserting a space changes the measurement and the original token. -> Preserve hard splits without inserting spaces into words, budget conservatively for wide glyphs and the count line, and test exact reconstruction of long tokens. Check actual page boundaries with numbered full-width rows and wide Latin text on the HUD, keeping fit unverified until every row is visible.
F5 [major] A next-page click can start recording - If a page saying “click for more” expires or is replaced before its click arrives, the non-reply or unknown-version branches start Talk (plan.md:66-74,126). The plugin sends the version it drew while a replacement is pending (glasses/plugin/buddy.js:78-82,113). Glasses.java:187-225 then listens and can send speech without a deliberate talk click. -> Make non-final page versions identifiable, for example with an opaque prefix the installed plugin echoes. Ignore stale page clicks even after expiry or replacement. Test both through handle() with zero microphone starts and retain talk on a matching last page.
F6 [major] Redirecting Talk can cancel a queued request - Done-when 1 covers turns in the Glasses chat, so it does not require changing where clicks send speech (brief.md:29-30, plan.md:33-36,170-174). If redirected to a background Glasses chat waiting for Auto, sendTalk calls send, which ends the wait and replaces its prompt (ChatHub.java:396-398,832-838). The existing Hi Memo path guards against exactly this loss (GlassesLink.java:519-525). -> Keep the existing destination unless Nicholas selects the change. If selected, guard the background destination before sending, return a busy message when unsafe, and test that a queued request survives.
F7 [minor] The proposed cache lasts one request - McpServer.java:390 constructs a new Glasses.Real for every call, so its raw/plain pair (plan.md:43-44,162) cannot prevent repeated conversion across polls and clicks. -> Skip conversion for hidden, unfinished and expired replies first. Drop the cache unless needed, or reuse the prepared pages for the active answer only.
VERDICT: REVISE

### Planner response (round 1)
F1: accepted - the fallback to the current chat is gone. The glasses show the reply of the saved Glasses chat only
(`sessions.find(Prefs.glassesChat(c))`); unset or deleted gives no reply and no Thinking (listening, a card and a note
show as before). An incognito Glasses chat keeps "The reply is on the phone". Tests for both cases with a fresh reply
in another chat; the guide says that without a Glasses chat no reply shows. (plan Design 1, Test plan 1)
F2: accepted - Thinking is `running && !turnOver` (one `Glasses.thinking(ses)`), so a finished turn whose process a
background job keeps alive shows its reply. Test: a result with `running` still true shows the reply, the next live
turn shows Thinking. (Design 1)
F3: accepted - `Sessions.Msg` has no time and `Session.updated` moves with every message, so the reply no longer uses
either. `Glasses.shown` holds the answer the glasses are on: the Glasses chat's last answer message (by identity),
when it was heard, the page and the page-turn time. Real's existing ChatHub listener feeds it (`Glasses.heard`): a
USER message clears it, an answer message starts a new one at page 1, a later message of the same turn moves its
clock, a note in an idle chat changes nothing. A reply shows only while `shown` is the chat's last answer message, so
history (after a restart, or from before the plugin's first look) never shows. Tests: the same long answer twice
starts at 1/n again; a NOTE after the expiry stays idle. (Design 3, 5)
F4: accepted - pieces of a cut word are joined without a space inside a page, and a word is cut only where it
crosses a page end; a code point from U+1100 up counts as two columns; the count line is one of the `PAGE_LINES`
rows. Tests assert literal pages and a literal column bound, and that a 200-character token's pages concatenate back
to it. The device check is now numbered 30-character rows, one set of digits and one of `W`; fit stays "unverified"
in verify.md until every row is seen. Defaults stay 5 x 30, the small end of the estimate. (Design 4, Test plan)
F5: accepted - the `v` of a page that says "click for more" starts with `p` (never a hex digit); the installed
plugin echoes `v` as it got it. A click whose `v` starts with `p` turns the page when that page is the one shown and
is otherwise ignored, also after the page expired or was replaced: it never opens the microphone. This replaces the
"another page of this reply" rule. Tests through `handle()`: expired and replaced, zero listening starts; the last
page's own click still talks. (Design 6)
F6: accepted - a click keeps talking to the open chat, as today; `ChatHub` is not touched. Cost, stated in the guide
and put to Nicholas as question 1 with "keep" as the recommendation: a click's reply shows on the glasses only when
the open chat is the Glasses chat (it is read aloud either way). If he picks the redirect, it comes with the
`GlassesLink.refuses` guard and its test. (Design 2, Questions)
F7: accepted - the pair in `Real` is dropped. The plain text is made only for a reply that will be drawn (not
incognito, not thinking, not expired) and kept on `shown`, which is static, so once per answer. Test: the converter
runs once over several looks and never for a hidden, unfinished or expired reply. (Design 3)

## Round 2 - Plan Reviewer (gpt-6.3-astra)
F1 [major] A finished reply can expire before its first page appears - The clock advances only on messages (plan.md:45-55,74-76). After BUDDY text and a STEP, a tool can take 90 seconds and the turn can finish silently. With gotText set, a successful result adds no message, and buddy_done can also just change state (ChatHub.java:2318-2320,2385-2394,2446-2476). Thinking hid the reply the whole time, so the first eligible poll returns idle. The test at plan.md:145 puts the delay before the STEP and misses this case. -> Mark an answer received while thinking as pending. Stamp it once when the existing onChatsChanged listener sees that turn finish (turnOver or no longer running). Test a 90-second gap after the last STEP with no further message, both with and without a live background job, then confirm later changes cannot renew expiry.
F2 [major] A failed display update can still turn a page click into a voice send - The installed plugin sets v before drawing, clears drawnV after three failed writes and posts drawnV || v (glasses/plugin/buddy.js:32-36,78-82,107-113). I reproduced this in Node with page 1/2 visible and all three replacement draws returning BUSY. A click posted the unseen last page's version, or the idle version after expiry. Neither starts with p, so plan.md:78-87 starts the microphone and can send speech (Glasses.java:187-205). An unseen middle page would be skipped. -> In the updated plugin, suppress clicks until a state draw succeeds and retry failed draws. Test failed middle, last and idle replacements followed by recovery. Require that fix for the shared click mapping, for example by enabling page prompts only for clients advertising support. Update the re-import guidance and question 2 accordingly.
F3 [minor] Replaced replies can share a page version - Two answers with the same first page and page count but different later text get the same prefixed hash (Glasses.java:145-150, plan.md:78-84). If a click on the old page arrives after replacement, the fresh look and shown.key both refer to the new answer, so the click advances it. This needs matching content and a delayed click, and the visible first page is identical, so the impact is limited to unexpected navigation. -> Include a per-answer sequence in the version of a page with more text and test replacement with an identical first page.
VERDICT: REVISE

### Planner response (round 2)
F1: accepted - the 60 s start when the reply can first be seen. An answer message heard while its chat is thinking
makes `shown` `pending`; a pure `Glasses.settle(shown, ses, now)` stamps `at = now` once the chat is no longer
thinking (`turnOver`, or not running) and clears `pending`, so nothing later renews it. The listener's
`onChatsChanged` calls it (`ChatHub.changed()` closes every agent event, after `trackTurn` and `buddy_done`,
ChatHub.java:2250,2476), and `Real.look()` calls it before filling, so a turn end that reached no listener still
counts. The rule "a later message of the turn moves the clock" is gone; `settle` covers it. Tests: BUDDY, STEP, 90 s
with nothing, then the turn ends with no message, once with `turnOver` and `running` still true (a background job)
and once with `running` false: `reply` with 60 s left; a second `settle` and a NOTE 30 s later leave the expiry
where it was. (Design 3, Step 2, Test plan)
F2: accepted for the plugin; the gate is rejected as the default and put to Nicholas (question 3). Plugin 0.1.1
changes `buddy.js`: `drawnV` is what the display holds (a state's `v` once written, empty for the plugin's own
messages, unknown after a failed write), a click posts `drawnV` and nothing while it is unknown, and a failed state
write forgets `v` so the next poll answers at once and the write is tried again. Tests in `buddy.test.mjs`: page 1
up, then a middle page, the last page and idle each fail their three writes: no click is posted; the next poll
carries no `v`, draws, and a click then posts that `v`; a click on one of the plugin's own messages and one after a
redraw still post. Not gated, because paging would then do nothing until a re-import through Desktop Studio on a
computer (research, "Plugin re-import"; the brief's context is the plugin already on the glasses, and done-when 5
leaves "required or not" open). With 0.1.0 the case needs three failed writes in a row at a page change and then a
click, and its worst result is the microphone opening as any click did in 039. `glasses/README.md` and the guide
say so and recommend the re-import. The gate (page only for a plugin that says it is 0.1.1) is question 3's other
option, with what it costs. (Design 7, Step 3, Risks, Questions)
F3: rejected - the delayed click lands on a new answer whose first page and count are, character for character,
what the wearer is looking at, and it turns to the page that follows it: nothing unseen is skipped, which is what
done-when 2 asks of a click. A per-answer number in `v` would drop that click and draw the same text again. Noted
under Alternatives.

## Round 3 - Plan Reviewer (gpt-6.3-astra)
F1 [major] A waiting card can hide a finished reply for its entire lifetime - The revised settle starts the 60 s as soon as Thinking ends (plan.md:51-58,80-82). A card from any chat still wins every poll (Glasses.java:157-164,421-424), and ordinary approvals can wait five minutes (BuddyService.java:1273-1276). If another chat's card is up when the Glasses reply finishes and is answered 90 s later, the paired plugin goes from waiting straight to idle without ever receiving page 1. This breaks brief.md:29-34. -> Keep card priority and pause the reading clock while a card covers a pending or still-live reply. Test a turn finishing behind a 90 s card, then page 1 with time to read it, and ensure a card cannot revive an already expired answer.
F2 [major] A successful redraw can turn a page click into a voice send on 0.1.0 - New evidence for round 2 F2 contradicts the three-failed-writes premise in plan.md:221-224,249-254. Reconnect or resume calls redraw() (glasses/plugin/plugin.js:31-32), which clears drawnV even on success (glasses/plugin/buddy.js:87). I reproduced this in Node with zero failed writes. After redrawing page 1/2, I held the incoming idle draw open and pressed while “click for more” was still visible. The plugin posted the idle version (buddy.js:78-82,113). The proposed mapping starts listening and can send captured speech to the open chat (plan.md:91-93, Glasses.java:196-205,490-492). -> Use the proposed pages=1 gate by default for the shared click mapping and require the 0.1.1 import for paging. Test a successful redraw followed by a click during a pending idle or last-page write, asserting the old page version is sent and no microphone starts. Correct the re-import guidance and question 3.
VERDICT: REVISE

### Planner response (round 3)
F1: accepted - a card keeps its priority and stops the reply's clock. `Glasses.settle(shown, ses, card, now)` gets
the card as a third input (the same `pendingConfirmText() != null` the look reads): a `pending` answer is stamped
only once its chat no longer thinks **and** no card waits, so a turn that ends behind a card gets its full 60 s when
the card goes; a live answer met by a card gets `coveredAt = now`, and when the card is gone `at` and `turnedAt` move
forward by the time it was covered, so it comes back on the same page with the time it had left. An answer already
expired when the card is first seen is never marked, so a card can't bring it back. A card's opening and every way
it closes call `hub.changed()` (Bubble.java:3054, 2835, 2944, 3256, 3297, 3337), so the listener's `onChatsChanged`
sees both ends without a poll; the look settles too. Tests: a turn ending behind a card answered 90 s later gives
page 1 with 60 s; a card from T+20 s to T+110 s over a reply with a page turned gives the same page with the time
left; a card that comes after the expiry gives `idle`. `view` is not changed for it. (Design 3, Test plan)
F2: accepted - the gate is the default. Buddy pages only for a poll that carries `pages=1`, which plugin 0.1.1
sends; every other poll gets 039's view, the reply cut at 280 characters, never "click for more" and never a `v`
that starts with `p`, so with 0.1.0 no click is ever meant as "next page" and a click does what it did in 039. The
premise "three failed writes" is gone from the plan. In 0.1.1 `redraw()` no longer forgets what the display holds:
`show()` alone sets `drawnV`, when its write ends, so after a successful redraw it is the redrawn state's `v`, and
a press while the next state's write is still going posts the old page's `v`, which Buddy ignores. Tests:
`buddy.test.mjs`, page 1 (`p1`) drawn, `redraw()` done, then an idle and a last-page answer whose write is held
open: a press posts `v: "p1"`; `GlassesTest` through `handle()`, a click with `p1` while the look is idle or the
last page: `ignored`, zero listening starts; a poll without `pages=1` on a long reply: the 280 cut, and its click
talks. `glasses/README.md`, the guide and the plugin's page now say that pages need the 0.1.1 import; the rest of
the feature works with 0.1.0. Question 3 is answered (b) and gone, with questions 1 and 2 (orchestrator ruling).
(Design 5, 7, 8, Step 3, 4, Test plan)
