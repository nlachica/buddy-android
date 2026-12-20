# Code review: 060-glasses-page-fit
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (claude-opus-5-5)
Scope: `git diff main...HEAD` (38baa30f, f2b729e9, 060eed4d). The product change is `Glasses.java:39` (`PAGE_LINES` 5→8)
and `Glasses.java:550` (NUL→U+FFFD before both sizing passes), as planned. NUL and U+FFFD are both one UTF-16 unit and
neither is a letter or digit, so `Reading.align` and `Shown.render` offsets are unchanged. The plugin (`glasses/plugin/*.js`)
has no length cap that a 30-column hint plus 7×30 body could hit. I checked the new boundary constants by hand
(`ROW_8`=14 and `ROW_15`=33 in both suites, Checkpoint starts 174/343/517 = 3·49+27, 7·49, 10·49+27 → "should",
"Checkpoint", "should", which matches the README's expected page starts). The 4,000-unit chunk fixture still puts `😀8` at
offset 4000. The test plan's cases are all covered with exact strings: 150/151/239/240/241 W, A+239W+Z, 420 a, 76/120/121 of
界 and 😀, mixed width at column 29, 8/9/14/15 rows, CRLF and blank lines, the URL, combining and ZWJ tokens, labels at
9/10/99/100, the hint-lookalike, NUL, the 𐐀 208/210 offsets, the approval over a live page past a minute and the
single→multi append.
Reran on this checkout: Java 17 stub harness (056 harness, repointed), GlassesTest, GlassesAudioTest, GlassesTargetTest,
GlassesLinkTest, ReadQueueTest, WatchVoiceTest, WebSocketTest and SpeechEngineTest **OK (178 tests)**.
`node --test glasses/test/*.test.mjs` 31/31 passed. Gradle can't run locally (Java 21 exec-memory and no SDK), so CI
remains the build check.

F1 [nit] `git diff --check main...HEAD` fails - `docs/features/060-glasses-page-fit/verify.md:6` `VERDICT: ` has trailing whitespace from the scaffold committed with the brief (2506a37e), not from the Coder. The plan lists `git diff --check` as a gate. -> The Verifier fills in the verdict, which clears the whitespace. No Coder action.
F2 [nit] `glasses/README.md:16-20` rewords the existing "Reading pages" intro ("heard live" → "new replies … including typed replies"), which no plan step asks for. It is accurate, and it supports the silent typed calibration flow, so it can stay. Noted only against the brief's "no unrelated work".

No correctness, safety, privacy or YAGNI issues found. 051/056 behavior is preserved and the legacy 280-unit preview path is untouched.

VERDICT: APPROVE
