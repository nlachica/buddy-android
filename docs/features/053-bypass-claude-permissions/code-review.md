# Code review: 053-bypass-claude-permissions
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)

F1 [major] Two kinds of Bypass runs still omit both flags without a recorded decision - `linux/buddy-run:538` requires `DEV=1`. An ordinary Bypass chat with Linux tools off and a phone-only notification rule both start Claude Code or Codex with the old permissions. `linux/test/run.sh:788-793` explicitly tests those exceptions. `brief.md:25` requests every session, and `decisions.md:97-103` confirms Q1 is unanswered. -> Have the orchestrator record Nicholas's answer in the brief. I recommend option A to preserve the shell and file restrictions. If confirmed, the existing gate and tests can stay. Otherwise align the gate, T4/T6 and the three descriptions with his decision.

F2 [minor] The sheet, card and guide promise that all agent permission checks disappear - `app/src/main/res/values/strings.xml:583`, `app/src/main/java/app/buddy/assistant/SettingsTool.java:1354-1357` and `docs/GUIDE.md:311` say “without their own permission checks.” Claude can still deny an operation covered by an explicit deny rule (`research.md:28`). -> Say “Claude Code and Codex start in bypass mode” in all three places. Keep the separate rule switch and next-run timing.

Reviewed `main...HEAD` and isolated 053 against `origin/main` at `e93565be` because local main predates 048–051. All 38 new helper checks passed. The sole failure in 235 cases was JVM startup for the limits suite, which passed separately under JDK 17. All three new Java tests passed in the local JUnit harness. The one accessibility test failure reproduced on the base with the same missing Android native method. Full Gradle and real-agent P1/P2 checks remain for verification.

VERDICT: REVISE
