# Verification: 061-team-schedules

| Done-when item | Evidence | Result |
|---|---|---|
| Free leader with direct, assigned, mixed or interrupted live workers | SchedulesWaitTest drives admit and due for one-shots, timed plans and events. All six original cases now return ISOLATED and START on the first poll. | Pass |
| Leader priority, other chats, idle team and waiting limits | SchedulesWaitTest covers a live leader PID, posted input, carry reservation and readiness, two ordinary digests, phone conflict and renewed deadlines. | Pass |
| Claim, cancellation and restart | SchedulesWaitTest checks claim identity, ordered BUSY restore, both cancel timings, stale exits, Later JSON, held plans and events, edits, counts and next occurrence. | Pass for completed saves |
| Pending work, input and completion | TeamScheduleTest and LeftoverTest exercise digest ownership, direct, failed and file-only replies, carry eligibility and limits, retained outcomes, quiet flags, queue, single drain and unsent text. | Pass |
| Output | GlassesTest and WatchLinkTest cover interleaved and late replies, queued watch input and viewer history. | Pass |
| Phone and approvals | TeamScheduleTest covers both call and app orders, a team edit mid-call, clipboard, TURN, takeover, releases and separate caller keys. An approval remained usable across runStarted alone. Both isolation boundaries now clear it. | Pass |
| Branch CI | Requires orchestrator push and Build on the final 061 SHA, including helper, app, Wear and reproducibility jobs. | Pending |

## Before the fix

At fcbc3f04, a temporary SchedulesWaitTest assertion drove the unchanged
atWork and due on the first poll with a free leader and a running member.
Both direct and assigned work produced `expected:<START> but was:<WAIT>`
for each of Later b/x, plan b and event b. JUnit 4.13.2 ran 19 tests,
with only the new test failing (all six comparisons). Removed the temporary
edit and landed the permanent assertion with admission in step 7.

The focused Gradle command failed at JVM startup (Java 21 could not mark a
memory page executable). Local fallback uses javac 17, generated resource IDs,
an API 35 jar, Android and Wear stubs and JUnitCore in a temporary directory.
The build copy omits an unrelated API 36 call in ControlIndicator. This does
not exercise Android callbacks, alarms, real helpers or a packaged build.

## Local results

- `PATH=/usr/lib/jvm/java-17-openjdk/bin:$PATH bash linux/test/run.sh` passed 235 fixtures and runs, including 73 limit and 25 Auto switch checks. The default JDK failed to start at the Java step.
- The temporary Java 17 harness compiled the GitHub app sources with WatchLink and ran 709 JUnit tests successfully. The first broad run hit two missing native Android calls. Repeating with default-return Log and Build stubs passed both. Excluded OnnxWakeEngineTest and WakeIdleTest because the local harness lacks the wake engine and its runtime.
- `./gradlew --no-daemon testGithubDebugUnitTest` failed to start Java 21. An offline Java 17 retry reached Gradle configuration and stopped because the Android SDK was unavailable.
- `git diff --check` passed. No push, CI dispatch, live check-in, device probe or install.

## Wiring review

These are source checks, separate from executing the production decisions above.

- Timed alarms still rearm past the later of now and the alarm time. Stale paused alarms return. Run now and events share the guarded pump. Plain reminders bypass dispatch, and Auto retains its global busy test. Service and sign-in skips remain. The one-shot leaves the list before save and dispatch, then listeners see the change. Both cancellation paths revoke an in-flight retry. Helper exit settles the claim before the stale-run return. A BUSY exit keeps the earlier helper reachable by Stop.
- The leader PID check precedes claim and the carry count increment. A delayed carry rechecks its reservation and the leader. A worker report during an isolated attempt gets another check at leader end. The notes post precedes the listener change and schedule admission respects the posted follow-up. Team calls are refused before dispatch. Transcript and Lite paths filter pending messages and keep the original Lite request. Member publication retains attribution and files. Leader chunks are marked before listeners, with watch viewer history updated before relay filtering.
- The isolated attempt bypasses team deferral. Earlier notifications read the retained pair directly. Wake ownership may span a deferred chain, but each scheduled turn gets its own unlock request. Unlock posts check ownership. An isolated timeout stops only the leader and leaves a user pause in place. User Stop still stops members. Run end, failure, deletion and refusal release the applicable claims. Team removal triggers a carry check.
- Calls release their counts in finally. App launches retain Core checks and release failed claims. Manual takeover, hidden-screen restrictions, unlock, pause, Stop and caller attribution remain in the tool path.
- Checked sibling worktrees. 058 at 4f2be686 changes Shell and its tests. 059 at 3da28751 changes member approval lookup and wording in different parts of ChatHub and Team. 060 at 14a2e71e had no Java diff. No sibling edits were imported.

The guide records the asynchronous save and preflight races. A refused carry may already have advanced its digest. No scheduled action is replayed to compensate. The normal backend conversation and history limits still apply.

VERDICT: PARTIAL
