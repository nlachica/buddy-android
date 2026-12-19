# Plan: 053-bypass-claude-permissions

## 2026-12-19 (Planner, claude-fable-5-2)

Revised 2026-12-19 after plan review round 1 (F1-F5; answers in `plan-review.md`).

## Goal

In a chat whose approvals are **Bypass**, the agent's own permission layer is off too: Claude Code starts with
`--permission-mode bypassPermissions` (and `IS_SANDBOX=1`, needed as root) and Codex with
`--dangerously-bypass-approvals-and-sandbox`. That holds for every run that chat starts and that has a shell and
files (Q1 asks Nicholas to confirm that condition): a message, an Auto run, the run for notes added while working, a
scheduled run, a notification rule's run, and its team's members. Chats on Ask / Routine allowed / Always ask start
their agents exactly as today. Buddy's own approval layer (phone tools, payments, passwords, always-ask buttons) is
unchanged. A mode change takes effect from the chat's next run.

Done when:
1. A Bypass chat's run that has a shell and files starts Claude Code with the bypass flag and `IS_SANDBOX=1`, and
   Codex with its yolo flag.
2. The same holds for that chat's team members, scheduled runs and rule runs.
3. A chat on any other mode starts both agents with today's arguments, byte for byte.
4. Switching the mode changes the next run, not a running one.
5. The other agents are checked and what was found is written down.

Non-goals:
- Any change to Buddy's own cards, `Bypass.on`, `approvalsFor`, Guard or the rule-run limits on Buddy's tools.
- Giving a run without Linux tools a shell or file tools (see Design and Q1: the flags go only where the run already
  has them).
- A retry without the flags when an agent refuses them (dropped in review round 1, F3): the existing error shows.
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
  `YOLO=1` only when the word is `bypass` **and** `DEV=1`, that is, when the run has a shell and files: the chat's
  Linux tools are on, or it is a rule's run and the rules screen's "Shell and files in a rule's run" is on (that
  switch decides for a rule's run, whatever the chat's Linux tools say: `ChatHub.java:895-900`). Why the gate: in
  bypass mode Claude Code ignores the allow list, so a run without Linux tools would gain Bash/Write/Edit and reads
  outside its folder, and Codex's yolo flag would replace its `read-only` sandbox. Linux tools off is a capability
  setting of Buddy's, not an approval, and the brief leaves Buddy's layer alone. All the agent is refused in such a
  run is the shell and files themselves, which is what Linux tools off means, so there is no other prompt for the
  flag to remove. The same gate keeps a phone-only rule run (`DEV=rule`) out by construction. The brief's clarification reads "every chat on Bypass", so this exception is Q1
  for Nicholas.
  - `run_claude`: with `YOLO=1`, `args+=(--permission-mode bypassPermissions)` and the launch gets an
    `env IS_SANDBOX=1` prefix in front of the existing `keyenv` prefix (`env IS_SANDBOX=1 [env -u … ] claude …`), so
    it works with and without a saved service. `--allowedTools`, the `deny` list and `--tools ""` stay as they are:
    deny rules hold in bypass mode, and `PreToolUse` hooks (release gate, no-long-foreground) still run.
  - `run_codex`: with `YOLO=1`, `sandbox=(--dangerously-bypass-approvals-and-sandbox)` instead of
    `(--sandbox danger-full-access)`: one flag in the same array, so no question of the two conflicting. The MCP
    `default_tools_approval_mode="approve"` lines stay. (The pipeline already runs Codex on this phone with that
    flag: playbook golden rule 5.)
- **A refused start.** No retry (review F3: the error log covers the whole run, so a match can't prove nothing
  had begun, and a second launch could repeat an action). If Claude Code or Codex refuses the flags, the run ends
  through the existing error path (`buddy-run:2323-2332`) with the agent's own words in the chat. That the versions
  on this phone accept the launch is proven before merge (P1, P2). `IS_SANDBOX` is undocumented, so a later agent
  update could refuse it: the GUIDE says what to do then (set the chat to another approvals mode until Buddy is
  updated).
- **Mid-chat change.** Nothing to build: the app sends the chat's current mode with every `ask`. A process that is
  still alive (background jobs; later messages reach it through `say`) keeps the mode it started with until it exits,
  as it keeps its folder. Said in the GUIDE.
- **Other agents (checked, no change).** With Linux tools on they already run without their own checks, whatever the
  chat's approvals: Antigravity `--dangerously-skip-permissions` (`buddy-run:1361`), Grok `--always-approve` (1577),
  Copilot `--allow-all` (1670), Vibe `--auto-approve --trust` (1952), Muse `--approval-mode never` +
  `--disable-sandbox` (2060), Pi has no checks (1775), OpenCode gets no `permission` key (1188; its default allows
  everything, `*.env` reads may ask; not installed on this phone, so not changed blind). Recorded in `decisions.md`
  and one clause in the GUIDE.
- **Words.** One sentence, same meaning in the three places that describe the mode to a reader:
  `chat_approvals_bypass_sum` (`res/values/strings.xml`; the line the approvals sheet shows above its two lists,
  `ChatActivity.java:2277-2293`), `SettingsTool.effect("bypass")` (the card an agent's `buddy_settings` change shows;
  keep its start `no approval cards`, a test reads it) and the Bypass bullet in `GUIDE.md:311`.
  `chat_approvals_bypass_info` is read nowhere and is left alone. The sentence:
  "In a run that has a shell and files, Claude Code and Codex also start without their own permission checks: this
  chat's and its team's runs with Linux tools on, and a notification rule's run with "Shell and files in a rule's
  run" on, whatever this chat's Linux tools say. From the chat's next run."
  Checked against the two opposite settings:

  | Chat's Linux tools | Rules switch | The chat's, its team's and scheduled runs | A rule's run | Sentence |
  |---|---|---|---|---|
  | on | off | flags | none (phone only) | "with Linux tools on" / the rule's run only "with ... on" |
  | off | on | none | flags | not "with Linux tools on" / "whatever this chat's Linux tools say" |

Alternatives considered:
- Use `approvalsFor()`/`Bypass.on()` for the value: rejected, they exclude members and rule runs, which the brief includes.
- Let the helper decide from a file the app writes: rejected, a second source of truth for one word.
- Fold it into the `DEV` argument (`1bypass`): rejected, `DEV` is compared in ~40 places.
- Exclude rule runs (research's advice): rejected, the brief's clarification names them; see Risks.
- Members only when they "work", not "look only": rejected, the brief says team members, and a look-only member
  already has `Bash` allowed outright; what keeps it to looking is its instructions and Buddy's cards, both unchanged.
- Retry once without the flags when the start is refused: dropped in review (F3), a second execution path the brief
  doesn't ask for; the error bubble and a mode change cover it.
- The flags in runs without Linux tools too, with deny rules to keep the shell off: Q1's option C.
- Kill the live agent when the mode changes: rejected, the brief says "from the chat's next run".

## Steps

1. **Helper: the argument and the two launches.** `app/src/main/assets/linux/buddy-run`: usage comment (`[bypass]`
   after `[quick]`, one line on what it does); `ask)` parses `${14:-}`; `YOLO` set after the `RULE`/`DEV` lines;
   `run_claude` flag + `env IS_SANDBOX=1` prefix; `run_codex` sandbox array; `HELPER_VERSION=52`.
   Tests in `linux/test/run.sh`: `as_agent <chat> <backend> <dev> <folder> [lite] [bypass] [model]` (the word goes in
   as `$14` with `""` for `$13`, the model in the model slot); `quick <chat> [quick|""] [backend] [dev] [bypass]`;
   both start the helper with `env -u IS_SANDBOX` (a pipeline run has `IS_SANDBOX=1` in its own environment, CI
   doesn't); the `capture` stand-in also writes `IS_SANDBOX=${IS_SANDBOX:-}` and
   `ANTHROPIC_BASE_URL=${ANTHROPIC_BASE_URL:-}` into `cap-text`; the cases T1-T7, T5b, T11.
2. **App: send the word.** `Bypass.java`: `agentArg` (pure core on strings + the overload that finds the parent chat);
   `ChatHub.java`: the argument at the three `"ask"` sites (the two short ones get `""` for `quick` first).
   Tests in `BypassTest.java` (T9, T10).
3. **Words.** `res/values/strings.xml` (`chat_approvals_bypass_sum`), `SettingsTool.java` (`effect("bypass")`),
   `app/src/main/assets/linux/GUIDE.md` (the Bypass bullet at 311: the sentence; that a running agent keeps the mode
   it started with until it ends; that the other agents already do so with Linux tools on; and "if an agent's update
   ever refuses that start, the chat shows its error: set the chat to another approvals mode until Buddy is
   updated"). Test T12.
4. **Records.** `docs/features/053-bypass-claude-permissions/decisions.md`: anything decided while coding. The device
   checks below are the Verifier's.

## Test plan

CI: `bash linux/test/run.sh` (job `helper-tests`) and `./gradlew testGithubDebugUnitTest` (job `apk`).

| Done-when | Proof |
|---|---|
| 1 Claude | **T1** `as_agent c1 claude 1 proj "" bypass`: arguments hold `--permission-mode`, `bypassPermissions`; `cap-text` holds `IS_SANDBOX=1`; `linux_claude` still holds (allow list unchanged). **T2** saved service, `as_agent c2 claude 1 proj "" bypass @ant/a1` (`run.sh:490`'s service): `--model a1`, the flag, and in `cap-text` both `ANTHROPIC_BASE_URL=http://127.0.0.1:8765/llm/ant/a` and `IS_SANDBOX=1`; the same launch without the word: the relay address is there and `IS_SANDBOX=` is empty (so an ordinary launch can't pass, and the prefix keeps the relay's environment). |
| 1 Codex | **T3** `as_agent x1 codex 1 proj "" bypass`: has `--dangerously-bypass-approvals-and-sandbox`, has no `--sandbox`. |
| 2 rule runs | **T4** `rulefiles` + `bypass`: Claude and Codex as T1/T3, and `rule_on`'s other checks hold (no user MCP servers, no browser). `rule` + `bypass`: `phone_claude` / `phone_codex` hold and neither flag is there (this half stands on Q1's answer). |
| 2 members, scheduled, Auto, notes run | **T9** `Bypass.agentArg`: own chat bypass → `bypass`; routine/strict/"" → `""`; member of a Bypass chat → `bypass` whatever its own value; member of an Ask chat, or parent gone → `""`. **T10** source scan (as `BypassTest.noCardFrameDecidesByItself` reads files): `ChatHub.java` has 3 `"ask", ses.id, ses.backend` launch sites and each call ends `ses.folder, <sendingGlasses ? "quick" : "" or "">, Bypass.agentArg(...)`: the word is the 14th argument right after the quick one, so a dropped or swapped placeholder fails, and a run path a later upstream sync adds can't miss it. Scheduled and rule runs go through the first site (`send`). |
| 1+2 Glasses question (`quick` in slot 13) | **T11** in the quick tests (`run.sh:277-350`), Linux tools on: `quick qb quick claude 1 bypass` → the first MCP config is `phone` only, and the arguments hold `--permission-mode` + `bypassPermissions` and `Bash`; the legacy reload case run the same way → 2 launches, the resumed one has `--resume`, all the servers and the flag. |
| Words (F2) | **T12** `chat_approvals_bypass_sum`, the `buddy_settings` card for `bypass` (next to `ChatApprovalsSettingTest`'s `no approval cards` check) and the GUIDE's Bypass bullet each name Claude Code, Codex, Linux tools, the rules switch by its label (`rules_files`, read from `strings.xml`) and "next run"; `ChatActivity.java` still shows `chat_approvals_bypass_sum`. |
| 3 other modes unchanged | **T5** dev `1` without the word: no `--permission-mode`, `IS_SANDBOX=` empty, Codex has `danger-full-access` and no bypass flag (the existing `rulefiles-*`, `rule-*`, `rule-ordinary-*` cases keep passing untouched). **T6** dev `0` + `bypass`: neither flag, `IS_SANDBOX=` empty, Codex still `read-only` + `shell_tool` disabled (stands on Q1's answer). |
| 4 next run | **T7** one chat, run with `bypass` then without: the second run resumes (`--resume`) and has no flag. (A live process keeping its mode is by design; GUIDE says so.) |
| 5 other agents | **T5b** for opencode, grok, copilot, pi, vibe, muse: dev `1` + `bypass` → `linux_<agent>` holds and no bypass flag of Claude's or Codex's appears. Findings in `decisions.md` and the GUIDE. |

On this phone **before merge** (Verifier, in Buddy's Linux as root, where the helper runs; in the background because
of the no-long-foreground hook; small real Claude/Codex calls). Both are blocking: with no retry, a refused launch
here means the feature doesn't work, so a failure is `VERDICT: FAIL` and goes back to the plan.
- **P1** root cause and fix, real Claude Code: in an empty temp folder,
  `claude -p --allowedTools Bash --output-format json "<run exactly: f=/etc/hostname; wc -l \$f; sed -n '1,\$p' \$f>"`
  and the same with `IS_SANDBOX=1` + `--permission-mode bypassPermissions`. Expect the second to start and its
  `.permission_denials` to be empty. Record both outputs; if the first has no denial either, say so (the cause is
  then only partly reproduced).
- **P2** Codex takes the flag where the helper puts it: `codex exec --dangerously-bypass-approvals-and-sandbox --json
  --skip-git-repo-check resume --help` exits 0, and one real `codex exec --dangerously-bypass-approvals-and-sandbox
  --json --skip-git-repo-check -- "say ok"` with `timeout 600`.

Pending for `verify.md` after the release is installed (need the released app and Nicholas; `VERDICT: PARTIAL` until
done). None blocks the merge: P1/P2 prove the real agents take the launch on this phone and CI proves the wiring. If
a start is ever refused, the chat shows the agent's error and any other approvals mode starts it as before.
- **D1** Glasses chat (Bypass): first note whether its Linux tools are on (research left that unchecked; with them
  off this feature changes nothing there). Then a request that operates the Mac through `bin/mac` with a compound
  command runs without "requires approval" and without a card of Buddy's that isn't about secrets or money.
- **D2** Orchestrator chat (Bypass): edit a file under `~/.claude/` with the Edit tool: no "sensitive file" denial.
  `ps` shows the chat's `claude` with `--permission-mode bypassPermissions`.
- **D3** Set that chat to Ask, send a message once the agent has ended: `ps` shows no bypass flag.
- **D4** A Codex chat on Bypass answers and runs a shell command; a team member of a Bypass chat shows the flag in `ps`.
- **D5** Claude Code's own sub-agent (Agent tool) in a Bypass chat runs a compound command without a denial
  (inheritance is documented only loosely).

## Risks

- **Rule runs read other people's text** and now run with the agent's checks off when the chat is on Bypass and the
  rules screen's files switch is on (its default), also when the chat's own Linux tools are off: the switch, not the
  chat, gives a rule's run its shell. The sheet, the card and the GUIDE say so (F2). Accepted because the brief names
  rule runs, and the step is small: such a run already has `Bash`, `Write` and `Edit` allowed outright (Codex:
  `danger-full-access`), Buddy's own limits on a rule run (its token, `outsideRun`, cards never skipped by Bypass)
  stay, and a phone-only rule run is untouched. Undoing it is one condition (`RULE != 1` in the `YOLO` line).
- **`~/.claude` is no longer protected by Claude Code in Bypass + Linux tools chats** (hooks, settings): a
  prompt-injected agent could edit its own guardrails. Same exposure as `Bash` already gave; hooks still run.
- **`IS_SANDBOX=1` is inherited** by what the agent starts (nested `claude`, the pipeline's runs). Harmless: the
  pipeline sets it already.
- **Undocumented switch / flag drift**: an agent update that refuses `IS_SANDBOX` or a flag stops the Bypass chats
  that have Linux tools, each with the agent's error in the chat, until the chat is set to another mode or Buddy is
  updated. No retry by design (F3). The pipeline's own headless runs depend on the same switch, so it would show
  there first.
- **A live agent keeps bypass after the chat is set back to Ask**, until it exits (background jobs can keep it for
  long). By the brief ("next run"); said in the GUIDE. Stop ends it at once.
- **`permissions.disableBypassPermissionsMode`** in a settings file would switch the mode off; none is set here. The
  error bubble would show what Claude Code says then.
- **Sync surface**: three one-line edits in `ChatHub.java`; the logic is in `Bypass.java` (fork file).
- The helper is copied into Linux only when `VERSION_CODE` changes: the feature is live with the next release, not
  with the merge.

## Open questions

None.

## Questions for Nicholas

**Q1. A Bypass chat's run that has no shell or files (the chat's Linux tools are off, or a notification rule's run
with "Shell and files in a rule's run" off): should Claude Code and Codex get the skip-permissions flags there too?**
- **A (recommended, the plan as written): no, only runs that have a shell and files.** All the agent is refused in
  a run without them is the shell and files themselves, so the flags have no other prompt to remove there; what they
  would do is hand it a shell and file writes (Claude Code ignores its allow list in that mode, Codex's flag takes
  its read-only sandbox away). Linux tools off keeps meaning "no shell". If the Glasses chat turns out to have Linux
  tools off (research left that unchecked; D1 checks), the fix under A is to turn them on for that chat.
- **B: yes, every Bypass chat, as the clarification reads.** A Bypass chat then has a shell and files even with Linux
  tools off. Change: the `YOLO` line loses its `DEV=1` condition, T6 and the `rule` half of T4 flip, the words lose
  the condition.
- **C: yes, every Bypass chat, with extra deny rules so the shell stays off.** More code and tests for a flag that
  then changes nothing, and reading files outside the chat's folder can't be held back exactly.

