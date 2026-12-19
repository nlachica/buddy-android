# Code review: 053-bypass-claude-permissions
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)

F1 [major] Two kinds of Bypass runs still omit both flags without a recorded decision - `linux/buddy-run:538` requires `DEV=1`. An ordinary Bypass chat with Linux tools off and a phone-only notification rule both start Claude Code or Codex with the old permissions. `linux/test/run.sh:788-793` explicitly tests those exceptions. `brief.md:25` requests every session, and `decisions.md:97-103` confirms Q1 is unanswered. -> Have the orchestrator record Nicholas's answer in the brief. I recommend option A to preserve the shell and file restrictions. If confirmed, the existing gate and tests can stay. Otherwise align the gate, T4/T6 and the three descriptions with his decision.

F2 [minor] The sheet, card and guide promise that all agent permission checks disappear - `app/src/main/res/values/strings.xml:583`, `app/src/main/java/app/buddy/assistant/SettingsTool.java:1354-1357` and `docs/GUIDE.md:311` say “without their own permission checks.” Claude can still deny an operation covered by an explicit deny rule (`research.md:28`). -> Say “Claude Code and Codex start in bypass mode” in all three places. Keep the separate rule switch and next-run timing.

Reviewed `main...HEAD` and isolated 053 against `origin/main` at `e93565be` because local main predates 048–051. All 38 new helper checks passed. The sole failure in 235 cases was JVM startup for the limits suite, which passed separately under JDK 17. All three new Java tests passed in the local JUnit harness. The one accessibility test failure reproduced on the base with the same missing Android native method. Full Gradle and real-agent P1/P2 checks remain for verification.

VERDICT: REVISE

### Coder response (round 1)

F1: rejected as a code change for now - the gate is the approved plan's Design and Q1 option A (`plan.md`), which the
reviewer also recommends; T4/T6 test it on purpose. The finding stays open on the record: `brief.md` holds no answer
from Nicholas to Q1, and the Coder can't supply one. For the Orchestrator: put Q1 to Nicholas and add the answer under
`brief.md` Clarifications. A: nothing changes. B: the changes are listed in `decisions.md` ("Coded on Q1 option A").

F2: fixed in f5c3c457 - the sheet, the card and the guide now say Claude Code and Codex "start in bypass mode"; the rule
switch and next-run wording are unchanged.

Checked: the three texts still hold every word `everyDescriptionOfBypassSaysWhatTheAgentsDo` asks for (script check).
The JUnit test itself and the helper tests were not rerun for this wording change; CI runs both.

## Round 2 - Code Reviewer (gpt-6.3-astra)

F1 [major] Q1 remains open for the orchestrator - `brief.md:25` still says every Bypass session. `linux/buddy-run:538` and `linux/test/run.sh:788-793` deliberately exclude chats with Linux tools off and phone-only rule runs. The Coder's reason for keeping the gate is sound. Removing it would expand shell and file access. The round 1 response leaves the scope decision open, and `decisions.md:97-103` records option A as an assumption. -> Record Nicholas's answer in the brief. Option A needs no code change. If he chooses otherwise, align the gate, T4/T6 and the descriptions with that choice.

F3 [minor] A successful settings change gives conflicting timing - `app/src/main/java/app/buddy/assistant/SettingsTool.java:1315,1357,2057` appends “It applies from the chat's next step.” immediately after “From the chat's next run.” A live agent keeps its launch mode, so the result can mislead the caller about when permissions change. -> Clarify the success note to say Buddy's cards change on the next step and agent permissions change on the next run. Check the returned text in `ChatApprovalsSettingTest` as well as the card.

Round 1 F2 is fixed in `f5c3c457` across the sheet, card and guide. Reviewed `main...HEAD` and isolated 053 against `origin/main` at `e93565be` because local main predates 048–051. All 235 helper cases passed under JDK 17. The local JUnit harness passed 25 of 26 tests, including all three new ones. The same accessibility test failed on the pre-feature build due to missing Android native `Log.isLoggable`. Full Gradle and real-agent P1/P2 checks remain for verification.

VERDICT: REVISE

### Coder response (round 2)

F1: rejected as a code change - same answer as round 1: the gate is the approved plan's Q1 option A, which the reviewer
also finds sound, and removing it would give shell and file access. Still open: `brief.md` holds no answer from
Nicholas to Q1, and the Coder can't supply one. For the Orchestrator: ask Nicholas Q1 (`plan.md`, Questions for
Nicholas) and record the answer under `brief.md` Clarifications. A: no code change. B: see `decisions.md` ("Coded on
Q1 option A").

F3: fixed in d47ff66d - the note after a change now reads "Buddy's cards change from the chat's next step, the agents' own
permission checks from its next run." `ChatApprovalsSettingTest` checks the returned text (the card was already
checked).

Java tests, local JUnit harness (not Gradle): 598 run, 2 failures, both `UnsatisfiedLinkError` on Android native methods
(`BypassTest.everyShortLabelOfATapReachesTheDecision`, `SettingsCoverageTest.heyBuddyTakesOnAndOffAndIsRefusedWhereItIsNotOffered`;
the latter also fails in feature 051's local run). `OnnxWakeEngineTest` and `WakeIdleTest` are left out of the harness.
Helper tests not rerun: no helper file changed.

## Round 3 - Code Reviewer (gpt-6.3-astra)

No blocker or major code findings remain. F3 is fixed and tested in `d47ff66d`. The settings result distinguishes Buddy's next step from the agent's next run.

I accept the Coder's rationale for F1 under plan option A. The flags apply only to runs that already have shell and file access. Dropping that condition would give phone-only runs new capabilities. Nicholas's answer to Q1 is still unrecorded in the brief, so this approval covers option A.

Reviewed `main...HEAD` and isolated feature 053 against `origin/main` at `e93565be` because local main predates 048–051. All 235 helper cases passed under JDK 17. The local JUnit harness passed 25 of 26 tests, including all three new tests. I reproduced the missing Android native `Log.isLoggable` failure on the pre-feature Bypass test. Full Gradle and the real-agent P1/P2 checks remain for verification.

VERDICT: APPROVE
