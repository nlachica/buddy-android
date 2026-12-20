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
