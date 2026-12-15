---
type: plan
feature: 038-sync-2.9.0
created: 2026-12-15
---
# Plan: 038-sync-2.9.0

Facts come from a throwaway trial merge of `v2.9.0` into `3dfe170` (27 files conflict), both sides' code, the release
notes and four small Claude Code runs. Nothing was built. "Upstream" is official Buddy at `v2.9.0`; "fork" is this
branch before the merge.

## Goal
Merge official Buddy 2.9.0 into the fork as `2.9.0-fork.1`. Take every upstream change. Where upstream and a fork
feature solve the same problem, use upstream's mechanism and port only what Nicholas would lose. Done when: `v2.9.0` is
an ancestor with no conflict markers; CI is green with the fork's kept or adapted tests; `decisions.md` has a verdict
for 001, 005, 008, 010, 011, 014, 016, 019, 025, 027, 028 and 030-036; rule agents have file and command tools by
default, with a switch; hey buddy works on upstream's voice code with its screen-on-or-charging gate; missed schedules
are caught up and event triggers work; updates come from `nlachica/buddy-android`; `buddy_settings` reaches every
upstream setting added in 2.3.20-2.9.0; and an agent in `work/chats/<x>` gets the workspace's instructions and the
same auto memory.

Non-goals: moving the pipeline to Teams; 037 (restarts after this lands); new features beyond the merge; any push, PR
or release without Nicholas's confirm.

## Design

### How the merge is done
One merge commit first, then one commit per area. In files upstream rewrote, the merge commit takes upstream's whole
file, and a later step re-adds the fork's parts. In the other files the conflicts are resolved in the merge commit.
The branch therefore doesn't compile between steps 1 and 7; nothing is pushed in that window.

The checklist for every "take upstream, then port" file is the fork's own change to it:
`git diff v2.3.19 3dfe170 -- <file>`. Each hunk ends up ported, or dropped for a reason in `decisions.md`.

- Rejected: resolve everything in one commit (a reviewer can't tell a port from a conflict choice).
- Rejected: merge each upstream release in turn (about 20 merges through voice code that was rewritten twice).
- Rejected: keep the fork's voice files and add upstream's features (the brief says the opposite).

### Verdict per fork feature
| Feature | Verdict | Evidence |
|---|---|---|
| 001 audio device picker | keep | Upstream has no device choice: no `setCommunicationDevice` anywhere in 2.9.0 |
| 002, 023 runner, messages into a running turn | keep, combined with upstream's thinking stream | Upstream has no `say`; it still starts Claude with `-p "$MSG"` |
| 005, 010, 011, 019 `buddy_settings` | keep, extended | `SettingsTool.java` is fork-only |
| 008 update source and upstream note | keep | Upstream's `Updates` points at its own repo |
| 014 installer on the first try | drop the mechanism, keep the honest message | Upstream 2.7.2 fixes the cause (an old installer left in Recents) |
| 015 sub-agents box | drop | Upstream 2.5.0 replaced `delegate`/`subagents` with teams |
| 016, 030, 031, 033, 035 audio routing, watch worn, call loudness | keep | `HeadsetMic` only covers a headset button press; `CodexLive` has no route or volume code |
| 017 chat scroll jump | drop for upstream's `following` (#146); keep the `fold()` and focus guards | Upstream covers resume, not those two |
| 020 Bypass | keep, as a fourth card on upstream's approvals sheet | Upstream has three modes |
| 025 accessibility rebind | upstream restores; keep a slim watcher | Upstream returns early when the service is listed but dead |
| 027 missed schedules | port onto upstream's `Schedules` | Upstream skips or drops a schedule when busy |
| 028 dictation echo | drop the parser; keep the wait for the prompt and the cancel guard | `ClaudePrompt` reads only inside the box, but the fixed `Thread.sleep(1500)` is still there |
| 032, 034, 036 hey buddy | keep, rebased | Upstream has no wake word |
| 003, 004, 006, 007, 009, 012, 013, 018, 020-watch, 022, 024, 026, 029 | keep | No upstream counterpart |

### A. Voice, dictation, live, headset
Base: upstream's `Voice`, `MicServer`, `ClaudeDictation`, `VoiceBar`, `ManualMic`, `Parakeet`, `EndOfSpeech` and
`HeadsetMic`. These fork parts go back on:

- **`MicServer`:** upstream's `Capture` objects replace the fork's static buffer and `captureId`. Add to them:
  - `mine(session)` and `serving()`, so the wake word can tell Buddy's recordings from other apps'.
  - Adoption: `adopt()` returns a `Capture` with no recorder of its own (null if one is recording); the detector feeds
    it, and the feed refuses once the capture is over; `release(capture)` and `adopted()`. Upstream already has a
    field called `feed`, so the method gets another name.
  - `capture()` and `startCapture()` return the adopted capture instead of opening a second recorder, and the cleanup
    at the start of `Voice.listen` must not end it.
  - The fork's rule that the Terminal gets captured audio only while Claude's dictation is listening.
- **Phone recognizer:** drop the fork's `feed`, `Window` and `PhoneFeed` for upstream's `startPhone`, `pump`,
  `watchPipe`, `ownAudio` and `phoneRun`. Buddy's own audio is used when the mic is held or a wake turn is adopted.
  A wake turn ends through `EndOfSpeech`. If the recognizer fails early on a fed turn, call upstream's `notReading`.
- **`Listener.onNothing`:** keep, called where an engine heard nothing (never on errors), and passed through
  upstream's `endpoint()` and `holdingScreen()` wrappers. The wake word needs it to go back to listening.
- **`Voice.capturing()` (031):** redefined over upstream's jobs: true only while a microphone is really taking words.
- **`Voice.listen`:** `WakeWord.release()` and `AudioRoute.use()` stay around upstream's body.
- **Speaking:** upstream's `speak` (engine choice, ElevenLabs, not while listening), with the fork's watch route,
  `spoken()`, `routed()` and `stopSpeaking()`. `phoneSpeaking()` also counts ElevenLabs. The fork's own voice pick goes.
- **Claude dictation (028):** upstream's `ClaudePrompt` and 200x200 terminal. Replace the fixed 1.5 s wait with the
  fork's wait for "Hold space to record" (up to 15 s), and set `sessionLang` only after it. `run(Job)` doesn't start the
  microphone for a job that was cancelled meanwhile.
- **`CodexDictation`:** the fork's per-call thread checks plus upstream's 404 explanation, pause setting and `drained`
  handling. `CodexLive` auto-merges, but is reviewed.
- **`VoiceBar`:** upstream's bar plus the small audio device button. Both sides add a `ticks` counter; keep one.
- **Two traps the merge won't show:**
  - `ManualMic.ringing()` treats communication mode as a phone call, and `AudioRoute` sets that mode for a headset. A
    held recording would pause itself. Exclude `AudioRoute.ownsMode()`, as the fork's `AutoPause` already does.
  - `HeadsetMic` and `AudioRoute` would both switch the headset link. Start `HeadsetMic` only when `AudioRoute` won't
    route to a headset itself (below Android 12, or no headset it would pick).

### B. Hey buddy
`WakeService`, `WakeLoop`, `WakeWord`, `WakeMic` and `WakeFeatures` stay, including the 036 gate (`state()`: screen on
or charging). Only their seams change: `WakeLoop.Sink` carries a `Capture` instead of an int. `Bubble.talk` takes both
upstream's assist arguments and the fork's wake turn. Upstream's talk-while-locked and take-over code runs for a
normal talk; a wake turn keeps its own callbacks. The spoken reply to a wake turn (`sendTalk`, `turnStarts`,
`notesTaken`) stays in `ChatHub` next to upstream's Auto code.

### C. Accessibility
`BuddyApp` calls upstream's `restoreAccess`, then the fork's delayed check. `A11yWatch` keeps only what upstream lacks:
noticing "switched on but not connected", one notice, and `~/.buddy/a11y.log`. It waits while `accessRestoring()`. The
two `onUnbind` overrides become one.

### D. Updates and installer
Keep the fork's `REPO`/`API`, `UPSTREAM_API`, the upstream note, `skip_upstream`, the update card, and
`install_apk` refusing Buddy's own APK (checked on upstream's new quiet and dialog paths too). Take upstream's quiet
install, `installSelf`, the clean installer launch and `reopenIfTouchedAway`. Drop the fork's per-attempt APK copies
and double launch. If `installerOnScreen` can't see the installer, the tool result says so and what to tap.

### E. Schedules
Upstream's class is the base (event triggers, `because`, `runNow`, `fireEvent`). The fork's `due()` replaces upstream's
skip-when-busy rule. `keep`, `restore`, `supersede` and the retry after a refused start come over. `keep()` is called
from all three ways a schedule starts, and a retry carries its event with it. `sameRun` also compares the new trigger
fields.

### F. Notification-rule agents
**The brief's premise is off.** Fork 2.3.19 already denies rule runs Bash, Write, Edit and the web
(`linux/buddy-run:466`). Claude could only still read workspace files, which 2.6.1 closes. So this gives rule agents
new access rather than keeping it (see Questions).

- Keep all of upstream's code: outside text marked as content, no posing as Buddy, no Bypass, and the tools it refuses
  in a rule's run.
- Add one setting, `rule_files` (default on): a switch on the rules screen and a `buddy_settings` key.
- When it is on and the chat has Linux tools, `ChatHub` passes the mode `rulefiles` instead of `rule`. `buddy-run` maps
  that to normal Linux tools plus a `RULE=1` flag. The flag keeps off what the brief didn't ask for: the user's own MCP
  servers, the browser, sub-agents, and Antigravity.
- The two prompts in `Triggers` that say shell and files are off change with the switch. They say to use them only for
  what the rule asks.
- Rejected: passing plain `1` (it would also open the user's MCP servers, such as mail, to a stranger's message).
- Rejected: a per-rule setting (more UI than the brief asks for).

### G. A folder per chat
Take upstream's folders. Tested from `chats/x` below a workspace like ours: Claude Code still loads the parent
`CLAUDE.md`, skills and agents. It does **not** load the files that `CLAUDE.md` imports (ours is only two imports:
`AGENTS.md` and L1), the workspace's `.claude/settings.json` (compaction hook, release gate, compaction window), or the
workspace's memory.

Fix, in `run_claude` only, when the run's folder isn't the workspace:
- Append the files `$W/CLAUDE.md` imports to the system prompt. Tested: both arrive.
- Pass one `--settings` JSON: the workspace's `settings.json` merged with upstream's `showThinkingSummaries`. Tested: its hooks run.

In every Claude run, that JSON also sets `autoMemoryDirectory` to `~/.claude/projects/-root--buddy-work/memory`
(computed from `$W`). Tested: the same memory loads from both folders.

Other agents are unchanged. Upstream hands `AGENTS.md` to those that don't look in parent folders, and Codex already
has L1 in its global file.

- Rejected: approving imports per folder in `~/.claude.json` (a write to a shared file for every new chat).
- Rejected: the memory setting in the user's global settings (it would redirect pipeline and repo sessions too).

### H. Runner and chat hub
- `run_claude` keeps the fork's stdin stream and adds upstream's partial messages. Upstream's thinking events are
  handled first, then the fork's turn tracking.
- `ChatHub` handles upstream's Auto hand-over first, then the fork's leftover messages.
- `Tools`, `BrowserTools`: money actions asked from another device stay on the phone (`WebDevices.askOnPhone`), and
  everything else goes through the fork's confirm with its Bypass flag.
- `Helpers`: upstream's version plus `buddy_settings` in the denied list.
- `Skills`: the fork's lock and import, with upstream's `OWN` check.
- `buddy-browser`: the fork's browser order with upstream's longer wait.
- `build.yml`: both sides' steps, including upstream's engine build.
- `ApiKeysActivity`: deleted, as upstream did.

### I. `buddy_settings` coverage
Keys to add, each calling the same setter as its screen:
- **Switches and values:** hide the bubble in Buddy, assistant only when unlocked, default agent for new chats, quiet
  install, keep Wireless debugging on, mute hidden screens, restart after reboot, web screens, other devices on or off,
  routines hidden, files hidden, OpenCode free only, speech engine, ElevenLabs voice, on-phone heat limit, Auto order,
  and `rule_files`.
- **New values for existing keys:** `voice_input` (Parakeet), `voice_output` (ElevenLabs), `live_agent` (Copilot, Pi,
  Vibe, Muse).
- **Per chat:** folder, keep files, Auto, team. **Schedules:** event triggers and limits.
- **Lists:** computers, paired devices and routines (list and remove).
- **Read-only:** per-chat shell approval, like today's `phone_commands_ask`.

The screens are the source of truth: step 12 walks each settings screen and records anything left out, with the reason.

## Steps
One commit each. Docs a step changes (`docs/GUIDE.md`, `linux/AGENTS.md`) go in that step.

1. **Merge commit.** `git merge --no-ff v2.9.0`.
   - Upstream's whole file: `Voice`, `MicServer`, `ClaudeDictation`, `VoiceBar`, `Schedules`.
   - Resolve now: `AssistActivity`, `BuddyApp`, `BuddyService`, `Prefs`, `Sessions`, `Skills`, `SetupActivity`,
     `Helpers`, `CodexDictation`, `strings.xml`, `build.yml`, `buddy-browser`, `docs/GUIDE.md`.
   - Resolve here, finish in the named step: `Bubble` (4), `Updates` and `Tools` (5, 8), `ChatHub`, `ChatActivity`,
     `BrowserTools` (8), `buddy-run` and `run.sh` (7).
   - `BuildInfo`: `2.9.0-fork.1`, code 497. The message lists each conflict and its resolution.
2. **Microphone:** `MicServer.java`, `WakeLoop.java`, `WakeService.java`; `MicServerTest`, `WakeLoopTest`.
3. **Voice engines:** `Voice.java`, `ClaudeDictation.java`, `CodexDictation.java`, `VoiceBar.java`, `ManualMic.java`,
   `HeadsetMic.java` or its caller; `VoiceWindowTest`, `ClaudeDictationTest`, `CodexDictationTest`, `AudioRouteTest`.
4. **Wake turns in the bubble:** `Bubble.java`, `AssistActivity.java`, and the talk part of `ChatHub.java`.
5. **Updates, installer, accessibility:** `Updates.java`, the install part of `Tools.java`, `A11yWatch.java`,
   `BuddyApp.java`, `BuddyService.java`; delete `ApkStagingTest`, trim `InstallCheckTest`.
6. **Schedules:** `Schedules.java`; `SchedulesWaitTest` plus event cases.
7. **Runner, folders and rule mode in the helper:** `linux/buddy-run`, `linux/test/run.sh`.
8. **Chat hub, approvals, chat screen:** `ChatHub.java`, `Tools.java`, `BrowserTools.java`, `ChatActivity.java`,
   `Sessions.java`; delete `HelpersBoxTest`. **The app compiles from here.**
9. **First full check.** Compile, unit tests and `linux/test/run.sh`; fix only what the merge broke. If only CI can
   build it, the orchestrator first gets Nicholas's confirm to push the branch as a draft PR.
10. **Review the 14 files git merged by itself:** `AndroidManifest.xml`, `app/build.gradle.kts`, `browser.js`,
    `CodexLive`, `FilesProvider`, `HiddenNotice`, `Linux.java`, `PhoneTools`, `Ui`, `CONTRIBUTING.md`, `README.md`,
    `docs/PRIVACY.md`, `linux/AGENTS.md`, `third_party/README.md`.
11. **Rule switch:** `Prefs.java`, `ChatHub.java`, `Triggers.java`, `RulesActivity.java`, `strings.xml`.
12. **Settings coverage:** `SettingsTool.java`; `SettingsCoverageTest`, `SettingsFamiliesTest`, `SettingsKeysTest`.
    Two commits are fine: single settings, then per-chat, schedules and lists.
13. **Close the list.** Search for leftovers (`delegate`, `helpersClosed`, `ApiKeysActivity`, conflict markers), and
    update `decisions.md` where the code ended up different from this plan.

Afterwards, as in `AGENTS.md` ("Bringing in official Buddy"): Codex reviews the whole merge, then confirm, push, PR,
release check, tag, install.

## Test plan
| Done when | Proof |
|---|---|
| Ancestor, markers, version | `git merge-base --is-ancestor v2.9.0 HEAD`; `git grep -nE '^(<{7}\|>{7}) '` is empty; `BuildInfo` |
| CI green, fork tests kept | CI on the PR; every deleted or trimmed test is named in `decisions.md` |
| Verdict per feature | `decisions.md`, checked against the brief's list |
| Rule agents' tools and switch | `run.sh`: `rulefiles` gives Claude Bash, Read and Write but no MCP servers, browser or sub-agents; `rule` gives phone tools only. Phone: a rule that writes a file, with the switch on and then off |
| Hey buddy and its gate | `WakeLoopTest`, `WakeWordTest`, `MicServerTest` (adopt, feed after the end, release, no second recorder). Phone: hey buddy with each voice engine, locked, and screen off on battery (nothing records) |
| Voice fixes | `ClaudeDictationTest`'s recorded screens run against `ClaudePrompt`; `AudioRouteTest`; new case: own communication mode isn't a call. Phone: dictate and go live with the speaker, a headset and the watch; hold the mic with a headset on |
| Schedules | `SchedulesWaitTest`: waits while its own chat runs, catches up once, keeps its event over a retry. Phone: one timed and one charger-triggered schedule |
| Update source | `UpstreamNoteTest`; `REPO`/`API` in `Updates`. Phone: `update_buddy` shows the fork's release |
| Settings coverage | One `SettingsCoverageTest` case per new key, and step 12's screen walk |
| Chat folders | `run.sh`: from `chats/x` the arguments hold both imports, the merged settings and the memory folder. Phone: ask a new chat what L1 says and where its memory is |

Also run upstream's own `tools/*-test.sh` scripts once. CI doesn't run them.

## Risks
1. **Rule agents with a shell.** A stranger's message reaches an agent that can run commands with Nicholas's logins
   and files. With Bash it could also call Buddy's own tool server directly and pass as another chat, so upstream's
   refusals no longer bind. Marking text as content lowers this risk but doesn't remove it. The switch is the way out.
2. **The voice port is the hard part.** Two designs for one microphone meet in steps 2-4, and unit tests can't cover
   real audio. If adoption doesn't fit upstream's `Capture` without rewriting it, stop and come back to the Planner.
3. **Non-compiling window** (steps 1-7). Errors surface together in step 9.
4. **Silent merges.** The two audio traps in section A produced no conflict; there may be more. Step 10 and the
   whole-merge review are the guard.
5. **Claude Code changes.** The folder fix relies on `autoMemoryDirectory` and on imports not loading from a subfolder.
   If imports load there later, the text arrives twice, which is harmless.
6. **Upstream's engine build** adds a long CI step that fetches from `ghorbelhamdi/buddy-engine`.
7. **Going back.** Android won't install a lower version code, so undoing a bad release means a new one.

## Questions for Nicholas
1. Agents started by a notification rule can't run commands or write files today, so the sync would give them
   something new. Should they get it?
   - **On by default, with a switch (recommended):** it's what your brief asks for, and this plan assumes it. The
     catch: a message from a stranger then reaches an agent that can use your files and logins.
   - **Off by default, with the same switch:** rules keep working as they do now until you turn it on.
   - **No switch:** rule agents stay phone-only, as official Buddy has it.
