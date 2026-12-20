# Plan for 062 · Clear Buddy while idle

## Goal

When the paired phone reports idle, remove Buddy's header, prompt, reply and outline from MemoMind One. Keep polling and listening for events so one click starts talk and incoming status, approvals and replies restore the normal display. Prove startup, expiry, repeat idle, wake, reconnect, failure recovery and both ways out of idle with actual SDK call arguments, the plugin suite, a checked package and simulator evidence. Preserve pairing, errors, privacy, paging and narration. Document one plugin upgrade coordinated with 060 and report physical checks separately.

Non-goals

- No Android, protocol, timeout, layout, gesture, narration, permission, setting, timer, lifecycle or power changes. No full-page clear.
- No changes to 058–061 or their worktrees. Only 062 branch CI is in scope. No live phone, Mac or glasses interaction, PR, merge, release or installation.

## Design

### Treat idle as a versioned display state

In `glasses/plugin/buddy.js`, have `screen` return `[null, null]` immediately for exactly `state === 'idle'`, ignoring even stray text. Keep today's fallback labels for unknown states. A missing body, whitespace, a label or a version prefix cannot establish idle. Listening and thinking also arrive with empty bodies. Keep the phone's priority, expiry and privacy decisions in `Glasses.java:527–540,799–845`.

Pass the pair through the existing `show` queue with the **real phone version**. Null label values are internal to the draw call. A null **version** still means an unknown display, and the empty version still identifies local messages. Preserve the existing click rule during a write, including the guard for a newly appearing next-page hint. Only after both writes succeed may the new version be posted on a single click or echoed on the next paged poll. An unchanged successful version costs no further writes on ordinary polls.

### Replace only Buddy's two labels

Move the two SDK calls from `glasses/plugin/plugin.js` into a small exported draw function beside `sdkStore` in `buddy.js`. Pass in the display and the page's existing status callback so Node can exercise the shipping draw path with a recording display. Keep SDK setup, the closed/replaced runtime guard and rethrow, event hooks, pairing code and subscription in `plugin.js`.

| Element | Rectangle (x, y, width, height) | Idle text, border, radius | Active or local text, border, radius |
| --- | --- | --- | --- |
| Status 1 | 10, 10, 580, 60 | U+0020, 0, 0 | status, 0, 0 |
| Body 2 | 10, 80, 580, 260 | U+0020, 0, 0 | body, 1, 8 |

Use one ASCII space per idle label. Clear the companion page's status mirror immediately on idle, leaving its Pair button and code field alone. Write the idle body first to remove private text and its outline even if the header write then fails. Keep status first and the existing mirror after success for every visible screen. Await both `updateText` calls sequentially. Every active draw explicitly restores the body stroke and corners.

[Research](research.md) verified SDK `72cf1d8`. Studio rejects zero-length strings, replaces text by ID and strokes only positive borders. The example LVGL bridge reapplies both style fields and label text on ID reuse. The measured blank pair left zero green pixels and a third label intact. The SDK has no per-ID delete. Physical rendering and cross-app ID isolation remain unverified.

**Failure policy.** For an explicit `INVALID_REQUEST` on a space, retry just that ID with its old generic label (Buddy or Click to talk), still borderless. This is degraded operation on a rejecting bridge. It replaces private text and preserves talk. Log the fallback without text and retry the normal blank strategy on the next forced redraw or new idle transition. Count a completed fallback pair as a known, clickable idle view, and record any visible fallback as a failed physical blanking check. Never fall back to cached content or a page clear. Propagate every other error and any fallback failure through the existing write path. Keep the two one-second retries of the complete pair, then unknown display, suppressed clicks and an immediate empty-cursor poll. Log a fixed warning on exhausted idle writes, without exception messages, tokens, codes, versions or content. Keep runtime shutdown handling intact.

### Refresh on reconnect without replaying expired content

A cached reply can outlive the phone's clock. The current `redraw()` also runs outside the poll's failed-write recovery. Use the same reconnect and lifecycle-running callbacks, with two cases.

- Keep immediate cached redraw for local messages (empty version), including pairing and errors. Leave the initial unpaired wait alone. Retain only local text for replay. A phone view replaces that cache as soon as it is selected, including when its write fails.
- For a paired phone view, request a fresh draw through the **one existing run loop**. Reset its poll cursor to `''`, cancel only its outstanding state GET, and let the loop issue `/glasses/state?v=&pages=1`. Force the returned view through `show` even if its version matches `drawnV`. This restores a lost display, including idle, and gives a failed reconnect draw the same recovery as any poll. Never manufacture idle while waiting for the phone.

Use one `AbortController` per state request. Keep the existing 40-second timeout limited to the GET. If signal composition is unavailable, forward the timeout to the controller only during the request. Clear the current controller reference before aborting on wake and check identity after the await. Ignore superseded successes and failures without a network warning or backoff. Preserve token checks and normal handling of real errors, 401 and off. Leave POSTs alone. Coalesce simultaneous wake signals into one refresh.

Keep that same request identity through its queued draw. On wake, let any SDK call already sent settle, but skip unsent stale writes. Check before each attempt, between the two calls and before updating the mirror or committing the version. This prevents a disconnected reply's retry from restoring expired text. An interrupted partial draw leaves the display unknown until the fresh draw succeeds. Keep the cursor reset for the next iteration. A completed view still supplies its version for clicks while fetching a refresh. The phone checks it against a fresh view (`Glasses.java:672–694`).

Capture whether the outgoing poll used an empty cursor before assigning the response version. This supplies the forced-draw condition without a second display cache. An empty cursor resets the phone's narration echo. The next regular poll acknowledges the freshly drawn page, including an unchanged page. Preserve the current page, manual takeover and final-page guard. Do not use a second polling loop or change phone clocks.

### Alternatives considered

- Skipping idle draws leaves the last answer and border visible.
- Empty strings fail validation, and an invisible character other than the measured space has no demonstrated benefit.
- Closing or rebuilding the page removed the unrelated test label in Studio. A raw delete channel is outside the pinned JS display interface.
- Replaying the last reply on wake can reveal expired text. Waiting for an unchanged long poll can leave a lost active display unrestored for 25 seconds.
- Enlarging the box duplicates 060's investigation. Its plan and `../.pipelines/060-measure.md` retain the same rectangles and put page fit on the phone.

## Steps

1. **Draw versioned idle.** Update `glasses/plugin/buddy.js`, `glasses/plugin/plugin.js` and `glasses/test/buddy.test.mjs` with the explicit state, SDK calls, mirror, failure handling and recording-display tests. Cover ordinary transitions and retries in this commit.
2. **Refresh on wake.** Update `glasses/plugin/buddy.js` and the controlled poll harness in `glasses/test/buddy.test.mjs`. Limit caching to local messages, interrupt the outstanding poll for a fresh view and exercise reconnect races, failures, clicks and narration acknowledgements. Keep both existing event hooks wired to the same operation.
3. **Package and document once.** Bump only `glasses/plugin/manifest.json` from 0.1.1 to **0.1.2**. Replace skip-import and cached-wake guidance in `glasses/README.md` and `docs/GUIDE.md`. Explain that 0.1.0 retains preview, 0.1.1 retains paging with the prompt, and 0.1.2 adds blank idle. Use one signed-in Desktop Studio folder import, QR and matching-code pairing for the combined rollout. 060 currently needs no plugin import. Coordinate any overlapping guide wording with the orchestrator, retaining 060's calibration instructions. Keep generated packages and SDK files out of Git.

## Test plan

### Regression suite

Run `node --test glasses/test/*.test.mjs`. Extend the existing controlled `live()` harness to send actual draws through the production function. Record calls **and** maintain the last successful payload by ID, seeded with an old bordered secret and an unrelated third label. Fail on unexpected display methods. Hold or reject individual writes. Use explicit poll answers and versions for transition assertions. Update the scripted rig's synthetic final idle expectations separately so its `end` answer cannot prove a transition.

| Case | Required evidence |
| --- | --- |
| Paired startup, repeated idle | Exactly the two idle payloads above, no empty SDK string, no header, prompt, old text, outline or mirrored reply. ID 3 unchanged. Next poll echoes the actual idle version with `pages=1`. Same version adds zero calls. |
| Reply or note expires | Draw a bordered page with the next-page hint, then supply the phone's idle answer. Assert both replacements, mirror cleared and old page version during a held clear, idle version only after completion. Repeat with a note. Pair with existing JVM `GlassesTest.aReplyAndANoteExpire` for the real deadlines. |
| Wake and reconnect | Exercise both callbacks in Studio or a stubbed plugin run. After idle, clear a reseeded display even for the same version. After a reply expires offline, return idle and assert **no** cached reply write on wake. Wake during a held header and during retry sleep. No stale body, mirror update or echo may follow. A still-current page redraws with its original hint, geometry and version. Verify a late old poll, duplicate wake, real timeout versus intentional cancellation, and local pairing/error replay. |
| Failure and recovery | Fail first and second idle writes independently, including a failed wake refresh. Assert exact attempts, delays, no premature idle click/echo, null click after exhaustion, empty-cursor retry and successful recovery. Test explicit validation refusal, borderless generic fallback, rejected fallback, sanitized warnings and a later successful blank. Closed/replaced runtime still stops polling. |
| Leave idle | Primary single posts once with bearer and the real idle version, then Listening / Speak now appears. Other gestures do nothing. Separately push a reply and approval without a click. Assert restored outlines, both rectangles, status mirror and continued polling. |
| Active and private views | Keep unknown-state fallback, empty listening/thinking bodies, waiting and incognito placeholders, notes, pairing, off, unreachable and failed-start cases. Retain page-turn, stale-click, held/failed draw and narration tests. Adapt redraw tests to answer the forced GET before asserting completion. Verify the same page is re-echoed only after both writes, with no synthetic tap. |

### Package, simulator and CI

- Run `bash glasses/build.sh` in a disposable copy of the candidate's `glasses/` if local output must be preserved. The script verifies three pinned hashes. Run `python3 -m zipfile -t glasses/out/buddy-glasses.mmpkg`. Check manifest ID `app.buddy.glasses`, version 0.1.2, entry, unchanged permissions and bridge. Verify the archive manifest's generated `files` hashes against all five payloads and compare them with the built folder. Record the result in `verify.md`.
- Repeat the [pinned Studio probe](research.md) with the **candidate's draw function** routed through `StudioRuntime.dispatch` and `CanvasDeviceRenderer` in local headless Chromium. Measure nonzero green pixels for active, zero after idle, then nonzero on listening. In a separate pass compare the entire canvas with an ID-3-only reference after blanking. Disconnect, expire, reconnect and resume. Record calls, pixels, subscription survival and button delivery. Distinguish a direct runtime probe from Desktop Studio and the installed bridge.
- Check `git diff --check` and scope against the base. The orchestrator runs the approved 062 branch `build.yml` workflow and records the run and revision. Its helper job runs the plugin suite and the APK job runs `testGithubDebugUnitTest`, including phone expiry, stale-page, privacy and narration coverage. Packaging needs separate evidence.

### Pending physical verification

In `verify.md` keep `VERDICT: PARTIAL` until Nicholas checks the installed combined build. No device action during the pipeline. After the single import, confirm pairing remains legible, then inspect startup idle, expiry after the existing 60 seconds and note expiry after 10 seconds. Look for residual pixels at both rectangles, corners and header. Test one click from blank with the phone locked, an unsolicited reply, an approval over a reply, tap and narrated pages, notification coexistence, wake and reconnect before and after expiry. Confirm no stale text, accidental talk, missing events or interference with another app. Record any fallback warning and the bridge version without personal text. Combine with 060's physical fit check.

## Risks

- SDK success cannot establish that firmware erased the stroke, rendered whitespace invisibly or isolated the IDs. A rejecting bridge may show generic text. A disconnected or failing display can retain pixels until a write succeeds.
- Two label writes are not atomic. A write already handed to the bridge cannot be recalled. Serialization and a fresh authoritative view limit recovery to the current state.
- Revalidation briefly depends on the phone and may delay a narration echo. Existing network errors and manual paging remain available. Check timing on hardware.

## Open questions

None. The device checks are pending verification and do not block implementation.
