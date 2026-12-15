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
  `Voice.takesFeed` asks upstream's `ownAudio` for the phone engine, so a recognizer found not to read Buddy's audio
  isn't fed on the next wake.
- **Recognizer on its own microphone:** `startPhone` gets there without a capture after a stalled pipe, a failed pipe
  or a failed capture. At that one point, before `startListening`, it calls the fork's `WakeWord.unfed()` (extended to
  release the adopted capture) and then `WakeWord.release()`, which now really closes the detector's recorder. If the
  recorder is still open after its 300 ms, the turn ends with an error and the recognizer doesn't start.
- **`Listener.onNothing`:** keep, passed through upstream's `endpoint()` and `holdingScreen()` wrappers. It is called
  when an engine heard nothing: an empty result, and Android's `ERROR_NO_MATCH` and `ERROR_SPEECH_TIMEOUT`, which is how
  ordinary silence arrives. Claude's and ChatGPT's dictation already do this in the fork. `Parakeet.work` sends an empty
  transcript to `onEnd`, so that one line changes; its failures and cancels stay on `end()`. Upstream's kept partial
  words (`keepHeard`) still win and go to `onFinal`. Every other error stays `onEnd`. The wake word needs the
  difference: `onNothing` opens the second window, `onEnd` ends the turn.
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
from all three ways a schedule starts. `sameRun` also compares the new trigger fields.

- **A chat's own team counts as that chat at work.** `due()` waits, and its hour starts again, while the chat runs, a
  member of its team works (`Team.working`), or its leader is about to carry on (`carrySoonUntil`). Otherwise a due
  message could start in the 1.5 s before the leader's next turn and take the members' answers into the scheduled task.
  Only the due chat's own team is asked, so upstream's `aboutToCarryOn`, which looks at every chat, isn't used here, and
  unrelated busy chats still don't hold a schedule up. Not `Team.moreToCome`: it stays true for answers the leader won't
  pick up by itself (after Stop on everything), and the schedule would then wait forever.
- **The event survives a restart.** The stored entry becomes `<chat id>|<event>`, split at the first `|`. An entry with
  only an ID (today's format) is a timed run. `restore` fills both `waiting` and `because`.
- **One count per run that went out.** Upstream counts as soon as the send returns. When the helper then refuses it as
  busy, `busy()` takes that count back (same day only, never below 0) and puts the event back in `because`. The retry
  counts when it starts. The count is already stored, so this also holds across a restart.

### F. Notification-rule agents
**The brief's premise is off.** Fork 2.3.19 already denies rule runs Bash, Write, Edit and the web
(`linux/buddy-run:466`). Claude could only still read workspace files, which 2.6.1 closes. So this gives rule agents
new access rather than keeping it. Nicholas confirmed it on 2026-12-15 (brief, Clarifications).

- Keep all of upstream's code: outside text marked as content, no posing as Buddy, no Bypass, and the tools it refuses
  in a rule's run.
- Add one setting, `rule_files` (default on): a switch on the rules screen and a `buddy_settings` key.
- **The switch alone decides, for every rule run:** a chat made for the rule, one it reuses, a chat the rule is bound
  to, and "Check again". The chat's own Linux switch isn't consulted, because it is off in new chats by default and a
  rule would then never get files. Upstream already has a rule's runs follow the rule, not the chat. `ChatHub` passes
  `rulefiles` or `rule` for that run only and never writes the chat's Linux setting, so later ordinary turns keep theirs.
- The prompts in `Triggers` (a rule's run, and "Check again") that say shell and files are off are built from the same
  switch. With it on they say to use them only for what the rule asks.
- **In `buddy-run`,** `rulefiles` becomes `DEV=1` plus `RULE=1`. `RULE=1` does three things in shared code:
  `mcp_extra` returns none of Buddy's MCP servers, the background browser stays off, and Antigravity still refuses.
- **OpenCode Lite** has a tool list of its own that ignores the mode: upstream gives only Qwen4 on the phone a shell
  there (`BUILD`). With `rulefiles`, any Lite run takes that path too, so it gets `bash`, `read`, `write` and `edit` next
  to the phone tools, and upstream's short text on files and commands without its lines on building Android apps. With
  `rule`, and in ordinary turns, the list stays exactly upstream's.

What each agent then has is its normal Linux mode in 2.9.0, always with the phone server:

| Agent | Shell and files | Its own sub-agents and web | MCP servers in its own config file |
|---|---|---|---|
| Claude | yes | yes | no (`--strict-mcp-config`) |
| Codex | yes (full access) | yes | yes, and its ChatGPT apps, as in upstream's phone-only rule run |
| OpenCode | yes | yes | yes |
| OpenCode Lite | yes | no | no |
| Grok, Pi, Vibe, Muse | yes | as each agent has them | no (a config per run) |
| Copilot | yes (`--allow-all`) | yes | yes |

The plan no longer promises to keep sub-agents and web tools off: an agent with a shell can start another agent or use
`curl`, so a per-agent block would cost work in eight runners and hold nothing back. Buddy's own team, schedule,
install and computer tools still refuse in a rule's run, as upstream has it. Nicholas's phone has only Claude and Codex
installed, and neither has an extra MCP server in its own config today.

**What can't be enforced.** The fence around a notification's text stays sound: its code is made fresh
for each prompt, after the message was written. But once a message has fooled an agent that has a shell, nothing in Buddy's Linux confines it.
Checked on this phone: `bwrap` fails, `mount` inside `unshare` reports success and mounts nothing, other runs' tokens
can be read from their command lines, and `~/.claude.json` holds a Buddy token. The run's own token stays bound to its
chat, but the agent could pick up another. A real boundary would need a separate Linux for rules, which is a feature of
its own. What Claude Code does enforce is file tools without a shell, limited to one folder: tested, reads and writes
outside it were refused. Nicholas accepted the risk and chose files and commands, on by default, with the switch.

- Rejected: passing plain `1` (it would also hand Buddy's MCP servers, such as mail, to a stranger's message).
- Rejected: a per-rule setting (more UI than the brief asks for).

### G. A folder per chat
Take upstream's folders. Tested from `chats/x` below a workspace like ours: Claude Code still loads the parent
`CLAUDE.md`, skills and agents. It does **not** load the files that `CLAUDE.md` imports (ours is only two imports:
`AGENTS.md` and L1), the workspace's `.claude/settings.json` (compaction hook, release gate, compaction window), or the
workspace's memory.

Fix, in `run_claude` only, when the run's folder isn't the workspace:
- Append the files `$W/CLAUDE.md` imports to the system prompt. Tested: both arrive. L1 has its own rule, below.
- Pass one `--settings` JSON: the workspace's `settings.json` merged with upstream's `showThinkingSummaries`. Tested: its hooks run.

In every Claude run, that JSON also sets `autoMemoryDirectory` to `~/.claude/projects/-root--buddy-work/memory`
(computed from `$W`). Tested: the same memory loads from both folders.

**A phone-only rule run (`rule`) gets no L1 from Claude's prompt either.** Leaving it out of the appended text isn't
enough. In the workspace, where a new rule's chat runs, Claude loads L1 by itself. And a resumed conversation repeats its
first system prompt and ignores the new one (Claude Code 2.1.347). So, in `run_claude`:
- **L1 comes only from the appended text, in every folder.** Each run's `--settings` lists the files `CLAUDE.md` imports,
  except `AGENTS.md`, in `claudeMdExcludes`. Ordinary and `rulefiles` runs append L1, in the workspace too; `rule` runs
  don't. `AGENTS.md` still goes to all of them.
- **`rule` runs also pass `--system-prompt-snapshot off`,** so they send their own prompt. Leave the flag out if
  `claude --help` doesn't list it, because an older version would refuse to start.

Tested with the real Claude Code against a stand-in server, in the workspace and a project folder: the ordinary turn's
request held L1, the resumed rule run's didn't, and the next ordinary turn's did again; also with the rule run first.
Two limits: a chat that already loaded L1 in the workspace before this update keeps it in its history until Claude
compacts it, and Claude's own sub-agents in the workspace no longer get L1, as in any other folder.

Other agents get what they lack through upstream's existing block that adds `AGENTS.md` to Buddy's system text:
- **`AGENTS.md`:** add Grok to the list, in the workspace itself too. Upstream's own comment says Grok never read the
  file, and Grok takes the system text on every run (`--rules`). OpenCode and Pi read it themselves.
- **L1** (whatever else `CLAUDE.md` imports): added for every agent except Claude and Codex, in every folder. Codex has
  it in its global file. Not in a phone-only rule run.
- **Lite chats:** their prompt is a file of its own (`lite-prompt.md`), so the block above doesn't reach them. L1 goes at
  the end of that file, with the same words for every chat, so chats keep sharing one prompt file and the phone's engine
  keeps its saved start. The warm-up uses the same file. A `rule` run leaves L1 out, so it gets a second shared file,
  named by its content like the first. `AGENTS.md` isn't added: OpenCode reads it itself in Lite too
  (tested with OpenCode 2.5.1: from a chat folder, a git project and the workspace), and a copy would send it twice.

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
Each key calls what its screen calls, including the immediate effect. Taken from the setters and switches that 2.9.0
has and 2.3.19 doesn't:

| Control | Key | Calls |
|---|---|---|
| Hide the bubble in Buddy | `bubble_hide_in_app` | `setBubbleHideInApp`, then `applyBubbleSetting` |
| Assistant only when unlocked | `assist_unlocked_only` | `setAssistUnlockedOnly` |
| Default agent for new chats | `new_chat_default_agent` | `setNewChatDefaultAgent` |
| Quiet install | `quiet_install` | `setQuietInstall` |
| Keep Wireless debugging on | `debug_lock` | `setDebugLock`, then `DebugLock.changed` |
| Mute hidden screens | `mute_hidden` | `setMuteHidden`, then `HiddenMute.check` |
| Restart after reboot | `background_restart` | `Background.setRestart` |
| Other devices, web screens | `other_devices`, `web_screens` | `WebDevices.setOn`; `setWebScreens`, then `WebDevices.changed` |
| Routines hidden, files hidden | `routines_hidden`, `files_hidden` | their setters |
| Who reads aloud | `voice_output` (new value `elevenlabs`, refused until ElevenLabs has a key, as on the chat's sheet) | `setSpeechEngine`, as today, then `stopSpeaking` |
| The phone's speech engine | `phone_speech_engine`: `default`, or the package of an installed engine (`Voice.engines`) | `setTtsEngine` (`""` for `default`), then `stopSpeaking` |
| ElevenLabs voice | `elevenlabs/voice` | `setElevenVoice` |
| ElevenLabs key | `elevenlabs/key` | `ElevenLabs.saveKey`, `signOut` |
| Auto order | `auto_order` | `hub.setAutoOrder` |
| Files in rule runs (fork) | `rule_files` | its setter |
| Chat folder | `chat/<id>/folder`: `own`, `workspace`, or `work/<path>` | `own`: `hub.setOwnFolder`; `workspace`: `hub.setFolder("")`; `work/<path>`: `hub.setFolder(path)` |
| Per chat | `chat/<id>/keep_files`, `auto`, `auto_agents`, `team`, `lite` | `hub.setKeepFiles`, `setAuto`, `setAutoRoute`, `setTeam`, `setLite` |
| Per-chat shell approval | `chat/<id>/shell_ask`, read-only like `phone_commands_ask` | none |

- **`elevenlabs/key`** uses the existing key path (`KeySetting`): from `key_file` only, shown as "set" or "none", `""`
  removes it, always a card. `call()`'s name check and the tool's description gain the name.
- **`lite`** was already missing at 2.3.19. It is one line, so it comes along.
- **`folder`** reads `own` when the chat has its own folder or will get one with its first message. The `work/` prefix
  keeps a project named "own" apart. The folder must exist in the workspace. Both hub calls refuse while the chat's
  agent is working, and the tool passes that message on, so an agent can't move the chat it is running in.
- **New values for existing keys:** `voice_input`: Parakeet (`Parakeet.stopLater` when leaving it, as the screen does).
  `live_agent`: Copilot and Pi only, like its picker. `default_agent`: Copilot, Pi, Vibe and Muse (its picker lists every
  agent).
- **Schedules:** event triggers and limits in `chat/<id>/schedule`. **Lists:** computers, paired devices and routines
  (list and remove).
- **Left out:** "OpenCode free only" and "heat limit", which an earlier draft listed. Neither has a control in 2.9.0:
  sign-in sets the first, and the engine handles heat by itself.

The screens are the source of truth. Step 12 starts by walking each one against this table, before any key is written,
and records anything left out, with the reason.

## Steps
One commit each. Docs a step changes (`docs/GUIDE.md`, `linux/AGENTS.md`) go in that step.

1. **Merge commit.** `git merge --no-ff v2.9.0`.
   - Upstream's whole file: `Voice`, `MicServer`, `ClaudeDictation`, `VoiceBar`, `Schedules`.
   - Resolve now: `AssistActivity`, `BuddyApp`, `BuddyService`, `Prefs`, `Sessions`, `Skills`, `SetupActivity`,
     `Helpers`, `CodexDictation`, `strings.xml`, `build.yml`, `buddy-browser`, `docs/GUIDE.md`.
   - Resolve here, finish in the named step: `Bubble` (4), `Updates` and `Tools` (5, 8), `ChatHub`, `ChatActivity`,
     `BrowserTools` (8), `buddy-run` and `run.sh` (7).
   - `BuildInfo`: `2.9.0-fork.1`, code 497. The message lists each conflict and its resolution.
2. **Microphone:** `MicServer.java`, `WakeLoop.java`, `WakeService.java`, `WakeWord.java`; `MicServerTest`, `WakeLoopTest`.
3. **Voice engines:** `Voice.java`, `ClaudeDictation.java`, `CodexDictation.java`, `VoiceBar.java`, `ManualMic.java`,
   `Parakeet.java`, `HeadsetMic.java` or its caller; `VoiceWindowTest`, `ClaudeDictationTest`, `CodexDictationTest`,
   `AudioRouteTest`.
4. **Wake turns in the bubble:** `Bubble.java`, `AssistActivity.java`, and the talk part of `ChatHub.java`.
5. **Updates, installer, accessibility:** `Updates.java`, the install part of `Tools.java`, `A11yWatch.java`,
   `BuddyApp.java`, `BuddyService.java`; delete `ApkStagingTest`, trim `InstallCheckTest`.
6. **Schedules:** `Schedules.java`, `Events.java`; `SchedulesWaitTest` plus event cases.
7. **Runner, folders and rule mode in the helper:** `linux/buddy-run`, `linux/test/run.sh`. The rule mode is its own
   commit.
8. **Chat hub, approvals, chat screen:** `ChatHub.java`, `Tools.java`, `BrowserTools.java`, `ChatActivity.java`,
   `Sessions.java`; delete `HelpersBoxTest`. **The app compiles from here.**
9. **First full check.** Compile, unit tests and `linux/test/run.sh`; fix only what the merge broke. If only CI can
   build it, the orchestrator first gets Nicholas's confirm to push the branch as a draft PR.
10. **Review the 14 files git merged by itself:** `AndroidManifest.xml`, `app/build.gradle.kts`, `browser.js`,
    `CodexLive`, `FilesProvider`, `HiddenNotice`, `Linux.java`, `PhoneTools`, `Ui`, `CONTRIBUTING.md`, `README.md`,
    `docs/PRIVACY.md`, `linux/AGENTS.md`, `third_party/README.md`.
11. **Rule switch:** `Prefs.java`, `ChatHub.java`, `Triggers.java`,
    `RulesActivity.java`, `strings.xml`; a small unit test for the mode and the prompts.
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
| Rule agents' tools and switch | `run.sh`, one stand-in per rule-capable agent (all but Antigravity), reading its arguments and generated config: `rulefiles` has shell and files, the phone server with the run's own token and chat, and none of Buddy's MCP servers or browser; `rule` has the phone only. Antigravity refuses both. OpenCode Lite on a model other than Qwen4, one chat: `rulefiles` lists `bash`, `read`, `write`, `edit` and the phone tools; `rule`, then an ordinary turn, list what upstream lists. Unit: the mode and both prompts follow the switch, and the chat's Linux setting is unchanged afterwards. Phone: with the new switch never touched and "Linux tools in new chats" off, an unbound rule writes a file; then a reused chat, a bound chat, and the switch off; then an ordinary turn in that chat still has its own setting |
| Hey buddy and its gate | `WakeLoopTest`, `WakeWordTest`, `MicServerTest` (adopt, feed after the end, release, no second recorder; after `unfed()`, which every fallback goes through, nothing is adopted and the recorder is closed; a recorder that stays open ends the turn; the next wake adopts only if `ownAudio` says yes). The outcome of each recognizer error as a pure function: no match and timeout are "nothing", or the kept words; others end the turn. Parakeet's last step (transcript to listener) as a small static method: empty text gives `onNothing` and the second window, text gives `onFinal`, a failure gives `onEnd` and no second window. Phone: hey buddy with each voice engine, locked, and screen off on battery (nothing records); "hey buddy" alone, then a request in the second window, with the phone recognizer and with Parakeet |
| Voice fixes | `ClaudeDictationTest`'s recorded screens run against `ClaudePrompt`; `AudioRouteTest`; new case: own communication mode isn't a call. Phone: dictate and go live with the speaker, a headset and the watch; hold the mic with a headset on |
| Schedules | `SchedulesWaitTest`: waits while its own chat runs, catches up once; a charger event falls due after a member answers: it waits while the continuation is pending and during the leader's turn, then runs once with its reason; another chat that is busy, or whose team is, doesn't hold it up; a queued charger event keeps its reason over a restart; an old ID-only entry restores as a timed run; busy, then started, at a cap of 1 delivers the reason and ends with a count of 1. Phone: one timed and one charger-triggered schedule |
| Update source | `UpstreamNoteTest`; `REPO`/`API` in `Updates`. Phone: `update_buddy` shows the fork's release |
| Settings coverage | The table in section I, checked by step 12's screen walk first. One `SettingsCoverageTest` case per key: read, approved change (with its immediate effect), denied change (nothing written). `voice_output` and `phone_speech_engine`: changing one leaves the other, and `default` clears the pin. `folder`: a chat with messages goes from its own folder to a project and back to the same folder; `own` before the first message; `workspace`; refused while the agent works. `SettingsKeysTest` for `elevenlabs/key`: never shown, refused in `value`, removed with `""` |
| Chat folders | `run.sh`, with one marker in `AGENTS.md` and another in L1, from `chats/x` and from a project folder: Claude's arguments hold both, plus the merged settings and the memory folder; Grok's, Copilot's, Vibe's and Muse's text holds both; OpenCode's and Pi's holds L1 (they read `AGENTS.md` themselves); Lite's final prompt file holds L1 and not `AGENTS.md`, and both folders get the same file; Codex's holds `AGENTS.md`. Switch off, in one project chat and in one workspace chat, for Claude and for Lite: an ordinary turn, a `rule` run, an ordinary turn. The L1 marker is in Claude's final arguments and in the instruction file Lite's config selects for both ordinary turns, and in neither for the `rule` run; Claude's `claudeMdExcludes` names L1 every time, and only the `rule` run has `--system-prompt-snapshot off`. Once by hand, the same three turns with the real Claude Code against a stand-in server, reading the requests. Phone: Claude and Codex each repeat both from a new chat; a memory Claude saves in one chat is known in another |

Also run upstream's own `tools/*-test.sh` scripts once. CI doesn't run them.

## Risks
1. **Rule agents with a shell.** A stranger's message reaches an agent that can run commands with Nicholas's logins
   and files, and nothing on the phone can confine it once it has been fooled (section F). Marking the text as content
   lowers the chance but doesn't remove it. With another token found in Linux, it could also pass as another chat, where
   the refusals for rule runs don't apply. The switch is the way out.
2. **The voice port is the hard part.** Two designs for one microphone meet in steps 2-4, and unit tests can't cover
   real audio. If adoption doesn't fit upstream's `Capture` without rewriting it, stop and come back to the Planner.
3. **Non-compiling window** (steps 1-7). Errors surface together in step 9.
4. **Silent merges.** The two audio traps in section A produced no conflict; there may be more. Step 10 and the
   whole-merge review are the guard.
5. **Claude Code changes.** The folder fix relies on `autoMemoryDirectory` and on imports not loading from a subfolder.
   If imports load there later, the text arrives twice, which is harmless.
6. **Upstream's engine build** adds a long CI step that fetches from `ghorbelhamdi/buddy-engine`.
7. **Going back.** Android won't install a lower version code, so undoing a bad release means a new one.
8. **L1 goes to more agents.** Free models in OpenCode and the other new agents now get Nicholas's personal notes file
   in their instructions, as the brief's "every chat" asks. Their providers see it.
9. **Lite chats get slower when L1 changes.** L1 is 3 KB, roughly 800 tokens. The phone's engine reads it once and then
   starts from its saved state, until L1 is edited. By upstream's own figure (9,000 tokens take over 15 minutes) that is
   over a minute each time.
