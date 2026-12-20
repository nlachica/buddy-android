# Code review: 063-post-speech-idle
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (claude-opus-5-5)
Scope: `git diff main...HEAD` (Glasses, ReadQueue, Voice, WatchVoice, their tests, GUIDE, glasses/README).
I traced both listener orders, append transfer and supersession, receipt vs drop ordering (`synchronized (taps)` claim,
`reconcile` before settle, fill, heard and press), stop, timeout, broken, refused, cloud handoff, card shift
(`playedAt += now - max(coveredAt, playedAt)`), pending reveal and post-completion taps against the plan. Each
queue exit (normal `end`, watch `played`/`broken`, watchdog, cloud, `stop`, and `Voice` engine-change drop with its
posted `done`) reaches `ended` for the final part or a discarded waiting item, so a hold cannot outlive the per-item
watchdog. ChatHub listeners and ReadQueue run on main, so the new main-only state is not raced.
Local run: rebuilt with `build/063-harness/all.sh`. 751/753 passed. The 2 failures (BypassTest, SettingsCoverageTest)
are `UnsatisfiedLinkError` from missing Log/SystemProperties stubs. With `junit.sh` and the 061 shims, those two plus
GlassesTest, ReadQueueTest and SpeechEngineTest passed (203 tests). `git diff --check` was clean. No plugin files
changed. The Gradle task and branch CI are still for the Verifier.

F1 [minor] Timing diagnostic mislabels unbound readings - `Glasses.java` `Reading.ended`:
`clock = bound && !live ? "retired" : playbackAt == 0 ? "60s" : "30s"`. A tagged reading that never bound (bind skipped
because the answer had expired, the key differed or a listener-order bug) still logs `clock=30s` after a successful
end, though the display used no hold and ran on the 60-second clock. The plan's device check compares this line with
the moment the display clears, so a binding failure would look like success. Reachability: rare in normal flow. Impact:
only a misleading log. -> Log `clock=unbound` when `!bound`, so the label is `!bound ? "unbound" : !live ? "retired" : ...`.
Optionally log `clock=max` (or `60s+30s`) when `silentSuffix` is set, since the effective deadline there is the later of
the two.

VERDICT: APPROVE
