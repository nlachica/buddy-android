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
