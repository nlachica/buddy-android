# Code review: 059-team-bypass
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)
F1 [major] A skipped Send can still approve a payment or secret disclosure - `BrowserTools.java:31-32,505-506,569-577` checks the short list of risky verbs before either protection runs. On a neutral page, a working member's Send previously needed a person's OK. Now Bypass can skip it and the page can immediately ask “Authorize payment of $20?”. I ran the predicates on that text. Both `WebDevices.money` and `Bypass.secretOrMoney` return true, but `dialogAsks(false, true, text)` returns false, so Buddy sends OK without asking. “Withdraw funds?” and “Share password?” also get OK. No mode change or timing coincidence is needed. The test at `TeamBypassTest.java:184-195` prefixes the withdrawal with “Send”, which masks the gap. -> After a skipped opener, require a card when either protection matches the full dialog, even without a risky verb. Keep phone-only routing for money and ordinary Ask behavior for genuinely approved openers. Test those standalone prompts with Bypass still on and after revocation, including Cancel on denial.

F2 [minor] Closed tabs leave stale entries in the skip set - `BrowserTools.java:38,405-406,538-541,578` only drops a closed tab's ID when the agent closes it through `browser_tabs`. A popup that closes itself after a skipped action without a confirmation, or a browser shutdown, goes through `Browser.java:458-478,299-306` instead. Repeated use accumulates dead IDs for the lifetime of the service. The impact is a small memory leak. -> Keep the marks with the browser's other per-target state, remove them on target destruction and clear them on reset. Ignore a missing target and test that closing one tab preserves another tab's mark.

I checked the member and leader approval paths, tool restrictions, audit notes and guide. All 706 tests in the local Java 17 harness passed with Android Log and Build shims. The two native-link failures without those shims also reproduced against main. The harness excludes OnnxWakeEngineTest and WakeIdleTest. PR CI and live phone and Mac checks remain pending.

VERDICT: REVISE

### Coder response (round 1)
F1: fixed in f05ae85d. After a skipped opener the dialog now asks when `WebDevices.money` or `Bypass.secretOrMoney` matches
its whole text, with or without a risky word (a four-argument `dialogAsks`). The card is then one Bypass can't skip:
phone-only for money, else kept for the secret. Openers a person approved are judged as before. New test
`afterASkippedCardMoneyOrASecretAsksWithNoRiskyWord` covers the standalone prompts with Bypass on and ended. Cancel on
denial stays pinned by the source check (`ok = answer.startsWith("APPROVED")`, then `Browser.answerDialog(key, ok)`):
`pendingDialog` needs a live browser, so it isn't run in a unit test.
F2: fixed in 5e61f577. The marks are `Browser.skippedTabs`, removed on `Target.targetDestroyed` (which covers
`browser_tabs` close too) and cleared on reset; a missing tab is ignored. New test `aClosedTabTakesItsMarkWithIt`.

## Round 2 - Code Reviewer (gpt-6.3-astra)
F1 [major] A second confirmation can authorize a withdrawal without a card - `BrowserTools.java:574-582,529-532,508-509,129` clears the tab's mark even when Bypass skipped the dialog's own card. On a neutral site after a skipped Send, “Send this request?” gets a Bypassed answer. If the page then asks “Withdraw funds?” in the same tab before the next browser call, that call sees no mark and answers OK. No mode change is needed. I ran the Java predicates. The first dialog qualifies for a skip. For the second, `WebDevices.money` is true but `dialogAsks(false, true, false, text)` is false. “Share password?” gives the same result. -> Treat a dialog whose own answer is `BuddyService.BYPASSED` as a new skipped action on that tab. Keep the mark across automatic OKs in that sequence until a real decision or a new non-skipped action. Add a two-dialog test with Bypass still on and after revocation, checking phone-only routing for withdrawals and Cancel on denial.

Round 1's single-dialog cases and tab cleanup are fixed. I checked the member eligibility rule, phone and Mac routing, protected actions, audit notes and guide. [Build for f54e68d2](https://github.com/nlachica/buddy-android/actions/runs/50582973179) passed. All 708 tests in the local Java 17 harness passed with Android shims. The harness excludes OnnxWakeEngineTest and WakeIdleTest. I did not run live browser, phone or Mac checks.

VERDICT: REVISE

### Coder response (round 2)
F1: fixed in fc5aff29. A dialog card Bypass skipped now sets the tab's mark again, before the page gets its answer; only a
person's OK or Cancel clears it, and an OK with no card leaves it. So "Withdraw funds?" after a skipped "Send this
request?" goes to the phone-only card, and "Share password?" to a card Bypass doesn't skip. New test
`aSecondDialogAfterASkippedOneStillAsks` runs both second dialogs through `dialogAsks` with Bypass on and ended.
Phone-only routing, Cancel on denial and the mark-before-answer order are source checks, as `pendingDialog` needs a
live browser. Local Java 17 harness with Android shims: 709 tests pass (without OnnxWakeEngineTest and WakeIdleTest).

## Round 3 - Code Reviewer (gpt-6.3-astra)
F1 [major] A follow-up withdrawal in a new tab can still get automatic OK - `BrowserTools.java:582-585` marks tab A before answering a skipped “Send this request?” dialog. If the page opens tab B in response to that OK, `Browser.java:450-455` switches the member to B without copying A's mark. The check at `BrowserTools.java:543` already ran before the answer. When B asks “Withdraw funds?”, the next browser call reads B as unmarked and sends OK without reaching the phone-only card (`BrowserTools.java:530-532,508-509,574-584`). No mode change is needed. I replayed `Target.targetCreated` with `openerId=A` through `Browser.onMessage`. The current tab became B, only A was marked, and `WebDevices.money` returned true while `dialogAsks` returned false. “Share password?” also got false. -> When following a newly created target, copy a marked opener's flag to the child before assigning it to the chat. Keep the original mark. Test the target event, an unrelated tab, and the child's protected dialog with Bypass on and after revocation.

Round 2's same-tab case is fixed. [CI for f0c77015](https://github.com/nlachica/buddy-android/actions/runs/50586275719) passed. All 709 local Java 17 tests passed with Android shims, excluding OnnxWakeEngineTest and WakeIdleTest. I did not run live browser, phone or Mac checks.

VERDICT: REVISE

### Coder response (round 3)
F1: fixed in 5b129489. `Target.targetCreated` from a marked opener now marks the new tab before the chat moves to it; the
opener keeps its mark and unrelated tabs get none. New test `aTabAMarkedTabOpensCarriesTheMark` replays the event and
runs "Withdraw funds?" and "Share password?" on the child through `dialogAsks` with Bypass on and ended (it failed
before the fix). Local Java 17 harness: full app compile and 710 tests pass with Android stand-ins (without
OnnxWakeEngineTest and WakeIdleTest). Gradle and APK builds are CI-only.

## Round 4 - Code Reviewer (gpt-6.3-astra)
No open findings. Round 3 F1 is fixed in `5b129489`. I replayed target creation for two chats through
`Browser.onMessage`. The member followed A to B, both tabs retained the skipped-card mark, and the other chat's
tabs stayed unmarked. On B, “Withdraw funds?” and “Share password?” both required approval with Bypass on and
after revocation. Closing B returned the member to A with only A marked.

I checked the member eligibility rule, phone and Mac approval paths, tool restrictions, audit notes and guide.
[CI for 277a8060](https://github.com/nlachica/buddy-android/actions/runs/50588004567) passed both jobs.
All 710 tests in the local Java 17 harness passed with Android shims. It excludes OnnxWakeEngineTest and
WakeIdleTest. Live browser, phone and Mac checks remain for verification.

VERDICT: APPROVE
