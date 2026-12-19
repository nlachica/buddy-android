# Verification: 053-bypass-claude-permissions

Verifier (claude-opus-5-5), 2026-12-19, worktree `buddy-fork-053` at `3f83e655` (base `origin/main` `e93565be`).

## Done-when (plan.md)

| Done-when item | Evidence | Result |
|---|---|---|
| 1. A Bypass chat's run with a shell and files starts Claude Code with the bypass flag and `IS_SANDBOX=1`, Codex with its yolo flag | `linux/buddy-run:538` (`YOLO` line), `:872-886` (`run_claude` adds `--permission-mode bypassPermissions` and the `env IS_SANDBOX=1` prefix before `keyenv`), `:1021` (`run_codex` sandbox array). Local `linux/test/run.sh`: `bypass-claude`, `bypass-codex`, `bypass-service`, `bypass-service-relay` ok. Real agents on this phone (uid 0, Claude Code 2.1.353, codex-cli 0.169.0): P1, P2 below | PASS |
| 2. Same for team members, scheduled runs and rule runs | `Bypass.agentArg` (member follows lead's approvals); all 3 `"ask"` launch sites in `ChatHub.java` (897, 1475, 2718) pass it as the 14th arg (scheduled/rule runs use the first). Tests: `BypassTest.theAgentIsToldOfBypassAlsoForTheChatsMembers`, `everyLaunchOfAChatsAgentPassesTheBypassWord` (CI `apk` job); helper `bypass-rulefiles-{claude,codex}`(+`-flags`), `bypass-quick`, `bypass-legacy` (Glasses quick path) ok | PASS |
| 3. Any other mode starts both agents with today's arguments | Helper `bypass-other-mode-{claude,codex}`(+`-linux`), `bypass-service-other-mode`(+`-relay`) ok: no `--permission-mode`, no yolo flag, `IS_SANDBOX` empty, Codex keeps `--sandbox danger-full-access`. Every pre-existing helper case still passes (CI: 235/0) | PASS |
| 4. A mode switch changes the next run, not a running one | `ask` reads the mode per launch (no stored state); helper `bypass-turn-before`, `bypass-turn-after` (resumes `--resume abc` without the flag) ok. A live process keeping its mode is by design (brief), stated in the GUIDE | PASS |
| 5. Other agents checked and written down | `decisions.md` "Other agents: checked, nothing to change"; GUIDE Bypass bullet names them (OpenCode `.env` caveat); helper `bypass-{opencode,grok,copilot,pi,vibe,muse}`(+`-no-flags`) ok | PASS |
| Ask / Buddy's approval cards unchanged | Diff touches no `Bypass.on`, `approvalsFor`, `Guard` or rule-run limits; `Bypass.java` only adds `agentArg` | PASS |
| Words (sheet, `buddy_settings` card, GUIDE) | `strings.xml:583`, `SettingsTool.java:1315,1355-1358`, `docs/GUIDE.md:311`; `ChatApprovalsSettingTest.everyDescriptionOfBypassSaysWhatTheAgentsDo` (CI) | PASS |

## Blocking real-agent checks (plan P1, P2), run as root in Buddy's Linux

- **P1 Claude Code.** Prompt: run `f=/etc/hostname; wc -l $f; sed -n '1,$p' $f`, `--output-format stream-json --verbose`.
  - Without the flag (`env -u IS_SANDBOX`, `--allowedTools Bash`): init `permissionMode: default`, the command ran,
    tool result `1 /etc/hostname\nlocalhost`, `permission_denials: []`. So the root cause is **only partly reproduced**:
    with a plain `Bash` allow entry this compound command is not denied here; the brief's denials came from live chats
    (and the `~/.claude` sensitive-file check, not reproduced to avoid touching live config).
  - With `IS_SANDBOX=1 --permission-mode bypassPermissions`: init `permissionMode: bypassPermissions`, the same
    command ran with the same result, `permission_denials: []`, exit 0. The launch is accepted.
  - Control: `--permission-mode bypassPermissions` without `IS_SANDBOX` exits 1 with "--dangerously-skip-permissions
    cannot be used with root/sudo privileges", so the `env IS_SANDBOX=1` prefix is required and present.
- **P2 Codex.** `codex exec --dangerously-bypass-approvals-and-sandbox --json --skip-git-repo-check resume --help` exit 0
  (the flag is accepted before `resume`, where `run_codex` puts it). A real
  `timeout 600 codex exec --dangerously-bypass-approvals-and-sandbox --json --skip-git-repo-check -- "..."` exit 0:
  ran `/bin/sh -lc 'echo hi-053'` (exit 0, output `hi-053`) and answered `ok`.

## Tests and CI

- Local `bash linux/test/run.sh`: 235 cases, 1 failed. The failure is `tools/limits-test.sh` failing to start the JVM
  ("Failed to mark memory page as executable", an environment limit on this phone, also seen by the Code Reviewer);
  all 38 `bypass-*` cases ok.
- CI Build run 50533146923 (https://github.com/nlachica/buddy-android/actions/runs/50533146923) on `171c11d1`:
  `helper-tests` success (235 fixtures and runs, 0 failed), `apk` success (`testGithubDebugUnitTest` and release
  builds, F-Droid reproducible). HEAD `3f83e655` differs only by `code-review.md`.

## Diff and review findings

- Full diff `origin/main...HEAD`: `Bypass.java`, `ChatHub.java` (3 one-line edits), `SettingsTool.java`, `strings.xml`,
  `GUIDE.md`, `linux/buddy-run`, tests, feature docs. Nothing outside the plan; `HELPER_VERSION` 51 -> 52 as planned.
- Plan review F1-F5 (round 1) and F1-F2 (round 2): addressed in the plan. Code review round 1 F2, round 2 F3: fixed
  (`f5c3c457`, `d47ff66d`). Code review F1 (Q1): rejected as a code change with reason recorded (`decisions.md`
  "Coded on Q1 option A"); round 3 APPROVE covers option A.

## Open for Nicholas (not blocking this verdict, must be settled before merge)

- **Q1 is unanswered in `brief.md`.** The clarification says "every chat on Bypass"; the code applies the flags only to
  runs that have a shell and files (option A). A Bypass chat with Linux tools off, or a phone-only rule run, gets no
  flag. Switching to option B is one condition in the `YOLO` line plus flipping `bypass-no-linux-*` /
  `bypass-rule-*-no-flags` and the three texts. Check whether the Glasses chat has Linux tools on (D1).

## Pending after release (need the fork installed; plan says non-blocking)

D1 Glasses chat Mac command, D2 Orchestrator `~/.claude` edit + `ps` flag, D3 Ask chat has no flag, D4 Codex chat and a
team member in `ps`, D5 Claude Code sub-agent: pending.

VERDICT: PASS
