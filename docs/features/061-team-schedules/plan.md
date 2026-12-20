# Plan: 061-team-schedules

## Goal

Run a due agent one-shot or recurring task in its own chat as soon as the leader is free and phone use is safe, even if workers from earlier work are still running when that turn ends. First demonstrate the delay deterministically. Prove one leader at a time, correct delivery of worker replies and user messages in every finish order, independent prompts, approvals, quiet handling and output, and cleanup on success, refusal, failure and Stop. Preserve 027's independence across chats, waiting, offline and restart behavior, manual control and lock protections. Prove single claim, cancellation, BUSY recovery and the next recurring occurrence with synthetic tests and branch CI. Document the behavior and limits.

**Non-goals**

- No replay of any check-in, inspection or modification of live tasks, device probes or changes to the phone.
- No new service, preferences UI, worker scheduler, parallel leader sessions or changes to team permissions, Auto retry, rules or plain reminder delivery.
- No work outside the isolated 061 branch, PR, merge, version change, release or install.

## Design

### Give the leader priority over a new occurrence

Keep the main-thread pump, ordered keys, reentry guard and double-post listener. Route Run now through `listen` before setting `app` so a first call cannot skip listener registration. Change schedule admission only. `Team.working` still means the whole team for editing, switching, glasses targeting and other callers. `Schedules.busy(hub, svc)` is Auto's global check. Keep it out of the pump.

| State at the last check before claim | Action |
|---|---|
| Leader running, dispatch reserved, previous leader helper still live, user follow-up posted, or `carrySoonUntil > now` | Wait and renew the hour as own work. Use the existing `Helper.live` probe for a seemingly idle leader. |
| A carry can actually start, even if its timer expired | Give it first turn. Arrange the existing carry check if missing, then wait. |
| Conflicting team phone operation or manual takeover | Wait as own work. Recheck on release and on the existing poll. |
| A member is still working or the team owes a continuation that cannot start yet | Run this occurrence on the leader alone, subject to the normal service, sign-in, pause, control and network tests. |
| Team idle and no continuation owed, or no team | Use ordinary scheduled dispatch with its usual digest and delegation. |

Share the eligibility test with `Team.carryOn`. A ready carry needs a still-present team, an unheard, nondirect BUDDY answer since `teamAt`, no running leader-assigned member, and permission under the existing outcome, Stop, revoked-control and eight-turn rules. Do not equate `moreToCome` with ready. One answer waiting for a second worker can stay queued for hours. Check for ready work after the short marker clears, including on restore. Avoid repeatedly arming an empty, held or failed carry. An older delayed callback must recheck the current leader and cannot clear a newer reservation.

Check only this parent's members. Count either origin of running member, including an interrupted member with a live helper. Isolate while one is live, while an earlier scheduled chain still owns completion (`carryScheduled`), or while an eligible reply awaits another assigned member. Once those conditions clear, an unheard direct reply, error or member-only user line alone never forces isolation. Leave `due`'s renewal, one-hour limits and ordering intact. Reject stale paused/deleted plan alarms without affecting a different Later.

### Keep a new schedule out of earlier team work

Latch the leader-only decision for the **whole attempt** in `ChatHub.sendScheduled` before launching the helper or notifying listeners. Use a small transient per-session record visible to tool threads. Guard the synchronous gap until `startRun` sets `running` so a reentrant listener cannot start a second leader. Queue user input in that gap and unwind on synchronous failure. A carry through `ChatHub.carryOn` belongs to the existing team task, even when scheduled. It never enters this branch.

- Keep the same agent, folder, settings, history of completed work, visible Scheduled line and scheduling prompt. Explain that the leader should do this task itself. Omit the delegation brief and digest for this turn, retain applicable team rules, leave `heard` and `teamAt` alone and use a send-local heard list. Filter pending member material from handover/reseed transcripts as well as Lite history. Keep the original Lite request/history for carry. Exclude the intervening scheduled line from `Team.carried`'s search for the user's request. Let message trimming adjust the cursor normally.
- Enforce this in `Tools` before `team`, `team_start` or `team_change` reaches any add, wait, report, stop or edit path. Return a clear busy explanation. A prompt alone cannot prevent `AWAITED`, `report` or `lastReply` from transferring another task's results. Preserve normal member publication, files, errors, direct attribution and existing waits. Never temporarily remove the team. A clean scheduled turn can still start its own team work and use the existing scheduled carry path.
- Defer leader-directed text during the isolated turn using the existing notes queue. Gate both `liveInput` and `takesNotes` (including null callers), so neither turn end nor a tool result takes it. Keep member-only input and explicit multi-recipient routing intact. Drain once on end, reserving the posted follow-up through `leftover` before listeners can pump. Give ready carry its own digest and the user's text its own ordinary turn. If carry goes first keep the text queued through it. Preserve the existing stopped/unsent path, including failure or a failed follow-up launch. Use the same notes gate while that carry runs. A new user message can reset the carry bound. An intervening schedule cannot.
- On completion use this run's reply, outcome and quiet marker for its log, flash and notification. Bypass `Team.moreToCome` for this attempt only. Leave `carryScheduled`, `carryQuiet` and `carryQuietSaid` with their original owner.
- Capture the earlier leader outcome and deferred reply before `startRun` clears them. Keep that original pair across successive isolated turns, separate from the active run ID. While the earlier work is pending, `carryOn` and `moreToCome` consult its outcome and `endScheduled` passes its outcome and reply explicitly to `KeepAwake.notifyEnded`. Never write either value back into the session. Drop the pair when the earlier chain finishes, a real carry or ordinary leader turn takes ownership, or the chat is removed. Honor a real Stop, revocation and the carry cap throughout. A failed check-in must neither suppress a valid older carry nor revive one suppressed before it.
- Release only this run's phone claims, unlock request, wake ownership and active flags. Keep a genuinely deferred earlier scheduled chain's wake ownership, with a separate unlock deadline per active run. Check run identity in posted unlock/timeout callbacks. User Stop still stops the team. A **scheduled unlock timeout** must stop only the isolated leader attempt, without calling the team-wide Stop path. Apply cleanup on normal end, helper failure, timeout, refusal, deletion and team removal. Recheck carry via `carryOnSoon` after the leader is free. A worker reporting during the run cannot arm that check itself. A later report arms it as usual.
- Keep attributed member messages in the chat. Mark the isolated leader's answer chunks at insertion, before listener delivery. Never infer ownership from the most recent visible message. Keep member replies out of the isolated answer even when they arrive between two answer chunks or after completion. In particular, `Glasses.turnAnswers` currently groups by last USER and `WatchLink` relays by chat ID. Separate the scheduled answer from member/carry output at those consumers, including a watch request queued behind the schedule. Preserve normal team answers, viewer history and the existing glasses refusal during a scheduled run.

### Protect phone actions in both race orders

Reuse `Team.takeApp`, `releaseApp` and `releaseApps` for the isolated leader as well as members. Exclude the pair from the same package in either order, even between calls. Preserve member-to-member TURN behavior. For a conflict with the isolated leader return a retryable refusal before launch so neither side waits while blocking the owner. Keep failed-launch and run-end releases.

Use one short synchronized check per parent in `Team` for admission and `Tools.call`. Count only the calls listed below, separately for members and the isolated leader. A matching member call already in progress defers admission. After admission either side must refuse a conflicting call before acting if the other is active. Release in `finally` on every exit. Hold no monitor across a call or wait. Leave ordinary leaders, other chats and member-to-member concurrency alone.

Cover `SCREEN` (including batches and running a routine), `phone_shell` and clipboard access. `Tools.paste` sets the shared clip immediately before `ACTION_PASTE`, so an intervening `clipboard_write` could paste the other task's text. Keep `TakeOver.active` and `TakeOver.BUSY` checks for both sides, helper restrictions, Core checks, pause, Stop, unlock and rechecks after waits. Never replay a prompt for a refused tool.

Keep existing caller-keyed cards and attribution. Test the one case caller identity cannot distinguish. An unused leader confirmation may still be valid when the same chat starts an isolated run or returns to carry (`Guard.takeApproval`, `Tools.runStarted`). If reproduced, call `Guard.forget` for that leader alone on isolated entry and exit, as rules do. No new approval tracking or changes to `BuddyService`.

### Claim once and recover only a refusal

Keep 027's main-thread claim, `chat/id` for Later and `chat` for plan/event coalescing. Remove the wait and Later, queue the existing save and start before notifying observers. Keep `fire` rearming past `max(now, at)`, held-plan persistence, event accounting and `sameRun` checks. Use the existing chat file and helper protocol.

Preflight `Helper.live` before claim and before a ready carry increments its count or consumes the digest. If live, retain the wait or reschedule the carry check. Keep `helperGone`'s exit-75 callback before its stale-run return. On a definite BUSY undo event accounting once and restore only a still-wanted occurrence with its reason and renewed wait. Preserve the earlier helper's Stop path. A carry never retries the original occurrence.

Before calling `sendScheduled`, index the claimed Later by `chat/id` on main until the helper exit callback. Both `cancelLater` and `agentTool`'s `cancel_scheduled` must check it even when the visible list has no match. Remove the matching entry on cancellation, synchronous failure, deletion or helper exit. Only a BUSY callback that takes its own still-present entry may put it back in time order. A late callback cannot remove a newer claim. Tell the caller that cancellation during dispatch suppresses retry only. Never undo an accepted action.

**Alternatives considered**

- Dropping the member check alone would hand replies and scheduled completion to the wrong turn.
- Waiting for all assigned workers reproduces the delay. Isolating on old unread answers indefinitely disables delegation.
- A second store, alarm ledger and launch handshake would change all schedules to address pre-existing crash windows. The existing writer flush waits for the entire queue and can block main for up to 30 seconds.
- A second chat or per-delegation queues throughout Team would duplicate routing and ownership for work the overlapping turn can do alone.
- A global phone lock would stall unrelated chats and violate 027.

## Steps

Java files below are in `app/src/main/java/app/buddy/assistant/`, JVM tests in `app/src/test/java/app/buddy/assistant/`. WatchLink is in the matching `app/src/watchlink/java/` package. Keep admission closed until the safeguards are in place.

1. **Reproduce first.** In `SchedulesWaitTest.java` exercise the new START assertion on unchanged production code for both keys, both worker origins and an event. Record the failure in `verify.md`. Enable the permanent assertion in step 7.
2. **Protect claim and retry.** In `Schedules.java`, `ChatHub.java` and `SchedulesWaitTest.java` handle cancellation through helper exit, preflight dispatch and verify 027 claim, BUSY and restart behavior.
3. **Separate team work.** In `Team.java`, `Sessions.java`, `ChatHub.java`, `Tools.java` and `TeamScheduleTest.java` share carry readiness, preflight carry, select isolation and protect the digest, prompt and team tools.
4. **Finish independently.** In `ChatHub.java`, `Schedules.java`, `Team.java`, `KeepAwake.java`, `LeftoverTest.java` and `TeamScheduleTest.java` handle prior outcome and reply, terminal paths, posted user input, carry, wake and unlock ownership.
5. **Keep output separate.** Attribute chunks in `ChatHub.java` and `Sessions.java`. In `Glasses.java`, `WatchLink.java`, `GlassesTest.java` and `TeamScheduleTest.java` test and fix grouping and relay only. Leave 060's display fitting untouched.
6. **Enforce phone exclusion.** In `Tools.java`, `Team.java`, `ChatHub.java` and `TeamScheduleTest.java` cover app claims, the per-parent call check and approval isolation.
7. **Enable and document.** In `Schedules.java` connect admission to `pump` and correct outdated comments. Land the START cases in `SchedulesWaitTest.java` alongside the change, retaining the leader and imminent-carry WAIT checks. Update the fork note in `docs/GUIDE.md` with start/wait behavior, delegation limits, retries and both residual races below. Check sibling diffs for 058 power, 059 approvals and 060 paging before branch CI. Preserve unrelated edits.

## Test plan

Use synthetic sessions, marked messages, fake elapsed times and preferences. Exercise production decisions and transitions with a recording sender, controlled callback order and latches. Use source-order checks only as a supplement. No real alarms, helpers with personal data, installed apps or hardware.

- **Red then green.** Before changing production code, run `./gradlew :app:testGithubDebugUnitTest --tests app.buddy.assistant.SchedulesWaitTest` locally with the temporary expectation. Record expected START versus actual WAIT on the first poll, then remove just that temporary edit. If only branch CI can run it, use JUnit 4.13's `assertThrows(AssertionError.class, ...)` around just the START assertion and check its exact failure message. Record the observed failure and run SHA. Remove the wrapper with admission and rerun the identical cases. Keep every pushed commit green.
- **Admission.** Run the same table for `b/x`, timed `b`, Run now and event `b`. Assert progress with direct and delegated workers, mixed workers, a partial answer waiting on another, another busy chat/card and no team. Assert WAIT across three hours of leader work, live PID, carry gap, eligible carry or phone conflict, then one start. Check pause, Stop and offline just before and at the renewed deadline, service/sign-in skips, stale alarms, reminders and unchanged Auto/rule behavior.
- **Idle team.** After a direct answer remains unheard and the carry timer clears, run two recurring occurrences with all members idle at each admission. The first ordinary digest includes the answer once. Both occurrences can call `team` successfully. Repeat with only an error or member-only text. A ready nondirect carry still goes first.
- **Ownership.** Finish workers before, during and after dispatch, including one outliving two quiet/nonquiet tasks. Compare exact sent prompts, heard set, cursor, Lite context, carry count and visible replies. Include direct/error/file-only and awaited reports, a capped/failed leader, handover, team removal, refusal and a clean schedule that delegates. Try named/all wait, stop, add and change while isolated. Assert zero foreign deliveries and exactly one eligible carry. Interleave text, late live failure, member-only and multi-recipient messages, watch and glasses output, and a reentrant listener. Assert maximum one leader and one delivery or recoverable unsent copy per message.
- **Cleanup and safety.** Check quiet/no-news, news, failure, Stop, delete, unlock timeout and stale callbacks, including an older scheduled chain. After two isolated turns with opposite outcomes, assert that deferred notification uses the original reply and carry eligibility uses the original outcome. Check that the latest session fields remain intact, including when a user turn starts immediately. Assert the right notification text/count, wake and unlock ownership, background/app release and no worker Stop on automatic timeout. Race worker-first and leader-first calls, manual takeover, a held package between calls, denial, interruption, locked real screen and hidden-display failure. Assert no conflicting side effect, release on every exit, fresh checks on retry, distinct card owners and no approval reuse. Race a clipboard write against paste. With the same leader caller key, leave an unused `Guard.approved` confirmation before isolated entry and again before exit. Assert the next turn cannot spend it and clearing the leader leaves a member's approval alone.
- **Recovery.** Inspect the Later list and wait map inside dispatch. Reenter the pump and repeat the one-shot alarm. Restore from saved state before claim, after saved removal, after BUSY and after cancellation. Assert one accepted launch across retry and restart, or zero for a cancelled pending task. Race cancellation through both entry points before claim, between claim and BUSY, and after requeue. Check helper exit before and after the older run ends, non-BUSY cleanup, deletion, plan edit/pause, event count and reason once, coalescing and unchanged next alarm. Include an old held entry and another chat's boot cancellation. With a live leader PID verify no claim, digest or carry count change until it clears.
- **CI.** Run `bash linux/test/run.sh` and `./gradlew --no-daemon testGithubDebugUnitTest` (CI uses Java 21 and the native and engine setup in `.github/workflows/build.yml`). Use `pipe ci "$PWD"` on `feat/061-team-schedules` only, or dispatch `build.yml` there and check the tested SHA. Branch push alone does not trigger Build. Require helper tests, both APK variants, Wear tests/build and reproducibility. Record red/green evidence and limits in `verify.md`. No device gate is required by this synthetic-only brief. If any additional device-only check remains, log a non-sensitive reason at the safe fallback, list the check as pending and keep `VERDICT: PARTIAL` until done.

## Risks

- The same chat retains its normal backend conversation. Isolation covers Buddy's routing of pending work and current outputs. It cannot erase context the model already received. A task that needs the occupied team must report that limitation. Never guess its dependencies from prompt text.
- Restart tests cover completed saves. A kill before the asynchronous chat write lands can restore a stale one-shot, including after claim or cancellation. Death after saved removal but before start or saved BUSY recovery can lose it. Document these existing limits without promising crash-proof delivery.
- A helper may appear between preflight and launch. Exit 75 still requeues a refused occurrence. A refused carry has no such callback and may already have advanced the digest. Never replay a scheduled action to compensate.
- A conflicting tool may need to retry. Existing Android alarm delays, the 30-second fallback poll and retained history limit still apply. Log only non-sensitive reasons for unexpected deferral or refusal.

## Open questions

None.
