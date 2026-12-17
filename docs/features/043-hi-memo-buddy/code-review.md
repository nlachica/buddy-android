# Code review: 043-hi-memo-buddy
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (claude-opus-5-5)
Scope: `origin/main...HEAD` (merge-base 99f040c; local `main` is stale and would pull in 039's files), i.e. the five code
commits 28552f9..15aae4b: `WebSocket`, `GlassesLink`, the `McpServer` hook and helper visibility, `glasses/key` in
`SettingsTool`, `Prefs`, strings, GUIDE, PRIVACY, tests. CI run 49971585133 on 15aae4b: `helper-tests` and `apk` green.

Checked and found sound: hook sits after every `remote` branch and after 039's `/glasses/`, and excludes `/llm/` and
`/mcpx/` (no other local `/chat/completions` route exists); no key means 401 on POST and on the upgrade before the 101;
`MessageDigest.isEqual` compares; `serve` swallows everything so McpServer's `Log.w` never sees parser text; log lines
hold only fixed words, flags and a name-shaped method. RFC 6455 reader: length checked before allocation, minimal
length encodings enforced, control frames ≤125 and unfragmented, pings inside fragments, negative 64-bit lengths caught
by `n <= 65535`. Writer queue capped at 256 frames / 1 MB, overflow aborts via the timer thread, connect deadline on the
same thread, reader interrupts the writer, `writer.join` bounded on the happy path. Lock order is runs → Answer →
Connection everywhere, no reverse path. Phone turn: all state on the main thread, `release()` runs before the flags are
reset so a handed-over turn isn't ended twice, stale `checkEnd` posts are harmless (null / RUNNING), the wake lock is
time-bounded and released with `isHeld()`, `ses.watch` is set before any reply can arrive and cleared one main-thread turn
after ChatHub's own end check. `glasses/key`: copy → save → close order, digest snapshot blocks an overwrite during the
card, the key is never in the card, read or result, `keepsCard` covers it, `set` runs on main (clipboard and
`closeAll` are cheap there). Tests cover T1-T6 as the plan lists them.

F1 [minor] Progress phrases end up in the final answer on paths that only deliver the end - `GlassesLink.java:420-444`:
`Answer.text` appends every text, the 6 s "Working on it." and "Buddy needs your OK on the phone." included, to `all`;
a non-streaming POST sends `all` once at the end, and the WS `final` carries `all` in `message`. If the app turns out to
use a non-streaming POST, or to speak only the final, every turn over 6 s is heard as "Working on it. <answer>" after
the fact (and the card phrase after the card is long gone). Reachable on any >6 s turn on those paths; cosmetic, no
loss. -> Leave as is until P3's wire record says what the app speaks; if it's final-only or non-stream, give
`Reply.text` a progress flag and keep those phrases out of `all` (still sent as WS/SSE deltas). Note it in verify.md's
wire record so it isn't forgotten.

F2 [nit] `GlassesLinkTest.java:372` "Buddy's own token and a run token refused" uses the placeholder strings
`buddy-token`/`run-token`, so it proves only "wrong token". The property holds by construction (GlassesLink compares
against `glasses_key` alone and the hook returns before McpServer's token logic), so no change is needed beyond knowing
the test doesn't exercise it.

VERDICT: APPROVE
