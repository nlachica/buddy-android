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
