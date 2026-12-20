# Plan: 060-glasses-page-fit

## Goal

Fit more of each live Glasses-chat reply on MemoMind One while keeping it readable from the first marker to the last. Measure the available box and wrapping limits, compare fork.13 with the proposed pages on identical prose and stress cases, and keep every displayed word in order. Prove page counts, manual turns, speech alignment and automatic turns, approval interruption, privacy, legacy operation and microphone safety from 051/056 in JVM and plugin tests and Android CI. Give Nicholas a repeatable calibration check. Physical fit stays pending until he confirms it.

Non-goals

- No change to chat selection, speech, notifications, OpenClaw previews, gestures, approvals or pairing.
- No settings UI, new dependency, native glasses app or speculative plugin upgrade.
- No device interaction by workers, PR, release, tag or install. Only the 060 branch is approved for CI pushes.

## Design

**Keep plugin 0.1.1 and increase the phone's estimate to eight rows of 30 columns.** A single page gets all eight. As today, if the answer overflows, lay it out again with seven body rows on **every** page. The first line inside the green box still holds the count and click/end hint. The separate status above the box remains unobstructed. This raises the multi-page budget from 120 to 210 estimated columns before word breaks.

### Evidence and choice

- `glasses/plugin/plugin.js:21–22` places status at (10,10), 580×60, on a 600×350 display. The 580×260 body at (10,80) retains a 10 px gap, side margins and bottom clearance.
- [Research](research.md) traced SDK `72cf1d8`. Studio clips 3 px inside, lays out 572×252 at a 4 px inset, uses 17 px proportional system text, advances 21 px and wraps by measured code point or LF. Its recording-canvas probe counted **12 row starts**. Even a 600×280 body at (0,70) with all clearance removed yielded **13**, with no proof the last row fits. The 11.4% increase in outer area gives no demonstrated material gain in readable pages. Keep the geometry and existing import.
- The host Web Bridge uses an LVGL wrapping label. Its font, padding, actual wrap points and any lower device limit are unknown. Studio allows 81,890 UTF-8 text bytes after the 11-byte header. The bridge reuses two of 16 object slots and NUL terminates its string. Even bounding each of 240 columns by four bytes plus separators and the label leaves a page near 1 KiB or less. The 280-unit preview limit belongs to Buddy's legacy path.
- I ran the fork.13 paginator in Java 17 JShell, varying only the row count. At 5, 7, 8 and 9 rows the synthetic Checkpoint sample took 6, 4, 4 and 3 pages. The longer prose below took 10, 7, 6 and 5. Eight uses 168 of Studio's 252 vertical pixels at its reference pitch, leaving four pitches for differences in wrap or line height. Nine doubles the old multi-page body budget with less margin. Eight is provisional. Nicholas's half-box observation leaves the actual device capacity unknown.

### Keep the existing page and speech paths

Change the budget in `Glasses.java` once. Keep `pages(String)`, the existing word packing and soft wraps, explicit nonempty lines, collapsed spaces, blank-line removal and code-point widths (two from U+1100 up). Leave ordinary wraps to the renderer. Inserting LF at each estimated wrap could force short rows and introduce breaks inside tokens. Preserve surrogate pairs and all code points across a long-token split. In `pages(String)`, replace NUL with U+FFFD in one line before either sizing pass so the bridge cannot silently discard the suffix. Keep the original reply and speech unchanged.

`Shown.render` caches just the bodies. Leave `view` unchanged. The existing `i/n - click for more` fits one estimated row through six-digit counts. Keep the final `n/n - end`, page count, view hash inputs and click protocol. No label enters `Reading.align`. Its ordered letter/digit match still uses each message's original clean UTF-16 offsets. Keep the same page index and manual takeover rules across live appends.

Preserve 056's runtime fallback. A failed plugin write retries without acknowledging the page. Missing or unreliable ranges, stale draws and interruptions must never force a catch-up turn. Keep the reply available by tap under the existing expiry rules and retain the text-free `BuddyGlasses` reading outcome and page-turn logs. A successful echo cannot report clipping. If text is visibly missing, the full reply remains in the phone's Glasses chat. Record the failing ruler row and reduce the budget in a follow-up. Do not reflow a live answer based on timing or log its contents.

Alternatives considered

- Increasing columns as well assumes unknown firmware glyph widths and increases wrap risk on every line.
- Measuring Android fonts or copying Studio's layout engine adds complexity without measuring the LVGL font.
- Moving the count into status or enlarging the plugin requires a new import and compatibility handling for an unproven gain.

## Steps

1. **Change the row budget and migrate the affected tests together.** Edit `app/src/main/java/app/buddy/assistant/Glasses.java` and `app/src/test/java/app/buddy/assistant/{GlassesTest,SpeechEngineTest}.java`. Document the estimate and correct the misleading `MAX_TEXT` comment. Add the NUL replacement and one test that checks the replacement and final marker in the paged body. Replace four-row assumptions throughout both suites, including fixtures whose old offsets would turn a negative test into a no-op. Pin the new budget independently in layout tests. Use named rows and offsets from known input strings in interaction tests.
2. **Prove fit and continuity.** Extend `GlassesTest.java` with the comparison, full-page and mixed-text cases below. In `glasses/test/buddy.test.mjs` pass a full marked page through the existing draw/echo test and check the complete status and body. No plugin source or manifest change. Before the orchestrator's Studio run, the Coder saves the exact status/body pairs in `docs/features/060-glasses-page-fit/studio-inputs.md`. Capture each shipping `Glasses.view(..., true, ...)` result in a temporary JVM test and pass its `state`, `text` and `v` through `screen()` in `glasses/plugin/buddy.js`. Store the pairs as JSON by case and page to preserve labels and line breaks.
3. **Document calibration.** Update the MemoMind section of `docs/GUIDE.md` and the reading and locked-phone checks in `glasses/README.md`. Include the exact ruler, wrap probes, expected pages, import guidance and recovery below. The verifier records measurements, CI revision and outstanding physical checks in `docs/features/060-glasses-page-fit/verify.md`.

## Test plan

### Identical inputs before and after

Reproduce with `git show f28e5d71:app/src/main/java/app/buddy/assistant/Glasses.java` (constants on line 39, methods 549–593 inside a temporary class in Java 17 `jshell --execution local`). Compare against the **shipping** `Glasses.pages` and paged `view` in JUnit. Record counts and first/last markers per page in verification. These are paginator results, excluding label characters from body lengths. Neither passage claims to be the original six-page transcript.

| Input | fork.13 | Expected 060 |
|---|---:|---:|
| `"Checkpoint one. Your phone should now be locked. ".repeat(12).trim()` | 6 × 97 code points | 4 pages of 173, 168, 173, 70 |
| Longer passage below, repeated six times then trimmed | 10 | 6 |
| 150 / 151 consecutive W | 1 / 2 | 1 / 1 |
| 76 copies of 界, then separately 76 of 😀 | 2 each | 1 each |
| one through six spelled out, separated by blank lines | 2 | 1 |
| A + 239 W + Z | 3 | 2, split 210 + 31 |
| 420 consecutive a | 4 | 2 full bodies of 210 |
| 121 consecutive 😀 | 3 | 2, split 105 + 16 |
| `"word ".repeat(400).trim()` | 17 | 10 |

Longer passage, with one trailing space per copy

> Checkpoint one. Your phone should now be locked. Checkpoint two. Read this sentence to the end and then tap once. Checkpoint three. The next marker should appear exactly once.

- Check 239/240/241 narrow columns, 120/121 double-width characters, 8/9 explicit rows, 14/15 rows, mixed widths at column 29, uneven words, blank lines, CRLF, a long URL/token and punctuation. Assert exact expected strings, no empty overflow or isolated surrogate, and ordered reconstruction under 051 whitespace rules. Join split tokens without a space and compare prose word sequences separately. Include combining and joined emoji sequences for code-point conservation.
- Exercise actual `view` labels on first, middle, last and clamped pages and at 9→10 and 99→100 counts. Check `p` only on pages with more, no one-page hint, and the full body plus label within the **estimated** budget. Test labels independently of reply text that resembles a hint.
- Include all pages of both prose samples, the 8- and 14-row rulers, the wrap probes, 240/241 W and 120/121 copies each of 界 and 😀 in `studio-inputs.md`. The orchestrator compares those pairs at current and maximal geometry using the pinned renderer and a real canvas where available. Include a taller control render or measure unclipped ink bounds so a partly drawn last line cannot pass. Record font/environment, actual wraps, first/last markers, ink clearance at right and bottom and any missing glyphs. A count of draw calls alone cannot prove fit. If the current box clips, the orchestrator sends the case back to the Coder to lower the affected budget, record the evidence and change in `decisions.md`, update expectations, rerun tests and regenerate the pairs. The orchestrator repeats the comparison before acceptance. If new evidence proves a material gain from resizing, return to plan review for versioned geometry with safe 0.1.1 defaults. Record unavailable measurements explicitly.

### Paging, narration and safety

- Use `GlassesTest.Display`, actual polls and clicks. Numbered lines 1–21 give three pages starting at 1, 8 and 15 (UTF-16 offsets 0, 14, 33). Test just before, at and after each boundary, repeated and out-of-order callbacks, missing echo, late echo, long-poll wakeup and gaps. On Checkpoint prose the next starts are 174, 343 and 517. Verify each turn once with the previous draw echoed. For 121 supplementary letters such as 𐐀 test offsets 208 and 210. Keep cleaned markdown, repeated words, omitted links/code, an entire anchorless page, multi-message spans, replacement and appends exercised at the new boundaries.
- In `SpeechEngineTest`, use at least 15 explicit lines for three pages. Move the valid, invalid, canceled and late ranges and the second request base together. For the real 4,000-unit chunk case use lines 1–7, pad with spaces to length 3,999, then LF and `😀8\n9`. Check the second chunk starts at 4,000 and only its offset 2 turns. Verify no progress and rejected playback still fall back with the existing redacted outcome.
- Verify silent and newly single-page replies, manual takeover through append, stale/double presses, manual final talk and the automatic final guard at first echo +1,499/+1,500 ms. Assert zero microphone starts on invalid actions. Cover 60-second refresh, a waiting approval over a live page for over a minute, same page and remaining time on return, hidden card text, no resurrection, disconnect, reconnect, re-pair, off, incognito and other chats. Without `pages=1`, keep the 280-unit preview, ellipsis and talk. Verify both Hi Memo and plugin talk caller coverage and no new speech for silent replies.

### Commands and CI

- Run `./gradlew --no-daemon testGithubDebugUnitTest --tests '*Glasses*Test' --tests '*SpeechEngineTest' --tests '*ReadQueueTest' --tests '*WatchVoiceTest' --tests '*WebSocketTest'`, `node --test glasses/test/*.test.mjs` and `git diff --check`. If local Android tooling fails, report the error and use the Java 17 stub harness described in 056 verification, pointed at **this** checkout. Keep CI as the full build check.
- `.github/workflows/build.yml` does not run on a feature push alone. Use the approved branch push and dispatch `gh workflow run build.yml -R nlachica/buddy-android --ref feat/060-glasses-page-fit`. Verify the run's head SHA, helper/plugin tests and Java 21 `./gradlew --no-daemon testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest`, including reproducibility. No PR or tag.

### Physical calibration after release, pending Nicholas

Keep 0.1.1, no re-import. Pair again after restart. For 0.1.0, retain preview/talk or import 0.1.1 through signed-in Desktop Studio and pair. With the Buddy display open, use a harmless exact reply in **Glasses**. Print the ruler literally in the README so it can be copied. Each row is `R01` + 24 W + `E01`, incrementing both numbers, one row per LF. Try eight rows alone, then fourteen. Expect all eight on one unlabelled page, then `1/2` with R01–E07 and `2/2` with R08–E14. Check both ends of every row, baseline clearance, borders, status and count. Repeat with digits, 12 界 or 12 😀 between the markers, then the prose. Compare the actual phone reply with what appeared.

Include these observations in the README and leave three fields pending in `verify.md` even if all markers fit.

- **Spare rows** — Estimate how many more whole lines of the same height fit below E08 and above the green border on the unlabelled page. Record zero if full. Flag a wrapped or missing row separately.
- **Digit wrap** and **W wrap** — Send two separate single-token replies, `0123456789` repeated six times and 60 consecutive W. Print both literally in the README. Each stays on one page. For each, count the characters on the first visual line and record the one-based position where line two starts (count + 1). If all 60 fit, record “at least 60” for the width.

Use spare rows and the observed widths to choose and retest row and column limits in a follow-up. Keep 060's budget fixed during device calibration.

With the phone locked, check visibility alongside notifications, a silent tap, both narrated routes with Phone voice, a long reading crossing 4,000 units, manual takeover, an interrupted reading, an approval and reconnect. Compare turns with the heard words and reading summary. Record device/plugin versions and any first missing marker or extra wrap. Leave physical fit, timing and visibility pending in `verify.md` with `VERDICT: PARTIAL` until Nicholas confirms. This does not block unattended testing.

## Risks

- A firmware font can wrap earlier than Studio, especially on W-heavy lines. The reserve reduces risk but cannot guarantee fit. A failed ruler requires recalibration even if all polls succeed.
- The current code-point model can break a multi-code-point grapheme across pages. Preserve the sequence and flag visual splits in calibration. A full Unicode shaping engine is outside this change.
- More replies will fit on one page. They retain 056's single-page Thinking/reveal and immediate talk behavior. Test the transition from one to multiple pages on append and ensure a stale click cannot talk.

## Open questions

None blocking. The orchestrator's Studio comparison and Nicholas's physical calibration are separate evidence to record.
