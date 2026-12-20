---
type: brief
feature: 064-job-wake
created: 2026-12-20
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 064-job-wake

## Ask (verbatim, never edit)
Wake the chat when a background job ends

## Goal

Nicholas (2026-12-20): the Glasses chat (Codex) must work like the Orchestrator chat (Claude Code). Claude Code is told
the moment one of its background jobs ends; Codex can only poll with schedule_message check-ins every few minutes,
which stalls work. He approved: "Yes, build it" — a finished job can message the chat that started it.

Facts found:
- Background jobs are launched by /root/.buddy/work/bin/pipe-job through Buddy's own SSH service (127.0.0.1:8767), so
  they outlive the chat turn that started them. Records live in /root/.buddy/work/.pipelines/<id>.{script,pid,log,exit}.
- A Codex chat's shell has BUDDY_TOKEN, but it is a per-turn run token: Helper.java:91 McpServer.grant(chat, ...) per
  buddy-run, McpServer ignores ?chat= (line ~291), Helper.java:124 revokes it when buddy-run exits (end of a Codex turn).
  Buddy's own token has no chat, so Schedules.agentTool answers "Only in Buddy's own chats."

Want: a small, native way for a job running in Buddy's Linux to queue a message into a specific chat after the turn
that started it has ended, so the chat's agent wakes up and continues (same effect as schedule_message firing now).
For example a per-chat wake credential handed to the run (env var, e.g. BUDDY_WAKE) that can only queue a message into
that one chat (no other tool access), valid for days, revocable/rotated sensibly; plus a tiny CLI in linux/ (e.g.
`buddy-wake "<message>"`) that pipe-job calls when a job ends ("Job <id> ended, exit <code>: check
.pipelines/<id>.log and start the next step"). Messages arrive like scheduled ones ([BUDDY_SCHEDULED]-style marker so
the agent knows it's automated, not the user). Works for every agent type, not only Codex. Must not let screen text,
notifications or other chats use it; a token leak only allows posting a wake-up note into that chat. Keep it YAGNI;
update docs/GUIDE.md and linux/AGENTS.md briefly. After it ships, pipe-job in the workspace gets the notify step.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->
