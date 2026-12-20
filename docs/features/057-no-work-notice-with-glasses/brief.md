---
type: brief
feature: 057-no-work-notice-with-glasses
created: 2026-12-19
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 057-no-work-notice-with-glasses

## Ask (verbatim, never edit)
No background-work notice while the glasses are connected

## Goal

Nicholas (2026-12-19, on 2.9.0-fork.12): "just noticed the fix for the notifications didn't work. It was still being overwritten by the buddy is working in tje background thing". 055 added `setLocalOnly(true)` to WorkNotice (Buddy's ongoing "Working in the background" notice, ID 11); MemoMind's glasses still mirror it, so each time it is posted or updated (a chat starts/stops, the list of chat names changes) it replaces the reply text on the glasses.

Orchestrator's choice of the simplest fix (YAGNI): **don't post WorkNotice while the MemoMind glasses are connected** (the glasses link / OpenClaw node is connected, or the MemoMind One Bluetooth device is connected: pick whichever signal Buddy already has and is reliable; research both). Cancel it when they connect, bring it back when they disconnect. The bubble and Buddy's Sessions screen still show what's running and can stop it. Everything else (completion, approvals, pause, control indicator, the foreground-service notification) unchanged. Keep 055's setLocalOnly.

Also check whether the foreground-service notification or any other Buddy notification that updates during a run reaches the glasses the same way; if one does and it's the same simple fix, include it, otherwise list it in the plan's open questions.

Done when: unit test that WorkNotice posts nothing while the glasses are connected and posts again after they disconnect; a device check for Nicholas (glasses on, phone locked, a Hi Memo reply while another chat works: the reply stays on the glasses).

Note: feature 056 (narration-synced paging on the glasses, Glasses chat) is in flight on another branch touching glasses display code; keep this change inside WorkNotice and the smallest hook it needs, to avoid conflicts.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->
