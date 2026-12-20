# Verification: 064-job-wake

Verifier: claude-opus-5-5, 2026-12-20. Code at `e29a574d` (last code commit; `9e94b5d5` after it only adds
reviewer notes). Base: `origin/main`.

## Evidence run here

- CI run [50662596587](https://github.com/nlachica/buddy-android/actions/runs/50662596587) on `e29a574d`: green.
  `apk` job ran `./gradlew testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease ...` (BUILD
  SUCCESSFUL; covers `JobWakeTest`, `SchedulesJobTest`, `SchedulesWaitTest`), the F-Droid reproducibility and
  no-Google checks passed; `helper-tests` job (runs `linux/test/run.sh`) green.
- On the phone: `bash linux/test/run.sh` -> 245 fixtures and runs, 1 failed. The one failure is
  `tools/limits-test.sh`: "Error occurred during initialization of VM / Failed to mark memory page as executable"
  (the JVM can't start under this proot; environment, not this change; the same script passes in CI and in the
  code reviewer's run). All nine `wake-env-<agent>` cases (claude, codex, opencode, agy, grok, copilot, pi, vibe,
  muse) pass.
- On the phone: `bash linux/test/buddy-wake.sh` -> 11/11 ok (queued, header, body, call, refused-403, refused-409,
  no-message, no-token, no-token-says-what, retried, unreachable).
- Diff read: `ChatHub`, `Helper`, `JobWake` (new), `McpServer`, `Schedules`, `Team`, `strings.xml`, two tests,
  `linux/buddy-wake`, `linux/test/*`, `docs/GUIDE.md`, `linux/AGENTS.md`. Nothing outside the plan and recorded
  decisions (the `ChatHub`/`Team` changes are the orchestrator's F1 and code review round 1 F1, in `decisions.md`).

## Done-when -> evidence

| # | Done-when item (plan.md) | Evidence | Result |
|---|---|---|---|
| 1 | Job note starts a run in the chat, waits while busy, survives restart | `SchedulesJobTest` (jobNote, join, claim, 4000 limit, `jobText` round trip, legacy JSON) + unchanged `SchedulesWaitTest`, CI green | pass (unit); device a/b pending |
| 2 | Per-chat credential, opens only /wake, 7 days | `JobWake.mint/chat` HMAC over `chat.expiry`; `JobWakeTest` (other key, changed chat/expiry, cut sig, junk, `run-` token, `VALID_MS` edge); CI green | pass |
| 3 | `buddy-wake` in `linux/`, installed on PATH | `linux/buddy-wake`; `Helper` install row `/root/bin/buddy-wake 755`; `buddy-wake.sh` 11/11 here | pass |
| 4 | Marked automated; can't pass for user/Buddy; never `liteAsk` or the team's "The user's last message to you" replay | `JobWake.head` (`[BUDDY_JOB]`) + `Untrusted.fenced` body; `ChatHub.keepAsk` skips scheduled `[BUDDY_JOB]` runs; test `SchedulesJobTest.aLiteLeaderWokenByAJobStillReplaysTheUsersLastMessage` asserts `withAsk` still replays "plan my trip" and `Team.asked` skips the job line, and a user-typed tag still counts; `shown`/`list` keep the note text out of the chat line and the agent's list; source test that the text only reaches `JobWake.body`; CI green | pass (binding rule met) |
| 5 | Every agent type | `run.sh` `wake-env-*` for 9 agents, here and CI; `Helper.command` puts `BUDDY_WAKE=` into `env -i` call, agent-agnostic | pass (stand-ins); real shells pending (e) |
| 6 | Own chat only; screen text/notifications/other chats can't use it | `/wake` needs a valid token, chat taken from the signed token only (body can't name another chat); `wanted()` only for `ask` mode `"1"` (no rule runs, no chats without Linux tools); route after the `remote` return; `JobWakeTest` two-chat and 403/400/413 cases; CI green. Shared-Linux trust boundary accepted (decisions, Question 1) | pass |
| 7 | `docs/GUIDE.md`, `linux/AGENTS.md` | Both diffs read; boundary sentence present | pass |
| 8 | `pipe-job` calls it after release | Outside this repo, after install | pending (d) |

## Device checks pending (need the released fork on the phone; plan.md "Device checks")

- a. Claude Code chat: `buddy-wake "ZEBRA-064 self-test"` -> exit 0, `[BUDDY_JOB]` run starts after the turn, chat
  line is the fixed label without ZEBRA-064.
- b. Same in the Codex Glasses chat.
- c. `$BUDDY_WAKE` against `/mcp` -> 401.
- d. `pipe-job` notify step: wake with id + exit code, missing/bogus credential cases, no token in `.pipelines/` or
  command lines.
- e. `echo ${BUDDY_WAKE:+set}` in OpenCode, Antigravity, Grok, Copilot, Pi, Vibe, Muse shells when next used.

## Open review findings

Code review round 2 (APPROVE) left two minors, not fixed and not rejected in `decisions.md`; neither loses a note
or opens access. Follow-ups, not blockers:
- F1: a BUSY retry racing a second job can leave two job rows (an extra turn, both notes delivered).
- F2: the source test for the local-only `/wake` route could pass if the handler went missing (the code itself is
  right: `McpServer` returns for remote before the wake block).

VERDICT: PARTIAL - all automated checks pass (CI green, phone CLI/helper tests green apart from an environment-only
JVM failure); device checks a-e pending until the fork is released and installed.

## Device result (2026-12-20, fork.16)

- a. PASS: Orchestrator chat (Claude Code), job started with `bin/pipe-job` (PIPE_JOB_WAKE=1), 20 s job, exit 0; `buddy-wake` queued, `[BUDDY_JOB]` run started after the turn with the job id, log and exit code.
- b-e still pending (Codex Glasses chat next time it runs a job).
