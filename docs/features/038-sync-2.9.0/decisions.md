# Decisions: 038-sync-2.9.0
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-15 - One merge commit, then one commit per area
- Options: resolve everything in the merge commit; merge each upstream release in turn; commit the merge with
  upstream's version of the files it rewrote, then port the fork's parts area by area.
- Choice: the third, because a reviewer can then see each port on its own. Cost: the branch doesn't compile between
  steps 1 and 7, so nothing is pushed in that window.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - 001, 016, 030, 031, 033, 035 (audio device, routing, watch worn, call loudness): kept
- Options: drop for upstream's `HeadsetMic`; keep `AudioRoute`, `LiveWatch` and `Worn`.
- Choice: keep, because upstream has no device choice, no `setCommunicationDevice` and no call volume or route code.
  `HeadsetMic` only serves a headset or car button press, and runs only when `AudioRoute` won't route to a headset
  itself, so the two don't both switch the link.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - Buddy's own communication mode isn't a phone call for `ManualMic`
- Options: leave upstream's `ringing()` as it is; exclude `AudioRoute.ownsMode()`.
- Choice: exclude it, as the fork's `AutoPause` does, because a held recording with a headset would otherwise pause
  itself. Git shows no conflict here.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - Voice base: upstream's, with the wake word's shared microphone ported
- Options: keep the fork's `MicServer` and `Voice` and add upstream's engines; take upstream's and port the seams.
- Choice: the second (the brief). Upstream's `Capture` and recognizer pipe replace the fork's buffer, `Window` and
  `PhoneFeed`. Ported: adoption of the detector's audio, `mine`, `serving`, `onNothing`, `capturing`, the watch route.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - 028 (dictation echo): parser dropped, two parts kept
- Options: drop it all; keep it all; keep only what upstream lacks.
- Choice: the last. `ClaudePrompt` reads only inside the prompt box, so the fork's parser goes. Upstream still waits a
  fixed 1.5 s for Claude's prompt, so the wait for "Hold space to record" stays, and so does the guard that a cancelled
  job doesn't open the microphone.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - 032, 034, 036 (hey buddy): kept
- Options: none to drop for; upstream has no wake word.
- Choice: keep, with 036's screen-on-or-charging gate unchanged, rebased on upstream's `Capture` and bubble code.
- By: Nicholas (brief); details Planner (claude-fable-5-2)

## 2026-12-15 - 025 (accessibility rebind): upstream restores, a slim watcher stays
- Options: drop 025; keep both whole; upstream's restore plus the part it lacks.
- Choice: the last, because upstream does nothing when the service is listed but not connected, the case 025 was built
  for. `A11yWatch` keeps that check, one notice and its log, and runs after upstream's restore.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - 008 (update source, upstream note): kept
- Options: upstream's `Updates` as it is; the fork's source and note on upstream's installer.
- Choice: the second, because updates must come from `nlachica/buddy-android`.
- By: Nicholas (brief)

## 2026-12-15 - 014 (installer on the first try): mechanism dropped, message kept
- Options: keep the fork's APK copies and double launch; upstream's only; upstream's plus the honest message.
- Choice: the last. Upstream 2.7.2 fixes the cause, an old installer left in Recents. The result still says when the
  installer wasn't seen and what to tap. `ApkStagingTest` goes and `InstallCheckTest` is trimmed.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - 027 (missed schedules): ported
- Options: upstream's skip-when-busy rule; the fork's wait and catch-up on upstream's class.
- Choice: the second. `keep()` covers all three ways a schedule starts, and a retry keeps its event.
- By: Nicholas (brief); details Planner (claude-fable-5-2)

## 2026-12-15 - 005, 010, 011, 019 (`buddy_settings`): kept and extended
- Options: single settings only; every setting on upstream's screens, approval gates read-only.
- Choice: the second, because the brief asks for every setting. Per-chat shell approval is read-only, like
  `phone_commands_ask`, so an agent can't loosen its own gate.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - 002, 023 (runner, messages into a running turn): kept, combined
- Options: upstream's one-shot `-p`; the fork's stdin stream plus upstream's partial messages and thinking.
- Choice: the second, because upstream can't hand a message to a running turn.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - 015 dropped, 017 mostly dropped, 020 Bypass kept
- Options: keep or drop each.
- Choice: 015 goes, because upstream replaced the sub-agents box with teams (`HelpersBoxTest` goes too). 017 uses
  upstream's `following`, and only its `fold()` and focus guards stay. Bypass stays as a fourth approvals card, but
  money actions asked from another device are still confirmed on the phone.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - 003, 004, 006, 007, 009, 012, 013, 018, 020-watch, 022, 024, 026, 029: kept
- Options: none to drop for.
- Choice: keep, because upstream has no counterpart (watch app, time zone fix, release check).
- By: Planner (claude-fable-5-2)

## 2026-12-15 - Rule agents: a separate `rulefiles` mode behind one switch, on by default
- Options: the normal mode `1`; a `rulefiles` mode (Linux tools, but no MCP servers, browser or sub-agents); a setting
  per rule.
- Choice: `rulefiles`, because it gives what the brief asks for and nothing more. Found while planning: fork 2.3.19
  already denies rule runs commands and file writes, so this is new access. The default is Question 1 in the plan.
- By: Planner (claude-fable-5-2); the default is Nicholas's (brief, to be confirmed)

## 2026-12-15 - Chat folders: the workspace's instructions, settings and memory are passed on each Claude run
- Options: approve imports per folder in `~/.claude.json`; change the user's global Claude settings; pass them as
  arguments in `buddy-run`.
- Choice: arguments, because they touch no shared file and no other Claude session. Tested from a chat folder: Claude
  Code loads the parent `CLAUDE.md`, skills and agents, but not its imports, the workspace's `.claude/settings.json`
  (hooks) or the workspace's memory.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - Rule agents: the switch alone decides, and `rulefiles` is the agent's normal Linux mode
- Replaces the details of "a separate `rulefiles` mode" above (review round 1, F1 and F3).
- Options: also require the chat's own Linux switch; the rule switch alone. Block sub-agents and web tools per agent;
  leave them as in a normal Linux chat.
- Choice: the rule switch alone, because new chats have Linux off by default and a rule would then never get files. The
  mode is passed per run, so the chat's own setting doesn't change. Sub-agents and web tools stay, because a shell can
  do the same. Buddy's MCP servers and browser are off for every agent, in shared code.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - Rule agents: no sandbox around the shell; Nicholas decides on the trade-off first
- Options: build a separate Linux for rule runs; file tools without a shell; full access with the limit stated.
- Choice: the last as the recommendation, because the brief asks for commands too, with file tools only as the second
  option in Question 1. `bwrap` and `mount` don't work in Buddy's Linux (checked), and a separate Linux is a feature of
  its own. Claude Code does keep file tools inside one folder when it has no shell (checked).
- By: Planner (claude-fable-5-2); open until Nicholas answers Question 1

## 2026-12-15 - 027: the event is stored with the waiting run, and a refused run gives its count back
- Options: count only the first attempt; count when the run starts and undo it if the helper refuses.
- Choice: the second, because the count is already stored, so it holds across a restart without another flag.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - Hey buddy: silence is `onNothing`, and a fallback frees the microphone first
- Options: upstream's `onEnd` for every recognizer error; the fork's split between silence and real errors.
- Choice: the second, because only `onNothing` opens the second window. Before the recognizer uses its own microphone,
  the fork's `WakeWord.unfed()` and `release()` run, at one point in `startPhone`.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - `AGENTS.md` and L1 also reach the agents that don't read them
- Options: Claude only, trusting upstream for the rest; add what each agent lacks to Buddy's system text.
- Choice: the second, through upstream's existing block. Grok gets `AGENTS.md`; every agent except Claude and Codex gets
  L1. The catch: the providers of the free models then see L1.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - `buddy_settings`: ElevenLabs key and Lite added, two keys dropped
- Options: the earlier draft's list; a list taken from 2.9.0's setters and switches.
- Choice: the second. The key goes through the existing `key_file` path with its card. "OpenCode free only" and "heat
  limit" go, because 2.9.0 has no control for them.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - Rule agents: OpenCode Lite gets the file and command tools too
- Options: leave Lite phone-only and say so; turn Lite off for rule runs; use upstream's shell path in Lite for `rulefiles`.
- Choice: the third, because upstream already has that path for Qwen4 and only the condition changes. Turning Lite off
  would give a small model the full prompt.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - Corrects the `buddy_settings` entries: speech provider, speech engine, chat folder, live agent
- Options: one key per control on the screens; the earlier table, which wrote `voice_output` to the wrong setting.
- Choice: the first. `voice_output` stays on `setSpeechEngine`, and `phone_speech_engine` is new for the pinned Android
  engine. `chat/<id>/folder` takes `own`, `workspace` or `work/<path>`. `live_agent` gains only Copilot and Pi, like its
  picker; Vibe and Muse go into `default_agent`, whose picker lists every agent.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - Hey buddy: Parakeet's silence is `onNothing` too
- Options: leave Parakeet's `onEnd`; change the one line for an empty transcript.
- Choice: the second, because the other engines already do it and only `onNothing` opens the second window.
- By: Planner (claude-fable-5-2)

## 2026-12-15 - Lite chats get L1 as well
- Replaces "not in a Lite chat" in the plan (review round 2, F2).
- Options: leave Lite out, which needs Nicholas's agreement; add L1 only; add L1 and `AGENTS.md`.
- Choice: L1 only, at the end of Lite's prompt file, because the brief says every chat. OpenCode already reads `AGENTS.md`
  from parent folders in Lite (tested with 2.5.1 and a stand-in model), so a copy would arrive twice. The text is the
  same for every chat, so the shared prompt file and the engine's saved start still work.
- By: Planner (claude-fable-5-2)

## 2026-12-15 Plan loop ended without APPROVE (orchestrator)
Round 3 left two majors, both accepted as stated, no dispute: F1 (switch-off rule runs must keep L1 out of both
Claude's and Lite's prompts; test inspects the prompts), F2 (schedule catch-up waits while its own team leader has
work or a continuation pending; unrelated busy chats don't block). Planner folds them into plan.md in one run, then
code. Rule-agent access answered by Nicholas (brief, Clarifications).

## 2026-12-15 - Phone-only rule runs: L1 is kept out of what Claude sends, not only out of its arguments
- Options: leave L1 out of the appended text; a separate Claude conversation for rule runs; L1 only as appended text,
  with `claudeMdExcludes` and, for `rule` runs, `--system-prompt-snapshot off`.
- Choice: the third. The first fails in the workspace and in a resumed chat (tested with Claude Code 2.1.347), and the
  second would lose the chat's context. Lite leaves L1 out of its prompt file for these runs.
- By: Planner (claude-fable-5-2), from review round 3, F1

## 2026-12-15 - 027: a due schedule waits for its own chat's team
- Options: wait on `s.running` only; add `Team.working` and `carrySoonUntil` for that chat; also add `Team.moreToCome`.
- Choice: the second, because `moreToCome` can stay true with no continuation coming. Other chats' teams don't count.
- By: Planner (claude-fable-5-2), from review round 3, F2

## 2026-12-15 13:40 Code loop void, rerun (orchestrator)
The first coder run hit Claude's 5-hour usage limit partway through step 7 (rule switch, left uncommitted), and both
fix runs failed on the same limit at once. The three review rounds therefore reviewed unfinished work, so their
REVISE verdicts aren't a dispute to settle. The WIP is committed; the code loop runs again from the coder, which
finishes the remaining plan steps and answers Round 3 findings F1-F13.

## 2026-12-15 - 028: upstream's `ClaudePrompt` rejects the fork's artifacts; no box, no words
- Options: keep the fork's parser; upstream's parser as it is; upstream's parser without its "no box drawn" fallback
  and with the fork's three guards.
- Choice: the third (review F4). Replaying the fork's 14 screens against `ClaudePrompt` failed five: the voice command,
  its echo, `● Recording…` and a box that isn't closed could be sent as the words. The fallback read from the last `❯`
  on a screen without a whole box; Claude Code's input box always has its two rules, and a scrolled box keeps both.
  `ClaudeDictationTest` is restored against `ClaudePrompt.text`.
- By: Coder (claude-sonnet-5-5), from review F4

## 2026-12-15 - `buddy_settings` coverage of 2.9.0 (plan step 12, review F8)
- Screen walk: every setter a 2.9.0 screen has and a 2.3.19 one doesn't is in plan section I's table. Left out, each
  because it isn't a setting with a value: adding a computer (needs the user's host and key exchange; `computer/<name>`
  only lists and removes), how a computer asks, pairing a device (a QR code on the screen), ElevenLabs' browser
  sign-in (`elevenlabs/key` takes a key file), the Add connection screen's tab, Storage's delete switches, and home
  screen shortcuts.
- `chat/<id>/team` is `on`/`off`: off keeps the team (refused while it works), on brings the last one back. Setting a
  team up, and its members, stay on the chat's screen and the leader's own tool.
- `auto_order` and `chat/<id>/auto_agents` take a comma-separated list; agents left out of `auto_order` follow in their
  old order, and `auto_agents` needs at least one.
- Cards kept in a Bypass chat, beyond 020's list: `other_devices`, `web_screens`, `quiet_install`, `rule_files`,
  `assist_unlocked_only` (each lets someone else in or takes a guard away), and `elevenlabs/key` as every `/key`.
- `quiet_install`, `debug_lock`, `mute_hidden` and `background_restart` turn on only once background mode is paired, and
  `web_screens` only while `other_devices` is on, as their screens show them.
- By: Coder (claude-sonnet-5-5)

## 2026-12-15 - "Check again" is limited on the phone like a rule's run (review F9)
- Options: enter rechecks into the active rule jobs; a separate set that only the tool refusals read.
- Choice: the second. A recheck gets the refusals (settings, installs, phone commands, links and the rest), and none of
  a rule run's countdown, reply or note handling. The set is cleared when the chat stops working.
- By: Coder (claude-sonnet-5-5)

## 2026-12-15 - Restore: a backup's "rule files off" holds (review F14)
- Options: `rule_files` as one more safety switch (this phone's value stays, the backup's is ignored); also take the
  backup's value when it is off.
- Choice: the second. The switch is on by default, so on a new phone "this phone's own value" is unset and a backup made
  with it off would turn it on.
- By: Coder (claude-sonnet-5-5)

## 2026-12-15 - `onphone_device` follows the screen's rule, `auto` included (review F17)
- Without a Snapdragon and without Qwen4 downloaded on Buddy's engine, the screen offers only `cpu`, so the tool now
  refuses `auto` there too (it took it before).
- By: Coder (claude-sonnet-5-5)

## 2026-12-15 - Plan steps 10 and 13 closed
- The files git merged by itself carry the fork's pre-merge hunks line for line, compared against
  `git diff v2.3.19 3dfe170`. Two differ on purpose: `FilesProvider` has none of them (014's per-attempt APK copies,
  plan section D), and `linux/AGENTS.md` has step 12's ElevenLabs key note.
- No conflict markers, `ApiKeysActivity` or `helpersClosed` left. The remaining `delegate` mentions are upstream's.
- By: Coder (claude-sonnet-5-5)

## 2026-12-15 - A follow-up to a rule's run or "Check again" waits for the run's end (review F21)
- Options: end the rule's process when the user writes; hold the message until the run ends.
- Choice: hold it, because ending the process would drop its background job. The cost: a long job delays the answer
  (Stop puts the message back in the box). The line under the message still says "gets it at its next step"; a string
  of its own would need every language.
- By: Coder (claude-sonnet-5-5)


## 2026-12-15 15:45 Code loop ended without APPROVE (orchestrator)
Second loop: six review rounds in all, findings 13 -> 7 -> 3 -> 1, CI green on every round. The last, F24 (a timed-out
rule process can still take a Linux-off chat's follow-up), is real and accepted as stated, no dispute. One coder run
fixes it with a test; the reviewer then looks only at `git diff 6a3b4c72ad7d85b8b93e86ae75900f2642a7be48..HEAD`.

## 2026-12-15 - A rule run's limit lasts as long as its helper (review F24)
- Options: end the timed-out run and ignore its late events; keep the limit on the run's token, which ends with the
  helper.
- Choice: the token. It is saved with "rule", so a helper that outlived Buddy is limited too. A token saved by a Buddy
  that was killed with its helper is never revoked, so it is dropped when a newer run's agent connects (buddy-run
  starts no agent while an earlier run lives). Until then, at most 24 h, that chat stays limited.
- Only what `outsideRun` guards lasts this long; `ruleRun`'s own (Trust, Bypass, countdown) end with the run as before.
- By: Coder (claude-sonnet-5-5)

## 2026-12-15 16:00 F24 follow-up (orchestrator)
Round 7: the security part of F24 holds (a late rule helper can't take live input; token guard, tests pass, CI
green). Left: after a rule run's watchdog timeout, a queued follow-up can stay stuck (not delivered, box empty).
One more targeted coder run: a follow-up queued when the watchdog idles a rule run goes back to the box or starts
its own run; test through ChatHub.onEvent with a late result and buddy_done. Then a focused review.

## 2026-12-15 - A follow-up to a timed-out rule run goes back to the message box (review F24, round 7)
- Options: back to the box; start a run of its own.
- Choice: the box. A timeout doesn't stop the helper, so buddy-run could refuse a new run as busy. No line of its own
  under the error (the one there says "You stopped it", and a new string needs every language).
- Only rule runs and "Check again". An ordinary run that times out keeps its queued note as before.
- By: Coder (claude-sonnet-5-5)

## 2026-12-15 - New emblem: what changed beyond INTEGRATE.md's list, and what still shows the old look
- Options: copy only the listed files; also fix what the round emblem breaks or what still draws the old face.
- Choice: also changed, because each still drew the old face or assumed its shape: the watch's `bubble_face` and
  `bubble_face_thinking`; the floating bubble's shadow outline (now a circle) and its unread dot (moved 4dp in, onto
  the round edge) in `Bubble.java`; the comment in `Face.java`. The "fired" flash is white-silver instead of gold.
  Not icons, so left: `docs/banner.png`, `fastlane/.../featureGraphic.png` and `phoneScreenshots/` (old face and
  coral); the coral accent colour (the default UI theme in `Theme.java`, the watch's `Look.java`); the unread dot's
  cream rim.
- By: Coder (claude-sonnet-5-5)
