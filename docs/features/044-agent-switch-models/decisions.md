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

## 2026-12-16 - Round 1 narrows the change to display and picker calls

- Options were a separate selection type shared with dispatch or a display-only session for pending picks.
- Choice is the display-only helper. Existing model, effort, usage and Lite readers can consume the same fields. The running session and the hub's switch, undo, Auto and kickoff rules stay intact. This supersedes the proposed shared application logic and guarded hub path above.
- By Planner (gpt-6.3-astra)

## 2026-12-16 - Round 1 keeps the existing queue format

- Options were storing queued effort, silently dropping taps or showing the target levels read-only until the switch applies.
- Choice is read-only effort while pending and existing `switchLater` for model picks. The brief requires immediate visibility and a valid next model. A disabled control makes the temporary limit visible and avoids writing to the running agent. This supersedes the earlier `nextEffort` decision.
- By Planner (gpt-6.3-astra)

## 2026-12-16 - Share the Android picker callbacks

- Options were duplicating the guards in the chat and bubble or sharing them in ChatActivity.
- Both pickers use the same stale-agent check, model write and disabled effort set. A pending Default tap compares against the nullable queue value so it can replace an implicit choice with an explicit reset. The activity and bubble keep their own dismissal behavior.
- By Coder (gpt-6.3-astra)

## 2026-12-20 — Upstream 2.9.1
Use upstream's busy-team agent picker with the fork's pending agent and model for display on the phone and web. Validate model choices against the pending agent and keep effort changes unavailable until the switch takes effect.
