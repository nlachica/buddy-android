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

## Round 2 - Plan Reviewer (gpt-6.3-astra)
F1 [major] Text-targeted taps still stop before the card - `do_steps` advertises taps by visible text (`Tools.java:155-161`), but `target` calls `findText`, which skips Buddy's entire package (`:1661,1728-1729`). A visible “Add a computer” therefore gets “nothing on screen says” instead of a card. The same exclusion breaks routine replay (`:2121-2125,2182,2211`) and makes `wait_for` report Buddy text gone while it is visible (`:1638,1695-1699`). Neither audit covers these filters -> Include eligible Buddy app windows in these lookups, skipping overlays and forbidden subtrees. Test an approved and denied text tap, replay and a wait on the same screen. Record the exclusions that remain, including background-only limits on `press` (`:3085-3088`).
F2 [major] An element card can describe a different control from the one pressed - `plan.md:92-110` binds the note and refresh to the selected element and only checks hit identity for coordinates and swipes. A scroll container is itself selectable (`Tools.java:1461-1467`). Its centre can land on a child such as Save. `guard` prefers the element (`:2670`), `coveredBy` only checks other windows (`:1547-1553`), and `otherButtonNote` even ignores descendants (`:1557-1563`). The container can stay unchanged while a different control or saved-key destination sits under its centre -> Bind the card and note to the actual actionable control at the hit point. Re-hit-test the refreshed element's centre before dispatch and refuse a different control or note. Test a container over Save and a changed child with an unchanged container.
F3 [major] The new prompt drops confirmation for settings that have no automatic card - `plan.md:167-168` exempts every Buddy tap, but line 40 leaves unmarked views OPEN with the switch on. For example, the unlocked-only assistant switch writes directly at `SetupActivity.java:1264-1265`, even though `SettingsTool.java:2003` keeps its card in Bypass. The ordinary Settings switch rule only matches settings/security packages (`Guard.java:518,526-529`). Even in Hard mode, Buddy's switch is outside that rule -> Limit the advance-confirm exception to actions guaranteed to ask for themselves. Preserve the existing instruction for consequential OPEN taps and test both cases.
F4 [major] Repairing a cached public key can silently replace the identity of every computer - `plan.md:142-143` calls for regeneration on a malformed cached line. All computers share one private key (`Computers.java:17-23,103-125`). Generating a new pair overwrites that file, even if the old private key is usable. Simply opening the add sheet or requesting the public key from the paired page can trigger this (`OtherDevicesActivity.java:204-214`, `WebDevices.java:432-437`) -> Preserve an existing private key. Recover its public half safely or return a fixed error without writing. Test a bad cache with a pre-existing key and assert its bytes stay unchanged. Include the real trailing `[exit 0]` from `Linux.java:225` in the successful generation fixture.
F5 [major] Card redraws still invalidate actions inside a chat - With the switch off, even an ordinary chat tap must work after approval (`plan.md:39,112-118`). Showing and answering a card calls `hub.changed()` (`Bubble.java:3024,3304`). `ChatActivity.java:1162-1168,3962-3964` then unconditionally rebuilds the scheduled-message Cancel and interrupted-chat buttons (`:3847-3870,3872-3893`). Their nodes disappear on every attempt, even with no user edit -> Keep those rows stable when their underlying items are unchanged, or resolve by chat, item and action after approval. Keep the inline card live. Check Cancel with an unchanged reminder, a removed reminder and denial.
F6 [minor] Long presses are labelled as taps - `plan.md:83` uses the tap card for both actions. On a chat row a tap opens the chat and a long press opens its management menu (`MainActivity.java:475-485`). This is reachable on every long press with the switch off and can surprise the user, though the menu is easy to dismiss -> Pass the gesture kind into the card text and check the two summaries separately.

VERDICT: REVISE


### Planner response (round 2)

F1: accepted - the four lookups by text or id now see Buddy's windows, without overlays and `forbid` parts. The chat's own
message list and working line are left out too, because they repeat the agent's words and would satisfy `wait_for` at once.
Nodes can't be built in the JVM tests, so the lookups get a source check, and the approved, denied, replay and wait cases
are device check 8. The audit has the exclusions that remain, background `press` included (Design 1, `decisions.md`).

F2: accepted - the card, its note and the re-check are all about the control under the finger (`OwnScreens.control`), also
for element taps. After the card the element's new centre is hit-tested again, and another control there refuses the tap.
Both cases you name are tested through the pure rule (Design 2 and 3).

F3: accepted - the exception covers `buddy_settings` and the parts that always show their own card. With the switch on,
changes on the main Settings screen, in the Chats list and in a chat keep `confirm`. The paragraph is a pure function, and
both switch positions are tested (Design 7).

F4: accepted - an existing private key is never overwritten. The public line is read from the private key each time, so the
cached copy that could go bad is gone, and so is the `===PUB===` parsing. I checked the derivation against `ssh-keygen`. An
unreadable key gives a fixed error. The tests compare the file's bytes and use the real `[exit 0]` ending (Design 5).

F5: accepted - the scheduled-message and interrupted rows redraw only when what they show changes, the way the inline card
already works. `renderAutoWait` had the same fault and gets the same fix. The scheduled-message key is unit-tested; the
Cancel tap itself is device check 9 (Design 3).

F6: accepted - a long press gets its own card text, "Press and hold “…” in Buddy", and the test compares the two (Design 2).

## Round 3 - Plan Reviewer (gpt-6.3-astra)
F1 [major] One app and every app get the same Trust card - The label-only card in `plan.md:84-93,103-107` says “Tap ‘Trust’ in Buddy” for both controls. `Ui.java:663-679` gives each clickable segment just the mode name. `AppPermissionsActivity.java:177-180` applies it to every app, while `:218-221` changes one. A text tap picks the first exact match (`Tools.java:1662-1676`), so the global change can be approved under the impression it affects one app. The user cannot see the row on a background display -> Use the planned card note to identify “All apps” or the specific app and package. Recheck it after approval and test that these two Trust actions produce distinct cards.
F2 [major] Check and add can replace a computer without identifying it on the card - The settings route names the old and new destinations (`plan.md:150-153`), but the tap route checks only the button and its label. `OtherDevicesActivity.java:222-245` reads the form after approval and `Computers.java:75-79` silently replaces a matching name. Even subsequent command cards show just that name (`Tools.java:1954`). An unchanged “Check and add” button therefore authorizes a different host if the form changes, and gives no warning of replacement even with an unchanged form -> Reuse the card note on Check and add to show the name, user, host, port and any existing destination. Compare that snapshot before dispatch and test that a changed destination prevents the SSH check and write.

VERDICT: REVISE
