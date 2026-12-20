---
type: brief
feature: 061-team-schedules
created: 2026-12-19
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 061-team-schedules

## Ask (verbatim, never edit)
Run due tasks while independent team workers are busy

## Goal
Nicholas: "Ok fix it then. Use the usual pipeline" in response to "scheduled tasks can run while workers are busy, provided the chat leader is free and there’s no conflicting phone activity."
Observed in Glasses: 19:38, 19:50 and 20:08 one-shot check-ins backed up during independent team work. 20:08 remained queued at 20:29 even though the underlying Linux job was advancing. Its manual check and cancellation already happened. Never replay user tasks.
Reproduce this with deterministic failure before fix. Find the smallest safe change for both one-shot and recurring schedules. Trace Schedules pump/atWork/due/busy and helper BUSY, ChatHub scheduling, Team carry/queued results/ownership, cleanup, and phone tool contention. Do not simply drop Team.working guards. Unrelated workers should not hold an idle leader's scheduled turn hostage, including when they outlive that turn. Preserve mutual exclusion on conflicting phone actions, leader running or imminent carry, manual control, pause/Stop, approvals, locked-phone protections, offline/retry and 027 guarantees. No worker result consumed by an unrelated turn, no mixing of prompts, quiet flags, approvals or outputs; handle worker finishing before/during/after, leader carry and user messages without loss. No overlapping leader turns. Verify one-shot disappears once claimed, BUSY safely requeues, no duplicate on race/restart, cancel honored; recurring next occurrence unaffected. Cover other chats and no-team regressions. No new service or knobs. Document behavior and residual limits. Synthetic tests only, no changes to live tasks or device. Coordinate against concurrent 058/059/060, isolated worktree, preserve unrelated edits. Only branch 061 pushes and CI authorized. No PR, release, merge to main or install by workers.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->
