# Research: 062-glasses-clear-idle
<!-- Researcher writes here. Sources on every claim. -->

### 2026-12-19 · Baseline c6c882ba

## Summary

- The phone already reports explicit idle after expiry. Listening and thinking also have empty text, and unknown states currently share the idle fallback. Text alone cannot distinguish them (`Glasses.java:527–535`, `glasses/plugin/buddy.js:6–20`).
- The visible prompt comes from `screen`. The outline comes separately from body ID 2, border 1, radius 8. Status ID 1 has no border (`glasses/plugin/buddy.js:12–19`, `glasses/plugin/plugin.js:19–23`).
- The pinned JS API exposes page close and rebuild, no per-ID delete. Both cleared **all** Studio content, including a third test label. Cross-app isolation on the phone is (unverified) (SDK and probe below).
- Studio rejected an empty string. Updating both existing IDs with one ASCII space each and zero border/radius left zero green pixels while retaining the two objects. A separate ID survived (probe below).
- Idle has a real version. A click with an unknown display version is suppressed, and a stale version is ignored by the phone (`buddy.js:112–123`, `Glasses.java:509–515,672–688`).
- Reconnect and runtime resume replay cached content independently of the poll. Repeating a successful version skips the normal draw (`plugin.js:30–35`, `buddy.js:40–48,85–92`).
- 060 plans phone-only paging with unchanged geometry and plugin 0.1.1. The 062 brief calls for one combined reimport and a plugin bump (`../buddy-fork-060/docs/features/060-glasses-page-fit/plan.md:13–22`, `../.pipelines/060-measure.md:1–9`, `brief.md:15`).

## Repo map

Plugin paths below are relative to `glasses/plugin/`. Phone references use `app/src/main/java/app/buddy/assistant/Glasses.java`.

- `Glasses.java:35–41,145,305–310,527–540,799–845` sets 60 s replies, 10 s notes and 25 s polls. Page turns refresh expiry, cards cover replies, and the poll wakes for expiry or change. Hidden approvals and incognito replies return placeholders. The response carries `v,state,text`.
- `buddy.js:29–53,66–92` serializes writes. It sets `cur` before enqueueing, commits `drawnV` after success, retries twice at 1 s, then marks the display unknown. A failed poll draw resets the poll cursor. Standalone redraw does not reset it. Local messages use version `''`. Pairing, off, unreachable and start failures have independent messages (`buddy.js:64–84,94–124`).
- `plugin.js:9–35` awaits two SDK calls in order then mirrors their strings in the app. Closed/replaced runtime errors mark the loop dead. Button and connection subscriptions precede polling. The phone tracks successful poll echoes and the final narration guard (`Glasses.java:683–694,816–832`).
- `glasses/test/buddy.test.mjs:3–46,54–64` injects a fake draw and synthesizes an extra idle with version `end` when answers run out. Its idle and unknown-state expectations match today. The controlled harness holds/fails draws and exercises stale clicks, reconnect and narration (lines 279–410). Neither harness checks SDK rectangles or borders.
- Baseline commands in this checkout, Node v24.22.3, `node --test glasses/test/*.test.mjs` → 31 passed, 0 failed. In a temporary `git archive HEAD glasses` with the three pinned files copied from `/tmp/mmsdk` into `glasses/.sdk`, `bash glasses/build.sh` → `app.buddy.glasses 0.1.1`, 6 files, 16,066 bytes. Python `zipfile.ZipFile(...).testzip()` → `None`. Build verifies hashes and replaces `glasses/out` (`glasses/build.sh:8–32`).
- `manifest.json:2–21` declares bridge 2.0, display, button/connection, network and storage. Commit `b27d8bb3` bumped the plugin for 051. Current skip-import guidance and Desktop Studio folder/QR pairing steps are in `glasses/README.md:6–12,49–59` and `docs/GUIDE.md:124–135`.

## Prior art

SDK paths refer to [MemoMind 72cf1d8, 2026-12-15](https://github.com/memomind-open/plugin-open-platform/tree/72cf1d8c32f5c15c68f7cb0d3d9e742438833702) (`git -C /tmp/mmsdk log -1 --format='%H %cs'`, matching `glasses/build.sh:8–13`). PhoneSDK paths below omit `PhoneSDK/`.

- `examples/life-desk/vendor/gm-plugin-web-sdk.esm.js:734–748` lists display and event methods. `docs/web-plugin/developer-guide.md:312–344,431–433` specifies nonempty UTF-8, ID reuse, border zero disables stroke, and rebuild clears the page. `packages/bridge-contract/src/permission-policy.js:20–29` maps these calls to display.
- `packages/studio-runtime/src/index.js:93–96,145–188,412–423,571–575` checks foreground and connection, rejects zero length without trimming, accepts an empty rebuild list and clears before processing operations. Close clears without unsubscribing. `packages/device-renderer/src/index.js:48–62,88–124` resets the entire framebuffer and text map on clear. Updates replace one map entry and repaint, stroking only positive borders.
- `GlassSDK/docs/HUD_PROTOCOL.md:87–98` defines channel 1 clear and 4 delete. `GlassSDK/examples/web_bridge/plugin.c:222–255,265–308,336–347,849–868,902–904` cleans the bridge root and all slots on clear, reuses matching ID/type on text updates, reapplies border width and radius and replaces the LVGL label string. Disconnect resets frame activity without clearing the scene. This source does not establish the installed phone's mapping of page calls to channels.

**Local simulator evidence, 2026-12-19.** Headless Chromium 156.0.8078.79 `--dump-dom`, pinned StudioRuntime.dispatch and CanvasDeviceRenderer loaded via import map, display and button/connection granted. Counted nonzero green pixels via canvas getImageData at Buddy's rectangles (`plugin.js:21–22`). Direct runtime probe, outside Buddy and Desktop Studio.

| Operation | Observed output |
|---|---|
| Draw Buddy / Secret, then try empty body | 3,939 green pixels initially, then INVALID_REQUEST |
| Update IDs 1 and 2 with U+0020, border and radius 0 | IDs 1,2 retained, 0 green pixels |
| Add ID 3 “Other”, repeat both blank writes | 257 green pixels before and after, IDs 1,2,3 |
| closePage, then draw Listening / Speak now without createPage | No IDs and 0 pixels, then IDs 1,2 and 4,228 pixels |
| Disconnect, attempt status update, reconnect | DEVICE_DISCONNECTED, 4,228 pixels retained |
| rebuildPage with empty operations | No IDs and 0 pixels. Subscription count stayed 1 throughout |

## Constraints and risks

- Two writes can fail between labels. Cached replay can precede fresh state, including after expiry while disconnected. A failed redraw blocks clicks until a successful write (`plugin.js:19–32`, `buddy.js:35–48,85–92,112–119`, `glasses/README.md:27–29`).
- ID matching in the example bridge uses no app identifier. Actual ID isolation, whitespace handling by the installed phone, physical border removal, notification coexistence, wake/reconnect and first-click behavior on MemoMind One remain (unverified). The SDK distinguishes acknowledgement from visible output (`GlassSDK/examples/web_bridge/plugin.c:235–255`, `PhoneSDK/docs/web-plugin/developer-guide.md:341–344,431–433`, `glasses/README.md:31–37`). No live device checks per `brief.md:15`.
