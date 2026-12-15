# Plan review: 038-sync-2.9.0
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.2-astra)

F1 [major] A new notification rule misses the promised default - Plan lines 121–125 require both `rule_files` and the chat's Linux-tools flag. At v2.9.0, `Triggers.java:548` creates a chat for an unbound rule, `Sessions.java:399` inherits the ordinary new-chat preference, and `Prefs.java:413` defaults that preference to false. With untouched settings the rule therefore gets phone tools only, even though its switch and prompt say it has file access. -> Make the rule-run policy explicit for newly created, existing and explicitly bound chats. Give a new rule the brief's default without changing the permissions of later ordinary turns. Test an actual unbound notification from fresh preferences and verify the switch-off case and the prompt for each outcome.

F2 [blocker] The proposed shell shares the state that identifies Buddy's own messages - The brief requires outside text to remain distinguishable from Buddy's instructions. Plan lines 225–228 acknowledge that the proposed shell can act outside the rule's authority. Upstream already binds a run token to its chat (`v2.9.0:McpServer.java:63`), but Buddy also reads the trusted update marker from mutable Linux session state (`v2.9.0:Untrusted.java:84`). Mapping the rule to ordinary full-access Linux leaves that state writable. A switch and prompt wording cannot enforce the distinction while the switch is on. -> Specify an enforceable boundary for rule commands and file access that protects Buddy's control state, credentials and other runs. Retain the chat-bound token and test that an allowed workspace operation succeeds while protected state stays inaccessible. If the available runner cannot provide that boundary, bring that specific trade-off to Nicholas before coding.

F3 [major] Testing Claude alone misses other rule backends - Plan line 215 checks the helper's Claude arguments. At v2.9.0, `Account.java:1380` allows rules on every backend except Antigravity. In `linux/buddy-run:1485`, Copilot's normal Linux mode uses `--allow-all`, including native agents, and its user-server exclusions at line 1498 apply only outside that mode. A shared flag and an empty Buddy MCP list do not by themselves implement the promised exclusions. -> Specify the allowed tools for each rule-capable runner and exercise its generated configuration in `linux/test/run.sh`. Include native agents, user-configured servers, web tools and the phone server that rules still need.

F4 [major] Event catch-up loses its reason on restart and can count a refused run twice - The fork persists only chat IDs (`Schedules.java:493`), while v2.9.0 keeps the event reason in memory (`Schedules.java:273`) and uses it for both the prompt and the daily count. Upstream charges the count as soon as `sendScheduled` returns (`Schedules.java:563`), before the fork's asynchronous helper-BUSY callback (`ChatHub.java:425`). Carrying the event string into a retry as planned at lines 109–112 leaves both cases open. -> Restore the pending reason with its chat ID, accept older ID-only entries as timed runs, and count each event once across retries. Test a queued charger event across service restart and a BUSY-then-successful start at a daily cap of one. Assert the delivered reason and final count.

F5 [major] The settings inventory omits live controls - Plan lines 163–173 omit the per-chat Lite switch (`v2.9.0:ChatActivity.java:2675`) and the ElevenLabs key save/remove controls (`v2.9.0:SetupActivity.java:2117`, `ElevenLabs.java:58`). The current tool accepts key files for MCP servers and services only (`SettingsTool.java:1593`). A test per planned key passes even when a whole control is absent. -> Map upstream controls to tool keys before implementation. Include Lite and the masked, approval-gated ElevenLabs key path. Check reads, approved changes and denied changes against the same behavior as the screens, including immediate effects such as `DebugLock.changed` (`v2.9.0:BackgroundActivity.java:360`).

F6 [major] Grok misses the workspace instructions in a chat folder - Plan lines 143–144 assume upstream supplies the instructions to other agents. Upstream explicitly says Grok never loaded the parent file, then omits Grok from the injection list (`v2.9.0:linux/buddy-run:650–659`). Its launcher already accepts Buddy's system text through `--rules` (line 1390). The Claude-only check at plan line 221 would pass. -> Use the existing prompt path to deliver the shared instructions and L1 to agents that lack them. Test with distinct markers in the workspace instructions and L1 from a chat folder and a project folder for each affected backend. For Claude, also verify that a memory entry written in one chat is visible in another.

F7 [major] A silent wake turn can end before the follow-up window - Plan line 72 says `onNothing` is never called on errors. Android delivers ordinary silence through `onError(ERROR_NO_MATCH)` and `onError(ERROR_SPEECH_TIMEOUT)`. The fork deliberately maps both to `onNothing` (`Voice.java:342–350`), while upstream sends them to `onEnd` (`v2.9.0:Voice.java:247–258`). In the fork, `WakeWord.ended` closes the turn without a second window (`WakeWord.java:203–214`). -> Preserve the two no-speech outcomes through both listener wrappers, including upstream's retained partial transcript where applicable. Test “hey buddy” alone followed by a request, plus a genuine recognizer error that ends the turn.

F8 [major] The recognizer fallback can leave the detector holding the microphone - Upstream's stalled-pipe fallback ends the logical capture and immediately starts the recognizer on its own mic (`v2.9.0:Voice.java:324–333`). Ending an adopted capture does not close the detector's recorder. The fork's `WakeWord.release()` deliberately skips that close while a capture is adopted (`WakeWord.java:86–88`). The same handoff matters when pipe setup fails (`v2.9.0:Voice.java:215–218`). -> On fallback, detach the adopted feed and confirm the detector has released the physical mic before starting native recognition. Make the next wake consult upstream's `ownAudio` decision before adopting. Add a stalled-pipe or pipe-creation-failure test that checks recorder ownership and the next wake.

VERDICT: REVISE

### Planner response (round 1)

F1: accepted - the rule switch alone now decides, for new, reused and bound chats and for "Check again"; the chat's own
Linux switch isn't consulted. The mode is passed for that run only, so later ordinary turns keep their setting. Both
prompts follow the mode. The test plan has an unbound rule with untouched settings, the other chat kinds, the switch off
and an ordinary turn afterwards (section F, test plan).

F2: accepted in part - the trade-off goes to Nicholas before any rule code: Question 1 is rewritten, and the rule parts
of steps 7 and 11 wait for his answer. An enforced boundary isn't available: `bwrap` fails in Buddy's Linux, `mount`
reports success and does nothing, and other runs' tokens can be read from their command lines. Building a separate Linux
for rules is outside the brief, which asks for file and command tools. What can be enforced is file tools without a shell
(tested with Claude Code: reads and writes outside the folder were refused), so that is option 2. The run's own token
stays bound to its chat, and `run.sh` checks it. Rejected: the part about the update marker. The fence around a
notification uses a code made fresh for that prompt, after the message was written, and a run already knows its own update code from its
instructions, so the shell doesn't help outside text pass as Buddy. The danger is what a fooled agent can do, and Risk 1
now says so.

F3: accepted - section F has a table per agent: shell, files, sub-agents, web, and servers from the agent's own config.
The promise is smaller: sub-agents and web tools are no longer excluded, because a shell can do the same. Buddy's MCP
servers and browser are off in shared code. `run.sh` checks each rule-capable agent's arguments and generated config,
including the phone server.

F4: accepted - the event is stored with the chat ID, and ID-only entries restore as timed runs. A refused run gives its
count back and the retry counts again. Both cases you named are in `SchedulesWaitTest`.

F5: accepted - section I is now a table of control, key and call, taken from 2.9.0's setters and switches, with effects
such as `DebugLock.changed`. Lite and the ElevenLabs key are in. Two keys went, because 2.9.0 has no control for them.
Step 12 checks the table against the screens before writing keys. Each key is tested for read, approved and denied.

F6: accepted - Grok gets `AGENTS.md`, and every agent except Claude and Codex (which has it globally) gets L1, through
upstream's existing block. `run.sh` uses separate markers from a chat folder and a project folder. The phone check covers
memory shared between two Claude chats. Only Claude and Codex are installed on the phone, so the others are checked by
`run.sh` alone.

F7: accepted - `ERROR_NO_MATCH` and `ERROR_SPEECH_TIMEOUT` now go to `onNothing` through both wrappers, upstream's kept
words still win, and other errors end the turn. Tests cover each outcome, and the phone check has "hey buddy" alone
followed by a request.

F8: accepted - all three ways to the recognizer's own microphone pass one point in `startPhone`. It releases the adopted
capture (`WakeWord.unfed()`), waits for the detector to close its recorder, and starts nothing if it stays open. The next
wake asks `ownAudio` before adopting. Unit tests cover who holds the recorder and the next wake. A real stalled pipe isn't
tested, because it can't be forced on this phone's recognizer.
