---
type: brief
feature: 049-hi-memo-fast-last-chat
created: 2026-12-17
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 049-hi-memo-fast-last-chat

## Ask (verbatim, never edit)
Ok that worked. Kinda slow though. / make it so it always responds to the last used one

## Goal

Nicholas (2026-12-17, after 048 worked): "Ok that worked. Kinda slow though." and "Also, it's going to the glasses
chat right. Is there a way to make it so it always responds to the last used one or something?"

Two parts:

1. **Faster Hi Memo turns.** Measured on the phone (fork.8, 14:59 turn "what time is it"): MemoMind's POST arrived
   14:59:21.0; Buddy's interim "working" phrase went at +6.0 s (GlassesLink Phrase.WORKING); the Glasses chat's
   Claude Code transcript shows the user message only at 14:59:38.9 (+17.9 s); the agent's turn took 2.2 s (one tool
   call, then "It's 2:59 PM Pacific."); end at +21.5 s. A bare `claude -p --model claude-haiku-5-5
   --strict-mcp-config "Reply with just: ok"` in Buddy's Linux takes 4.8 s end to end. So ~13 s of the 18 s is
   Buddy's per-turn agent startup (spawn, MCP servers composio/tasker/phone, resume, instructions), not the model.
   Find where the time goes (instrument, measure) and cut it for glasses turns: e.g. keep the chat's agent
   process warm between turns, skip slow MCP servers or tool loading for a glasses turn, a faster default model
   for the Glasses chat. Simplest change that gets a short question answered in a few seconds wins.
2. **Hi Memo answers in the chat you used last**, instead of always the fixed "Glasses" chat (Prefs.glassesChat).
   Orchestrator's decision on the edge cases (Nicholas wants small things decided): use the chat he most recently
   sent a message in (any agent), unless it is busy running a task, in which case fall back to the Glasses chat so
   a quick question isn't stuck behind a long job. Make it a setting (glasses chat target: last used / Glasses chat),
   default "last used", reachable through buddy_settings. Never a helper/child chat or a notification-rule run.

## Done when

- Both parts work on the phone; unit tests for the target choice; CI green.
- A "what time is it" Hi Memo turn: report the measured before/after per-turn startup in verify.md.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->

- 2026-12-17 (Nicholas, question card on Composio/Tasker for glasses turns): "Make it so it starts without those
  tools. But then if needed it will do so. Or make it like orchestrator where same idea it will just orchestrate
  instead of doing it itself so it's faster." So: glasses turns start without Composio and Tasker, and load them
  only when a question needs them (no "ask me on the phone" dead end). Acceptable alternative: the glasses agent
  answers quick things itself and hands longer work to a background agent, replying right away.
