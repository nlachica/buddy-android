# Decisions: 061-team-schedules
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-19 - Admission depends on the leader and actual conflicts
- Options: keep the whole-team guard, exempt only direct workers, or check leader availability, ready carry and phone contention separately.
- Choice: use the last option in Schedules only. Both origins of worker can outlive unrelated tasks. An answer waiting on another worker is different from a carry that can start now. Keep 027's wait rules and leave Team.working and the global Auto check intact.
- By: Planner (gpt-6.3-astra)

## 2026-12-19 - A new occurrence runs on the leader alone when earlier team work remains
- Options: use the ordinary digest, create a second chat, tag every delegation and report, or isolate only intervening turns.
- Choice: latch isolation at admission. Omit pending material from every prompt path and prevent this attempt from calling the team tools. This preserves one leader and one existing team inbox without consuming answers or stopping workers. A clean schedule can still delegate and carry on.
- By: Planner (gpt-6.3-astra)

## 2026-12-19 - Separate completion and follow-up delivery
- Options: infer ownership at the end from whoever is still running, or remember which turn owns completion.
- Choice: keep prior carry eligibility, Lite context, deferred notification and quiet state separate from the intervening run. Finish and release the latter even if a worker is still running. Recheck carry and deliver queued user input separately through the existing notes path. Attribute output before listeners group it because arrival order alone can mix answers.
- By: Planner (gpt-6.3-astra)

## 2026-12-19 - Exclude competing phone calls at execution too
- Options: use the last phone step, reserve the whole phone for a run, or register actual operations and honor app ownership.
- Choice: register conflicting operations per team in both race orders, preserve manual takeover and package ownership, and safely refuse a late conflict before acting. Historical step flags can be stale. A global lock would delay unrelated chats. Keep approvals tied to the actual caller and clear only the isolated leader's stale approval.
- By: Planner (gpt-6.3-astra)

## 2026-12-19 - Make claim and cancellation survive stale chat files
- Options: rely on queued session saves, block main on the writer, or keep a bounded temporary recovery copy until the matching write succeeds.
- Choice: commit the pending Later list per changed chat before dispatch and reconcile it at load. Keep the last timed alarm timestamp with the existing held-plan state. This closes duplicate delivery during restart without a second scheduling service. Claim wins over an ambiguous crash. Never replay an action whose acceptance is unknown.
- By: Planner (gpt-6.3-astra)

## 2026-12-19 - Distinguish a refused launch from a completed turn
- Options: rely on the delayed exit callback alone, parse the error string, or identify the attempt at the helper's PID check.
- Choice: preflight Helper.live and identify scheduled attempts and carries at that check. Reserve until accepted and retain exit 75 recovery with a single-use callback. The older run can finish before the delayed callback. Only a definite refusal of a still-wanted occurrence restores it, and refusal of a carry preserves the original answers without replaying the task.
- By: Planner (gpt-6.3-astra)
