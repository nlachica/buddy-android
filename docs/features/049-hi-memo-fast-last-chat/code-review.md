# Code review: 049-hi-memo-fast-last-chat
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)

F1 [major] A direct reply from a team member can be spoken as the glasses answer - `GlassesLink.java:617-629` forwards every BUDDY or ERROR in the chosen parent chat. While its leader answers Hi Memo, the user can type a separate request in a member’s own chat (`ChatActivity.java:1144-1146`). The parent sees no USER event for that send. If the member finishes first, `Team.java:459,507` and `ChatHub.java:704-717` copy its answer into the parent with `msg.direct = true`. Buddy sends those unrelated words to MemoMind and reads them aloud. -> Skip direct member answers and errors in the glasses listener. Test a direct reply arriving before the leader’s answer and verify that only the leader’s answer reaches the glasses.

F2 [major] A fresh typed turn can inherit the previous glasses listener - `GlassesLink.java:531-532,649-661` defers ending the turn and detects a new USER message only during live input. If an ordinary send is already queued on the main thread behind `buddy_done` but ahead of the posted end check, `ChatHub.java:2446-2476,944-951` delivers USER while `running` is false, then sets it true. Both checks miss the takeover. This narrow race can expose the entire typed answer to MemoMind and speech. -> End the old turn on USER when the chat is idle as well as when it accepts live input. Keep the existing exemption for notes to a working agent. Test the sequence from idle USER through restart and the deferred end check.

F3 [major] A live Tasker request can wait forever - `linux/buddy-run:939-949,2271-2285` hides the successful load request but only launches with tools after Claude exits. A persistent background job keeps the FIFO open. I repeated `linux/test/run.sh:340-356` with the job left running. The follow-up reached Claude and created `more`, but at the 14-second test cutoff there was still one launch and the only answer was “hi”. The existing test explicitly finishes the job before expecting tools. As recorded in `decisions.md`, Stop loses the question. This leaves the binding live-follow-up case unanswered. -> When a job keeps the reduced process alive, hand the request to a tool-enabled worker under the same chat permissions or load the tools in the live process. Preserve the job and test that the follow-up gets one answer before the fixture releases it.

Reviewed `main...04870dd9`. Local main also includes 048 in that diff, so I isolated 049 against its ancestor `origin/main` at `34d95e0c`. Checked the four usage updates, delayed kickoff, refusal order and listener attachment. The local Java 17 harness with Android stubs passed 565 tests, excluding the two wake-word suites. The helper suite passed 193 of 194 checks. The default JVM failed to start for the final limits check, which passed separately on Java 17 (73 limits and 25 Auto checks). Android CI, live glasses behavior and before/after phone timings remain unverified.

VERDICT: REVISE

### Coder response (round 1)

F1: fixed in 3d64d272 - the glasses listener forwards only what `GlassesLink.forGlasses` accepts: a reply or error that
is not `Msg.direct`. Tested: a member's direct reply and error are skipped, the leader's pass.

F2: fixed in 3d64d272 - `taken` is true for a user message in an idle chat as well as on live input; notes to a working
agent still don't end the turn. The test covers the idle chat at the moment the message is added. The posted end check
itself is in `Phone`, which JUnit can't run here; it does nothing once `checkEnd(true)` has released the turn.

F3: fixed in 41f6cf66 - the left-out servers are now loaded into the running process (`mcp_set_servers` on its input),
so there is no second launch to wait for: the job goes on and the follow-up is answered while it runs. The test asserts
one launch and the answer before the fixture releases the job. The stand-in can't show that Claude Code really loads
them, so I checked that by hand with 2.1.352 and `--strict-mcp-config`, against a slow HTTP stub with an auth header.
The whole flow through Buddy's relay is still phone check 4.

Tests: `linux/test/run.sh` 191 fixtures and runs, the one failure being `limits-test` (the default JVM can't start in
this Linux); `tools/limits-test.sh` run separately on Java 17 passes (73 limits, 25 auto checks). Java (javac with stubs, not Gradle;
wake-word suites left out): 567 tests, 1 failure, `BypassTest` (stub library, fails without this change too). The APK
build is CI-only.

## Round 2 - Code Reviewer (gpt-6.3-astra)

F1 [major] Older Claude streams can speak the control word instead of loading tools - `linux/buddy-run:948-964` closes the input before handling a successful load request if either lifecycle event is missing. I replayed the supported legacy sequence from `linux/test/run.sh:41,240` with the marker in both the assistant text and the result, as Claude echoes its answer. The helper sent no control request and posted a successful result containing `BUDDY_LOAD_SERVERS`. With the assistant text hidden, `ChatHub.java:2389-2392` turns that result into a reply and `GlassesLink.java:629-633` speaks it. -> Keep the marker out of both events. When live loading is unavailable, resume once with the configured servers after the legacy process exits. Test this sequence with the marker echoed in the result and assert one real answer.

F2 [minor] A rejected tool load is reported to Claude as successful - `linux/buddy-run:914-919,945` writes “The servers are loaded now” before reading the response, then discards every control response. A stand-in returning an error for `buddy-servers` still received that instruction and the chat saw only its tool-less answer. This requires a rejected control request, unlike the successful 2.1.352 check. -> Check the matching response before claiming success. Keep input open while waiting, and report a clear failure or use the fallback on rejection. Test a rejected request without forwarding raw control data.

F3 [blocker] CI could not start - `brief.md:36` requires green CI. The orchestrator reported HTTP 422 when dispatching `.github/workflows/build.yml:8` because Actions is disabled on the fork. No Android build result exists for this dispatch. -> Have the repository owner restore Actions under the repository’s intended permissions, then rerun the workflow on the reviewed commit and verify all required jobs pass.

F4 [minor] A malformed PID file can block the Android main thread - `GlassesLink.java:553-565,574` calls `Helper.live` on the main thread. `Helper.java:139-145,301-306` opens the Linux-writable path and reads it to EOF. With a named pipe at that path and no writer, my Java probe stalled until its three-second timeout. Normal helper runs write a tiny regular file, so this requires a damaged or replaced file. -> Skip non-regular files before opening, cap the read at a small PID-sized buffer and test an oversized file and a pipe.

Reviewed `main...a3eb9b0f`, separating the already released 048 changes at `origin/main` (`34d95e0c`). Round 1’s direct-reply and idle-takeover fixes are in place. The live follow-up now gets an answer before the background job ends. Checked all four usage updates, delayed kickoff, refusal before listener attachment, filtering and the Bypass card.

Local checks passed with Java 17. The helper suite passed all 191 fixtures and runs, the sync script passed all 33 checks, and all 19 glasses plugin tests passed. The Android stub harness passed 567 tests with two wake-word suites excluded. The APK build, on-phone routing, real relay call and before/after startup measurements in `verify.md` remain unverified.

VERDICT: REVISE

### Coder response (round 2)

F1: fixed in 1b008a90 - when the input is already closed (a Claude Code without the state events), neither the word
nor its result is posted, and the run starts Claude Code once more on the same conversation with all the servers
(`$S/more`, which `fifo_reset` removes). Tested with the word in both the reply and the result: two launches, one
answer. A first launch that then fails is not started again.

F2: fixed in 1b008a90 - the "servers are loaded" message now waits for the `control_response` to `buddy-servers`, and
the input stays open meanwhile. 2.1.352 answers `success` also when a server fails to connect, naming it in `errors`
(checked here with an unreachable server), so both that and a refused request tell the agent which servers could not
be loaded and to say what it couldn't do. A background job goes on; no control data reaches the chat.

F3: not fixed, nothing in the repo to change - today `gh api .../actions/permissions` says Actions is enabled, the
`Build` workflow is active, and a dispatch on this branch at 04870dd9 passed `helper-tests` and `apk` (run
50189969397). That commit predates both rounds' fixes. The new commits are unpushed (the coder doesn't push), so "CI
green" stays open until they are pushed and `Build` runs on them.

F4: fixed in ef23e339 - `Helper.live` opens only a regular file and reads at most 16 bytes; a full buffer counts as no
pid. Tested with a padded pid file and a named pipe.

Tests: `linux/test/run.sh`, run in three parts side by side: 197 fixtures and runs, the one failure being
`limits-test` (the default JVM can't start in this Linux); `tools/limits-test.sh` on Java 17 passes (73 limits, 25 auto
checks). Java (javac with stubs, not Gradle; wake-word suites left out): 568 tests, 1 failure, `BypassTest` (stub
library, fails without this change too). The APK build is CI-only.

## Round 3 - Code Reviewer (gpt-6.3-astra)

F1 [blocker] Green CI is still missing for the reviewed commit - `docs/features/049-hi-memo-fast-last-chat/brief.md:36` requires green CI. The orchestrator reported HTTP 422 on dispatch of `.github/workflows/build.yml:8` because Actions was disabled. GitHub returned no dispatch, push or pull request runs for `49bbe19e`. [Run 50189969397](https://github.com/nlachica/buddy-android/actions/runs/50189969397) passed both jobs on `04870dd9`, before both rounds of fixes. -> Run Build on the branch with the reviewed fixes, restoring Actions under the repository’s intended permissions if needed. Confirm that both `helper-tests` and `apk` pass on that revision.

Reviewed `main...49bbe19e` and separated the released 048 changes at `origin/main` (`34d95e0c`). No other blocker or major finding remains. Checked all four usage updates, the delayed team kickoff, busy fallback, listener attachment and takeover, and the Bypass approval card. The revised helper handles legacy streams, rejected and partial loads, and live follow-ups. I also replayed consecutive requests in one chat and a stale retry marker. Each new request got one answer.

Local checks passed on Java 17 with 197 helper fixtures and runs, 73 limits checks, 25 Auto checks, 33 sync checks, 19 glasses plugin tests and 568 Java tests with Android stubs. The stub harness excludes two wake-word suites. The Android build remains unverified. On-phone routing, the real MCP relay call and before/after startup timings remain for the post-release checks in `plan.md:195-207`. `verify.md` has no measurements yet.

VERDICT: REVISE
