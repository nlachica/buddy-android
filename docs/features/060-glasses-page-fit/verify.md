# Verification: 060-glasses-page-fit

| Done-when item | Evidence | Result |
|---|---|---|

| Higher density with unchanged box | Same prose went from 6 to 4 and 10 to 6 pages. All 22 comparisons preserved ordered non-whitespace content. | Pass |
| Fit, navigation and speech | 33 Studio samples, 178 JVM tests and 31 plugin tests passed. CI 50586085267 green at 060eed4d. | Pass in simulation |
| Real glasses | Check first and last markers, wide text, approval interruption and spoken and manual turns with 062. | Pending |

VERDICT: PARTIAL

# 060 verification evidence at a39bdccd

Local checks passed. Physical calibration remains open. The worktree was clean. Compared with fork.13 f28e5d71, Glasses.java raises estimated rows from 5 to 8, keeps 30 columns, and substitutes U+FFFD for NUL before sizing. Multipage replies reserve one row for the count. Legacy 280-unit preview and plugin geometry remain unchanged.

## Independent counts

Ran the constants and pages/columns methods extracted directly from both Git revisions in Java 17 JShell. Used the capture calls in docs/features/060-glasses-page-fit/studio-inputs.md and four extra cases. All 22 cases preserved the ordered non-whitespace content after joining new pages. Whitespace normalization is intentional. Exact expected strings are checked separately by JVM tests.

| Same input | fork.13 | 060 |
|---|---:|---:|
| Checkpoint one, 12 repeats | 6 | 4 |
| Three checkpoints, 6 repeats | 10 | 6 |
| Eight marked rows of W, digits, 界 or 😀 | 2 | 1 |
| Fourteen marked rows of each | 4 | 2 |
| 60 digits or 60 W | 1 | 1 |
| 151 or 240 W, 120 界 or 120 😀 | 2 | 1 |
| 241 W, 121 界 or 121 😀 | 3 | 2 |
| 420 a | 4 | 2 |
| First. and Second. with CRLF blank lines, seven pairs | 4 | 2 |
| https://example.org/ plus 100 path/ and ?a=1&b=2 | 5 | 3 |

Checkpoint body lengths were 173, 168, 173, 70. Long prose gave 191, 186, 189, 183, 196, 105. Both reproduce the committed comparison.

## Rendering

Replayed all 33 committed status/body pairs through the SDK Browser Studio CanvasDeviceRenderer in local headless Chromium using the same setup as .pipelines/060-measure.md. Compared every fillText string in order against the input excluding newline controls. All matched including end markers. Status occupied one row at most (194 px rounded). Body reached eight drawn rows, last top y=231, widest advance 571.51 of 572 px. Both prose fixtures used at most four actual Canvas rows per page including the hint. The 8×30 estimate is conservative and does not establish maximum density. The unchanged 580×260 body fits 12 full Studio pitches. Even 600×280 below status gains only 3.6% on the earlier sample at 12 pitches, with potential clipping on row 13.

These checks establish draw calls and advances, not pixel-perfect glyphs. Ink can exceed advances or clip above the first row. Firmware fonts, wrap, optical margins, legibility, real taps and speech timing remain unverified. Use glasses/README.md calibration with first and final markers, wide glyphs and locked-phone narration before claiming physical fit.

## Regression checks

Reran JUnitCore using the existing 060 Java 17 stub harness classes, without rebuilding. All 178 tests passed across GlassesTest, GlassesAudioTest, GlassesTargetTest, GlassesLinkTest, ReadQueueTest, WatchVoiceTest, WebSocketTest and SpeechEngineTest. Coverage includes boundaries, labels, tap fallback, speech offsets and advance, approval interruption, legacy handling and safety. Node ran glasses/test/*.test.mjs with 31 passes and zero skips. GitHub Build 50586085267 succeeded at 060eed4d. No run returned for a39bdccd, which adds only code-review.md. git diff --check 14a2e71e HEAD passed. main...HEAD still flags the blank verdict's trailing space in verify.md line 6 for the leader to fill.
