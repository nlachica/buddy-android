---
type: brief
feature: 053-bypass-claude-permissions
created: 2026-12-19
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 053-bypass-claude-permissions

## Ask (verbatim, never edit)
Bypass chats: no Claude Code permission prompts

## Goal

Nicholas (2026-12-19): "it seems like when the glasses is trying to operate the Mac it keeps prompting for approval cards and such. Bypass permissions is on though so it shouldn't be asking for so many approvals."

Finding (orchestrator, 2026-12-19): Buddy starts Claude Code as `claude -p ... --allowedTools mcp__phone` with no `--permission-mode`, so Claude Code's own permission checks still apply in a chat whose Buddy approvals are Bypass. Compound Bash commands (ssh to the Mac via bin/mac, pipes, `sed -n '$p'`), and edits to ~/.claude files, come back as "This Bash command contains multiple operations ... requires approval" / "requested permissions to edit ... sensitive file", which then turn into prompts for him. Seen in both the Orchestrator and Glasses chats.

Want: in a chat whose approvals are Bypass, Claude Code runs without its own permission prompts (`--permission-mode bypassPermissions`; as root this needs IS_SANDBOX=1 in the env, already used by the pipeline's headless runs). Chats on Ask / Routine allowed / Always ask keep today's behaviour. Buddy's own approval layer (phone tools, payments, passwords, always-ask buttons) is unchanged. Check what the equivalent is for Codex and other agents in Bypass chats and do the same if it is a one-liner; otherwise note it.

Mode changes mid-chat: takes effect from the chat's next run (like the folder setting).

## Clarifications
<!-- Nicholas's later answers, dated, appended -->

- 2026-12-19 (Nicholas): "whenever a cc or cx session is started up by any of my buddy chats, start them up with dangerously-skip-permissions / yolo if the chat is on bypass mode." So: Claude Code gets --dangerously-skip-permissions (or --permission-mode bypassPermissions, same effect; IS_SANDBOX=1 as root) and Codex gets --dangerously-bypass-approvals-and-sandbox (yolo), for every chat on Bypass, including team members and scheduled/rule runs of that chat. Not only one-liner: Codex is in scope.
