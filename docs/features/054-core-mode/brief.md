---
type: brief
feature: 054-core-mode
created: 2026-12-19
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 054-core-mode

## Ask (verbatim, never edit)
Core mode on the glasses (fast lane to Core)

## Goal

Nicholas (2026-12-19), a "Core mode" for the MemoMind glasses, as the fast lane to his Zymeworks Core project coordinator:
"im thinking something like hey memo, start core. And then it would activate an app which would basically just be voice mode for core. And then It would stay there so I could speak back and forth with it/read the text. And when I was done with the session I could say hey memo, exit core. Or alternatively I could just do the long press on memo glasses to exit or whatever the default exit button is"

What it should do:
- "Hi Memo, start core" (via the existing OpenClaw / Hi Memo route, 043/049) switches Buddy's glasses route into **Core mode**.
- In Core mode, each spoken turn goes **straight to Core without Buddy's model**: Buddy's own code drives the Claude Android app (com.anthropic.claude, work account) on the Glasses chat's hidden screen: Core thread already open (parked), type the text into "Ask Claude", Send, wait until "Claude is typing" is gone, read the newest reply, speak it in the glasses (phone voice, Google TTS, 050) and show the text on the glasses (same as other Hi Memo replies, 051 paging). Target: about 7-8 s per turn instead of 13 s.
- Back-and-forth without saying "Hi Memo" each time where MemoMind's Continuous Conversation allows it (it is on; Voice Replies off).
- "Hi Memo, exit core" (and sensible variants: "stop core", "end core") leaves Core mode; also leave it on the glasses' default exit gesture if Buddy can see it (long press / MemoMind's exit), and after an idle timeout (pick a sensible default, e.g. 10 min). Say "Core mode on/off" briefly in the glasses on enter/exit.
- Outside Core mode nothing changes: Hi Memo goes to the Glasses chat as today.

Constraints:
- Today's working path is the `work-core` skill (/root/.agents/skills/work-core/SKILL.md) run by the Glasses chat's model; reuse its steps and safety rules: stop if the Claude app is not on the work account or Core can't be found; never approve or tap anything Core asks to do outward; nothing from Core goes into the vault, memory or Buddy chat history beyond what's needed (work content stays out of Buddy's model in Core mode).
- Must work with the phone locked (Glasses chat background mode / hidden screen) — check what the hidden screen allows.
- Keep it simple and native to Buddy: YAGNI. Prefer reusing Buddy's existing UI-driving code (accessibility, hidden display) over new machinery. If a Buddy-side "glasses app" (the 039 MemoMind display app) helps show the text, fine, but not required.
- Failure (app not found, timeout ~60 s, screen changed) speaks a short error and stays in Core mode; two failures in a row exit Core mode.

Research facts: /root/.buddy/work/glasses-orchestrator/docs/features/001-glasses-orchestrator-design/research-direct-core.md (no API into Projects; the GUI path is the only way in; ~6 of 13 s is Buddy's model).

## Clarifications
<!-- Nicholas's later answers, dated, appended -->
