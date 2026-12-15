---
type: verify
feature: 038-sync-2.9.0
---
# Verify: 038-sync-2.9.0 (orchestrator, 2026-12-15)

| Done when | Evidence | Result |
|---|---|---|
| v2.9.0 ancestor, no markers, 2.9.0-fork.1 | `merge-base --is-ancestor v2.9.0 HEAD` ok; 0 conflict markers outside docs; BuildInfo VERSION "2.9.0-fork.1", code 497 | pass |
| CI green, unit tests | CI runs 49665503822, 49668151773, 49670425133 green (phone + watch tests, release builds, F-Droid repro) | pass |
| decisions.md per overlapping feature | 001,005,008,010,011,014,016,019,025,027,028,030-036 all present | pass |
| Rule agents keep files + commands by default, switch | `Prefs` rule_files default true; RuleFilesTest, BackupRuleFilesTest; run.sh rule cases | pass |
| Hey buddy on upstream voice, gate intact | WakeWordTest, WakeLoopTest, WakeFeaturesTest; reviewed rounds 1-6 | pass (unit); phone check after install |
| Missed-schedule catch-up + event triggers | SchedulesWaitTest (team, continuation, retry) | pass |
| In-app update from the fork | Updates.java API = nlachica/buddy-android | pass |
| buddy_settings covers 2.3.20-2.9.0 | SettingsCoverageTest, SettingsKeysTest, SettingsFamiliesTest; gaps in decisions.md | pass |
| Per-chat folders keep work/CLAUDE.md + shared memory | buddy-run workspace settings; run.sh folder and ordinary/rule sequences | pass (stand-in); phone check after install |
| New icon everywhere (added 2026-12-15) | f9dbe2a, c4415b1; review round 9 APPROVE | pass; look on the phone after install |

Not testable here: real device rendering, live wake word, a real rule notification. Checked on the phone after the
release install: icon, bubble states, "hey buddy, bedtime", a notification rule run.
Review: code rounds 1-9, final APPROVE (rounds 8 and 9 focused). Decisions for the no-APPROVE loops in decisions.md.
