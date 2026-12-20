# Bypass chats start Claude Code and Codex in their own bypass mode (only where the run has a shell and files)

- The app passes the chat's mode to `buddy-run ask` as a 14th argument (`bypass` or empty), decided by
  `Bypass.agentArg` (a team member follows its lead chat). It is not `approvalsFor()` / `Bypass.on()`, which decide
  Buddy's own cards (for members see `2026-12-19-team-members-follow-bypass.md`).
- The helper sets `YOLO=1` only when that word is `bypass` and `DEV=1` (Linux tools on, or a rule run with "Shell and
  files in a rule's run" on). Then Claude Code gets `--permission-mode bypassPermissions` under `env IS_SANDBOX=1`
  (needed as root), and Codex gets `--dangerously-bypass-approvals-and-sandbox` instead of `--sandbox ...`.
- A run without a shell and files gets no flag: the flag would hand it a shell (Claude Code ignores its allow list in
  that mode; Codex loses its read-only sandbox).
- No retry if an agent refuses the flags; the chat shows the agent's error.
- Why and alternatives: `docs/features/053-bypass-claude-permissions/decisions.md`.
