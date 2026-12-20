# Research: 061-team-schedules
<!-- Researcher writes here. Sources on every claim. -->

## 2026-12-19

## Summary

- The idle-leader delay follows directly from `atWork → Team.working`. Any running member counts, even one addressed directly by the user. Each poll renews the full hour (Schedules.java:509,533–559, Team.java:382–386,459).
- The existing synthetic event test explicitly expects WAIT for that case. Its subsequent imminent-carry and running-leader checks exercise distinct protections (SchedulesWaitTest.java:138–175).
- Timed plans, events and agent one-shots share the pump. Plain reminders bypass it. The global `busy(hub, svc)` check belongs to Auto retry (Schedules.java:410–475,487–511,643–645, ChatHub.java:1577–1578).
- Scheduled sends enter the ordinary team digest, mark replies heard and advance the cursor before asynchronous helper acceptance is known (ChatHub.java:507–509,879–914,925–952,994–1010).
- A worker can outlive the schedule and inherit its completion handling. `moreToCome` sees any leader-assigned worker or eligible reply, without checking which turn delegated it (Team.java:771–782, ChatHub.java:2947–2956).
- Phone contention is separate from worker liveness. The team app lock covers TURN members only, and the scheduled unlock path tracks chat IDs (Team.java:1225–1249, Schedules.java:705–719,758–781).
- Restart recovery and helper refusal use different state. Crash-safe exactly-once delivery across dispatch is unverified (Schedules.java:513–523,583–629, Sessions.java:615–651).

## Repo map

Java basenames below resolve under `app/src/main/java/app/buddy/assistant/`, tests under `app/src/test/java/app/buddy/assistant/` (checkout `git rev-parse --short HEAD` → `7ee3913d`).

### Alarm, claim and retry

- Receiver and service restart enter via `onReceive` and `serviceStarted`. Restore merges held plan IDs and optional event descriptions, then sync rearms plans and saved Later records. Exact wakeup falls back to inexact on missing permission or SecurityException (Schedules.java:290–315,335–345,574–587,743–747).
- `fire` arms the next time past max(now, alarm time) before enqueueing. Multiple waiting times coalesce by chat ID. Events also use that key. `fireLater` looks up the still-present record and keys agent runs by chat/id. Cancellation removes the alarm, wait and saved record (Schedules.java:367–386,410–447,461–475, Events.java:209–222).
- Main-thread pump guards reentry, snapshots ordered keys, drops stale entries and skips missing service/sign-in. Own work renews the hour even offline. Otherwise pause, revoked control or offline wait up to the deadline. Polling is every 30 s with a two-post listener retry after watch/rule listeners (Schedules.java:275–287,483–559,722–728).
- Claim removes waiting state and saves one-shot removal before sending or notifying a skip. The explicit change notification follows start. Immediate send errors notify without requeue. Successful dispatch records quiet, event count, running ID and wake lock (Schedules.java:513–523,649–690).
- A live session PID emits buddy_error and exits 75. Five seconds after helper exit, `helperGone` invokes BUSY recovery even for a stale run ID, leaving the earlier process to finish. Scheduled carry uses a different send overload without that callback (linux/buddy-run:588–595, Helper.java:67, ChatHub.java:678–695,773–779,897,994–1010).
- `refused` undoes event count, checks chat identity and for plans checks unpaused `sameRun`. It restores reason/deadline and `busy` re-adds Later and posts a look. Edits supersede pending plans (Schedules.java:129–145,596–637, ChatHub.java:1811–1818).

### Worker results and leader lifecycle

- `tell` sets toldBy empty for user, nonempty for leader on new work. A running member gets a note instead. `reported` schedules a carry check, gathers reply/error/files since toldAt and publishes via `addFrom`. Empty quoteFrom means direct. An awaited nondirect reply is marked heard after publication (Team.java:453–471,479–512, ChatHub.java:704–718).
- `digest` reads member-only user messages from teamAt but scans **all** unheard worker replies, including direct and failed ones. Lite history filters unheard replies. Lite delegation also looks up the latest leader-directed user text and can include a doer's last reply (Team.java:280–296,536–558, ChatHub.java:1642–1670).
- Additional consumption paths exist. The team tool can wait for all or selected members, or stop all. AWAITED uses session IDs. `report` marks outstanding nondirect messages heard by completed member ID and can return lastReply. Abandoned waits have their own recovery (Team.java:638–661,792–817,850–905).
- **Before dispatch**, an idle leader gets a 4 s carry marker and a callback after 1.5 s. The callback clears the marker even when another delegated worker still runs. Carry requires a nondirect unheard BUDDY reply since teamAt, and respects failure, Stop, revoked control and the eight-turn cap (Team.java:696,710–755).
- **During dispatch**, a reporting worker cannot arm carry while the leader runs. Leader end schedules another check. **After dispatch**, pending work can defer notification, retain the scheduled wake state and pass scheduled/quiet flags into carry until completion (Team.java:484,710–713,760–782, ChatHub.java:678–696,2935–2956, Schedules.java:705–720,942–947).
- User input during work can go live or queue as notes. Completion posts leftovers before notifying listeners. The follow-up path builds its own digest and advances teamAt. Stop also stops members and caps carry. Failure, Stop timeout and normal completion all report member termination (ChatHub.java:1029–1040,2155–2202,2446–2476,2512–2531,2693–2747).

## Prior art

- Fork 027 requires other chats to remain independent (docs/features/027-missed-schedules/brief.md:12–20). Fork 038 extracted production decisions for synthetic testing (`git log --oneline -- app/src/main/java/app/buddy/assistant/Schedules.java` → `091adea2`, 2026-12-15). Upstream search `gh issue list -R ghorbelhamdi/buddy-android --state all --search 'schedule team' --limit 5` returned no rows.
- JUnit exercises `atWork/due`, restore, refusal, event accounting and edits. Some ordering assertions inspect source text (SchedulesWaitTest.java:33–175,177–296). Focused command derived from CI (unverified locally) is `./gradlew :app:testGithubDebugUnitTest --tests app.buddy.assistant.SchedulesWaitTest`. CI uses Java 21, `ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.2.12479018" tools/engine_for_gradle.sh`, then `./gradlew --no-daemon testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest`. Helper suite uses `bash linux/test/run.sh` (.github/workflows/build.yml:20,39–70).

## Constraints and risks

- **Ownership and cleanup.** Starting a run resets outcome, lastReply and phone markers and increments runId. Scheduled sends also reset carriedOn and can replace Lite context. End releases app claims, rests background displays and clears allowances unless a plan or handoff retains them. Context is shared per session (ChatHub.java:892,906–914,2875–2896,2916–2956). teamAt, direct and heard persist, while toldBy and carry flags are transient (Sessions.java:220–243,668–685,771,828–831).
- **Race windows.** Cancellation searches current Later entries. Between claim and BUSY the entry is absent, and retryKey for Later only reconstructs its key. Plan waits commit synchronously, while session JSON writes queue separately from helper launch. Crash or cancellation in these windows has no demonstrated end-to-end guarantee (Schedules.java:379–386,516–521,596–615, Prefs.java:970–976, Sessions.java:590–592,615–651,702–705, ChatHub.java:897).
- **Phone control.** Working members need background mode for SCREEN tools. Hidden operations check takeover and Stop. Real-screen actions check scheduled unlock, recheck lock and await resume. Shell/computer commands check Stop separately. Scheduled prompts do not lift Stop (Tools.java:630–646,652–718, ChatHub.java:890–891). TURN claims use parent/package for up to four minutes and exclude leaders. Failed launches and ended runs release claims (Team.java:1225–1261, Tools.java:3437–3459, ChatHub.java:2920).
- **Approvals.** Member cards display under the parent with attribution. Guard's pending approval is caller-keyed and single-use. Working children inherit strict mode in this checkout. A displayed parent card alone does not identify its caller (Helpers.java:29–48, BuddyService.java:1222–1234,1276–1278,1347–1357, Guard.java:389–400,427–435,463–469, ChatHub.java:2094–2100).
- **Concurrent work.** Snapshot from `git branch -v` and `git diff --name-only HEAD...<branch>` showed 058 at 891c55b3 touching Shell.java and ShellPowerTest.java, 059 at 3d21c4a5 and 060 at c227528a with no Java changes yet. Their scopes include locked background operation, member approvals and display paging respectively (sibling worktrees ../buddy-fork-058/docs/features/058-screen-off-background/brief.md:12–15, ../buddy-fork-059/docs/features/059-team-bypass/brief.md:12–15, ../buddy-fork-060/docs/features/060-glasses-page-fit/brief.md:12–15). Synthetic evidence only, no replay of canceled Glasses work (brief.md:13–15).
