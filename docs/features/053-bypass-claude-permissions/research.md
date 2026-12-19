# Research: 053-bypass-claude-permissions
<!-- Researcher writes here. Sources on every claim. -->

## 2026-12-19 (Researcher, claude-sonnet-5-5)

## Summary
- The brief's finding is incomplete: with Linux tools on (`DEV=1`), `buddy-run` already allows `Agent Task Bash Read Write Edit Glob Grep Skill` besides `mcp__phone` (`app/src/main/assets/linux/buddy-run:820-843`; seen in a live Buddy chat's `/proc/<pid>/cmdline`). It passes no `--permission-mode`. The prompts come from checks an allow rule does not cover (sensitive paths, some compound Bash).
- The one launch point for Claude Code chats is `run_claude` (`buddy-run:812-878`). Add the flag to `args`, and `IS_SANDBOX=1` to its environment.
- **Gate on `DEV=1` and `RULE!=1`, not on approvals alone.** Bypass mode ignores the allow list, so a Bypass chat with Linux tools off would gain Bash/Write (inference from the docs' "skips permission prompts" + "Allow rules have no effect"). `rulefiles` is `DEV=1 RULE=1` (`buddy-run` near the top: `[ "$DEV" = rulefiles ] && { DEV=1; RULE=1; }`) and reads other people's text.
- `buddy-run` does not know the chat's approvals today. Java must pass it: `ask` args end at `$13` (`quick`) (`buddy-run:521-522`); three callers: `ChatHub.java:897`, `:1475`, `:2717`.
- Take the value from `ChatHub.approvalsFor(id)` / `Bypass.on(c, chat)` (`ChatHub.java:2094`, `Bypass.java`): it returns `""` for sub-agents and team members (unless the parent is `strict`), and `Bypass.on` excludes rule runs.
- As root, bypass needs `IS_SANDBOX=1`: tested here, Claude Code 2.1.353, uid 0 (output below). Nothing in the app or repo sets it (`grep -rn IS_SANDBOX app/src/main linux tools`: no hits).
- A running process keeps its mode: a later message can go into the same process (`say`, `buddy-run:434-441`; `ChatHub.sendLive`, `:2619`). Switching Bypass off takes effect only once that process exits; background jobs can keep it alive for long.
- Codex with Linux tools already runs `--sandbox danger-full-access` (`buddy-run:1009-1011`). agy, grok, copilot, vibe, muse already have their skip/allow-all flag in developer mode; pi has no permission checks. Only OpenCode may need a one-liner.

## Repo map
- `app/src/main/assets/linux/buddy-run` (`HELPER_VERSION=51`, line 25; bump it): `ask` parsing 521-522; `run_claude` 812-878; `--allowedTools ... "${deny[@]}"` 860; `keyenv` (`env ...` prefix for saved services) 865-876; launch `"${keyenv[@]}" claude` 877; run loop with three `run_claude` calls (resume retry, `QUICK` reload) 2295-2322.
- Other agents, developer mode: codex 1011; opencode 1188 (`$dev=="1"` sets no `permission` key); agy 1361; grok 1576; copilot 1670; pi 1777 (comment); vibe 1952; muse 2063 with `--approval-mode never` 2060.
- `ChatHub.java`: `devArg` 2544, `ruleMode` 2539, `setApprovals` 2124 (also reachable via `buddy_settings`, `SettingsTool.java:1315`, whose help says "applies from the chat's next step").
- `WarmUp.java:244` also calls `ask` (Lite, OpenCode); unaffected.
- `linux/test/run.sh`: stand-in agents capture args; `as_agent <chat> <backend> <dev> <folder> [lite]` ~line 645 passes 12 args, so it needs a way to pass the new one; `linux_claude` / `phone_claude` / `linux_opencode` assertions ~665-690 (`linux_opencode` requires `.permission == null`; `rulefiles` uses it). Run: `bash linux/test/run.sh` (CI: `.github/workflows/build.yml` `helper-tests`).
- Java tests: `app/src/test/java/app/buddy/assistant/BypassTest.java`; CI runs `./gradlew testGithubDebugUnitTest` (`build.yml:70`).
- User-facing text that describes Bypass: `app/src/main/assets/linux/GUIDE.md:311` (and 144), `chat_approvals_bypass_*` in `res/values/strings.xml`.
- `app/src/main/assets/linux/codex-remote`: not a Buddy chat; ChatGPT picks permissions there (header comment).

## Prior art
- https://code.claude.com/docs/en/permission-modes and /permissions (fetched 2026-12-19 via a summarising fetch agent; partly paraphrased):
  - "Deny rules block in every mode, including `bypassPermissions`." Explicit ask rules, critical-path `rm`/`rmdir` and tools needing user interaction still prompt. In `-p`, what would still prompt is denied.
  - Writes to protected paths such as `.git` and `.claude` are no longer prompted.
  - Root/sudo is refused. `IS_SANDBOX` is **not documented**.
  - `permissions.disableBypassPermissionsMode: "disable"` (any scope) turns the mode off. None seen here: `~/.claude/settings.json` has no `permissions`, `/etc/claude-code` absent.
  - Subagent inheritance is not clearly documented (unverified).
- Device test, `claude -p --permission-mode bypassPermissions` with a throwaway HOME and dead API URL:
  - without `IS_SANDBOX`: `--dangerously-skip-permissions cannot be used with root/sudo privileges for security reasons`
  - with `IS_SANDBOX=1`: starts (`system/init`); no acceptance dialog in `-p`.
- Real denials in this device's transcripts (`~/.claude/projects`, `sdk-cli`), today in the workspace chat: "requested permissions to edit /root/.claude/hooks/no-long-foreground.sh which is a sensitive file" (18:22, 18:23); "This Bash command contains multiple operations. The following part requires approval: f=...; wc -l $f; sed -n '479,$p' $f" (18:45). Older: the same message for `rm -rf`/`rm -f` and `tail -f` parts. Why a part is flagged despite `Bash` being allowed is unverified.
- OpenCode https://opencode.ai/docs/permissions/ (V2 format): default allows everything incl. `external_directory`; `*.env` reads ask. The page does not say what `opencode run` does with `ask`, nor cover V1 `"permission":"allow"`. OpenCode is not installed here, so untestable on device. Suggest: note it, don't change.
- Codex https://developers.openai.com/codex/noninteractive: default approval policy of `exec` not stated (unverified); Buddy already sets full access and `default_tools_approval_mode="approve"` for MCP.

## Constraints and risks
- `-p` has no permission prompt UI: a "requires approval" is a denial returned to the model. That this is what surfaces to Nicholas as cards (the agent then asking) is unverified. Cards from Buddy's own layer (`run_on_computer` with secret/money, always-ask buttons) stay.
- Still possible after the change: critical-path `rm` denials, and hook blocks (`PreToolUse` hooks still run, e.g. the workspace release gate and `no-long-foreground.sh`; a hook block is not a permission prompt).
- Bypass + Linux tools removes Claude Code's protection of `~/.claude` (hooks, settings), so a prompt-injected agent could edit its own guardrails. `Bash` is already allowed, so the added exposure is small but real.
- `IS_SANDBOX=1` is inherited by everything the agent spawns (nested `claude`), and, being undocumented, a Claude Code update could change it; the run would then fail with the root error.
- Keep `--disallowedTools`/`--tools ""` for rule runs as is.
- Put `IS_SANDBOX` so it works with and without the `keyenv` `env -u ...` prefix (with `keyenv` empty, `"${keyenv[@]}" IS_SANDBOX=1 claude` is not parsed as an assignment; use `export` or `env`).
- The helper is re-copied into Linux only when `VERSION_CODE` changes (`Helper.java:230`): a release needs the usual bump.
- Whether the Glasses chat has Linux tools on is not checked; without them it has no Bash at all and is out of scope of this change.
