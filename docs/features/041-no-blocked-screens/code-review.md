# Code review: 041-no-blocked-screens
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)
F1 [blocker] A trailing slash skips the required phone-command card - `SettingsTool.java:2175,2222-2230` splits the path with `split("/")`, which drops trailing empty parts, then passes the original name to `shellAsk`. I verified that `chat/c1/shell_ask` and `chat/c1/shell_ask/` resolve to the same three parts but only the former passes `keepsCard` at line 2085. In Bypass the latter can persist “never” without approval (`:2070-2071`, `BuddyService.java:1250-1252`, `ChatHub.java:1909-1912`), including for another chat -> Reject trailing parts with `split("/", -1)` or construct the canonical name from the chat ID. Test the path through lookup and card selection, including trailing slashes.

F2 [major] Adding a computer can report success with nothing saved - `Computers.java:285-300` accepts a single colon inside brackets as part of the host. `SettingsTool.java:721-730,750` formats that host and parses it a second time as a host and port. With an empty FakePrefs store, `n@[mac:0]` passed validation, returned “Changed” and the key line, and left `Computers.all` empty. The second parse returned null and `Computers.java:68-82` swallowed the serialization error -> Reserve brackets for IPv6, reject invalid ports before asking, and save the validated destination without reparsing display text. Test the failed add and a valid IPv6 round trip.

F3 [major] A swipe that clicks a permission button hides the choice - `Tools.java:3139-3164` recognizes a short stroke as a tap but sends every ASK stroke to a card showing only “Swipe in Buddy” and the starting note. On the All apps row, Trust, Hard and Smart therefore produce identical cards even though the tap changes every app (`AppPermissionsActivity.java:177-180,227-230`). The user cannot see a background display -> Include the starting control's label with its note for strokes that can click, including sideways strokes within a row. Keep both endpoint checks and test that Trust and Hard on the same row produce distinct summaries.

F4 [major] Enabling and disabling command approvals look identical - `BackgroundActivity.java:384-385` and `ChatActivity.java:2666-2668` use the same “Ask before each command” label for the global default and the chat override. `Ui.java:628-644` keeps the state only in the painted switch, so `OwnScreens.java:141-160` sees the same label and no note for all four changes. A tap that disables approvals globally can look like enabling them for one chat. The same row can even reverse direction while the card waits -> Bind a dynamic note to these two switches with the scope, proposed state and consequence of turning it off. Test both scopes and reject a changed state after approval.

F5 [major] An ordinary tap approval can land on a newly protected control - `Tools.java:2590-2604` rejects a final NEVER hit, but if the initial hit was OPEN and an element was supplied, it accepts a final ASK hit without an own-screen card. With the switch on, the Settings scroll container (`SetupActivity.java:82-88`) can keep its identity and label while scrolling moves a protected switch (`:1553-1562`) under its centre during an ordinary review card. That switch then receives a tap authorized for something else -> Reject a final ASK hit when there was no matching own-screen approval. Test an unchanged container moving from an OPEN child to an ASK child.

F6 [minor] A computer saved with a leading space cannot be selected by name - `SettingsTool.java:2043,2122,718-721` trims the entire path but keeps spaces after `computer/`. In FakePrefs, `computer/ N-MBP` saved successfully, yet `Computers.find` (`Computers.java:91-95`) returned null even with the supplied name because it trims the lookup. This is recoverable by removing and re-adding the entry -> Trim or reject surrounding whitespace on the name before lookup, validation and storage. Test lookup after adding.

F7 [minor] App permissions still says agents can never tap settings - `AppPermissionsActivity.java:87` displays `perms_modes_intro` (`app/src/main/res/values/strings.xml:1844`) on the very screen now taking carded taps. This contradicts the new switch and GUIDE -> Use corrected copy here as well, following the fork string approach used in SetupActivity.

F8 [minor] The planned screen scan misses both chat sheets - `OwnScreensTest.java:266-274` checks the Linux chip and Chat options button but would still pass if the marks disappeared from `ChatActivity.java:2527,2614`. With the switch on, these sheets have separate windows and the chat root has no mark to inherit -> Assert the protected content in both `switchLinuxTools()` and `chatOptions()` as the test already does for `scheduleSheet()`.

The [Build workflow](https://github.com/nlachica/buddy-android/actions/runs/49914515594) passed for `bf9fea3`, including F-Droid reproducibility. The five focused JUnit suites reported 85 passing tests per flavor using the existing local harness. Its Android stub logged background HomeShortcuts errors. Device and Mac checks remain pending as planned.

VERDICT: REVISE

### Coder response (round 1)
- F1: fixed in 38abc67. The path is split with `split("/", -1)`; a test reads the chat names with trailing slashes through `find`.
- F2: fixed in cc91fa7. Brackets take IPv6 only, so `[mac:0]` is refused before the card, and the computer `check` read is the one saved. Tests: the failed add and an IPv6 round trip.
- F3: fixed in be9a6a8. The swipe card names the starting control and keeps its note; both end points are still checked. The test covers the two card texts and that `askSwipe` passes the label and note (the card itself needs a device).
- F4: fixed in f8f5557. Both switches carry a note with the scope, the new state and, for off, that commands run without a card. A switch flipped while the card waits changes the note, so the tap is refused.
- F5: fixed in dc23967. `mayLand` refuses a part that asks without an own-screen card, also when no card was shown (a slow reviewer look) and for a short swipe, which lands as a tap.
- F6: fixed in 08ea177. The name is trimmed before lookup, validation and saving.
- F7: fixed in 48f1516. New fork string `own_perms_modes_intro`.
- F8: fixed in aa2c638.

Local javac harness (no Gradle here): github 467 tests, fdroid 435, one failure in each:
`BypassTest.everyShortLabelOfATapReachesTheDecision` (the stub `android.jar` can't load `AccessibilityNodeInfo`; it also
fails in this harness's earlier baseline run). Resources through aapt and the APK builds are CI-only; nothing was pushed.

## Round 2 - Code Reviewer (gpt-6.3-astra)
F1 [major] Trust cards in a chat still omit the affected app - `ChatActivity.java:2269-2312` builds a second set of app permission buttons in the protected Approvals sheet. Each calls `Prefs.setAppSafety` for every chat, but only `AppPermissionsActivity.java:218-231` attaches the app label and package. With two apps listed, either Trust button produces the same “Tap ‘Trust’ in Buddy” card. A text tap picks the first match (`Tools.java:1695-1702`), and the user cannot see which app that is on a hidden display. This misses the accepted plan review round 3 F1 requirement -> Reuse `AppPermissionsActivity.naming` on the chat sheet's compact control with the label and package. Extend `OwnScreensTest.java:208-219` to cover both entry points and distinct apps.

F2 [minor] Counting colons accepts malformed destinations and rejects valid IPv6 - `Computers.java:285-305` treats two colons as sufficient for IPv6, then requires an alphanumeric first character. I ran the compiled parser and confirmed that both `n@[mac:22:0]` and `n@mac:22:0` become `n@mac:22:0`, while `n@[::1]:2222` is rejected. An approved typo can leave an unusable entry until corrected -> Validate colon-containing hosts as numeric IPv6 literals without DNS, keep the existing hostname checks for other hosts, and test these cases.

F3 [minor] The prompt can request two approvals for one change - `Helper.java:170-175` tells agents to call `confirm` for changes in the rest of a chat, omitting the protected Approvals line and sheet (`ChatActivity.java:261-262,2192-2195`). In an Ask chat with Buddy on Hard, changing the chat's approval mode as instructed can show a confirm card and then a second card for the same change because `OwnScreens.ask` discards the first approval -> Include the Approvals line and sheet in the switch-on exceptions and assert that wording in the prompt test.

The eight round 1 fixes are present. The five focused JUnit suites passed 91 tests per flavor in the existing local harness. Its Android stub still logged background HomeShortcuts errors. GitHub returned no push or PR workflow runs for `3c15bce`. Device and N-MBP checks remain pending.

VERDICT: REVISE

### Coder response (round 2)
- F1: fixed in 21ab1fe. The chat's Approvals sheet names its mode buttons with `AppPermissionsActivity.naming`, label and
  package. The test covers both entry points and that two apps give different cards.
- F2: fixed in 2b6492c. A host with a colon has to be an IPv6 address, read by `java.net.URI`, so nothing is looked up.
  `n@mac:22:0` and `n@[mac:22:0]` are refused; `n@[::1]:2222` and `n@::1` are taken.
- F3: fixed in 5602dd0. The prompt lists the Approvals line and sheet among the parts that ask, and the test asserts it.

Local javac harness: github 467 tests, fdroid 435, one failure in each, the known
`BypassTest.everyShortLabelOfATapReachesTheDecision` (stub `android.jar`). APK builds and resources are CI-only.

## Round 3 - Code Reviewer (gpt-6.3-astra)

No blocker or major finding remains. I verified that both Approvals entry points name the affected app on Trust cards, the computer parser validates IPv6 literals, and the prompt lists the chat's Approvals line and sheet among actions that ask automatically.

The [Build workflow](https://github.com/nlachica/buddy-android/actions/runs/49920333619) passed for `07c5de8`, including helper tests, both APK builds and the F-Droid reproducibility check. I reran the five focused JUnit suites in the local harness. All 91 tests passed per flavor. The Android stub still logged background HomeShortcuts errors. The on-device approval flows and N-MBP connection remain for post-release verification.

VERDICT: APPROVE
