# Verification: 051-glasses-full-replies

Branch `feat/051-glasses-full-replies`, diff `origin/main...HEAD` (HEAD `f6a7c85f`; last code commit `a70ac26d`, after it
only `code-review.md` notes changed).

| Done-when item | Evidence | Result |
|---|---|---|
| 1. A Glasses-chat reply (typed or spoken) shows via `/glasses/state`, click-started or not; incognito rules hold | `Glasses.heard` keys on `glasses_chat` only (`Glasses.java:203-212`), the whole turn via `answer()` (`:186-200`), incognito gives "The reply is on the phone" (`:246`, `:297`). Tests `onlyTheGlassesChatIsShown`, `theReplyIsTheWholeTurnTypedOrSpoken`, `anIncognitoGlassesChatShowsNoWords`, `anIncognitoReplyHasNoPagesAndItsClickTalks` | PASS (tests) |
| 2. Long reply not clipped at 280: pages that fit, a click turns the page, "1/3" on the first, last page says so | `pages()` 5x30 rows, word cut only at page end (`Glasses.java:309-345`); `view(l, pages, now)` writes `i/n - click for more` / `n/n - end` (`:290-303`); `turn()`/`press()` single click pages, stale `p` click ignored, last page talks (`:433-454`); plugin 0.1.1 asks `pages=1`, status line "Buddy: click for next page" (`glasses/plugin/buddy.js`). Mapping change (single click pages while pages remain) documented in decisions.md and GUIDE. Tests `aShortReplyIsOnePage...`, `noWordIsLostAndNoPageIsTooLong`, `aLongWordIsCutOnlyAtAPageEnd`, `wideCharactersCountTwice`, `thePageCountIsTheFirstLine...`, `onlyAPluginThatAsksGetsPages`, `aClickTurnsThePageAndTalksAfterTheLast`, `aClickForAPageThatIsGoneNeverOpensTheMicrophone`; buddy.test.mjs paging/drawnV tests. Paging needs plugin 0.1.1 (ruling Q3 b); 0.1.0 keeps the 280 cut | PASS (tests); on-glasses fit pending |
| 3. Reply readable long enough to page (60 s restarts on page turn) | `REPLY_MS` from `max(at, turnedAt)` (`Glasses.java:295`), `press()` sets `turnedAt` (`:451`), clock starts at turn end and pauses under a card (`settle`, `:218-231`). Tests `aPageTurnRestartsTheSixtySeconds`, `theSixtySecondsBeginWhenTheTurnEnds`, `aCardOverALiveReplyStopsItsClock`, `aCardNeverBringsAnExpiredReplyBack`, `aTurnThatEndsBehindACardBeginsWhenTheCardGoes` | PASS (tests) |
| 4. Unit tests cover chat selection, paging, expiry; CI green | 23 new tests in `GlassesTest.java`; `glasses/test/buddy.test.mjs` 30/30 pass locally (`node glasses/test/buddy.test.mjs`). GitHub Actions run 50433771169 (Build, workflow_dispatch) at `a70ac26d`: success, jobs `helper-tests` (plugin tests, pass 30) and `apk` (`testGithubDebugUnitTest` incl. GlassesTest, release builds, F-Droid reproducibility) | PASS |
| 5. GUIDE describes it; plugin version bumped; README says whether re-import needed | `docs/GUIDE.md` MemoMind section (Glasses chat only, pages with 0.1.1, 60 s, card); `glasses/plugin/manifest.json` 0.1.0 -> 0.1.1; `glasses/README.md` "Versions": re-import required for pages | PASS |

**Scope.** The diff touches only `Glasses.java`, `GlassesTest.java`, `docs/GUIDE.md`, `glasses/README.md`,
`glasses/plugin/{buddy.js,index.html,manifest.json}`, `glasses/test/buddy.test.mjs` and the feature folder. `buddy.js`
changes (drawnV, next-page status line) are justified in decisions.md. `ChatHub` is untouched. Nothing beyond the brief.

**Reviews.** Plan review closed by the orchestrator ruling after round 3. Code review round 1 F1-F4 fixed
(`4dde853a`, `d226abd0`, `8b45a441`, `af4d5386`). Round 2 APPROVE; its minor F1 (2,000-message chat, failed run shows
the error alone) is deferred with a reason in decisions.md.

**Post-release checks (real phone and glasses, plan "Device checks"; need Nicholas, the released fork, and a computer
for the 0.1.1 import):**
1. `buddy_settings glasses on`, open the plugin, pair (again after the update).
2. With 0.1.0: type a question in the Glasses chat without clicking the glasses: the reply shows; long one cut with `…`.
3. Page fit: the eight numbered 30-character rows (digits and `W`) - which rows are visible, whether any wraps; adjust
   `PAGE_LINES`/`LINE_CHARS` in a follow-up if needed. Fit: unverified.
4. Hi Memo question with the plugin open: what MemoMind and the plugin each show (possible double display).
5. At a computer: build and import 0.1.1, pair, ask for a long answer: `1/n - click for more` ... `n/n - end`, 60 s per
   page, one more click listens; `logcat -s BuddyGlasses` shows `click: page k/n`. Done-when 2 is proven on the glasses
   only here. Also check a double click doesn't send extra single events.
6. With a page up, leave another chat's approval card for over a minute, answer it: the same page returns.

VERDICT: PASS
