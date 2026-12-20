# Code review: 062-glasses-clear-idle
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (claude-opus-5-5)
Checked: brief, plan, decisions, `git diff main...HEAD`, full `buddy.js`/`plugin.js`, the phone's `Glasses.view`/`state`/`press`
(idle v is a non-empty hash, so `local`/`fresh` never mistake idle for a local message). `node --test glasses/test/*.test.mjs`:
46/46 pass on Node 24.22.3. `git diff --check main...HEAD -- glasses` clean. Traced: wake during GET, during a held label, during
retry sleep, during a queued (not started) draw, during backoff/off sleep (local replay, poll untouched), timeout vs wake abort
(including abort while `r.json()` is pending: the `poll !== request` and `request.signal.aborted` guards both hold), stale abort
listener after a completed draw (cannot fire: the controller is replaced synchronously after `await show`), click during a
same-version forced redraw (old completed version, phone revalidates by design), INVALID_REQUEST fallback after wake (rethrown,
no write). No correctness, privacy or done-when gaps found.

F1 [nit] Exhausted idle warning repeats every cycle - glasses/plugin/buddy.js:60. While the display keeps refusing writes (e.g.
glasses away but plugin running), the existing failed-write loop (3 attempts, 2 x 1 s, then an immediate empty-cursor poll) now
also logs "Buddy: idle display write failed" every ~2 s. Fixed text, no content, so no privacy impact; just console noise.
-> Optional: warn only on the first exhausted idle write until a draw succeeds. Fine to leave.

F2 [nit] Wakes in separate tasks are not coalesced - glasses/plugin/buddy.js:130-136. `onConnection` and `lifecycleChanged
running` usually arrive as separate events; the second wake finds the first fresh GET (or its draw) in flight and aborts it,
costing one extra `v=` GET and possibly a repeated pair of writes. The same-tick case is coalesced and tested. Reachability:
common on reconnect; impact: one redundant request/draw, converges to the current view, no stale text. -> Optional: skip the
abort when `v === ''` and the current poll was started by a wake. Fine to leave.

VERDICT: APPROVE
