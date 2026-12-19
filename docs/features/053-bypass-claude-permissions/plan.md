# Plan: 053-bypass-claude-permissions

## 2026-12-19 (Planner, claude-fable-5-2)

## Goal

In a chat whose approvals are **Bypass**, the agent's own permission layer is off too: Claude Code starts with
`--permission-mode bypassPermissions` (and `IS_SANDBOX=1`, needed as root) and Codex with
`--dangerously-bypass-approvals-and-sandbox`. That holds for every run that chat starts: a message, an Auto run, the
run for notes added while working, a scheduled run, a notification rule's run, and its team's members. Chats on Ask /
Routine allowed / Always ask start their agents exactly as today. Buddy's own approval layer (phone tools, payments,
passwords, always-ask buttons) is unchanged. A mode change takes effect from the chat's next run.

Done when:
1. A Bypass chat with Linux tools on starts Claude Code with the bypass flag and `IS_SANDBOX=1`, and Codex with its
   yolo flag.
2. The same holds for that chat's team members, scheduled runs and rule runs.
3. A chat on any other mode starts both agents with today's arguments, byte for byte.
4. Switching the mode changes the next run, not a running one.
5. The other agents are checked and what was found is written down.

Non-goals:
- Any change to Buddy's own cards, `Bypass.on`, `approvalsFor`, Guard or the rule-run limits on Buddy's tools.
- Giving a chat with Linux tools **off** a shell or file tools (see Design: the flag is applied only with Linux tools on).
- Ending a running agent when the mode changes.
- OpenCode, Antigravity, Grok, Copilot, Pi, Vibe, Muse: no code change (they already skip their checks with Linux
  tools on; see "Other agents").
- `codex-remote` (not a Buddy chat) and the version bump/release (the usual release steps after merge).

## Design

**One new word from the app to the helper, applied in two launch functions.**

- **App (Java).** A run's `ask` gets a 14th argument: `bypass` or empty. It is `bypass` when the chat's stored
  approvals are Bypass; for a team member's chat (`Session.parent` set) it is the parent chat's approvals that count.
  The decision lives in `Bypass.java` (a fork file) as `Bypass.agentArg(...)`, so `ChatHub.java` (upstream's file)
  only gains the argument at its three `"ask"` call sites (`:897`, `:1475`, `:2717`). It does **not** use
  `approvalsFor()` / `Bypass.on()`: those answer "may Buddy skip a card" and are `""` for members and false in rule
  runs on purpose; this feature must not change them.
- **Helper (`buddy-run`).** `ask` reads `${14:-}`. After `DEV` is normalised (`rulefiles` → `DEV=1`), one line sets
  `YOLO=1` only when the word is `bypass` **and** `DEV=1`. Why the Linux-tools gate: in bypass mode Claude Code
  ignores the allow list, so a Bypass chat with Linux tools off would gain Bash/Write/Edit, and Codex's yolo flag
  would replace its `read-only` sandbox. Linux tools off is a capability setting of Buddy's, not an approval, and the
  brief leaves Buddy's layer alone. The same gate keeps a phone-only rule run (`DEV=rule`) out by construction.
  - `run_claude`: with `YOLO=1`, `args+=(--permission-mode bypassPermissions)` and the launch gets an
    `env IS_SANDBOX=1` prefix in front of the existing `keyenv` prefix (`env IS_SANDBOX=1 [env -u … ] claude …`), so
    it works with and without a saved service. `--allowedTools`, the `deny` list and `--tools ""` stay as they are:
    deny rules hold in bypass mode, and `PreToolUse` hooks (release gate, no-long-foreground) still run.
  - `run_codex`: with `YOLO=1`, `sandbox=(--dangerously-bypass-approvals-and-sandbox)` instead of
    `(--sandbox danger-full-access)`: one flag in the same array, so no question of the two conflicting. The MCP
    `default_tools_approval_mode="approve"` lines stay. (The pipeline already runs Codex on this phone with that
    flag: playbook golden rule 5.)
- **Run-time fallback.** `IS_SANDBOX` is undocumented and Claude Code updates itself on the phone; an older Codex may
  not know the flag. If a bypass launch is refused at start, every Bypass chat would be dead until a Buddy release.
  So, next to the existing "no conversation found" retries in the run loop: when `YOLO=1`, the agent exited non-zero
  and `last-error.log` holds a **start-up refusal** (Claude: `cannot be used with root/sudo`, or an unknown/invalid
  `--permission-mode` option; Codex: `unexpected argument '--dangerously-bypass-approvals-and-sandbox'`), set
  `YOLO=0`, post one `buddy_step` line ("Claude Code would not start without its permission checks: this run keeps
  them. (<first line of the error>)") and run once more. The patterns match argument/start-up errors only, which
  cannot occur after the agent has begun work, so a message is never run twice.
- **Mid-chat change.** Nothing to build: the app sends the chat's current mode with every `ask`. A process that is
  still alive (background jobs; later messages reach it through `say`) keeps the mode it started with until it exits,
  as it keeps its folder. Said in the GUIDE.
- **Other agents (checked, no change).** With Linux tools on they already run without their own checks, whatever the
  chat's approvals: Antigravity `--dangerously-skip-permissions` (`buddy-run:1361`), Grok `--always-approve` (1577),
  Copilot `--allow-all` (1670), Vibe `--auto-approve --trust` (1952), Muse `--approval-mode never` +
  `--disable-sandbox` (2060), Pi has no checks (1775), OpenCode gets no `permission` key (1188; its default allows
  everything, `*.env` reads may ask; not installed on this phone, so not changed blind). Recorded in `decisions.md`
  and one clause in the GUIDE.
- **Words.** The Bypass description gains one sentence in three places that already describe the mode: `GUIDE.md:311`,
  `chat_approvals_bypass_info` (`res/values/strings.xml`, English only exists) and `SettingsTool.effect("bypass")`
  (the card an agent's `buddy_settings` change shows; keep its start `no approval cards`, a test reads it).

Alternatives considered:
- Use `approvalsFor()`/`Bypass.on()` for the value: rejected, they exclude members and rule runs, which the brief includes.
- Let the helper decide from a file the app writes: rejected, a second source of truth for one word.
- Fold it into the `DEV` argument (`1bypass`): rejected, `DEV` is compared in ~40 places.
- Apply the flag with Linux tools off and add deny rules for Bash/Write/Edit: rejected, more moving parts for no prompt removed.
- Exclude rule runs (research's advice): rejected, the brief's clarification names them; see Risks.
- Members only when they "work", not "look only": rejected, the brief says team members, and a look-only member
  already has `Bash` allowed outright; what keeps it to looking is its instructions and Buddy's cards, both unchanged.
- No fallback, just the error bubble: rejected, a Claude Code self-update could stop every Bypass chat at once.
- Kill the live agent when the mode changes: rejected, the brief says "from the chat's next run".

## Steps

1. **Helper: the argument and the two launches.** `app/src/main/assets/linux/buddy-run`: usage comment (`[bypass]`
   after `[quick]`, one line on what it does); `ask)` parses `${14:-}`; `YOLO` set after the `RULE`/`DEV` lines;
   `run_claude` flag + `env IS_SANDBOX=1` prefix; `run_codex` sandbox array; `HELPER_VERSION=52`.
   Tests in `linux/test/run.sh`: `as_agent` takes a 6th optional word (passed as `$14`, with `""` for `$13`); the
   `capture` stand-in also writes `IS_SANDBOX=${IS_SANDBOX:-}` into `cap-text`; the cases of the test plan (T1-T7).
2. **Helper: fallback.** Same two files: the two retries in the run loop (Claude, Codex) and the `buddy_step` line;
   the stand-in refuses when `BUDDY_FAKE_REFUSE=1` and its arguments hold the flag (prints the real refusal text to
   stderr, exit 1). Tests T8.
3. **App: send the word.** `Bypass.java`: `agentArg` (pure core on strings + the overload that finds the parent chat);
   `ChatHub.java`: the argument at the three `"ask"` sites (the two short ones get `""` for `quick` first).
   Tests in `BypassTest.java` (T9, T10).
4. **Words.** `app/src/main/assets/linux/GUIDE.md` (the Bypass bullet at 311: the sentence, "from the chat's next
   run", and that the other agents already do so with Linux tools on), `res/values/strings.xml`
   (`chat_approvals_bypass_info`), `SettingsTool.java` (`effect("bypass")`). Sentence, same meaning in all three:
   "With Linux tools on, Claude Code and Codex also run without their own permission checks (the chat's team,
   scheduled and rule runs too), from the chat's next run."
5. **Records.** `docs/features/053-bypass-claude-permissions/decisions.md`: anything decided while coding, and the
   real refusal texts the fallback's patterns were written from (P3). The pending device checks below are the
   Verifier's to list in `verify.md`.

## Test plan

CI: `bash linux/test/run.sh` (job `helper-tests`) and `./gradlew testGithubDebugUnitTest` (job `apk`).

| Done-when | Proof |
|---|---|
| 1 Claude | **T1** `as_agent c1 claude 1 proj "" bypass`: arguments hold `--permission-mode`, `bypassPermissions`; `cap-text` holds `IS_SANDBOX=1`; `linux_claude` still holds (allow list unchanged). **T2** the same with a saved-service model (`@svc/m`, `keyenv` not empty): flag and `IS_SANDBOX=1` both there. |
| 1 Codex | **T3** `as_agent x1 codex 1 proj "" bypass`: has `--dangerously-bypass-approvals-and-sandbox`, has no `--sandbox`. |
| 2 rule runs | **T4** `rulefiles` + `bypass`: Claude and Codex as T1/T3, and `rule_on`'s other checks hold (no user MCP servers, no browser). `rule` + `bypass`: `phone_claude` / `phone_codex` hold and neither flag is there. |
| 2 members, scheduled, Auto, notes run | **T9** `Bypass.agentArg`: own chat bypass → `bypass`; routine/strict/"" → `""`; member of a Bypass chat → `bypass` whatever its own value; member of an Ask chat, or parent gone → `""`. **T10** source scan (as `BypassTest.noCardFrameDecidesByItself` reads files): `ChatHub.java` has exactly as many `Bypass.agentArg(` as `"ask", ses.id, ses.backend` launch sites (3), so a run path, or one a later upstream sync adds, can't miss it. Scheduled and rule runs go through the first site (`send`). |
| 3 other modes unchanged | **T5** dev `1` without the word: no `--permission-mode`, `IS_SANDBOX=` empty, Codex has `danger-full-access` and no bypass flag (the existing `rulefiles-*`, `rule-*`, `rule-ordinary-*` cases keep passing untouched). **T6** dev `0` + `bypass`: neither flag, `IS_SANDBOX=` empty, Codex still `read-only` + `shell_tool` disabled. |
| 4 next run | **T7** one chat, run with `bypass` then without: the second run resumes (`--resume`) and has no flag. (A live process keeping its mode is by design; GUIDE says so.) |
| 5 other agents | **T5b** for opencode, grok, copilot, pi, vibe, muse: dev `1` + `bypass` → `linux_<agent>` holds and no bypass flag of Claude's or Codex's appears. Findings in `decisions.md` and the GUIDE. |
| Fallback | **T8** with `BUDDY_FAKE_REFUSE=1`, Claude and Codex each: the last captured arguments have no bypass flag, the events hold one `buddy_step` naming the refusal and no `buddy_error`; without a refusal text in stderr (plain exit 1) there is no retry and the `buddy_error` shows as today. |

On this phone before release (Verifier, in Buddy's Linux as root, run in the background because of the
no-long-foreground hook; small real Claude/Codex calls):
- **P1** root cause and fix, real Claude Code: in an empty temp folder,
  `claude -p --allowedTools Bash --output-format json "<run exactly: f=/etc/hostname; wc -l \$f; sed -n '1,\$p' \$f>"`
  and the same with `IS_SANDBOX=1` + `--permission-mode bypassPermissions`. Expect `.permission_denials` empty in the
  second. Record both outputs; if the first has no denial either, say so (the cause is then only partly reproduced).
- **P2** Codex takes the flag where the helper puts it: `codex exec --dangerously-bypass-approvals-and-sandbox --json
  --skip-git-repo-check resume --help` exits 0, and one real `codex exec --dangerously-bypass-approvals-and-sandbox
  --json --skip-git-repo-check -- "say ok"` with `timeout 600`.
- **P3** capture the real refusal texts for the fallback's patterns: `claude -p --permission-mode bypassPermissions`
  as root without `IS_SANDBOX` (research has it: "--dangerously-skip-permissions cannot be used with root/sudo
  privileges"), `claude -p --permission-mode nosuch`, `codex exec --nosuch-flag`.

Pending for `verify.md` after the release is installed (need the released app and Nicholas; `VERDICT: PARTIAL` until
done, none blocks the merge because the fallback keeps a refused start working):
- **D1** Glasses chat (Bypass, Linux tools on): a request that operates the Mac through `bin/mac` with a compound
  command runs without "requires approval" and without a card of Buddy's that isn't about secrets or money.
- **D2** Orchestrator chat (Bypass): edit a file under `~/.claude/` with the Edit tool: no "sensitive file" denial.
  `ps` shows the chat's `claude` with `--permission-mode bypassPermissions`.
- **D3** Set that chat to Ask, send a message once the agent has ended: `ps` shows no bypass flag.
- **D4** A Codex chat on Bypass answers and runs a shell command; a team member of a Bypass chat shows the flag in `ps`.
- **D5** Claude Code's own sub-agent (Agent tool) in a Bypass chat runs a compound command without a denial
  (inheritance is documented only loosely).

## Risks

- **Rule runs read other people's text** and now run with the agent's checks off when the chat is on Bypass and the
  rules screen's files switch is on. Accepted because the brief names rule runs, and the step is small: such a run
  already has `Bash`, `Write` and `Edit` allowed outright (Codex: `danger-full-access`), Buddy's own limits on a rule
  run (its token, `outsideRun`, cards never skipped by Bypass) stay, and a phone-only rule run is untouched. Undoing
  it is one condition (`RULE != 1` in the `YOLO` line).
- **`~/.claude` is no longer protected by Claude Code in Bypass + Linux tools chats** (hooks, settings): a
  prompt-injected agent could edit its own guardrails. Same exposure as `Bash` already gave; hooks still run.
- **`IS_SANDBOX=1` is inherited** by what the agent starts (nested `claude`, the pipeline's runs). Harmless: the
  pipeline sets it already.
- **Undocumented switch / flag drift**: covered by the fallback and its note in the chat; the chat then behaves as
  before this feature.
- **A live agent keeps bypass after the chat is set back to Ask**, until it exits (background jobs can keep it for
  long). By the brief ("next run"); said in the GUIDE. Stop ends it at once.
- **`permissions.disableBypassPermissionsMode`** in a settings file would switch the mode off; none is set here. What
  Claude Code prints then is unknown, so the fallback may not match it and the error bubble would show its words.
- **Sync surface**: three one-line edits in `ChatHub.java`; the logic is in `Bypass.java` (fork file).
- The helper is copied into Linux only when `VERSION_CODE` changes: the feature is live with the next release, not
  with the merge.

## Open questions

None.
