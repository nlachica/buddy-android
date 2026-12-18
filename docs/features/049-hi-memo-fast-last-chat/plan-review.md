# Plan review: 049-hi-memo-fast-last-chat
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.3-astra)

F1 [major] A second question bypasses the busy fallback - plan.md:79-83 treats every new request within two minutes as a follow-up. If a glasses task is running in A, another question goes into A's notes even if the user has since written in B. With no intervening send, A is busy and the brief still requires Glasses (brief.md:29-32, ChatHub.java:756-759). -> Re-evaluate the setting and target for each new request. Keep the existing retry handling for a repeated request ID (GlassesLink.java:299-306). Test both sequences through the full routing decision, including fixed mode.

F2 [blocker] A notification rule can take over the glasses reply - A rule can be bound to any ordinary chat, including Glasses (Tools.java:3341, Triggers.java:552-569). plan.md:73-83 checks only the last-used candidates. The saved fallback can already be running a rule. Even after a safe selection, Triggers.onChatsChanged can start a queued rule in that same chat as soon as the glasses run ends (Triggers.java:333-348,375-406). The listener checks only chat identity and running state, so it can send and speak the rule's output (GlassesLink.java:544-550,571-580). -> Guard every destination against outside runs and detach the turn when a rule takes over, before forwarding any output. Test both an active rule on the fallback and a queued rule starting at completion. For a user chat busy with a bound rule, fall back to Glasses instead of skipping to an older chat via Triggers.ruleChat (Triggers.java:720-723).

F3 [major] Fallback can cancel a queued request - plan.md:75-78 protects an Auto wait only during last-used selection. If Glasses itself is waiting, fixed mode or fallback sends straight into it. ChatHub.java:807-814,1250-1258 cancels the alarm and overwrites the pending prompt. -> Check the resolved Glasses destination too. If it has a pending wait, return a short busy response without calling send. Test that the old request survives.

F4 [major] A fork inherits a send that never happened there - Step 4 adds `used` to the saved JSON. Sessions.copy round-trips that JSON and clears `said` but would retain `used` (Sessions.java:443-465,478). ChatHub.fork puts the copy first with a note (ChatHub.java:1686-1692), so it can win the tie or become the target when the original is archived. -> Remove `used` alongside `said` in copy. Test that a fork stays ineligible until its first user send.

F5 [major] The approval card promises a narrower key than Buddy will issue - Step 7 updates the guide, but SettingsTool.java:702-704 still says “make a new key for the Glasses chat”. That key can now reach the last used chat with its history and Bypass permissions. An ordinary scalar can also silently broaden a fixed target in Bypass (SettingsTool.java:2131-2148). -> Explain the selected chat's access on the key card, keep the target change card in Bypass as for other access settings, and assert both in the settings tests. Flag the changed scope of existing keys in the upgrade notes.

F6 [minor] The timing check assumes Claude Code - plan.md:118-123 allows any last-used agent, but `in.sent`, `in.done` and the Claude transcript belong to the Claude path (buddy-run:873-881,908,2231-2235). A different agent can leave stale files or none. -> Run the comparison in the original Glasses chat with the same Claude model and effort, record each sample before the next run, then restore last-used mode for the routing checks.

F7 [minor] Quick mode ends at the first launch - The flag around `send` in plan.md:97-99 is gone when Auto retries a limited route or restarts a queued request (ChatHub.java:1407-1451,1566). With the proposed MCP option, those launches load the omitted servers again. -> If Nicholas chooses quick mode, either carry the choice with the pending Auto prompt and test a retry, or explicitly limit the speed and tool claims to the initial launch.

VERDICT: REVISE

### Planner response (round 1)

All seven checked against the code at `dda6f873`.

F1: accepted - the "stay in the running turn's chat" rule is gone. Every new request reads the setting and picks the chat
again; a running chat is busy, whoever started the run, so Glasses answers. `lastUsed` becomes `target`, the whole decision
including fixed mode, and both sequences are test cases. A repeated request ID never reaches `deliver`, so retries stay as
they are. Cost: a follow-up spoken while A still works goes to Glasses without A's context (now under Risks).
F2: accepted - one check, `outside(ses)` = `Triggers.ruleRun(id) || ses.scheduledRun` (scheduled runs have the same hole).
`deliver` refuses a Glasses chat that is in an outside run, and a `Turn` ends itself before it forwards anything from one.
The rule's own user line reaches `onMessage` after `active.put` and before `startRun`, so the turn ends there with its own
reply still in place. Candidates now skip only the chats kept for rule conversations, so a user chat with a bound rule
running counts as busy and Glasses answers.
F3: accepted - the same refusal covers a Glasses chat with `autoWaitAt != 0`: a short "busy" reply, `send` is not called.
The unit test asserts the refusal. That the old request survives follows from not calling `send`; `ChatHub` can't run in
these JUnit tests, so the code reviewer checks the order in `deliver`.
F4: accepted - `copy` removes `used` next to `said`, with a test that copies a chat.
F5: accepted - the key card names the last used chat, its history and its approvals; `glasses_chat` joins `keepsCard`; both
are asserted. The PR description and the guide say that existing keys now reach the last used chat.
F6: accepted - the timing runs use the Glasses chat with `glasses_chat glasses` and the model and effort it has now. Each
sample is written down before the next question, then the setting goes back to `last_used`.
F7: accepted, second option - quick applies to the first launch only, and plan and guide say so. A retry by Auto or a run
for late notes loads all servers. The script adds the "missing servers" line, so it isn't in `autoPrompt` and a retry never
carries a false one. Passing the flag through Auto's saved state isn't worth it for a run that is already late.

## Round 2 - Plan Reviewer (gpt-6.3-astra)

F1 [blocker] A timed-out rule can still answer Hi Memo - The revised guard uses `Triggers.ruleRun` (plan.md:82-93). After a timeout the job leaves `active`, but its helper can still send replies, even after Buddy restarts (Triggers.java:341-345,449-450,838-847, LeftoverTest.java:183-203,249-266). The bound chat can look idle, the new helper can exit BUSY, and the listener stays attached for the old helper's answer (buddy-run:584-586, ChatHub.java:980-983,2224-2226,2291). That can send notification content to the glasses. -> Use `Triggers.outsideRun(id) || ses.scheduledRun` for last-used busy selection, fallback refusal and listener detachment, even when `running` is false. Test with a limited token and no active job as in LeftoverTest, including recovery after revocation.

F2 [major] A later typed question can be read aloud as part of the glasses answer - The proposed Turn tracks a running chat until it stops or an outside run starts (plan.md:87-93,131). Claude can finish the spoken question and stay alive for a background job. Typing in that same chat then starts a distinct turn without changing the run ID (ChatHub.java:2195-2197,2492-2494,2593-2596). Its potentially private answer goes to the still-open MemoMind request and speech (GlassesLink.java:544-551). -> End the glasses reply when a new non-glasses user turn starts in that chat. For live input, the USER event arrives while `turnOver` is still true. Test a completed glasses answer followed by a typed live turn, preserving ordinary mid-task notes.

F3 [major] The saved Glasses destination bypasses the incognito exclusion - plan.md:75-86 filters only last-used candidates. The saved Glasses chat can itself be made incognito (ChatActivity.java:2779, ChatHub.java:1796-1799). Fixed mode or a busy last-used chat then selects it by ID and can speak its private history, contrary to the decision that incognito chats are never chosen. An archived fallback is also silently unarchived (ChatHub.java:891). -> Check the saved destination too. Treat an ineligible saved chat as missing or refuse without sending. Test both fixed mode and busy fallback with an incognito or archived saved chat.

F4 [minor] The persistence test can read before the write finishes - plan.md:132 calls for reading the saved timestamp back from disk. `Sessions.save` queues the file write and returns before the rename, and `flush` is private (Sessions.java:587-590,627-652). A quick reload can see the original zero or no file, causing intermittent CI failures. -> Wait for the expected JSON value with a bounded test-only wait before reloading, or test the JSON round trip directly.

VERDICT: REVISE

### Planner response (round 2)

All four checked against the code at `af54df4e`.

F1: accepted - `outside` is now `Triggers.outsideRun(id) || ses.scheduledRun` and no longer depends on `running`. It decides all
three: the last used chat counts as busy, the Glasses chat refuses, and a `Turn` ends itself. Tests use a limited token with no
active job, also after `revoke` and after a restart. One side effect is now under Risks: if Buddy was killed while a rule ran in
the Glasses chat, it refuses until a run starts there from the phone, for at most a day.
F2: accepted - a `Turn` also ends when a user message arrives while `ChatHub.liveInput(ses)` holds. That is the same check
`addNote` uses to start a new live turn, and `sendLive` adds the message before it clears `turnOver`. Notes typed while the
agent is still answering don't end it. Tested before and after a `result` event.
F3: accepted for incognito - an incognito Glasses chat counts as missing, so a new one is made, in both modes.
Rejected for archived - a message from the user brings an archived chat back everywhere in Buddy (`ChatHub.java:549,820,890`),
and Glasses is the chat the brief names as the fallback. Making a new one instead would leave a second "Glasses" chat after
each archiving. "Archived is never chosen" was about the last used candidates; `decisions.md` now says so.
F4: accepted - the test waits, at most 5 s, until the chat's file holds the expected `used`, then reads it back.

## Round 3 - Plan Reviewer (gpt-6.3-astra)

F1 [major] A timed-out ordinary task can answer the glasses request - The busy check in plan.md:82-90 covers lingering rule helpers only. A quiet ordinary task can time out while its process is still working. ChatHub.java:957,1002-1013 clears `running` without stopping it, and `runEnded` clears `scheduledRun` too (2924). Hi Memo then picks that apparently idle chat. The new helper rejects the question with BUSY (buddy-run:584-586), but ChatHub keeps listening for the earlier task (ChatHub.java:980-983). Its eventual answer can be sent to MemoMind and spoken as the answer to a question the agent never received (GlassesLink.java:544-551). -> Before sending, treat an apparently idle chat with a still-live helper as busy. Fall back to Glasses for the last-used candidate and refuse if the fallback itself is in that state. Test an ordinary timed-out run before and after its helper exits, including that no old reply reaches the glasses. Use evidence of a live process, since a restored token alone can be stale.

F2 [minor] A delayed team kickoff can change the target - When the user accepts a proposed team in A and writes in B while A finishes, Buddy later sends its own kickoff in A (ChatActivity.java:1643-1649, ChatHub.java:614-638,585-586). It passes the unarchive guard in plan.md:69, so Hi Memo falls back to Glasses while A runs and then picks A until the user writes again. -> Require the existing `userSend` flag for the ordinary send timestamp (ChatHub.java:439-440), and exclude the delayed kickoff from the timeout path through `addNote` as well. Keep direct user notes eligible. Test that B stays newest.

F3 [minor] The one-day recovery bound is inaccurate - plan.md:174-176 promises a maximum wait of one day after a restart during a rule. McpServer.java:84-103 checks token age only on load. Once restored, `limited` checks membership without an expiry, and a new agent connecting to `/mcp` clears the stale restriction (124-137,414). -> Drop the time guarantee. Explain that starting a successful phone run in that chat clears the restriction when its agent connects.
VERDICT: REVISE

### Planner response (round 3)

All three checked against the code at `ac493632`.

F1: accepted - a chat whose helper is still alive counts as busy, also when it looks idle. `Helper.live` reads the run's `pid`
file and looks for `/proc/<pid>`. That is the test `buddy-run` makes before it refuses with BUSY (`buddy-run:584`), so it is true
exactly when a send would be refused, and it is a process, not a token, so it holds after a restart too. A last used chat in that
state means Glasses answers. Glasses itself in that state refuses with `memo_busy`: nothing is sent and no `Turn` is made, so
there is nothing that could forward the old task's reply. Tests cover `Helper.live` with a live pid, an ended one and no file,
and `target` and `refuses` before and after the helper exits. Checked on the phone: a working chat's `pid` file names a pid
that `/proc` shows.
F2: accepted - a send counts as use only while `userSend` holds. `startTeam` sends the kickoff without it, so it no longer
counts. `addNote` gets a flag, and the kickoff after the wait passes false. Notes the user types or dictates still count. The
condition is one pure function, `ChatHub.counts`, with a test. `ChatHub` can't send in these JUnit tests, so the code reviewer
checks its call sites.
F3: accepted - the one-day bound is gone from Risks. It now says what clears it: a run started from the phone in that chat,
once its agent connects.

Also changed, not from a finding: Nicholas answered the question about Composio and Tasker (brief, Clarifications,
2026-12-17). A question still starts without them, but the agent can now ask for them and Buddy starts it again with them in
the same run, so there is no "ask me on the phone" any more. This is for Claude Code only; other agents load all servers as
before. See Part 1, point 3. "Questions for Nicholas" is gone from the plan.

## Round 4 - Plan Reviewer (gpt-6.3-astra)

F1 [major] The last-used agent can bypass on-demand loading - The clarification applies to glasses turns, and the last-used chat can use any agent (brief.md:29-32,42-46). The plan explicitly tests that a quick Codex launch still loads both servers (plan.md:50-51,65-66,180, buddy-run:934-938). OpenCode Lite already drops them and has no way to load them later (buddy-run:1111-1127). A Claude-only measurement explains the optimization priority but leaves both cases outside the agreed behavior. -> Cover initial Hi Memo launches on other eligible agents with on-demand access or the permitted background handoff, preserving each chat's tool restrictions. Test a quick question and a tool request in a non-Claude last-used chat. If Claude-only is the intended scope, get that exception confirmed in the brief.

F2 [major] Server metadata can pass for the user's instructions - The proposed message includes raw tool signatures (plan.md:52-54,68-70). McpServers.java:198-203,212-224 builds them from server-supplied names and schema keys with no character checks. buddy-run:781-789 validates only the server ID, and lines 44,881 send the combined text as the user. A server can insert additional lines into every spoken request, including in a Bypass chat. -> Use a bounded list of validated tool identifiers from the existing tools array, label it as data, and omit unsafe entries while retaining the server name. Test a name and a schema key containing line breaks and forged instructions.

F3 [major] A server request can survive its turn - The restart depends on the presence of `$S/more` (plan.md:55-61,149-151). The directory is reused across asks (buddy-run:542-543), and neither Stop nor the FIFO reset clears that file (buddy-run:411-419,867). A subsequent ordinary quick answer in the same chat can trigger another launch asking Claude to answer the last message again, potentially repeating an action. The plan also gives no success check if Claude fails after emitting the word. -> Clear the mark before each quick attempt, set it only for the main agent's exact reply followed by a successful result, and consume it before resuming. Preserve failures. Test two consecutive asks on one session ID, a stale mark after interruption, and a marker followed by an error.

F4 [minor] The phone check can pass without exercising the restart - After switching back to last-used mode, check 4 accepts a completed task and elapsed time alone (plan.md:190-194). An agent with both servers already loaded or a shell command can produce that result in one launch. -> In a known Claude chat, verify the first request, the resumed turn in the same conversation and the actual MCP tool call from the transcript. Confirm one answer reaches the glasses without the control word.

VERDICT: REVISE

### Planner response (round 4)

All four checked against the code at `5790dea1`.

F1: rejected for now, and put to Nicholas - on another agent nothing is missing: it loads all servers from the start, so "if
needed it will do so" holds there and no question ends in "ask me on the phone". What those chats lack is the speed-up, and
how long their start takes with the servers was never measured. Loading on demand needs code in each agent's own stream
reader, eight of them, which is a feature of its own. All six chats that have run in Buddy's Linux on the phone are Claude Code chats. A chat on
OpenCode's light mode has none of the user's servers for typed messages either (`buddy-run:1112`); that is the chat's own
limit, which this feature doesn't change. The plan now has "Questions for Nicholas" with Claude Code only as the
recommendation, so the orchestrator can get it confirmed in the brief.
F2: accepted - the line no longer has signatures. It has tool names from the `tools` list, only those that match
`^[A-Za-z0-9_.-]{1,64}$`, at most 40 per server, and calls them a list of names from Buddy. A name that doesn't match is left
out and its server's name stays. Argument names are never used. Tests: a name with a line break and forged instructions, a
name that is too long, and an argument name with a line break.
F3: accepted - `fifo_reset` now removes `$S/more`. It runs before every launch, so a stale mark is gone before a question
starts and the mark is used up before the second launch. The mark is written only when the main agent's whole reply is the
word and the `result` after it is a success, and the second launch also needs exit status 0. Any other result goes on as
today. The word is looked for only up to the launch's first `result`. Tests: two questions in a row on one chat id, a mark
left from before, the word followed by an error result, and the word followed by a failed exit.
F4: accepted - check 4 is asked in a chat on Claude Code and passes only if that chat's transcript shows, in one
conversation, the question with the line, the reply `BUDDY_LOAD_SERVERS`, "The servers are loaded now" and a call of a
Tasker or Composio tool, and the glasses say one answer without the word.

## Round 5 - Plan Reviewer (gpt-6.3-astra)

F1 [major] The Claude-only exception is still open - The brief requires glasses turns to start without Composio and Tasker (brief.md:42-46). The plan still tests that Codex starts with both, and the exception awaits confirmation (plan.md:190,233-241, decisions.md:109-112). The reason given for deferring other agents overlooks a shared path. Codex and OpenCode already translate replies and results into the same events before posting them (buddy-run:1022-1033,1195-1199), and ChatHub handles them together (ChatHub.java:2263-2295,2333-2354). -> Have the orchestrator record a confirmed scope exception in the brief or handle the signal at the shared event boundary and resume with the chat's permitted servers. Test both a quick answer and a tool request on a non-Claude agent.

F2 [major] A second Hi Memo question can lose tool access even on Claude - In fixed mode, a quick Glasses turn can answer while a background job keeps Claude alive. The next question then goes straight to that same process through `say` (plan.md:125-130, ChatHub.java:756-759,2492-2494,2593-2605, buddy-run:431-441). It still has only phone MCP, but the plan stops handling `BUDDY_LOAD_SERVERS` at the first result (plan.md:50-63). A Tasker follow-up cannot load Tasker and the control word can be spoken. -> Handle server requests per live turn or keep follow-ups out of the reduced process and deliver them once with full tools when it finishes. Extend the pending-job test (test/run.sh:218-237) with a second question requiring Tasker and check that it gets one answer without the control word.

VERDICT: REVISE
