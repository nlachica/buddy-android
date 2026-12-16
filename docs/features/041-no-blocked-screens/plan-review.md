# Plan review: 041-no-blocked-screens
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.3-astra)
F1 [blocker] Showing the card invalidates Scheduled element taps - `Bubble.java:3024,3304` calls `hub.changed()` on show and answer. `ChatHub.java:3140` notifies `SchedulesActivity.java:55,66-80`, which removes and rebuilds every row. The old Run or Pause node then fails [refresh()](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo#refresh()) at `Tools.java:2555-2559` even when the user changed nothing. The Chats list does the same at `MainActivity.java:162-164,199-202`. Opening the panel alone (plan.md:93-97) won't fix this -> Preserve the target across card-only redraws or re-resolve it by stable row and action identity. Test an approved Scheduled element tap with two identically labelled rows, a changed target, and denial. Check that the Chats list tap actually executes.
F2 [major] The screen scan will pass with uncovered controls - With the switch on, `SignInActivity.java:54,262-267` leaves the main sign-in controls OPEN. Only the sheets at 394, 645 and 692 are protected. Separate dialogs also lack their parent screen's marker, e.g. Restore at `BackupActivity.java:68-69` and Sign out at `GitHubActivity.java:112-114` use the unprotected overload in `Ui.java:1909-1910,1936`. Trust can skip these taps entirely (`Tools.java:2675`) -> Mark the sign-in root and the listed screens' relevant dialog roots. Assert those specific sites, including the computer sheet and individual chat controls, instead of finding any protect call in each file (plan.md:180).
F3 [major] A paired browser can authorize its own computer addition - `docs/GUIDE.md:112` and `WebDevices.java:124-126,195` reserve this for the phone. Neither `keepsCard` at `SettingsTool.java:1988` nor the money check at `Tools.java:2751-2754` hides a normal computer card from `WebDevices.answer` (969-978). Also, adding all of `computer/` to `keepsCard` changes existing Bypass removals contrary to brief.md:28 -> Use `WebDevices.askOnPhone` for adds and replacements through settings and the corresponding UI action, keep removal's existing policy, and test both routes.
F4 [major] A swipe can still click a protected control - `Tools.java:2989-3009` sends every scroll and every swipe longer than touch slop to the proposed slider-only check. A horizontal movement entirely inside a clickable row like `BackgroundActivity.java:384-385` can still toggle it. Android's [View](https://github.com/aosp-mirror/platform_frameworks_base/blob/master/core/java/android/view/View.java#L17180-L17190) checks the button bounds and [ScrollView](https://github.com/aosp-mirror/platform_frameworks_base/blob/master/core/java/android/widget/ScrollView.java#L635-L640) intercepts vertical movement. This also bypasses the planned rule-run refusal. Both stroke paths dispatch stale coordinates after asking -> Card raw gestures on ASK surfaces and recheck the target before dispatch. If free scrolling is desired, use a genuine scroll action. Test a non-slider row, denial and a changed screen. Revise the choice at plan.md:219-222 accordingly.
F5 [major] The refusal audit omits enforced restrictions - Neither table accounts for the file export boundary for share/save (`PhoneTools.java:235-264`), moving a running chat's folder (`SettingsTool.java:749-751,779-781`), or the browser's URL scheme restriction (`BrowserTools.java:165`). The rule-run row also misses the tools in `PhoneTools.java:49-51,133-135` -> Complete the audit against the actual dispatch and helper checks, grouping equivalent cases and recording why each stays or changes. Preserve file isolation.
F6 [major] A failed type can be followed by Save - Plan.md:68,91 assumes `NOT_DONE` stops batches. `Tools.step` uses a separate test at `Tools.java:1887-1900` that misses “Not typed”. After the field disappears, a routine or do_steps could submit the previous value -> Handle that prefix in the shared step stop check and test that the following step never runs.
F7 [major] Changing a server address can send a saved key without disclosing that consequence - The rationale at decisions.md:72 covers the settings tool only. The newly reachable editors reuse the saved key at the edited address on discovery, Check or Save (`McpServersActivity.java:181-201`, `ServiceEditor.java:127-151,184-197`). A generic “Tap Save in Buddy” gives no warning -> For these actions, bind the approval to the destination and disclose reuse of the saved credential without showing it. Test that denial or a changed destination sends nothing.
F8 [major] An earlier confirm can survive the action it authorized - `linux/system-prompt.md:25` requires confirm before changing settings. Plan.md:55-60 then asks again, leaving the first approval available for a different risky tap in the same session for five minutes (`Guard.java:85,389-397,463-469`, `Tools.java:2768`), even after denial -> Exempt actions that always show their own card from the advance confirm instruction. Discard any pending approval for this caller when requiring a fresh card and test that no credit remains after either answer.
F9 [major] Key generation can report success without a public key - `Computers.java:111-126` accepts any suffix after the separator when the output contains “PRIVATE KEY”. Failure reading the public file or a timeout after the separator can cache and return an error as the authorized_keys line (`Linux.java:196,225`). Plan.md:116-117 only filters exceptions -> Validate a single public key line before persisting or returning it, use a fixed failure message without raw output, and test missing, malformed and mixed output with no computer saved.
F10 [minor] The shell instructions still contradict the plan - The edit list at plan.md:138-143 misses `docs/GUIDE.md:162` (“or Buddy itself are refused”), the exception to the ask switch in `Tools.java:400-407`, and `SettingsTool.java:2333` (“shell_ask (read-only)”) -> Update all three and include the old phrases in the text check.

VERDICT: REVISE

### Planner response (round 1)

F1: accepted - Scheduled now redraws only when what it shows has changed, so a card alone leaves its rows in place and a
real change still refuses the tap. The Chats list does change when a card waits, so it holds its redraw until the tap has
ended. Coordinate taps must hit the same node as before the card, which covers two rows with the same label (Design 3).
The key and the re-check rule are unit-tested. Whether the taps really execute needs a device: checks 4 and 6 in the plan.

F2: accepted - the sign-in root gets its mark. Instead of marking each dialog, `Ui.bottomSheet` takes over the mark of its
screen, which also covers the rule editor's and connection screen's sheets. The folder sheets behind Chat options were
open too, and get marks. The source scan now names each site (Design 1, test plan).

F3: accepted - adding or replacing through `buddy_settings` uses `askOnPhone`. On the tap side every own-screen card does,
because a tap can't tell that it is the one adding a computer. `computer/` is out of `keepsCard`, so removing keeps today's
rule. The test for the tap route is a source check; the settings route is tested through `phoneOnly` (Design 2 and 5).

F4: accepted - every swipe on a carded part asks and is re-checked before it runs. `scroll` uses Android's scroll action,
which touches nothing, so it needs no card; sliders are excluded. That settles the question to Nicholas, so it is gone from
the plan (Design 2 and 3).

F5: accepted - the missing refusals are in an addition to the audit in `decisions.md`, with the rule-run row spelled out.
File isolation stays as it is.

F6: accepted - the step's stop check also uses `NOT_DONE`. It becomes a pure function, and the test checks that "Not typed"
stops the batch (Design 2, step 3).

F7: accepted - Check and Save carry a line for the card naming the new address when a saved key would go there. The
re-check compares that line, so a changed address stops the tap. The key is never in it (Design 2, step 4).

F8: accepted - an own-screen card and the always-carded phone commands first drop the caller's pending approval. The prompt
no longer asks for `confirm` before `buddy_settings` or taps in Buddy's own screens (Design 2, 6 and 7).

F9: accepted - `Computers.parseKey` checks both halves before anything is stored, and every failure gives the same fixed
text. A bad public key stored earlier is made again (Design 5).

F10: accepted - all three texts are in the edit list and in the text check (Design 7, test plan).
