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
