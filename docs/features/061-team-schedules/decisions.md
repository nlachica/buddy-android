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

## 2026-12-19 - Round 1, F1. Limit isolation to live work and owed continuations
- Options: isolate on every unread item, or only on a live member or unfinished continuation after giving ready carry priority.
- Choice: narrow the earlier isolation decision. Direct replies can stay unheard indefinitely because they trigger no carry. An idle team must remain available to the next scheduled turn and its successors.
- By: Planner (gpt-6.3-astra)

## 2026-12-19 - Round 1, F2. Keep 027 persistence and helper refusal handling
- Options: add the proposed recovery copy, alarm timestamps and helper handshake, flush the writer on main, or keep the existing save and exit-75 paths with a targeted cancellation fix.
- Choice: supersede the earlier recovery-copy and helper-protocol decisions. Check helper liveness before dispatch and carry. Track a claimed Later only through its exit callback so cancellation can suppress a BUSY retry. Existing rearming and saved-state restore suffice for normal restarts. The writer flush waits for the whole queue. Document the asynchronous save and preflight races.
- By: Planner (gpt-6.3-astra)

## 2026-12-19 - Round 1, F3. Limit phone exclusion to overlapping calls and app ownership
- Options: maintain a registry of calls and cards across runs, or extend existing app claims and use one per-parent conflict check.
- Choice: narrow the earlier phone decision to the latter. Cover SCREEN, phone shell and the shared clipboard used by paste. Keep caller-keyed approvals. Test the same leader key across turns and use existing leader-only cleanup if the test demonstrates reuse. No card lifecycle changes.
- By: Planner (gpt-6.3-astra)

## 2026-12-19 - Round 1, F4. Read deferred completion without rewriting the session
- Options: restore the old outcome and reply after notifying listeners, or pass the saved values directly to the earlier work's consumers.
- Choice: keep the original pair across isolated turns and use it for carry eligibility and deferred notification only. Writing back can overwrite the next turn or change what a late listener sees.
- By: Planner (gpt-6.3-astra)

## 2026-12-19 - Round 1, F5. Land the new expectation with admission
- Options: leave intermediate commits failing, or capture the failure first and enable the permanent START assertion with the fix.
- Choice: retain the red evidence in verify.md and keep intermediate checks green so unrelated regressions remain visible.
- By: Planner (gpt-6.3-astra)

## 2026-12-19 - Round 2, F1. Test the decisions the app runs
- Options: simulate a hub and its callbacks, add an Android harness, or call the production decisions directly and review their wiring.
- Choice: use the existing JVM suite for admission, claim, digest, tool, completion and output decisions. Check callback order and Android effects in source and review. Android posts and clocks return defaults in these tests, so a simulated sequence would only prove the simulation.
- By: Planner (gpt-6.3-astra)

## 2026-12-19 - Round 2, F2. Give queued user text the next turn
- Options: hold text through a carry, or use the existing immediate leftover post and delayed carry check.
- Choice: use the existing order. The user's follow-up takes the ordinary digest once. Carry skips a running leader and gets another check at turn end. Only the isolated turn needs to block note delivery.
- By: Planner (gpt-6.3-astra)

## 2026-12-19 - Round 2, F3. Keep existing listener ordering
- Options: reserve every synchronous send and reorder Run now registration, or leave both paths alone.
- Choice: leave both alone. The pump guards reentry, carry is posted and service startup already registers the listener. This feature adds no synchronous sender.
- By: Planner (gpt-6.3-astra)

## 2026-12-19 - Keep one current app per caller
- Options: index a single owner by package, or index each caller's current package within its team.
- Choice: index by caller. Multiple members outside TURN mode can hold the same package. Releasing one must leave the other visible to the isolated leader. Apply the check to open_app and to open_url when Android resolves a package.
- By: Coder (gpt-6.3-astra)

## 2026-12-19 - Clear pending leader approval at each isolation boundary
- Evidence: the synthetic caller-key test used an unused approval after Tools.runStarted on the same leader.
- Choice: call Guard.forget for that leader on entry and exit, including deletion and launch failure. Member approvals keep their caller keys.
- By: Coder (gpt-6.3-astra)

## 2026-12-19 - Keep phone counts on the parent session
- Evidence: Team.change copies the team and ChatHub.setTeam replaces it, including when a remaining member still has a call in progress.
- Choice: synchronize the short count checks on the parent session. A team edit cannot discard the active call or prevent its release.
- By: Coder (gpt-6.3-astra)

## 2026-12-19 - A refused continuation leaves its digest unread
- Choice: on synchronous launch failure, use the existing carry cap until the user writes again. This prevents the pump from repeatedly reserving the leader for the same failed continuation. A live PID found before launch still waits without using a turn.
- By: Coder (gpt-6.3-astra)
