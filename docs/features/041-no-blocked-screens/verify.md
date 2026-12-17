# Verification: 041-no-blocked-screens

Verified at `0eb9005` (code identical to `07c5de8`; the only later change is `code-review.md`). Local runs used the
javac + JUnit harness from code review (`/tmp/buddy-build-041.K6RPGt`, no Gradle on the phone); its compiled sources
match the tree except the harness's own one-line `ControlIndicator` stub edit.

| Done-when item | Evidence | Result |
|---|---|---|
| Every listed screen: agent tap shows a card instead of BLOCKED; approve = tap goes through, deny = nothing happens and the agent is told. Unit-tested. | `OwnScreens.java` (new) decides open/ask/never; `Guard.offLimits` deleted (`OwnScreensTest.theCardPathAsksOnThePhoneAndNothingGoesAroundIt` asserts it). Screens marked: `OwnScreensTest.theListedScreensAreMarked` covers AddConnection, Connection + both ServiceEditor sheets, MCP servers, Rules, Schedules, Skills, Background, Backup, GitHub, SignIn, AppPermissions, OtherDevices + Add a computer sheet, Linux tools chip and sheet, Chat options and its schedule sheet. Approve/deny: `onlyTheUsersOwnYesGoesAheadAndNoConfirmIsLeft` (APPROVED -> null = go ahead; DENIED/timeout/not-now/auto -> "DENIED: ... Don't retry it", `OwnScreens.java:176`; one card each). Tap/swipe wiring: `anOrdinaryTapsYesNeverLandsOnAPartThatAsks`, `swipesFromTrustAndFromHardReadDifferently`, `textAndIdLookupsSeeBuddysScreens`. Cards/bubble/Waiting stay forbidden (non-goal): `approvalCardsAreForbiddenAndOnlyTheChatScreenAnswersThem`. Rerun locally: OK (91 tests) github and fdroid. | PASS |
| `buddy_settings` `computer/<name>` with `user@address` adds after one card and returns the key line; removing still works. Unit-tested and in SettingsCoverageTest. | `SettingsTool.java` `computer(...)`; `SettingsCoverageTest.aComputerIsAddedAfterOneCardAndAnswersItsKeyLine` (1 card, key line + authorized_keys in answer, "Already" on repeat, replace keeps one entry, empty value removes, `:912-914`), `aComputerThatIsNotAddedLeavesNothingBehind` (deny, no Linux, bad form, changed-while-open), `anAddSaysChangedOnlyWhenTheComputerIsThere`; `ComputersTest` (address parsing incl. IPv6, key line read from private key, key never replaced). | PASS |
| Written audit of every remaining hard refusal and its outcome. | `decisions.md` "Audit: what happens to each hard refusal" (line 53) plus additions at lines 112 and 153 and the correction at 194; source table in `research.md` "Audit: hard refusals in agent-facing tools". Each row carded or kept with a reason. | PASS |
| System prompt, tool descriptions and GUIDE no longer call these screens off limits; they say a card shows. | `linux/system-prompt.md:25` ("Buddy's other screens you may use ... as Buddy's own screens ... says"), `Helper.ownScreens` (prompt part), `docs/GUIDE.md` (e.g. Files: "each of their taps in it shows a card"), `own_perms_modes_intro` on App permissions. Tests: `noTextStillCallsBuddysScreensOffLimits` (Helper, Tools, SettingsTool, system-prompt, GUIDE free of the old phrases), `thePromptSaysWhichTapsAskByThemselves`. | PASS |
| CI green. | Build workflow run 49920333619 on `07c5de8`: success (helper tests, both APKs, F-Droid reproducibility). Later commit `0eb9005` is docs only. | PASS |
| Post-release: add N-MBP through `buddy_settings`, key on the Mac, `run_on_computer` works. | Needs the installed release and the Mac. | POST-RELEASE |

Other checks:
- Diff against `main` holds only the feature's code, tests, docs (GUIDE, system prompt, AGENTS.md Bypass line,
  linux/AGENTS.md Computers line) and the feature folder; nothing outside the brief.
- Plan review and code review findings: all fixed (code-review rounds 1-2 responses, round 3 APPROVE, no open findings).
- Known harness-only failure in the full local suite, `BypassTest.everyShortLabelOfATapReachesTheDecision` (stub
  `android.jar` can't load `AccessibilityNodeInfo`), also fails in the harness's baseline run, so it isn't caused by 041.
- On-device card flows (a real tap on each screen, phone-only answering) are covered by the post-release check.

VERDICT: PASS
All five pre-release done-when items have code, test and CI evidence; the N-MBP check is post-release, not blocking.
