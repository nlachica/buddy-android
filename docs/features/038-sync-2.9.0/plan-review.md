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

## Round 2 - Plan Reviewer (gpt-6.2-astra)

F1 [major] OpenCode Lite drops the promised rule tools - Section F says the switch grants files and commands for every rule. At v2.9.0, ChatHub.java:805–809 passes Lite independently of the rule mode. linux/buddy-run:937–940 and 1009–1011 enable shell and writes in Lite only for the fixed on-phone Qwen4 configuration. A rule bound to an ordinary OpenCode Lite chat therefore still lacks those tools with the switch on. -> Make the Lite tool list honor the selected rule policy while preserving ordinary Lite behavior. Check the generated tool list for a non-Qwen Lite rule with the switch on and off, then for an ordinary turn in the same chat.

F2 [major] The plan omits workspace memory instructions from Lite chats - Brief line 38 requires L1 in every chat. Plan lines 183–187 explicitly exclude Lite, and its folder tests at line 287 only inspect the regular OpenCode prompt. Upstream constructs Lite's actual prompt separately from lite-prompt.md (v2.9.0:linux/buddy-run:940–947), so extending the shared system text cannot deliver L1 there. -> Include the required workspace context in the Lite prompt using text shared across chats so the prompt cache still works. Test the final Lite instruction file from a chat folder and a project folder with distinct markers for the instructions and L1. If Lite needs an exception for prompt size, record Nicholas's agreement in the brief.

F3 [major] The speech settings table conflates the output provider and the Android TTS package - Plan line 219 sends voice_output to setTtsEngine. The existing tool uses setSpeechEngine (SettingsTool.java:369), which Voice.speak reads to select ElevenLabs or ChatGPT (v2.9.0:Voice.java:628–636). The phone-engine picker separately writes an installed package name or the empty default (v2.9.0:SetupActivity.java:2070–2092). Following the table would leave the selected provider unchanged and overwrite the package preference. -> Keep voice_output on speechEngine, add ElevenLabs with the screen's sign-in check, and expose the Android engine pin separately. Test that changing either leaves the other intact and that returning to the system default clears the pin.

F4 [major] The folder setting cannot restore the chat's own folder - Plan line 224 maps the folder control only to setFolder. That method clears ownFolder and wantsOwn, even when selecting the workspace (v2.9.0:ChatHub.java:1852–1862). The screen's “own folder” choice calls setOwnFolder, which can restore the previously used directory or arrange to create one on the first message (ChatActivity.java:2890–2894, ChatHub.java:1882–1897 at v2.9.0). -> Give the same tool key distinct choices for the workspace, a named project and the chat's own folder. Test switching a populated chat from its own folder to a project and back, plus choosing an own folder before the first message.

F5 [major] Parakeet silence still closes a wake turn - The revised Android recognizer handling covers round 1's error cases. Parakeet independently calls onEnd for a successful empty transcription and also uses its error path for real failures (v2.9.0:Parakeet.java:530–544). The fork's WakeWord.java:203–215 opens a second window only on the no-speech callback. Step 3 omits Parakeet, so its successful silence would still end “hey buddy” before the request. -> Route Parakeet's empty transcription through onNothing and keep failure and cancellation on the existing path. Exercise both outcomes at the engine callback and check the second window with Parakeet selected.

F6 [minor] Two planned live-agent choices exceed the upstream picker - Plan line 230 adds Copilot, Pi, Vibe and Muse to live_agent. The v2.9.0 live-voice picker adds only Copilot and Pi to the fork's existing choices (SetupActivity.java:1177–1186, fork SettingsTool.java:427–431). -> Mirror the live-voice picker here. Vibe and Muse remain available in the upstream agent selectors that offer them.

VERDICT: REVISE

### Planner response (round 2)

F1: accepted - with `rulefiles`, every OpenCode Lite run takes the path upstream made for Qwen4, so it gets `bash`, `read`,
`write` and `edit` next to the phone tools. The off mode and ordinary turns keep upstream's list. `run.sh` checks a
non-Qwen Lite chat with the switch on, off, and then an ordinary turn (section F, test plan). Tried
with OpenCode 2.5.1 and a stand-in model: that list does give the model its shell, read, write and edit tools.

F2: accepted for L1 - it goes at the end of Lite's prompt file, in the same words for every chat, so the file stays
shared and the engine's saved start holds. Risk 9 gives the cost: a slow first read each time L1 is edited. Rejected:
adding `AGENTS.md` to that file. I ran OpenCode 2.5.1 with Lite's config against a stand-in model: the workspace's
`AGENTS.md` reached the model from a chat folder, a git project and the workspace, so a copy would send it twice.
`run.sh` checks that the final file holds L1 and not `AGENTS.md`, and that both folders get the same file.

F3: accepted - `voice_output` stays on `setSpeechEngine`, gains `elevenlabs`, and is refused until there is a key, as on
the chat's voice sheet. The Android engine has its own key, `phone_speech_engine`, where `default` clears the pin. Tests
check that changing one leaves the other.

F4: accepted - `chat/<id>/folder` takes `own`, `workspace` or `work/<path>`, and `own` calls `setOwnFolder`. The prefix keeps
a project named "own" apart. Tests cover own to project and back to the same folder, `own` before the first message, and
the refusal while the chat's agent is working.

F5: accepted - Parakeet's empty transcript goes to `onNothing`; failures and cancels stay as they are. `Parakeet.java` is
now in step 3. A unit test covers silence, text and failure, and the phone check repeats the second window with Parakeet.

F6: accepted - `live_agent` gains only Copilot and Pi. Vibe and Muse go into `default_agent`, whose picker in 2.9.0 lists
every agent; the earlier plan had missed that key.

## Round 3 - Plan Reviewer (gpt-6.2-astra)

F1 [major] A phone-only notification run can still receive L1 in its prompt - Plan line 194 excludes L1 from phone-only rule runs, but lines 183–185 append the workspace imports for Claude in a project folder, and lines 195–198 put L1 in the shared Lite prompt. Upstream passes the rule mode, Lite flag and bound chat folder together (`v2.9.0:ChatHub.java:805–809`). Lite builds its instruction file separately and caches it by content (`v2.9.0:linux/buddy-run:940–947,979–990`). Disabling file tools therefore leaves a path for the runner itself to supply personal notes. The switch-off test at plan line 300 checks the tool list only. -> Apply the phone-only rule exception when assembling both prompts. Test an ordinary turn followed by a switch-off rule in the same project chat and inspect Claude’s final arguments and Lite’s selected instruction file. The L1 marker must be present for the ordinary turn and absent from the rule prompt.

F2 [major] Schedule catch-up can interrupt its own team between turns - Plan lines 118–121 replace upstream’s busy check with fork `Schedules.due()`, which treats the destination chat as occupied only while `s.running` is true (`Schedules.java:468–478`). A team leader clears that flag between turns. Upstream reserves its continuation for 1.5 seconds and skips it if another turn has already started (`v2.9.0:Team.java:702–717`). A due message in that same chat can take the members’ answers into the new scheduled task and mark them heard (`v2.9.0:ChatHub.java:788–795,822`). -> Keep the due message queued while its own leader still has team work or a continuation pending. Test a due event after a member answers: the leader handles the answer first, then the event runs once with its original reason. An unrelated busy chat must still allow catch-up.

VERDICT: REVISE

### Planner response (round 3)

F1: accepted - a phone-only rule run gets no L1 in Claude's or Lite's prompt, and `run.sh` checks your sequence on
Claude's final arguments and on the file Lite selects (section G, test plan). The gap was wider than the finding: in the
workspace Claude loads L1 by itself, and a resumed conversation repeats its first system prompt, so clean arguments
alone would still have sent L1. I checked the requests of the real Claude Code against a stand-in server. The plan now
uses `claudeMdExcludes` plus `--system-prompt-snapshot off`, and the test also covers a workspace chat.

F2: accepted - a due message waits while its own chat's team works or its leader is about to carry on; unrelated busy
chats don't hold it up. Your test is in `SchedulesWaitTest` (section E, test plan). `Team.moreToCome` isn't used, because
it can stay true with no continuation coming, and the schedule would then never run.

Seen while checking, not changed, because the findings cover L1 only: a phone-only rule run still gets the index of
Claude's shared memory, and Codex still reads L1 from its global file.
