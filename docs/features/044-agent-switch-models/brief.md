---
type: brief
feature: 044-agent-switch-models
created: 2026-12-16
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 044-agent-switch-models

## Ask (verbatim, never edit)
Ahh found a bug. If I select it at this chat and change to codex it still only shows Claude models and stuff. Fix that on the side while this is running

## Goal

Bug: in a chat, switching the chat's agent from Claude to Codex (Nicholas: "If I select it at this chat and change to
codex it still only shows Claude models and stuff") leaves the chat's model list / model and effort choices showing
Claude's models instead of Codex's. After switching the chat's agent (any agent: claude, codex, opencode, ...), every
place that lists or shows models and agent-specific options for that chat must reflect the newly chosen agent, and the
chat must actually run on that agent with a valid model for it (not a leftover Claude model name).

Nicholas: "Ahh found a bug. If I select it at this chat and change to codex it still only shows Claude models and
stuff. Fix that on the side while this is running".

## Research must settle

- Where a chat's agent is switched in the UI (chat options / agent picker / the chat header, the new-chat picker) and
  through buddy_settings, and where the model list is built (default_model/<agent>, per-chat model). Reproduce from
  code: which cached state or stale adapter keeps Claude's list. Check whether upstream (ghorbelhamdi/buddy-android,
  `upstream` remote, latest v2.9.0) has the same bug or already fixed it.

## Non-goals

- No redesign of model pickers; no new agents. Don't touch features 039 and 043 (in progress in other worktrees).

## Done-when

- Switching a chat's agent shows that agent's models/options immediately, in every place that lists them; the stored
  per-chat model is reset to that agent's default when the old one doesn't belong to the new agent.
- A unit test reproduces the bug (fails before the fix) and passes after. CI green.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->
