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
