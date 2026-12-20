# Research: 060-glasses-page-fit
<!-- Researcher writes here. Sources on every claim. -->

# 2026-12-19

## Summary

- Nicholas observed roughly half a box over six pages on 0.1.1 + fork.13. Physical capacity and the original full text are unverified. Studio coordination belongs to the orchestrator (brief.md:13–15).
- Buddy assumes 30 columns × 5 rows, then repaginates **all** pages at 4 rows when the count needs space. The status is a separate box (Glasses.java:38–39,536–551, glasses/plugin/plugin.js:21–22).
- A synthetic Checkpoint passage took six pages of 97 code points each before labels (JShell baseline below). This reproduces a count, not the original recording (brief.md:15).
- Pinned Studio draws 12 row starts inside the current box. Removing every outer margin and the gap below the unchanged status adds one row start. These are renderer calls, not evidence of readable device rows (Node probe below).
- Studio measures proportional system text per character. The real Web Bridge uses a host LVGL label. Its font metrics and exact wrap points remain unverified (SDK sources below).
- The existing plugin receives page text from the phone. Its successful draw echo gates narration but cannot detect clipping (glasses/plugin/buddy.js:40–47,76–91, Glasses.java:440–450,819–831, glasses/README.md:37).

## Repo map

Java references are under `app/src/{main,test}/java/app/buddy/assistant/`.

- `Glasses.java:154–157,258–280,325–345,549–593` caches pages of plain text. Blank lines disappear, spaces collapse and explicit nonempty lines start rows. Ordinary soft wraps are **not** emitted as newlines. A word can split across pages. Width is two for every code point ≥ U+1100, one otherwise.
- `Glasses.java:527–542,674–704,763–764,819–831` handles priority overlays, privacy, legacy preview, count/click or end line, stale clicks, advance and poll acknowledgement. `glasses/plugin/buddy.js:15–19,76,115` uses `pages=1`, a leading `p` for next-page status and the drawn version for clicks.
- `ChatHub.java:3062` and `GlassesLink.java:769` tag speech. `Glasses.java:375–406,428–450,481–482` matches letters/digits in page bodies to UTF-16 speech offsets within message spans. Anchorless pages, gaps and late draws can stop automatic turns.
- `GlassesTest.java:564–617,663–696` hard-codes 5/4 rows, 120, counts and labels. Lines 844–1143 and 1264–1344 cover pairing, ranges, takeover, final guard, appends, cards and privacy. Related JVM suites and prior Java 17 stub harness limitations appear in `docs/features/056-narration-paging/verify.md:7–15`.
- `node --test glasses/test/*.test.mjs` returned 31 passed, 0 failed here. CI runs that and `./gradlew --no-daemon testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest` on Java 21 (.github/workflows/build.yml:25–26,36–39,70). Local `javac -version` failed with “Failed to mark memory page as executable”. `/usr/lib/jvm/java-17-openjdk/bin/javac -version` returned 17.0.21.0.3.

### Baseline measurements

Ran Java 17 `jshell --execution local` with the unchanged constants and methods from `Glasses.java:39,549–593` inside a class. Output is `pages(t).size()` and each body’s `codePointCount(0, length())`, excluding the label added at line 540.

| Java input | Pages | Body lengths |
|---|---:|---|
| `"Checkpoint one. Your phone should now be locked. ".repeat(12).trim()` | 6 | 97 each |
| `"W".repeat(150)` | 1 | 150 |
| `"W".repeat(151)` | 2 | 120, 31 |
| `"界".repeat(76)` or `"😀".repeat(76)` | 2 | 60, 16 |
| `"one\n\ntwo\n\nthree\n\nfour\n\nfive\n\nsix"` | 2 | 18, 8 |

## Prior art

SDK paths below refer to [MemoMind 72cf1d8, 2026-12-15](https://github.com/memomind-open/plugin-open-platform/tree/72cf1d8c32f5c15c68f7cb0d3d9e742438833702), matching `glasses/build.sh:8–13` and `git -C /tmp/mmsdk rev-parse HEAD`. Studio is a reference implementation here. The build fetches only the packager, permission policy and web SDK (same lines).

- `PhoneSDK/packages/bridge-contract/src/index.js:1–18` defines 600×350, 17 px default and 20 px large. `PhoneSDK/packages/device-renderer/src/index.js:99–121,194–220` uses default system-ui, sans-serif, clips 3 px inside, insets text 4 px, measures candidates by code point, ignores CR, flushes on LF and advances 21 px. Current text area is 572×252. Flush tests the row **start**, so a partial row can draw.
- Node probe against those sources used `CanvasDeviceRenderer.updateText` with 16 LF-separated Xs, a recording canvas stub and constant 1 px measureText to isolate vertical layout. Recorded fillText y values were 14/35/56 for status, 84…315 (12) for body, 74…326 (13) for the geometric maximum. No pixel rendering or glyph widths measured. Status at (10,10) 580×60 ends at y=70. Body at (10,80) 580×260 leaves 10 px gap, sides and bottom. With status fixed, (0,70) 600×280 adds 11.4% outer area and loses all clearance (glasses/plugin/plugin.js:21–22).
- `PhoneSDK/packages/studio-runtime/src/index.js:416–423,687–691` checks 81,901 payload bytes including 11 header bytes, leaving 81,890 UTF-8 bytes in Studio (bridge-contract above). `GlassSDK/docs/HUD_PROTOCOL.md:94–117` specifies 16 live objects, reusable IDs, NUL truncation and no font or alignment field. `GlassSDK/examples/web_bridge/plugin.c:275–308` sets LABEL_WRAP, box and border and copies the remaining bytes to a terminated string. Device-specific lower limits are unverified.
- `GlassSDK/docs/GRAPHICS.md:23–24` places metrics on the host. The [native reader example](https://github.com/memomind-open/plugin-open-platform/tree/ba2a892ef45358d05650481b1492270101347cd8/GlassSDK/examples/novel_reader) uses its own glasses plugin for measurement (docs/features/051-glasses-full-replies/research.md:44, `gh api repos/memomind-open/plugin-open-platform/commits/main` returned ba2a892 dated 2026-12-18).

## Constraints and risks

- Code point boundaries protect surrogate pairs but can separate joined emoji or combining marks. W and i cost the same. Count text grows with page digits and consumes body space even on the last page (Glasses.java:540,563–593, GlassesTest.java:586–595).
- 0.1.0 retains a 280-unit preview and talk. 0.1.1 already supports phone paging. A plugin change involves `glasses/build.sh`, signed-in Desktop Studio import and pairing (Glasses.java:37,535,595–598, glasses/README.md:8–12,39–60).
- Physical first/last markers, edge clearance, speech timing and notification overlap remain pending Nicholas’s calibration. No device interaction or CI push performed (brief.md:14–15, glasses/README.md:31–37).
