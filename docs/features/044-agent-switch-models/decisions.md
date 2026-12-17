# Decisions: 044-agent-switch-models
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-16 - Show the choice for the next run as soon as it is queued

- Options include refreshing model caches, changing the running session immediately, or deriving the displayed choice from the queue.
- Choice is one selection in `Models` shared by the pickers, labels and switch application. A nonempty `nextAgent` wins even after work ends. The lists already have separate keys, and the current helper and team still need the original session.
- By Planner (gpt-6.3-astra)

## 2026-12-16 - Keep the target's own defaults and undo behavior

- Options include carrying a model across agents when its name looks familiar, filtering by catalogue membership, or reusing the existing reset and handover rules.
- Choice is empty model and effort on a fresh switch, with the original choices restored on a valid straight-back switch. Only explicit target edits override that result. The target resolves its own Default. The catalogue can be incomplete and users can enter custom IDs, so absence alone cannot reject a model.
- By Planner (gpt-6.3-astra)

## 2026-12-16 - Persist effort with the pending agent and model

- Options include writing to the active chat, disabling edits until idle, or extending the existing queue.
- Choice is nullable `nextEffort` alongside `nextModel`. Null leaves the switch result alone and an empty string explicitly resets it. This preserves edits across restart and lets the user change effort before the current work ends. Check levels against the chosen model and clear incompatible effort.
- By Planner (gpt-6.3-astra)

## 2026-12-16 - Let the latest confirmed choice win

- Options include separate UI write paths and delayed team arguments, or one hub path for immediate and queued picks.
- Choice is one guarded hub path. Check the target again on submission, including web requests. Delayed team kickoff consumes the latest queue so it cannot replay an earlier leader choice. Choosing Auto again cancels a manual queue. Applying a manual choice exits Auto even if a retry already moved to that agent.
- By Planner (gpt-6.3-astra)

## 2026-12-16 - Reproduce the wrong model through the existing display method

- Options include testing a new helper alone, requiring a phone for the first failure, or asserting the existing `Models.shownModel(Session)` result with two explicit IDs.
- Choice is the existing display method for the first red assertion. It exercises the stale read on the original code without Android resources. Follow it with the header-only queue, effort and application cases against the shared production logic.
- By Planner (gpt-6.3-astra)
