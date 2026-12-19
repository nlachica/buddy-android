# Decisions: 053-bypass-claude-permissions
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-19 - The app tells the helper the chat's mode in a 14th `ask` argument, decided in `Bypass.agentArg`
- Options: reuse `ChatHub.approvalsFor()` / `Bypass.on()`; a file the app writes for the helper; fold it into the
  `DEV` argument; a new last argument (`bypass` or empty) from a function in `Bypass.java`.
- Choice: the new argument. `approvalsFor`/`Bypass.on` answer "may Buddy skip a card" and are empty for team members
  and false in rule runs on purpose; the brief's clarification includes both, and Buddy's own layer must not change.
  `Bypass.java` is a fork file, so `ChatHub.java` (upstream's) gains only the argument at its three launch sites.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - The flags apply only with Linux tools on (`DEV=1`)
- Options: whenever the chat is on Bypass; only with Linux tools on; always, plus deny rules for Bash/Write/Edit.
- Choice: only with Linux tools on. In bypass mode Claude Code ignores the allow list, and Codex's yolo flag replaces
  its read-only sandbox, so a Bypass chat with Linux tools off would gain a shell and file writes. Linux tools is a
  capability setting of Buddy's, not an approval. The same gate keeps a phone-only rule run (`DEV=rule`) out.
- By: Planner (claude-fable-5-2), from research ("Gate on DEV=1")

## 2026-12-19 - Rule runs with the files switch on are included; research's "not on RULE" is not followed
- Options: exclude every rule run (research: it reads other people's text; Buddy's own Bypass excludes them);
  include them as the brief's clarification says.
- Choice: include (`rulefiles` → `DEV=1`). The brief wins, and research was written while the clarification was being
  added. The added exposure is small: such a run already has Bash/Write/Edit allowed outright (Codex:
  `danger-full-access`), and Buddy's limits on a rule run (token, `outsideRun`, no card skipped) stay. Undoing it is
  one condition in the helper's `YOLO` line. Listed under the plan's Risks for Nicholas to see in the PR.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - A team member follows its team chat's mode, look-only members too
- Options: no members (as `approvalsFor`); working members only; every member.
- Choice: every member of a Bypass chat. The brief says team members; a look-only member already has `Bash` allowed,
  and what keeps it to looking (its instructions, Buddy's cards for members) is unchanged.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - Claude: `--permission-mode bypassPermissions` + `env IS_SANDBOX=1`; Codex: the yolo flag replaces `--sandbox danger-full-access`
- Options (Claude): `--dangerously-skip-permissions` or `--permission-mode bypassPermissions` (same check, per the
  root error text); `export IS_SANDBOX=1` or an `env` prefix. (Codex): add the flag next to `--sandbox`, or instead of it.
- Choice: the `--permission-mode` form research tested on this phone (Claude Code 2.1.353, uid 0), with an
  `env IS_SANDBOX=1` prefix in front of the saved-service `env` prefix so only the agent's process tree gets it and it
  parses with `keyenv` empty. Codex (0.169.0 lists the flag under `codex exec`): one flag instead of the sandbox
  pair, so the two can't conflict. Allow/deny lists and `--tools ""` stay; deny rules and hooks hold in bypass mode.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - A refused bypass start falls back to a normal start, once, with a line in the chat
- Options: show the agent's error and stop; retry without the flag.
- Choice: retry once without it when the agent's stderr is a start-up refusal (root refusal, unknown option), and
  post a `buddy_step` saying so. `IS_SANDBOX` is undocumented and Claude Code updates itself, so without this one
  update could stop every Bypass chat until a Buddy release. Only argument/start-up errors match, so no message is
  run twice.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - Other agents: checked, nothing to change
- Found (`buddy-run`, Linux tools on, whatever the approvals): Antigravity `--dangerously-skip-permissions`, Grok
  `--always-approve`, Copilot `--allow-all`, Vibe `--auto-approve --trust`, Muse `--approval-mode never` +
  `--disable-sandbox`, Pi has no checks, OpenCode gets no `permission` key (default allows; `*.env` reads may ask).
- Choice: no change. OpenCode isn't installed on this phone and its docs don't say what `opencode run` does with an
  `ask`, so it is noted, not changed blind.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - A mode change does not end a running agent
- Options: kill or restart the live agent when approvals change; leave it.
- Choice: leave it: the brief says "from the chat's next run (like the folder setting)". A process kept alive by
  background jobs keeps the mode it started with; the GUIDE says so, and Stop ends it.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - No retry when an agent refuses the flags (supersedes "A refused bypass start falls back...")
- Options: keep the retry, tightened to a confirmed pre-start failure (a marker that no agent event came out, in two
  stream functions, plus a stand-in for a late failure); drop it and use the existing error path.
- Choice: drop it (plan review round 1, F3). The error log covers the whole run, so a text match can't prove nothing
  had begun, and proving it is more code than the brief asks for. A refused start shows the agent's own words
  (`buddy-run:2323-2332`); any other approvals mode starts the chat as before, and the GUIDE says so. In exchange the
  real-agent checks P1 and P2 are blocking for the Verifier before merge.
- By: Planner (claude-fable-5-2), on Plan Reviewer F3

## 2026-12-19 - The "only runs with a shell and files" condition is put to Nicholas (Q1), plan written on "yes"
- Options: decide it in the plan (round 0); meet the clarification's "every chat on Bypass" with the same
  capabilities; ask.
- Choice: ask (plan review round 1, F1), recommending the condition. Same capabilities can't be kept exactly: in
  bypass mode Claude Code ignores the allow list (deny rules could stop Bash/Write/Edit, but not reads outside the
  run's folder), and Codex's flag removes the read-only sandbox. T6 and the `rule` half of T4 are acceptance criteria
  once his answer is in the brief.
- By: Planner (claude-fable-5-2), on Plan Reviewer F1; answer pending from Nicholas

## 2026-12-19 - The words go in the sheet's summary line and name the rules switch
- Options: `chat_approvals_bypass_info` (round 0; read nowhere); a tag in `chat_approvals_bypass_goes`; the summary
  `chat_approvals_bypass_sum`.
- Choice: the summary line, plus the `buddy_settings` card and the GUIDE, one sentence that states the condition as
  "a run that has a shell and files" and names both ways a run gets them (the chat's Linux tools; the rules screen's
  "Shell and files in a rule's run", whatever the chat's Linux tools say). A tag is too short to carry the rule case.
  `_info` is left as it is.
- By: Planner (claude-fable-5-2), on Plan Reviewer F2

## 2026-12-19 - Coded on Q1 option A; no answer from Nicholas is recorded in the brief
- Options: stop until `brief.md` has the answer (plan review round 2 asked for it); code the plan as approved.
- Choice: code option A (flags only in runs with a shell and files), as the orchestrator passed the plan as approved.
  It is the choice that gives no run a new capability. For B: drop `&& [ "$DEV" = 1 ]` from the `YOLO` line in
  `buddy-run` (keeping `rule` runs out or not is then a second choice), flip the `bypass-no-linux-*` cases and the
  `bypass-rule-*-no-flags` ones, and reword the three texts.
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - The GUIDE qualifies OpenCode, and the next paragraph says "Buddy's own" stricter rules
- Options: the plan's "the other agents already do so"; name OpenCode's exception.
- Choice: name it (plan review round 2, F2): OpenCode may still ask before reading `.env` files. The paragraph after
  the Bypass bullet said rule runs and look-only members keep "their own stricter rules whatever the chat says",
  which would now read as if their agents kept their checks; it means Buddy's cards.
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - The three texts say "start in bypass mode", not "without their own permission checks"
- Options: keep the plan's sentence; say what Buddy does instead of what the agent will refuse.
- Choice: "also start in bypass mode" (code review round 1, F2): an explicit deny rule can still refuse something in
  bypass mode. The rest of the sentence is as planned.
- By: Coder (claude-sonnet-5-5), on Code Reviewer F2

## 2026-12-19 orchestrator: Q1 (flags only on Bypass runs with Linux tools)
Settled without asking: keep it. A Bypass chat without shell and files has no Bash or file tools for Claude Code/Codex to prompt on, so the flags would change nothing there; skipping them keeps those runs tighter. Matches his intent ("Bypass chats shouldn't ask").
