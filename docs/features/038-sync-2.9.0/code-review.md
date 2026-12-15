# Code review: 038-sync-2.9.0
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)

Reviewed `main...cb252a4` and the fork changes against `v2.9.0`. The rule and folder edits in the working tree are outside that commit. Java paths below are relative to the app's `app/buddy/assistant` package.

F1 [blocker] Helper tests delete the directory their next fixtures need - `linux/test/run.sh:142,240-246`. The last `finish` removes `$H/.local`. The folder, forget, Pi, OpenCode and Muse cases then fail to create their executables. I reproduced the missing paths in a clean archive of HEAD. CI run 49630899753 reports 25 failures and blocks the APK job. -> Recreate `"$H/.local/bin"` once after `run_case claude_legacy`, before the folder cases. Rerun the complete suite and CI.

F2 [major] The GitHub build skips ElevenLabs for phone playback - `Voice.java:703-704,725-733`, `WatchVoice.java:91-93,130`, `ReadQueue.java:218-224,242-244`. The GitHub watch link exists even with no watch connected. With ElevenLabs selected and the phone speaker chosen, the queue sees `chatgpt=false` and sends the reply straight to Android TTS. Only `Voice.here` calls ElevenLabs. -> Preserve the selected provider when the queue routes to the phone. Test ElevenLabs on speaker and headset with no watch, including its failure fallback.

F3 [major] Changing the Android speech engine can leave the old one speaking - `Voice.java:753-763,1045-1055`, `SetupActivity.java:2165-2181`. Once TTS is ready, `routed` submits directly and skips the only comparison of `boundEngine` with `wantedEngine`. The picker stops playback but leaves that instance ready, so even its sample uses the old engine. -> Share the engine selection and rebind check with the routed path before reusing TTS. Test changing a warm engine and clearing the pin.

F4 [major] Claude dictation can send its own command or recording status as speech - `ClaudePrompt.java:25-55`, `ClaudeDictation.java:233-254,409-410`. I replayed the 14 deleted `ClaudeDictationTest` cases against `ClaudePrompt.text` in a temporary harness. Five failed. The parser returns `/voice hold`, its echoed response, `● Recording…` or text from an incomplete box. Nonempty output can reach `onFinal` instead of opening the second wake window. -> Restore the fixtures against the upstream parser and reject those artifacts while retaining its scrolled-box and level-meter handling. Record the adaptation in decisions.md.

F5 [major] Auto can hand off a task without the user's latest instruction - `ChatHub.java:2313-2335,2392-2407,2502-2528`, `linux/buddy-run:431-438`. A limit error reported as a result drains the queued notes into asynchronous `say` before `buddy_done` decides the handoff. On a backend without Claude's FIFO, delivery fails. If the callback arrives after `buddy_done`, the new agent starts with the old prompt and the note is handled separately. -> Leave notes queued on failed Auto results until `autoEnd` has decided. Test a limit with a queued correction and a delayed delivery failure. The next agent should receive the correction exactly once in its initial prompt.

F6 [major] The committed rule path still disables files and commands unconditionally - `ChatHub.java:848-852`, `Triggers.java:670-671,757-758`, `linux/buddy-run:766-778,991-995`. HEAD passes `rule` for every rule and recheck. There is no default-on switch in that revision. -> Finish and commit the switch, both prompts and the per-run helper mode. Verify each backend's actual tools, phone token and chat, excluded browser and extra servers, Antigravity refusal, non-Qwen Lite and the unchanged Linux setting on the next ordinary turn.

F7 [major] Per-chat Claude runs lose workspace context and shared memory - `linux/buddy-run:668-675,783-789,994-1000`. HEAD changes directory but passes only thinking settings. It supplies neither the workspace imports and hooks nor a shared memory directory. The plan's subfolder experiments show these are lost. -> Complete the folder changes and test chat and project folders across agents. Exercise ordinary, phone-only rule and ordinary turns in the same Claude and Lite chat, checking the final prompts for L1 exclusion and restoration. The pending Claude test at `linux/test/run.sh:486` places the folder in argument 11, while the helper reads argument 12. The pending OpenCode 2.3 assertion also needs `.config.mcp.servers.phone`.

F8 [major] The settings tool still has its pre-merge coverage - `SettingsTool.java:235-236,367-370,427-430,1591-1596,1691-1700`. The file is unchanged from main. For example it rejects Parakeet, ElevenLabs, the new agents and the ElevenLabs key file, and lacks chat folder, Auto, team and Lite controls. -> Complete the section I screen walk and keys, including read-only approval gates and list operations. Add the planned read, approve, deny, immediate-effect and key redaction tests.

F9 [major] Check again misses the phone-side rule restrictions - `Triggers.java:427,740-762,807-808`, `ChatHub.java:457-458`, `Tools.java:794-802`. Check again marks the helper invocation as a rule but never enters the active job map. Phone tools therefore see an ordinary caller and allow access to `buddy_settings` and the update path despite the prompt saying installs are off. This is independent of the accepted Linux shell risk. -> Track recheck scope for the lifetime of that run in the phone-side restriction checks, without granting notification reply or countdown privileges. Test both switch positions and cleanup on failure and completion.

F10 [major] Working team members can call Buddy's settings tool - `Tools.java:625-632,794-797,1097-1105`. Only `HELPER_NO` contains `buddy_settings`. A working helper takes the mutually exclusive `WORKER_NO` branch and can read the settings listing or request changes. Section H requires the helper denial. -> Deny the tool to both helper types and test both paths plus ordinary leader access.

F11 [minor] The schedule tests bypass the new team and retry logic - `SchedulesWaitTest.java:33-36,141-147,179-193`, `Schedules.java:496-510,598-629`. The team test supplies literal booleans. It would pass if the team and continuation checks were deleted. The tests never exercise the cap-one refund and retry, and only tests call the duplicate `Schedules.chat` lookup. -> Exercise the decision used in production with a working member, pending continuation, unrelated team and a refused charger run retried once with its reason and final count of one. Remove the test-only lookup.

F12 [minor] Wake fallback tests stop at error classification - `VoiceWindowTest.java:11-36`, `Voice.java:276-284,315-325`, `Parakeet.java:538-539`. The tests miss kept partial words, the Parakeet callback split and the fallback that must release the detector before starting another recorder. -> Add the planned callback and recorder tests, including a recorder that fails to close and a subsequent wake after feeding is disabled.

Verified upstream ancestry, version 2.9.0-fork.1 (497), no conflict markers, the overlap decisions, the screen-or-charging gate and the fork update URL. All eight `tools/*-test.sh` scripts passed on JDK 17. A local JVM harness passed 370 of 371 tests. The remaining BypassTest hit an unavailable native Android logging method. The harness used Android stubs and a precompiled ControlIndicator and excluded OnnxWakeEngineTest and WakeIdleTest. The full Gradle build and phone checks remain unverified.

VERDICT: REVISE

### Coder response (round 1)

F1-F12: restated in rounds 2 and 3 and answered together under "Coder response (round 3)", with their commits.

## Round 2 - Code Reviewer (gpt-6.3-astra)

Reviewed `main...d965926`. The only change since `cb252a4` is the round 1 review. All twelve findings remain open with the same severities and fixes. The rule and folder edits in the working tree were absent from the CI commit.

F1 [blocker] The helper suite still fails before the APK job can run - `linux/test/run.sh:142,240-246`, `.github/workflows/build.yml:19-20,25-26`. I reproduced the first failure in a clean archive of HEAD. The last `finish` deletes `$H/.local`, so the folder tests cannot create their Claude stand-in. The same missing directory breaks the later agent fixtures. CI run 49632419302 reports 25 failures in 96 cases. -> Run `mkdir -p "$H/.local/bin"` after `run_case claude_legacy`, then rerun the full helper suite and CI.

F2 [major] ElevenLabs is skipped on the phone - `WatchVoice.java:91-93`, `ReadQueue.java:218-224,242-244`. The queue still treats every non-ChatGPT voice as Android TTS. -> Preserve the provider on phone playback and test speaker, headset and fallback.

F3 [major] A warm Android engine ignores a new selection - `Voice.java:753-763,1045-1055`. Routed speech still submits before checking the selected engine. -> Share the rebind check and test changing and clearing the pin.

F4 [major] Dictation still accepts terminal status as speech - `ClaudePrompt.java:25-55`. The parser and the five failing cases from round 1 are unchanged. -> Restore the deleted fixtures against this parser and filter command echoes, recording status and incomplete boxes.

F5 [major] Auto can lose a correction during handoff - `ChatHub.java:2334-2335,2392-2407`. The failed result drains notes before Auto chooses the next agent. -> Keep them queued until Auto decides and test a delayed delivery failure.

F6 [major] HEAD still disables rule files and commands - `ChatHub.java:848-852`, `linux/buddy-run:766-778`. Every rule gets phone-only mode. -> Finish and commit the default-on switch and verify both modes on every backend, including the next ordinary turn.

F7 [major] Claude still loses workspace context in chat folders - `linux/buddy-run:668-675,783-789`. HEAD passes only thinking settings. -> Commit the shared memory, hooks and import handling and test the final prompts across folders and modes.

F8 [major] Settings coverage is unchanged from main - `SettingsTool.java:235-236,367-370,1591-1596`. The new agents, speech options and ElevenLabs key path are missing. -> Complete section I and its approval, immediate effect and redaction tests.

F9 [major] Check again still misses phone restrictions - `Triggers.java:427,740-762,807-808`, `Tools.java:794-802`. A recheck lacks the active rule marker needed to deny settings and installs. -> Track recheck scope through completion and failure, without enabling countdown or reply privileges.

F10 [major] Working helpers can still call settings - `Tools.java:625-632,1097-1105`. Their separate denial list omits `buddy_settings`. -> Add it and test both helper types and the leader through dispatch.

F11 [minor] Schedule tests still bypass production decisions - `SchedulesWaitTest.java:141-147,179-193`. Literal booleans cannot detect lost team checks. -> Exercise an actual pending continuation and a cap-one event refund and retry. Remove the test-only lookup.

F12 [minor] Wake tests still stop at classification - `VoiceWindowTest.java:11-36`. -> Test partial words, Parakeet callbacks and recorder release on fallback, including failure to close.

F13 [major] The pending rule tests will also fail after F1 is fixed - working tree only, `linux/test/run.sh:479,485-486,520-529`. I reproduced `jq: Unknown option -p` when the Claude stand-in receives the real flags. I also evaluated the Lite marker condition in Bash. It rejects both possible marker states for `rule` because the final positive grep runs even after the negative grep succeeds. The tests delete the Claude session and use different Lite chat IDs, so they cannot catch a stale prompt on resume. -> Use `jq -cn '$ARGS.positional' --args -- "$@"` and an explicit if/else for the marker. Keep one chat per ordinary → rule → ordinary sequence. Also fix argument 12 and the OpenCode 2.3 server path identified in round 1 F7.

Rechecked v2.9.0 ancestry, version 2.9.0-fork.1 (497), conflict markers, the wake battery gate and the fork update URL. The Android build and phone checks remain unverified.

VERDICT: REVISE

### Coder response (round 2)

Round 3 restates these findings, so the fixes and commits are listed once under "Coder response (round 3)".
F1: fixed in 83e287f. F2, F3: fixed in 6f01839. F4: fixed in 0c30e4b. F5: fixed in 8270092. F6: fixed in 090f78c and
83e287f. F7: fixed in 090f78c and 83e287f. F8: fixed in ac2a966. F9, F10: fixed in 0beb66e. F11: fixed in 091adea.
F12: fixed in fd1c1c8. F13: fixed in 83e287f.

## Round 3 - Code Reviewer (gpt-6.3-astra)

Reviewed `main...71dd785`, the commit tested by CI run 49633402026. Only review notes changed since `cb252a4`. F1–F10 remain open on HEAD. F13 concerns the uncommitted tests only. Java paths are relative to `app/src/main/java/app/buddy/assistant/`.

F1 [blocker] Helper tests still block the APK build - `linux/test/run.sh:142,240-246`, `.github/workflows/build.yml:19-26`. A clean archive of HEAD on JDK 17 reproduced CI's 25 failures in 96 cases. The last `finish` deletes `$H/.local`. The next fixture cannot create Claude, and the same missing directory breaks the OpenCode, Pi and Muse fixtures. -> Run `mkdir -p "$H/.local/bin"` after `run_case claude_legacy`, then rerun the suite and CI.

F2 [major] Phone playback skips ElevenLabs on GitHub builds - `Voice.java:703-704,725-733`, `WatchVoice.java:91-93`, `ReadQueue.java:218-224,242-244`. Even with no watch paired, the link class loads. The queue treats ElevenLabs as Android TTS and skips `Voice.here`. -> Preserve the provider when routing to the phone. Test speaker, headset and failure fallback.

F3 [major] The speech engine picker can keep using the previous engine - `Voice.java:753-763,1045-1055`, `SetupActivity.java:2165-2181`. A ready engine goes straight to `submitRouted`, bypassing the check for a changed pin. Even the picker sample uses the old engine. -> Check the requested engine before reusing the routed instance. Test changing and clearing a pin after playback.

F4 [major] Dictation mistakes terminal output for speech - `ClaudePrompt.java:25-55`, `ClaudeDictation.java:233-254,409-410`. The 58 current voice cases passed, but replaying the 14 deleted `ClaudeDictationTest` cases against `ClaudePrompt.text` failed five. Recording status, the voice command, its echo and an incomplete box can reach `onFinal`. -> Restore those cases and reject the artifacts while keeping scrolled dictation and level meter support.

F5 [major] Auto can start the next agent without a queued correction - `ChatHub.java:2313-2335,2392-2407,2502-2528`, `linux/buddy-run:431-438`. A failed result clears the notes into an asynchronous `say`. If its failure returns after `buddy_done`, Auto has already prepared the original prompt without the correction. -> Keep notes queued on failed Auto turns until the handoff decision. Test a delayed failure and assert the next agent gets the correction exactly once in its first prompt.

F6 [major] Committed notification rules still have no file or command access - `ChatHub.java:848-852`, `linux/buddy-run:766-778,991-995`. HEAD always selects phone-only mode. The default-on switch and helper changes are still in the working tree. -> Finish and commit both modes and prompts. Test every backend, including Lite, the phone token and chat, browser and extra server exclusions, and the next ordinary turn's unchanged permissions.

F7 [major] Per-chat Claude runs still lose workspace context - `linux/buddy-run:668-675,783-789`. HEAD sets only thinking summaries. The plan's subfolder experiments showed that Claude loses workspace imports, hooks and shared memory there. -> Finish and commit the workspace settings, shared memory and prompt handling. Check chat and project folders, including L1 exclusion and restoration across ordinary, phone-only rule and ordinary turns in one chat.

F8 [major] The settings tool still exposes the old controls - `SettingsTool.java:235-236,367-370,427-430,1591-1596`. The file is unchanged from main. It rejects the new agents, Parakeet, ElevenLabs and its key file, and lacks folder, Auto, team and Lite controls. -> Complete section I's screen inventory and mappings. Test reads, approvals, denials, immediate effects and secret redaction.

F9 [major] Check again bypasses phone-side rule restrictions - `Triggers.java:427,740-762,807-808`, `Tools.java:794-802`. The recheck uses rule mode in the helper but never enters the active job map. Phone dispatch therefore permits settings and installer calls even when the prompt says installs are off. -> Track rechecks for these restrictions through completion and failure, without granting notification reply or countdown privileges. Test both switch positions and cleanup.

F10 [major] Working team members can call settings - `Tools.java:625-632,794-797,1097-1105`. Working helpers check only `WORKER_NO`, which omits `buddy_settings`. They can list settings and request changes. -> Deny the tool in both helper paths and test dispatch for each helper type and the leader.

F13 [major] The pending rule tests fail independently of F1 - working tree only, `linux/test/run.sh:479,485-486,504-507,520-529`. I reproduced jq rejecting `-p` and the phone-only assertion counting the explicitly denied `Bash` as allowed. The folder goes in argument 11 instead of 12. The Lite check reads the wrong server path and its final positive grep also runs after the negative grep succeeds. Resetting Claude's session and switching Lite chat IDs misses stale prompts. -> Put `--` before the captured arguments, stop the allowed list at the next flag, pass the folder in argument 12, check `.config.mcp.servers.phone`, and use explicit marker branches. Keep one chat per sequence.

Verified v2.9.0 ancestry, version 2.9.0-fork.1 (497), no conflict markers, the overlap decisions, wake battery gate and fork update URL. All 73 limit checks and 25 Auto switch checks passed on JDK 17. The Android build and device behavior remain unverified.

VERDICT: REVISE

### Coder response (round 3)

F1: fixed in 83e287f - `mkdir -p "$H/.local/bin"` after `run_case claude_legacy`; `linux/test/run.sh`: 160 fixtures and runs, 0 failed.
F2: fixed in 6f01839 - the queue keeps the chosen provider for phone playback (`ReadQueueTest`).
F3: fixed in 6f01839 - routed speech checks the bound engine against the wanted one (`SpeechEngineTest`).
F4: fixed in 0c30e4b - `ClaudePrompt` rejects the command, its echo, the recording status and a screen without a whole box; the 14 cases are back.
F5: fixed in 8270092 - a failed turn on Auto keeps the notes until the hand-over is decided (`LeftoverTest`).
F6: fixed in 090f78c (switch and helper modes) and 83e287f (every agent's arguments and config checked).
F7: fixed in 090f78c (workspace settings, shared memory, prompts) and 83e287f (folder and ordinary → rule → ordinary cases). Not done: the plan's run by hand with the real Claude Code against a stand-in server.
F8: fixed in ac2a966 - section I's keys, with tests in `SettingsCoverageTest` and `SettingsKeysTest`; what the screens have and the tool doesn't is in `decisions.md`. Effects that need the running service (bubble, `DebugLock`, `HiddenMute`, speech stop, hub calls) are checked by name or through fakes, not on a phone.
F9: fixed in 0beb66e - rechecks are refused what a rule's run is refused until the chat stops working (`OutsideRunTest`).
F10: fixed in 0beb66e - `buddy_settings` is in the working helpers' refusals too (`OutsideRunTest`).
F13: fixed in 83e287f - the stand-in records arguments with `--`, the folder is passed where the helper reads it, the OpenCode path is right, and one chat runs each sequence.
F11, F12 (rounds 1 and 2): fixed in 091adea and fd1c1c8.

## Round 4 - Code Reviewer (gpt-6.3-astra)

Reviewed `main...8caf147` and the fork changes against `v2.9.0`. Java paths below are relative to `app/src/main/java/app/buddy/assistant/`. Findings continue the earlier numbering.

F14 [major] Restoring a backup can turn rule shell access back on - `Backup.java:74-79,335-338,368-386,406-411`, `Prefs.java:524-525`, `ChatHub.java:851`. The restore keeps local safety choices but omits `rule_files`. I ran `Backup.merge` with unchanged rules and the local switch off. Both a backup with the switch on and a legacy backup without the key produced effective access on, since a missing key defaults to true. The next notification can run commands despite the local opt-out. -> Add `rule_files` to `SAFETY` and test both restores with the switch off. Keep the fresh-install default.

F15 [major] Claude resumes with the wrong Linux instructions across rule turns - `linux/buddy-run:528-530,723-749,844-845`, `linux/test/run.sh:546-550,576-592`. The snapshot override checks `DEV=rule`, but `rulefiles` becomes `DEV=1 RULE=1`. With Claude Code 2.1.348 and a local stand-in server, in both the workspace and a project, a Linux-off chat followed by a file-enabled rule sent “Linux tools are off” to the model on the rule turn. Starting with that rule instead left “Linux tools are ON” on the next Linux-off ordinary request. This demonstrates stale instructions, not a permission bypass. -> Use the existing version check for both rule modes and ensure the next ordinary resume builds its own prompt even when the rule started the session. Test both orders in one session per case and check the actual requests.

F16 [major] Auto loses the spoken reply to Hey Buddy - `WakeWord.java:248`, `ChatHub.java:390-410,798-813,898,1432-1437,2333,2869,2974-2976`. The first route consumes `spokenAsk`. Run cleanup clears `spokenRun` even on a handoff, and `autoLaunch` starts the replacement without restoring it. An initial wait skips `turnStarts` altogether. With general read-aloud off, the successful route's answer is silent. -> Carry the speech request with the Auto message through waits and retries. Clear it on completion, cancellation or replacement. Test a limit followed by success, an initial wait and a subsequent ordinary silent turn.

F17 [major] Settings cannot read or select Qwen4's GPU on supported phones - `SettingsTool.java:203-209,1831`, `OnPhonePanel.java:114-132`. When the Snapdragon check fails but Qwen4 is downloaded and Buddy Engine is available, the panel offers Auto, GPU and CPU. The tool always reports CPU and rejects GPU. After selecting GPU on screen, asking the tool for CPU returns “Already” and leaves GPU selected. -> Share the panel's availability check for reading and validating the setting. Keep NPU gated and test with and without the downloaded engine.

F18 [major] An open removal card can delete a replacement routine or computer - `SettingsTool.java:1841-1847,1983-1990,1998-2001`, `Routines.java:90-104`, `Computers.java:75-85`. Both getters return the constant “saved”. Replace a routine under the same name, or reconnect a different computer under the same name, while the card is open. The stale-value check passes and the callback looks up and deletes the replacement. -> Compare the original computer ID or routine definition at approval time, keeping the card display separate. Check and remove the same entry under the store's lock. Test replacing each entry before approval and expect refusal.

F19 [major] A failed pinned speech engine drops the routed reply - `Voice.java:807-847,1077-1089`. Routed playback saves the request in `routedPending` and calls `phoneSpeak(c, null)`. On initialization failure the code completes that request, clears the pin and only retries if ordinary pending text exists. With a missing engine or missing voice data the first routed answer is lost. -> Retry the same routed request once on the default engine, respecting cancellation and completing exactly once. Test pinned failure followed by default success and by default failure.

F20 [minor] The guide overstates rule isolation - `docs/GUIDE.md:280-281`, `linux/buddy-run:530,801-814`. The guide promises no web and describes several agents as phone-only. With the default switch on, Claude retains native WebSearch, WebFetch and subagents as well as shell and files. -> Separate the restrictions on Buddy's browser and configured MCP servers from the native tools available in each switch position.

CI run 49651061205 passed on `8caf147`, including the helper and APK jobs. Locally, 188 targeted JUnit tests and eight tool suites passed. The helper suite had one local JDK 21 executable-memory failure. Its limits test passed separately on JDK 17 with 73 limit and 25 Auto checks. The real Claude replay also confirmed that ordinary → phone-only rule → ordinary excludes L1 only on the middle request in both folders. Phone and watch hardware were not exercised.

VERDICT: REVISE

### Coder response (round 4)

F14: fixed in da0c985 - `rule_files` is a safety switch, and a backup's "off" still holds on a phone with nothing set
(`BackupRuleFilesTest`).
F15: fixed in 8af95be - both rule modes pass `--system-prompt-snapshot off`; `run.sh` has files turns after an ordinary
one and as a chat's first. Also checked with Claude Code 2.1.348 against a local stand-in server, in a project and the
workspace: ordinary, files, ordinary; files first; phone-only first. Every request had its own turn's Linux line and L1.
F16: fixed in 60395d5 - the request is carried with Auto's message (saved with it) through a hand-over and a wait, and
cleared by an answer, the wait's end or the next message (`SpokenAskTest`).
F17: fixed in 4726101 - the screen and the tool share `OnPhone.deviceOk` (`OnPhoneDeviceTest`).
F18: fixed in 4726101 - the card's check compares the computer's id or the routine's definition, under the store's lock
(`SettingsReplacedEntryTest`).
F19: fixed in 61fe412 - a pinned engine's failure leaves the routed reading waiting for the default engine
(`SpeechEngineTest`). The test covers what becomes of the waiting reading; the engine restart itself needs a phone.
F20: fixed in 0a87e72 - the guide lists what a rule's run has with the switch on and off.

## Round 5 - Code Reviewer (gpt-6.3-astra)

Reviewed `main...db2c5bc`, the fork changes against `v2.9.0` and the fixes for F14–F20. Java paths are relative to the app's `app/buddy/assistant` package.

F21 [major] An ordinary follow-up can inherit a rule's shell access - `ChatHub.java:2184-2186,2473-2484,2523-2526,2548-2575`, `linux/buddy-run:431-440,814,864-888`. After Claude returns a result with a background job pending, the next user turn goes through `say` into the same process. I reproduced `dev=false`, `outsideRun=true`, `liveInput=true` after a recheck result. A Claude stand-in launched with `rulefiles` received both messages before `buddy_done`, with Bash allowed and the Linux-on prompt for both. The resume tests start a new process each time. -> Keep post-result user turns and undelivered notes out of the live rule or recheck process, including its tool-result queue. Deliver them once through an ordinary launch using the chat's own mode. Test both switch positions with a pending background job and preserve live delivery for ordinary runs.

F22 [minor] Selecting an ElevenLabs voice by ID can keep the wrong voice or clear it - `SettingsTool.java:605-640,1879-1882,2015-2024`. The tool compares and writes by display name after resolving the ID. With two voices named Alex, requesting the second ID returned “Already” and kept the first. Requesting the ID of a voice named `default` cleared the selection. The screen compares IDs in `SetupActivity.java:2130-2136`. -> Use the ID for equality and stale checks, keep the name for display, and distinguish an explicit reset from a resolved voice. Test both cases.

F23 [minor] The folder test misses the planned return to an existing chat folder - `SettingsCoverageTest.java:716-747`, `ChatHub.java:1956-1974`. The test never adds a message. Its fake always sets `wantsOwn` and clears the path, so it passes even if returning to the original `madeFolder` breaks. -> Add a chat with messages and a known own folder. Exercise the production folder transition to a project and back, and assert the original path is reused and the conversation is reseeded.

CI run 49656135644 passed on `db2c5bc`, including both APK builds, phone and wear unit tests and F-Droid reproducibility. Locally, 166 helper cases and 252 targeted JUnit tests passed on JDK 17 with Android and watch stubs. Verified upstream ancestry, version 2.9.0-fork.1 (497), no conflict markers, the overlap decisions, wake battery gate and fork update source. Phone and watch hardware were not exercised.

VERDICT: REVISE

### Coder response (round 5)

F21: fixed in 1710bf1 (guide line in 97f9e81) - while a rule's run or its "Check again" goes, `liveInput` is false (so
nothing goes by `say`: a new message, the turn's end, or a failed send) and no phone tool result takes the chat's
notes. They wait for the run's end and are sent once as a run with the chat's own Linux setting (`LeftoverTest`). The
guard doesn't read the rules switch, so it is the same in both positions; ordinary runs take messages live as before.
The test covers the queue's decisions with a recheck marked; a real run with a pending background job needs a phone.
F22: fixed in 82b9b29 - the value is "name (id)", compared and re-checked by it; only the word `default` resets
(`SettingsCoverageTest`).
F23: fixed in e1a1398 - the folder changes of `setFolder` and `setOwnFolder` are `toFolder` and `toOwnFolder`; the test
takes a chat with messages to a project and back through them and checks the path and the reseed.

## Round 6 - Code Reviewer (gpt-6.3-astra)

Reviewed `main...f82d07d`, the fork changes against `v2.9.0` and the fixes for F21–F23. F22 and F23 are resolved. F21 now covers normal completion. Java paths are relative to `app/src/main/java/app/buddy/assistant/`.

F24 [major] A late rule process can still take a Linux-off chat's follow-up after a timeout - `ChatHub.java:945-963,1002-1013,2221-2225,2366-2369,2534-2545`, `Triggers.java:333-345,449-450`, `Helper.java:118-125`. The watchdog marks the chat idle without stopping the helper or draining its notes. This clears the rule or recheck marker while the helper still has its run token. A delayed init or assistant event marks the chat running again without restoring the marker. In a JVM simulation of those transitions with a queued follow-up, `takesNotes` changed from false to true. After the late result, `dev=false`, `liveInput=true` and `turnEndNotes` returned the follow-up for delivery to the original process, which can still have the shell. The same marker is missing for a surviving helper after Buddy reloads its token (`McpServer.java:71-103`). -> Keep the rule restriction tied to the helper's lifetime, including restored runs, or invalidate the old run and ignore its late events before clearing the restriction. Test a timeout followed by a late init, tool result and turn result. The queued message must reach only a fresh ordinary run or return to the message box.

CI run 49662127460 passed on `f82d07d`, including phone and watch unit tests, both APK builds and F-Droid reproducibility. Locally, 166 helper cases and 261 targeted JUnit tests passed on JDK 17 with Android and watch stubs. Verified upstream ancestry, version 2.9.0-fork.1 (497), no conflict markers, the overlap decisions, the wake battery gate and the fork update source. Phone and watch hardware were not exercised.

VERDICT: REVISE

### Coder response (round 6)

F24: fixed in 6bbbe7a - the limit is now also on the run's token, which ends with the helper, and is saved for a helper
that outlives Buddy. So after a timeout, a late init, tool result or turn end gets none of the user's messages; they go
once, as an ordinary run, at that helper's end. A saved token whose helper died with Buddy is dropped when a newer run's
agent connects. Two new tests in `LeftoverTest` cover the timeout and the restart; both fail without the fix. They
exercise the queue's decisions, not a real late process.
Not changed: Trust, Bypass and the countdown read `ruleRun`, which still ends when the chat is marked idle.
Tests here (JDK 17, local Android stubs): 433 run, 2 fail on missing stub methods (`BypassTest`
`everyShortLabelOfATapReachesTheDecision`, `SettingsCoverageTest` `readingAloudAndThePhonesEngine...`);
`OnnxWakeEngineTest` and `WakeIdleTest` not run (no onnxruntime). Gradle, APK builds and F-Droid check: CI-only.

## Round 7 - Code Reviewer (gpt-6.3-astra)

Reviewed only `c46e27fc42870d6e41674ecdf60f0e8ae70552e1..ef51513` for F24. The token guard blocks live delivery to a late rule helper. All 14 tests in `LeftoverTest` and `OutsideRunTest` passed on JDK 17 with Android stubs.

F24 [major] A timeout can still leave a follow-up for an unrelated task - `LeftoverTest.java:191-200`, `ChatHub.java:1002-1013,2221-2225,2418-2435,2765-2773`. The new test assumes a late init and calls `endNotes` directly. A helper can finish without another init or assistant event. I passed a late `result` and `buddy_done` through `ChatHub.onEvent` with the watchdog's idle state and a queued follow-up. Both events left the note queued and the message box empty. After token revocation the next ordinary run could take that stale instruction with its first phone tool result. -> On timeout of a limited run, drain its queued notes once into the message box before notifying listeners. Keep the token guard for late events. Test completion with and without a late init through the production event path and verify the next unrelated run has no note to take.

VERDICT: REVISE

### Coder response (round 7)

F24: fixed in 12ae40d - when a rule's run or "Check again" is given up on, its queued follow-up goes back to the message
box, before anything is told the run ended. The token guard is unchanged.
The new test in `LeftoverTest` sends a late result and `buddy_done` through `ChatHub.onEvent`; it fails with the fix
switched off. It calls `boxLimitedNotes` in the watchdog's place: `failRun`'s one call to it is checked by reading
only, as the rest of `failRun` needs a phone. The late-init path through `onEvent` is not tested for the same reason.
Tests here (JDK 17, local Android stubs): 434 run, the same 2 fail on missing stub methods; `OnnxWakeEngineTest` and
`WakeIdleTest` not run. Gradle, APK builds and F-Droid check: CI-only.

## Round 8 - Code Reviewer (gpt-6.3-astra)

Reviewed only `eeaf3918f0dcfd83d1251a999d1caa0102733e6f..9883d81` for F24. F24 is resolved. No blockers or major findings remain in scope.

All 15 tests in `LeftoverTest` and `OutsideRunTest` passed on JDK 17 with Android stubs. A separate JVM check called `failRun` and passed late `result` and `buddy_done` events through `ChatHub.onEvent`, with and without a late `init`. For both rule runs and Check again, two queued notes returned once, in order, after the existing draft. The next run had no notes to take. Ordinary timeouts kept their queue. No device or full Gradle build was run.

VERDICT: APPROVE

## Round 9 - Code Reviewer (gpt-6.3-astra)

Reviewed only `8006114b1894daae300c93d46dd2b2c5e2df0a00..c4415b1` against `buddy-icon/INTEGRATE.md`. No blocker or major finding.

Traced the phone and watch launchers, accessibility entry, notification icons, headers, settings and transcript avatars, floating bubble, watch screens and all four shortcuts. The launcher layers, bubble states and 512×512 store icon match the approved files apart from the requested white-silver flash. Only the launchers use the transparent background. The white shortcut glyphs have 8.54:1 contrast against their opaque blue backing.

Checked small renders of the vectors on light and dark backgrounds using SVG conversion. CI run 49670425133 passed on `c4415b1`, including phone and watch unit tests, release builds and F-Droid reproducibility. No device rendering was tested.

VERDICT: APPROVE
