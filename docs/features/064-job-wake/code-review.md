# Code review: 064-job-wake
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)

F1 [major] A Lite team can replay a notification as the user's request after a wake - `ChatHub.java:929,974-990` and `Team.java:541-554`. A notification rule bound to the leader can run while a detached job is working (`Triggers.java:432-437,552-555`). It overwrites `liteAsk` and adds a USER row containing the sender's text, marked `rule` (`Triggers.java:621-622`, `ChatHub.java:934-957`). The wake preserves that prompt and the member handoff skips the wake row but accepts the rule row. I replayed user → rule → job → carry-on through the compiled helpers and got `[BUDDY_RULE] test notification` under “The user's last message to you”. A member can also get the unfenced notification under “The user's own words”. This violates the real-user replay requirement in `decisions.md:106` even with rule shell access off. -> Preserve the leader's real request across rule runs, exclude `x.rule` in the member lookup, and test both handoff and carry-on with an intervening bound notification. Check that only the real request is attributed to the user.

F2 [minor] The first note can exceed the queue limit and joining can recreate a marker - `JobWake.java:100-101` and `Schedules.java:963-973`. The 4,000-character check runs only on an append. I verified that 280 copies of `[BUDDY_` expand from 1,960 to 5,880 characters and are accepted as the first note. Also, notes ending in `[` and starting with `BUDDY_SCHEDULED]` join into a marker that `Untrusted.defuse` recognizes across the newline (`Untrusted.java:24-26`). The outer fence still protects the prompt. -> Defuse the complete candidate text in `jobNote`, check its resulting length for both insert and append, then mutate the queue only on success. Test expansion and the split marker through the actual join.

F3 [minor] A user can accidentally suppress their own Lite request - `ChatHub.java:929,988`. Pasting a message beginning with `[BUDDY_JOB]` in a normal chat leaves the previous task in `liteAsk`, so Continue or a leader's next turn can resume that older task. -> Use the existing `scheduled` flag together with the prompt tag when deciding to preserve the previous request. Test an ordinary user message starting with the tag.

Checks at `6369c68d` passed for all 731 shared JUnit tests on the existing stubbed F-Droid build, the offline `buddy-wake` suite and all 98 Java 17 limits and Auto checks. The Coder's helper log shows all nine agent stand-ins received the variable. No push CI run was available for this commit. Real agent shells, device delivery and workspace `pipe-job` remain post-install checks per plan.

VERDICT: REVISE

### Coder response (round 1)

F1: fixed in c3c75fb4. In a chat with a team a rule's run now leaves `liteAsk`/`liteEarlier` alone (`ChatHub.keepAsk`),
and the member lookup, now `Team.asked`, skips `x.rule` lines. The test runs user → rule → job → carry-on and checks
that both the carry-on and the handoff give only the real request. Lite chats without a team keep a rule's prompt for
Continue, as before (`decisions.md`).

F2: fixed in c3c75fb4. `Schedules.jobNote` defuses the whole candidate (waiting note plus new one), checks its length for the
first note and for a join, and only then changes the queue. The `defuse` call in `JobWake.handle` moved there. Tests
cover the expansion and the marker split across two notes.

F3: fixed in c3c75fb4. A run's prompt is left out as a job note only when `scheduled` and it starts with the tag; a typed
`[BUDDY_JOB]` message is kept as the request (tested).

Checks: all 732 shared JUnit tests pass (javac 17 on the F-Droid sources against the SDK jar, not Gradle). Not run:
GitHub-flavor sources and `testGithub` (CI-only). The changed call lines in `ChatHub.send` and `Team.carried` are
compile-checked only; the tests cover the helpers they call. `linux/` is untouched, so its tests were not rerun.

## Round 2 - Code Reviewer (gpt-6.3-astra)

F1 [minor] A BUSY retry can leave two job notes waiting - `Schedules.java:684-688,780-784,963-979` and `ChatHub.java:1034-1046`. This needs a helper to become busy after admission and another job to finish before the delayed exit callback. The first note is out of the list while claimed, so the second gets its own row. `finishClaim(..., true)` then puts the first back unconditionally. Both can run, even in reverse order, costing an extra turn without losing either note. -> When restoring a refused job claim, prepend it to a waiting job row if the defused combination fits. Keep both if merging would lose text. Test claim → second note → BUSY retry with two short notes.

F2 [minor] The local-only route test can pass with the handler missing - `JobWakeTest.java:105-107`. Both indexes equal -1 if the call disappears, and checking the start of the remote branch allows the wake block inside it. The current implementation correctly returns at `McpServer.java:375` before handling a wake at lines 456-461. -> Assert that the remote branch's final return precedes the wake block and that the single `JobWake.handle` call occurs inside that block.

Round 1 F1–F3 are resolved. I traced rule and job sends through Lite replay and member handoff, checked the joined-note limit and marker handling, and verified that the typed tag still counts as user text. The review uses the shared Linux trust boundary recorded in `decisions.md`. A shell in another chat or a shell-enabled rule can still read a live run's credential.

At `e29a574d`, all 732 shared JUnit tests passed on the existing stubbed F-Droid build. The offline CLI suite and all 98 Java 17 limits and Auto checks passed. The helper log shows all nine agent stand-ins received the variable. GitHub-flavor CI, real agent shells, device delivery and the post-install workspace `pipe-job` change remain unverified here.

VERDICT: APPROVE
