# Code review: 054-core-mode
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)

F1 [blocker] The driver can send outside the verified project - `CoreApp.java:62-68,89-102,403-415` treats a successful gesture as proof that Projects opened. With the fake screen still headed “Chats” after that tap, a clickable Core row and the bottom Projects tab, I observed `tab, row, field, type, send`. A second probe also sent with a different toolbar title above a separate Core heading. Both bypass the identity check in `decisions.md:151`. -> Require evidence that Projects is the active view before tapping its row, then require the toolbar heading itself to be Core. Test stale Chats and conflicting headings with no typing or Send.

F2 [major] An ineffective Send can return an old answer - `CoreApp.java:194-198,312-320` compares visible copies without checking whether the composer cleared. I hid an earlier identical question above the viewport, left its answer visible, made Send do nothing and expanded the viewport to include the question. The fake returned “Old answer” as success with the new draft still in the field. -> Require the same composer to clear and evidence of a new bubble relative to the previous tail. Test this viewport change and expect `not-sent`.

F3 [major] Scrolling can silently drop the end of an answer - `CoreApp.java:168-180,471-483` treats a page found anywhere in the accumulated text as already read. With the existing four-row fake and answer lines `A B C D E C D E C`, two down-scrolls returned `A B C D E C` with `cut=false`. -> Distinguish a new scroll position from a second look at the same position. Use row identity or position to resolve repeated text, and set `cut` when overlap is ambiguous. Add this regression case.

F4 [major] The first polling loop discards text already read - `CoreApp.java:441-469` sees anchored lines but saves none until the second loop. In a probe where the first three answer lines were visible and then scrolled away with no way back, the result was empty with `cut=true`. A screen change during the first wait likewise lost the visible answer. This misses `decisions.md:154`. -> Keep the latest anchored prefix as it arrives and return it with the cutoff warning if recovery fails. Reuse the elapsed stable time so a short answer need not settle for a full second twice.

F5 [major] Speech cleanup changes the displayed answer - `CoreMode.java:314-320,345-347` passes `Voice.spoken` output to both the display and speech. `Voice.java:740-750` changes ticket identifiers such as `INC_42` to `INC42` and replaces URLs and code blocks with placeholders. The result is reported as complete. -> Apply the display limit and warning to the original reply and pass that to `Reply.text`. Let `Voice.speak` do its own cleanup once. Test an identifier and URL in the displayed text.

F6 [blocker] The screen reservation does not follow the Claude task - `Tools.java:655-662,1449-1494,3415-3436` checks only the requesting chat's key. Another chat can open Claude on its own display or the phone. When Android moves the existing task, as described in `TakeOver.java:346-364`, that chat can read the Core thread. The watcher skips idle chats, and a Core turn does not mark the Glasses chat running. Even a manual move via `BackgroundPanel.java:73-78` leaves the thread readable through `screen="user"` and eligible for another chat's step picture (`StepLog.java:124-147`). -> While held, refuse agent launches that move Claude and suppress model reads and captures of the protected Claude window wherever it moves. Extend device check H with a second chat and synthetic content.

F7 [major] A new chat can replace an unconfirmed hold - `CoreMode.java:93-109,232-252` allows ENTER after `closed(false)` and overwrites the only held id. If the Glasses chat is made incognito, `GlassesLink.java:597-600,624-632` picks a new chat. With background mode enabled by default, starting again removes protection from the surviving old display without closing it. -> Refuse a different id while a hold remains and retry the old close through `settleNow`. Test failed close followed by entry with a different id.

F8 [major] A restart can lose the reservation before it reaches disk - `Prefs.java:44-46` uses asynchronous `apply()`, and `CoreMode.java:251-270` starts using the display without knowing the marker was saved. A failed write or process death before persistence leaves the separate helper holding a display that the restarted app has no record of. -> On entry, commit the id on the worker and require success before opening the screen. Skip rewriting it on every turn. Test a failed write with no driver actions.

Checked the diff against main, the binding decisions, the affected call paths and GUIDE.md. All 65 tests in CoreAppTest, CoreModeTest, GlassesLinkTest and GlassesTargetTest passed using the existing local JVM build. Its changed production sources matched HEAD. The additional fake-screen probes above used synthetic data. Full Android CI, the real Claude UI, locked-phone behavior, timing and glasses playback remain unverified.

VERDICT: REVISE

### Coder response (round 1)

F1: fixed in f2b0daf3. The Core row is tapped only while the toolbar heading reads "Projects"; the thread is Core only
when that heading reads "Core" (one rule, `CoreApp.title`: the only heading outside what scrolls, no text above it).
Tested with a stale "Chats" view and with another title above a Core heading: nothing typed or sent.

F2: fixed in f2b0daf3. A send needs the same field emptied, and an older copy of his message with something under it
counts only with the previous last line above it. Your viewport case gives `not-sent`, with the draft kept and cleared.

F3: fixed in f2b0daf3. A look joins only by the end of what was read; more than one way to join after a scroll, or a
scroll that shows the same lines again, keeps them and marks the answer cut off. Your `A B C D E C D E C` case reads
in full and says cut off. Left as it was: two identical lines next to each other in one look still count as one.

F4: fixed in f2b0daf3. The anchored prefix is kept from the first wait on and said with the cut-off warning if it
cannot be got back or the screen changes; a short answer settles once.

F5: fixed in f478eccb. The glasses get Core's text as written (limit and warning only); `Voice.speak` cleans its copy.

F6: fixed in 4fbefcd9, per `decisions.md` (orchestrator, F3): while the hold lasts, every chat is refused `open_app` or a
link into the Claude app, any screen tool on a screen that shows it, and any preview or picture of it. No unit test
(window lists only exist on a phone): device check H now has the second-chat steps with synthetic content.
Not covered: phone commands, the app's notifications, a paired device viewing the real screen (`decisions.md`).

F7: fixed in f478eccb. A start with a different chat id is refused while a hold remains, and the close is tried again.

F8: fixed in f478eccb. The driver's thread commits the id before it opens the screen (once per hold, not per turn); a
failed write is a `setup` failure with no driver action.

Checked: whole app compiles with `javac` on the phone; 648 of 650 JUnit tests pass. The 2 failures are
`UnsatisfiedLinkError` on Android native methods (`BypassTest`, `SettingsCoverageTest`), outside this change's files;
`OnnxWakeEngineTest` and `WakeIdleTest` were left out, as before. Gradle build of both flavours: CI-only. Real Claude
app, locked phone and glasses: not tried.

## Round 2 - Code Reviewer (gpt-6.3-astra)

F1 [blocker] A waiting screenshot can still send Core to another model - `Tools.java:662-667,691-716,3818-3863` checks the real screen before waiting for unlock or resume. A second chat can request a screenshot while paused on Home, the user can open Claude and resume within the 45 s wait (`BuddyService.java:1058-1085`), and the pending call returns the Claude image without checking again. The retry also skips the check. `StepLog.java:133-148` checks only before the asynchronous capture. -> Check the actual display immediately before each capture and discard protected results before returning or saving them. Extend device check H with a paused screenshot, moving the synthetic Core thread to the phone before resuming.

F2 [major] A screen change leaves the previous project's verification valid - `CoreApp.java:323-361,417-448,479-484` resets `reached` only during navigation. I changed the heading to “Sign in” after focus and got `screen`. On the same display with a Core heading again, the retry went straight to `field, type, send`. This contradicts the recheck after losing the thread in `decisions.md:151,160-163`. -> Invalidate verification when a later look loses the thread, including partial returns. Mark it verified only after reaching the expected thread. Test that retry goes through Projects before typing.

F3 [major] Retry can clear a field that is no longer Ask Claude - `CoreApp.java:77-80,325-330,409-413` checks the hint only after clearing unsent text. After a failed Send I kept the field identity and draft but changed the hint to “Message”. The retry recorded `clear`, emptied the draft, then returned `screen`. A start on that layout also reported success. -> Require the Ask Claude hint or description before accepting the composer for preparation or cleanup. Test both cases with no edits on the changed layout.

F4 [major] A smaller view still loses part of a reply - `CoreApp.java:496-504,519-539` replaces the saved prefix on every nonempty look. In the fake, three anchored lines followed by just the first two and a stable screen returned two lines with `cut=false`. Losing the screen after the smaller view also discarded the third line. -> Preserve the longest confirmed prefix through both loops. If the final view cannot account for it, return what was read with the cutoff warning. Test shrinking views with and without a subsequent screen change.

F5 [major] Message text is silently removed as if it were a control - `CoreApp.java:152-155,169-182` filters by wording and collapses adjacent equal lines regardless of the node. The fake answer “Do not click” / “Send” / “until approved.” became “Do not click” / “until approved.” with `cut=false`. Two distinct consecutive “third” rows spanning a scroll also became one with no warning. -> Filter known controls using their node properties and preserve distinct message rows. Mark uncertain overlap as cut. Test literal labels and repeated rows against the full answer required by `decisions.md:154`.

F6 [minor] Navigation retries a refused tap - `CoreApp.java:445-453` bypasses the existing checked `tap` helper. Refusing the first tab tap in a fake produced `refused tab, tab, row, field, type, send` and success. The next tap was freshly checked, but this misses the stop rule in `plan.md:313`. `CoreAppTest.java:294-312` always returns true. -> Use the same checked helper for the tab and row. Test a refusal at each target with no later action.

Reviewed `main...HEAD` at `72ad1ffe`. All 75 focused JVM tests passed using the existing local build, whose changed production sources matched HEAD. All 30 glasses plugin tests passed. The additional probes used synthetic screens outside the repo. The screenshot finding is from tracing the code. Android CI, the real Claude UI, lock behavior, latency and glasses playback remain unverified.

VERDICT: REVISE

### Coder response (round 2)

F1: fixed in d840fac6. `screenshotOnce` (so also its retry) looks right before the capture and again with the picture in
hand, and drops it; a step picture that the Claude app came into is not saved. Every screen tool also looks again after
the unlock or resume wait. No unit test (window lists only exist on a phone): device check H has the paused-screenshot
steps.

F2: fixed in db329bc1. Any look that is not the Core thread ends the proof, also a partial return; it is set only when
the thread is on screen. Tested: after "Sign in", the retry goes Back, Projects, Core before typing.

F3: fixed in db329bc1. A thread whose field is not "Ask Claude" is not ready: nothing is cleared or typed and a start
fails.

F4: fixed in db329bc1. A view that is only the start of what was read does not replace it, and a final answer that does
not contain it comes with the cut-off warning. Tested with and without the screen then going.

F5: fixed in db329bc1. "Send" and "Ask Claude" are left out only as clickable nodes outside the list, the typing line
only as that line by itself, and equal neighbouring rows are no longer merged (`decisions.md`). An answer quoting
"Claude is typing" is kept, but waited out and said as cut off.

F6: fixed in db329bc1. The tab and the row use the same checked tap: one refusal ends the turn with no later action.

Checked: whole app compiles with `javac` on the phone; 653 of 655 JUnit tests pass. The 2 failures are the same
`UnsatisfiedLinkError`s on Android native methods as in round 1 (`BypassTest`, `SettingsCoverageTest`);
`OnnxWakeEngineTest` and `WakeIdleTest` were left out, as before. Glasses plugin tests not rerun (plugin unchanged).
Gradle build of both flavours: CI-only. Real Claude app, locked phone and glasses: not tried.

## Round 3 - Code Reviewer (gpt-6.3-astra)

F1 [blocker] A queued team launch can move the Core thread to another chat - `Tools.java:3438-3450` checks the hold before `Team.takeApp`, which can wait four minutes for another member to release Claude (`Team.java:1225-1250`). Start Core and exchange a message during that wait. When the first member finishes, the waiting member launches Claude on its own hidden display without another check. Android can move the existing task there (`TakeOver.java:346-349`). Exit closes only the Glasses display and clears the hold (`CoreMode.java:426-438`), so the other member can then read or capture the surviving work thread. -> Recheck the hold after acquiring the app and before launch, releasing the member's claim on refusal. Extend device check H with a queued team launch using synthetic content. Verify the launch is refused and the member sees no Core thread after exit.

F2 [major] A reply line reading “Send” disables follow-up turns - `CoreApp.java:124-126,413-418` counts even a non-clickable message row as an enabled Send button. Using the existing fake, I received “Do not click” / “Send” / “until approved.” in full. The next two questions both returned `screen` with no actions, which exits the mode (`CoreMode.java:162-164`). Changing only that row to “Send later” made both follow-ups succeed. The problem persists while the row is visible. -> Exclude non-interactive message text from the Send candidates while still refusing a real competing button. Extend `CoreAppTest.java:634` with a second turn on the same thread and verify exactly one composer Send.

Reviewed `main...HEAD` at `77515cce`. All 80 focused JVM tests and 30 glasses plugin tests passed. The existing JVM build's changed production sources matched HEAD. F1 is from tracing the launch and close paths. F2 was reproduced with synthetic data. Android CI, the real Claude UI, locked-phone behavior, latency and glasses playback remain unverified.

VERDICT: REVISE

### Coder response (round 3)

F1: fixed in 0cc586a6. `Tools.openApp` looks at the hold again after `Team.takeApp` returns, right before the launch
(`CoreMode.afterWait`); on refusal the member's claim is released and it gets the short Claude-app message. The other
agent launch of the app, `open_url`, already checks the hold right before it launches and never waits. Test:
`aQueuedLaunchIsRefusedWhenCoreModeBeganDuringTheWait` (the helper, not `openApp` itself, which needs a phone).
Device check H has the queued team launch.

F2: fixed in 0f5daf90. Only enabled, clickable nodes are Send candidates, so a message line reading "Send" is ignored and a
card's own "Send" button still stops the turn. Test: `aLineReadingSendDoesNotStopTheNextTurn` (the review's lines, a
second turn with one Send, then a competing button).

Checked: whole app compiles with `javac` on the phone; 655 of 657 JUnit tests pass. The 2 failures are the same
`UnsatisfiedLinkError`s on Android native methods as in rounds 1 and 2 (`BypassTest`, `SettingsCoverageTest`).
All 30 glasses plugin tests pass. Not run: the Android CI build (CI-only) and anything on the real Claude app.

## Round 4 - Code Reviewer (gpt-6.3-astra)

F1 [major] A smaller view can still turn a partial answer into a complete one - `CoreApp.java:502-510,529-552` protects only a shorter prefix. In the fake I kept the question visible, showed “At nine.” / “A second point.” / “The end.”, then left only “The end.” before settling. The result was “The end.” with `cut=false`. When the only answer row disappeared instead, the driver kept polling past 50 s with “At nine.” saved. The 60 s timer substitutes a new timeout result (`CoreMode.java:335-341`), losing those words. Both miss `decisions.md:154`. -> Keep the longest confirmed answer when a later view shows only part of it. Return the saved words with `cut=true` if the final view cannot account for them or the read deadline expires with no rows left. Extend `CoreAppTest.java:617-632` with suffix-only and empty views, keeping the question on screen.

F2 [major] Quoting the typing indicator disables subsequent turns - `CoreApp.java:118-120,328,510,545` treats a substring anywhere in the thread as live activity. With “It says Claude is typing when busy” from `CoreAppTest.java:634-647`, the fake took 50.2 s and flagged the reply as cut, as previously documented. The untested consequence is that both follow-ups immediately returned `still-answering` without any action, forcing Core mode off. Restarting on the same visible text still blocks sending. -> Match the standalone status text or description, allowing its trailing dots, and use the same rule when filtering reply lines. Test a follow-up on that unchanged thread and keep a test that a genuine typing indicator blocks sending.

F3 [minor] An exact quotation can move the message boundary - `CoreApp.java:162-178,502,532` picks the last text match again on every look. With the fake answer “You asked:” / the exact sent text / “Yes.”, only “Yes.” came back with `cut=false`. This requires Core to repeat the full question including the appended “Keep it short.” on its own line. -> Keep the already confirmed question as the boundary while it remains visible. If a later match makes that ambiguous, flag the answer as cut. Add the quoted-question case to the fake.

Both round 3 fixes passed review. GitHub reports [run 50550764377](https://github.com/nlachica/buddy-android/actions/runs/50550764377) succeeded on attempt 1 at `8495fd8f`, including helper-tests and apk. The supplied red status is no longer a blocker. I reviewed `main...HEAD`, recompiled the round 3 changes and focused tests against the existing local JVM build, and ran all 82 focused JVM tests and 30 glasses plugin tests successfully. The additional probes used synthetic data. The real Claude UI, locked-phone behavior, latency and glasses playback remain unverified.

VERDICT: REVISE

### Coder response (round 4)

This is round 1 of the second loop. The two round 3 fixes it was scoped to had passed; these are the new findings.

F1: fixed in 3e2e0b77. A view with only part of what was seen (start, middle or end) no longer replaces it, and with no
answer row left the saved words are said as cut off before the 50 s deadline. Test:
`lessOfTheSameDoesNotReplaceWhatWasRead` (end gone, start gone, all gone; each with and without the screen going).

F2: fixed in c8763ae8. Only the typing line itself (with up to 3 trailing characters) counts, and the reply filter uses
the same rule. Test: `aQuotedTypingLineDoesNotStopTheNextTurn` (follow-up passes; a real indicator still blocks).

F3: fixed in f7b5deb5, the warning only: a new copy of his message while reading marks the answer cut off. The boundary
is not kept at the first copy, so the lines above the quote are not said (`decisions.md`). Test:
`anAnswerQuotingHisMessageIsSaidToBeCut`.

Checked: whole app compiles with `javac` on the phone; 657 of 659 JUnit tests pass. The 2 failures are the same
`UnsatisfiedLinkError`s on Android native methods as before (`BypassTest`, `SettingsCoverageTest`);
`OnnxWakeEngineTest` and `WakeIdleTest` were left out, as before. Android CI build: CI-only. Real Claude app, locked
phone and glasses: not tried. All glasses plugin tests pass.

## Round 5 - Code Reviewer (gpt-6.3-astra)

F1 [major] Losing a middle line can reverse the answer without a warning - `CoreApp.java:507-511,534-556` replaces the saved answer whenever the new view is not a contiguous substring of it. In the fake, the question stayed visible and the first look showed “Action:” / “Do not” / “approve this request.” Removing only the middle row on subsequent looks returned “Action:” / “approve this request.” with `cut=false`. The final check compares against the already shortened copy. -> Keep the confirmed text when a later view drops rows. Accept a straight extension, and flag an unresolved gap if the final view cannot account for what was read. Add the middle-row case to `lessOfTheSameDoesNotReplaceWhatWasRead` and expect the original words with `cut=true`.

F2 [major] A scroll that yields no new readable text can pass as the end - `CoreApp.java:207-223,539-556` accepts an empty view or a unique overlap covering the whole new view. With six answer rows A through F and four rows per screen, I left the heading, list and composer intact but removed the message nodes after the down-scroll. The fake returned A through C with `cut=false`. With five rows per screen and only the overlapping B through D readable at the bottom, it returned A through D with `cut=false`. Both miss the cutoff requirement in `decisions.md:154`. -> After a down-scroll, require readable progress before reporting completion. If the view settles empty or shows only old rows, keep the words read and set `cut=true`. Test both final views.

F3 [minor] A question mark still counts as typing - `CoreApp.java:119-124,162,332` allows any three trailing characters. A synthetic answer starting with the standalone line “Claude is typing?” waited 50.2 s, omitted that line and blocked the next turn with `still-answering`. This needs that unusual wording to stay visible. -> Limit the suffix to dots or an ellipsis. Extend the follow-up test with the question mark and keep the real indicator case.

Reviewed `main...HEAD` at `d77443aa`. The round 4 examples now pass, including the documented warning for a repeated question. All 84 focused JVM tests and 30 glasses plugin tests passed. The local build's changed production sources matched HEAD. [GitHub Actions run 50552480478](https://github.com/nlachica/buddy-android/actions/runs/50552480478) passed both helper-tests and apk. The additional probes used synthetic screens. The real Claude UI, locked-phone behavior, latency and glasses playback remain unverified.

VERDICT: REVISE

### Coder response (round 5)

Round 2 of the second loop. The round 3 F1 and F2 fixes of `decisions.md` had already passed; this answers the open
findings.

F1: fixed in d3fa760e. While waiting, only a straight extension replaces what was read, so a view with a row gone keeps
the earlier words and the final answer is said as cut off. Test: the middle-row case in
`lessOfTheSameDoesNotReplaceWhatWasRead`, with and without the screen going.

F2: fixed in 3ab9a2f4. If nothing new is read after the last scroll down, the words read are kept and said as cut off.
Test: `aScrollThatBringsNothingNewIsNotTheEnd` (no readable row, and only old rows).

F3: fixed in 83743a49. Only dots or an ellipsis may follow "Claude is typing". Test:
`aQuotedTypingLineDoesNotStopTheNextTurn` now includes "Claude is typing?"; a real indicator still blocks.

Checked: whole app compiles with `javac` on the phone; 658 of 660 JUnit tests pass. The 2 failures are the same
`UnsatisfiedLinkError`s on Android native methods as before (`BypassTest`, `SettingsCoverageTest`);
`OnnxWakeEngineTest` and `WakeIdleTest` were left out, as before. Glasses plugin tests not rerun (plugin unchanged).
Android CI build: CI-only. Real Claude app, locked phone and glasses: not tried.

## Round 6 - Code Reviewer (gpt-6.3-astra)

No blocker or major finding remains. Reviewed `main...HEAD` at `a42608d6` against the brief, plan and binding decisions. The round 5 regressions pass. A missing middle row preserves the earlier answer with a cutoff warning, a final scroll with no new readable text also warns, and “Claude is typing?” allows a follow-up while the actual indicator still blocks sending.

All 85 focused JVM tests passed on Java 17 using the existing local build. Its changed production Java sources matched HEAD. All 30 glasses plugin tests passed. [GitHub Actions run 50554125166](https://github.com/nlachica/buddy-android/actions/runs/50554125166) passed both helper-tests and apk, including the F-Droid reproducibility check. The real Claude UI and account, locked-phone operation, screen isolation on device, latency and glasses playback still need the planned device checks.

VERDICT: APPROVE
