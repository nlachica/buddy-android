# Verification: 052-glasses-voice-answers

Verifier claude-opus-5-5, 2026-12-19. Branch `feat/052-glasses-voice-answers`, code at `7e6fd22c` (HEAD `498cbbd5`
adds only code-review notes). Base `origin/main` `e93565be`.

## Evidence I ran myself

- **CI**: run [50539942377](https://github.com/nlachica/buddy-android/actions/runs/50539942377), headSha `7e6fd22c`,
  conclusion success; jobs `helper-tests` and `apk` (which runs `./gradlew testGithubDebugUnitTest assembleGithubRelease
  assembleFdroidRelease :wear:...`, "BUILD SUCCESSFUL", plus the F-Droid reproducibility step) both success.
- **Local tests** (Java 17, android.jar stubs, harness `/tmp/buddy-build-052.OPBAws` rebuilt from this worktree):
  `GlassesLinkTest` OK (23 tests, `-Xint` and JIT). `GlassesLinkTest`+`GlassesTest`+`GlassesTargetTest`+`BypassTest`+
  `ComputerBypassTest`: 97 run, 1 failure, `BypassTest.everyShortLabelOfATapReachesTheDecision`, an
  `UnsatisfiedLinkError` in `android.util.Log.isLoggable` from the stub jar (environment; file untouched by 052; green
  in CI's Gradle run).
- **Mutation check of the phone-only guard** (decisions 2026-12-19, round 3 F1): I moved the
  `GlassesLink.phoneOnly(...)` block in `CodexLive.answerCard` from before the options branch to after it. Result:
  `aSpokenOptionNeverAnswersAPermissionPrompt` FAILS (23 run, 1 failure). Source restored, tree clean. So the test
  pins the guard's place, not just its presence.

## Done-when

| Done-when item | Evidence | Result |
|---|---|---|
| D1. A question raised in a live glasses turn is spoken and shown with its options | `Turn.run` (`GlassesLink.java`): `Phrase.QUESTION` outranks `CARD`; `reply.text(words)` + `Voice.speak(words)` with `voice_card_question` (question + options, labels as written). Tests `aFreshVoiceQuestionIsSaid`, `theReplyEndsOnceTheQuestionIsRead`, `aHiMemoRunIsLiveUntilItsReplyEnds`, `theTextPaneKeepsTheLabelsAsWritten` pass. Device check P1/P7 pending. | PASS (code/tests); device pending |
| D2. Next utterance answers it (name, number, free text), card closes, no new turn, rest of run on the glasses | `Phone.deliver` calls `takesAnswer` before `target()`/`sendGlasses`; pick → `pickFromApp`, unmatched → `changeFromApp` (typed answer), `UNCLEAR` → text-only retry; then a new `Turn` on the new reply. Answers only when `asked == voiceCard()` (same object). Tests `aSpokenAnswerPicksAnOption` ("the second one", "number two", "in two weeks" → typed, `[-5,5]`, `[One,Two]`), `onlyTheCardThatWasSaidIsAnswered`, `aQueuedQuestionIsLeftToTheNewReply` pass. Device checks P2, P3, P6, P9 pending. | PASS (code/tests); device pending |
| D3. An approval card is only announced; no utterance approves, denies or changes it | All voice paths checked by grep of every `pickFromApp/changeFromApp/answerFromApp/answerOption` caller: (1) glasses `takesAnswer` needs `Card.voice`, set only in `Bubble.askQuestion` from `BuddyService.askTool`, called once (`Tools.java` `case "ask"`, no highlight; malformed highlights refused by `badMarks`); confirm cards, first-use Trust (`Tools.java:1271`), takeover (`TakeOver.java:415`), pairing code (`Background.java:1785`) and `askInBrowser` use `askQuestion` → never voice. (2) "Answer cards by voice": `byHand(card)` at `speakCard`, `listenForCard` entry and `onFinal`. (3) Live `CodexLive.answerCard`: `phoneOnly(keptOnPhone, s.id, voiceCard)` returns before the options branch, `pickFromApp`, `changeFromApp` and `answerFromApp` (mutation check above). Cards up at run end keep `phone` (`keepOnPhone` in `release`). Remaining callers are taps/typing (ChatActivity, lock-screen notification buttons, WebDevices), not voice. Tests `onlyTheAskToolRaisesAVoiceQuestion`, `aSpokenOptionNeverAnswersAPermissionPrompt`, `anApprovalFromAHiMemoRunStaysOnThePhoneAfterIt`, `unreadableHighlightsAreRefused`, `incognitoEndsTheGlassesPartOfARun` pass. Device checks P5, P8, P10 (incl. "second" on a first-use prompt), P11 pending. | PASS (code/tests); device pending |
| D4. D1 and D2 work with the phone locked | No lock check anywhere in `takesAnswer`/`Turn.run` (read); answering goes through `pickFromApp`/`changeFromApp` like `answerFromNotice` on the lock screen. Device check P4 pending. | PASS (code read); device pending |
| Out of scope untouched | `git diff e93565be HEAD`: `CodexLive` only the guard and the two `agentWaiting` wordings; `Bubble` only `Card.voice`/`phone`, `askQuestion` flag, `voiceCard`, `keepOnPhone`/`keptOnPhone`/`byHand` and the three guards (chats without a Hi Memo run unchanged). Extras beyond plan.md (`Tools.badMarks`, `keepOnPhone`, Incognito handling, Live wording) each trace to code-review findings and are recorded in decisions.md / code-review.md. GUIDE line updated. | PASS |

## Open findings

plan-review round 3 F1 (the one REVISE): resolved by the orchestrator's binding decision and the coder's single guard
before both branches, with test (mutation-checked). code-review rounds 1-2 F1-F5, F1-F2: fixed with tests; round 3
APPROVE with no findings.

## Not verified here

Device checks P1-P11 (plan.md): the phone runs the official/live Buddy, this run must not touch it, and nothing can
speak to the glasses from here. MemoMind's re-listening after the reply ends is still an assumption (plan Risks). These
need Nicholas on the released build.

VERDICT: PASS (code, tests and CI; device checks P1-P11 pending on the released build)
