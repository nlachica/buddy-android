# Code review: 052-glasses-voice-answers
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)

F1 [blocker] A pending Hi Memo approval can become voice-approvable - `GlassesLink.java:793-805,813-823` drops the only guard when the leader finishes. A working member dispatched with `team(wait=false)` can still be waiting on a real approval in the leader's chat (`Team.java:683-687,768-774`, `BuddyService.java:1273-1274`, `Helpers.java:33-36`). Even if Hi Memo already announced that card as phone-only, once the leader ends, `phoneOnly` becomes false and “yes” in Live reaches `answerFromApp(true)` on that same card (`CodexLive.java:631-635,669-673`). This breaks D3 without a timing race. -> Remember the voice restriction on each phone-only card raised during Hi Memo, including queued cards. Honor it in Live and Bubble through dismissal, alongside the existing active-run checks. Test a member's pending approval across leader release and an unrelated chat as a control.

F2 [major] Malformed highlights can turn a screen step into a voice question - `Tools.java:773-790,1151-1157` uses only the resulting marks to decide eligibility. For example, an agent asking “Enter the code, then choose Done” with `highlight: ["12"]` gets no marks because the parser skips strings. The server passes the arguments through (`McpServer.java:558-563`). Consequently `askTool` enables voice and a spoken “done” closes the step, even locked. A non-array `browser_highlight` also falls through. -> Reject malformed highlight fields and nonempty lists that yield no usable marks before calling `askTool`. Test both malformed cases, a valid screen step and an ordinary question.

F3 [minor] Distinct labels can silently select the wrong option - `GlassesLink.java:494-505` returns the first normalized whole-name match before checking for ambiguity. I reproduced `choice(["-5", "5"], "5") == 0` in Java. Punctuation alone also matches an empty normalized label. -> Prefer a unique literal match, ignore empty normalized names and return `UNCLEAR` for multiple normalized matches. Add the signed-number example and a collision test.

F4 [minor] Live invites an answer it will refuse - `CodexLive.java:450-456,631-635` still says “Answer out loud” for every `ask` with options, including a highlighted step or a question after handover in a Hi Memo run. The guard then directs the caller to the phone. -> Omit the spoken invitation for phone-only questions. When the tool event precedes the card, neutral wording for Hi Memo is sufficient.

F5 [minor] Two concurrent questions can cause a double reading - With Read replies aloud enabled and a second voice question already queued in the same chat, answering the first after its reply ends calls `showNext()` synchronously (`Bubble.java:2838,3314`). At that point `says` is still false, so `speakCard` reads the second question. The new turn then reads it again (`GlassesLink.java:687-701,769-777`). Sequential asks are unaffected. -> Make the new reply live before the card callback promotes the queue, or defer the phone's reading decision until that handoff finishes. Check one reading for two concurrent asks.

Reviewed `git diff main...HEAD` at `da11ae53`. Local main trails origin/main by 85 commits, so I isolated 052 against `e93565be` to exclude releases 048–051. All 102 targeted JUnit tests passed with the local Java 17 harness and Android stubs, as did all 30 glasses plugin tests. GitHub listed no push or PR workflow for this commit. The Gradle build and device checks P1–P10 remain unverified.

VERDICT: REVISE

### Coder response (round 1)

F1: fixed in 9a40e4c5. When a Hi Memo turn is released, `Bubble.keepOnPhone` marks the chat's shown and queued cards other than voice questions; Live (`phoneOnly`) and "Answer cards by voice" (`byHand`) honour the mark until the card is dismissed. Test: `anApprovalFromAHiMemoRunStaysOnThePhoneAfterIt` (pure decision, control chat, source read; `Bubble` needs Android, so no real member card is driven). A card first raised after the release is as before (not "raised during Hi Memo").
F2: fixed in 9a40e4c5. `Tools.badMarks` refuses a `highlight` or `browser_highlight` that is not a list, or a nonempty one with no object or number, before anything is asked. Test: `unreadableHighlightsAreRefused`.
F3: fixed in 9a40e4c5. A unique literal match wins; several normalised matches are `UNCLEAR`; empty normalised names are ignored. Test: added to `aSpokenAnswerPicksAnOption`.
F4: fixed in 9a40e4c5. In a Hi Memo run Live reads the question and choices with no invitation to answer.
F5: fixed in 9a40e4c5. `takesAnswer` marks the chat live before the pick or typed answer, so `speakCard` leaves the queued voice question to the new turn. Test: `aQueuedQuestionIsLeftToTheNewReply` (source order only); one actual reading is device check P9.

Tests (local `java -Xint` harness with `android.jar`, not Gradle): 149 run in `GlassesLinkTest`, `GlassesTest`, `GlassesTargetTest`, `BypassTest`, `ComputerBypassTest`, `SettingsCoverageTest`; 147 pass. The two failures (`everyShortLabelOfATapReachesTheDecision`, `heyBuddyTakesOnAndOffAndIsRefusedWhereItIsNotOffered`) are `UnsatisfiedLinkError` from native methods of the plain `android.jar`. Gradle build: CI-only.

## Round 2 - Code Reviewer (gpt-6.3-astra)

F1 [major] A new Hi Memo request can answer an Incognito chat and read back its contents - `ChatActivity.java:2778-2779` and `ChatHub.java:1823-1826` let the user switch on Incognito while a question waits. The turn survives that change (`GlassesLink.java:805-809`). During the five-minute wait, saying “yes or no” to a Yes/No question sends the options back to the glasses, and “yes” resolves it and streams the rest of the private chat's answer. `takesAnswer` runs before both Incognito checks and starts a new reply without either check (`GlassesLink.java:590-599,646,683-713`). The poll can also expose a question first raised after the switch (:770-789). -> When Incognito turns on, end the glasses reply, stop forwarding that chat's messages and questions, and clear its pending voice answer. Keep the approval guard until the run ends. Test switching before the question and after it was read, including an ambiguous answer and a normal chat as a control.

F2 [minor] Speech cleanup can make two different choices look identical - `GlassesLink.java:783-786` passes the result of `Voice.spoken` to both the text pane and speech. For example, `foo_bar` and `foobar` both display as `foobar` because `Voice.java:744-747` strips underscores. Saying that visible label picks the second option. -> Send the original formatted question and labels to `reply.text`. Pass the same string to `Voice.speak`, which already calls `spoken` at `Voice.java:726`. Check that both labels survive in the pane.

Round 1 F1–F5 are addressed. Reviewed `main...HEAD` at `835457b6` and isolated 052 against `origin/main` (`e93565be`) because local main is 85 commits behind. All 82 targeted JUnit tests passed with Java 17 and local Android stubs, and all 30 glasses plugin tests passed. The unchanged writer timing test exceeded two seconds with `-Xint` only. Gradle builds and device checks P1–P10 remain unverified.

VERDICT: REVISE

### Coder response (round 2)

F1: fixed in cefc0bd0. When Incognito turns on, `Turn.onChatsChanged` ends the glasses reply, forwards no more of that chat's messages or questions, and forgets the question it read, so no utterance answers it (an ambiguous one gets no options back). The chat stays in `RUNS`, so approvals stay on the phone. The turn also sends no run-end notification while the chat is incognito, since the glasses show notifications. Test: `incognitoEndsTheGlassesPartOfARun` (pure decisions before and after the question was read, a normal chat as control; `Turn` needs Android, so its wiring is checked by reading the source). One line added to the GUIDE. Device check still to do, P11: switch Incognito on with a spoken question up, then say "yes or no": nothing comes back with the options and the card stays.
F2: fixed in cefc0bd0. The question and labels go to the text pane as written; `Voice.speak` cleans its own copy. Test: `theTextPaneKeepsTheLabelsAsWritten` (source read).

Tests (local harness with `android.jar`, not Gradle): 151 run in `GlassesLinkTest`, `GlassesTest`, `GlassesTargetTest`, `BypassTest`, `ComputerBypassTest`, `SettingsCoverageTest` with `java -Xint`; 148 pass. Two failures are `UnsatisfiedLinkError` from the plain `android.jar`, as in round 1; the third is the writer timing test, too slow under `-Xint`. `GlassesLinkTest` without `-Xint`: all 23 pass. Gradle build: CI-only.

## Round 3 - Code Reviewer (gpt-6.3-astra)

No blocker or major finding remains. I reviewed `main...HEAD` at `7e6fd22c` and isolated 052 against `origin/main` (`e93565be`) because local main trails it by 85 commits. Turning on Incognito clears the pending answer and stops forwarding replies while keeping the approval guard. The text pane now preserves the original option labels. I also traced the locked-phone answer path and confirmed that Live checks phone-only cards before handling either options or approvals.

[CI run 50539942377](https://github.com/nlachica/buddy-android/actions/runs/50539942377) was still running when checked and finished successfully on this exact commit. Both jobs passed, including the F-Droid reproducibility check. All 88 targeted JUnit tests passed locally with Java 17 and Android stubs, as did all 30 glasses plugin tests. Device checks P1–P11 remain pending, including microphone timing, locked-phone use and switching on Incognito while a question waits.

VERDICT: APPROVE
