---
type: brief
feature: 062-glasses-clear-idle
created: 2026-12-19
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 062-glasses-clear-idle

## Ask (verbatim, never edit)
Clear the MemoMind display while Buddy is idle

## Goal
Nicholas: "When it's done and not in use, it still shows the big green text box and click to talk. Shouldn't it stop showing up when it's not in use?" and "Ok implement that as well then."
On the real MemoMind One, paired Buddy 0.1.1 works with narration and pages, but idle leaves a persistent outlined rectangle, Buddy header and Click to talk. On entering actual idle clear all Buddy pixels including both text regions and the border. Keep the plugin paired, polling and subscribed, so one click still starts talk and new status, approvals and replies appear again. No changes to existing timeouts or active display behavior. Preserve pairing instructions, errors, privacy, click-to-page and narration. No new settings, timers, app exits or power changes. Prefer smallest plugin-only solution. Verify what the pinned SDK and bridge actually support (empty text may be rejected; check clear scope, validation, box/border removal, redraw and reconnect). Avoid clearing other apps' content or leaving stale cached reply text visible. No blind assumptions. 
Done when: regression tests show idle on startup, reply expiry to idle, repeat idle, reconnect, failed write/retry, and idle to click/listening or incoming reply/approval. Assert real draw calls and absence of stale text and borders, preserve non-idle cases. Run plugin suite and package checks. Use simulator evidence if available, report hardware-only checks separately. Coordinate with concurrent 060 page fit (see ../buddy-fork-060/docs/features and ../.pipelines/060-measure.md, read only). One combined plugin reimport target, bump plugin version per repo practice, document upgrade and physical checks. Keep 058-061 isolated. No live phone, Mac or glasses changes. Only 062 branch pushes/CI approved. No PR, release, install or merge to main by pipeline agents.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->
