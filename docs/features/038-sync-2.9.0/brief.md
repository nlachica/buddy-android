---
type: brief
feature: 038-sync-2.9.0
created: 2026-12-15
skipped_stages: [research]   # release notes + trial merge already read by the orchestrator   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 038-sync-2.9.0

## Ask (verbatim, never edit)
Read alll the changes, and then suggest which ones to take. If there are any that are useless for me we can leave them out. Also of course note any thst might conflict with my fork

For the security fixes tho I still want notification rule agents to have file access so it can do stuff when receiving notif. Everything else looks good. Do u think we can try the qwen4 anyways or is my phone too shit. Adding those extra free agents is fine since they are free. For teams (2.5 and 2.6) do u think it's better than my pipeline? Could Port over to it if it's better. For the conflicts, should I replace my voice stuff completely with its voice and hey buddy? Cause that sounds convenient, mine isn't working that great. Listening on locked phone works fo rme. For the folder per chat, is that better organization? Could convert my folder setup to that, if it's better. Accessibility auto restore is fine if it's more convenient. Could take their schedules and get rid of my missed schedules fix and port over. Basically for all the merge conflict ones, if his fix is better than mine we can just port over to that one. Only if it's going to sacrifice features would we stay with mine

## Goal
Merge official Buddy v2.9.0 (tag `v2.9.0` on remote `upstream`; fork is at 2.3.19-fork.1) into the fork, taking
every upstream change. Where upstream and a fork feature solve the same thing, use upstream's mechanism and drop
ours, unless that loses a feature Nicholas has; then port only the missing piece onto upstream's code.
Trial merge (2026-12-15): 27 conflicting files, heaviest Voice.java (11), Tools.java (9), ChatHub (8),
MicServer (7), Bubble (7), Schedules (5), ClaudeDictation (5), ChatActivity (5). Policy: pipeline-playbook
`pipeline/upstream-sync.md`.

Per-area decisions (Nicholas, 2026-12-15):
- **Notification-rule agents (upstream 2.6.1 security):** take upstream's "outside text is marked as content" and
  "can't pose as Buddy" parts, but rule-started agents must KEEP file and command tools. Make it a fork switch
  (default: keep file access) rather than deleting upstream's code.
- **Voice / dictation / live / headset (fork 001, 016, 028, 030, 031, 035):** take upstream's voice stack (2.8 voice
  bar, 2.9 TTS, no read-aloud while listening, headset/car button, locked-phone listening #160). Drop a fork fix
  where upstream covers the same behaviour; keep only what upstream lacks, ported onto upstream's code. Record per
  feature in decisions.md which survived and why.
- **Hey Buddy wake word (fork 032, 034, 036):** upstream has NO wake word, so keep it, rebased onto upstream's
  voice code. Nicholas is fine with listening on a locked phone; keep 036's screen-on-or-charging gate (battery).
- **Accessibility auto-restore:** take upstream's (2.3.20); drop fork 025 unless it has something upstream lacks.
- **Updates/installer (fork 008, 014):** take upstream's installer work (2.6.2 no-dialog install, 2.7.2 fix), but
  in-app updates must still come from the fork's releases (nlachica/buddy-android).
- **Schedules:** take upstream's (event triggers). Upstream has no catch-up of missed runs, so port fork 027's
  missed-schedule catch-up onto upstream's Schedules code.
- **Folder per chat (2.6.2):** take it. Every chat, wherever its folder, must still get /root/.buddy/work's
  CLAUDE.md/AGENTS.md and vault L1 (parent-dir loading), and Claude Code's auto memory must stay one shared store
  (today keyed to /root/.buddy/work) rather than splitting per chat folder. Projects keep living in work/<project>.
- **buddy_settings coverage (fork 005, 010, 011, 019):** every new upstream setting through 2.9.0 must be reachable.
- **Everything else** (teams, routines, other devices, computers, Auto + free agents, Qwen4/engines, ElevenLabs,
  Nepali, LaTeX): take as-is.

## Non-goals
- Porting the feature pipeline to Teams; restarting 037 (separate, after this lands).
- New features beyond what the merge needs. No release or push without Nicholas's confirm.

## Done when
- [ ] v2.9.0 is an ancestor of the branch; no conflict markers; version name 2.9.0-fork.1.
- [ ] CI build green (build.yml), unit tests pass, including fork tests kept or adapted.
- [ ] decisions.md lists every overlapping fork feature (001,005,008,010,011,014,016,019,025,027,028,030-036)
      with: dropped for upstream / kept / ported, and why.
- [ ] Notification-rule agents still get file and command tools by default (switch present).
- [ ] Hey buddy wake word still works with upstream's voice stack; screen-on-or-charging gate intact.
- [ ] Missed-schedule catch-up works on upstream's Schedules; event triggers still work.
- [ ] In-app update points at nlachica/buddy-android releases.
- [ ] buddy_settings reaches every upstream setting added 2.3.20 to 2.9.0.
- [ ] Per-chat folders: an agent started in work/chats/<x> still loads work/CLAUDE.md and the same auto-memory.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->
- 2026-12-15 (question card): notification-rule agents get **files + commands, on by default, with a switch to
  turn it off**. He accepted the risk that a tricked rule agent can use logins in Buddy's Linux.
- 2026-12-15: New Buddy icon in this release. Nicholas approved an emblem (MegaMan.EXE emblem in Saber blue and
  silver, drawn by gpt-6.2-astra) for the app icon and everywhere Buddy's image shows, including the floating
  bubble with status versions. Spec: /root/.buddy/work/buddy-icon/INTEGRATE.md.
