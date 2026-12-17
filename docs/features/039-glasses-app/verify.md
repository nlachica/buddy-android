# Verification: 039-glasses-app

Verifier, 2026-12-16. Branch `feat/039-glasses-app` at `a79314c` (last code commit `bd88ad7`; later commits are docs only).
Diff checked: `git diff origin/main...HEAD` without `docs/` (20 files, +1637/-12).

| Done-when item | Evidence | Result |
|---|---|---|
| 1. Plugin package builds on the phone from repo sources, with a script | `git archive HEAD glasses` into an empty `/tmp/v039`, `glasses/build.sh` there: fetched the pinned SDK files, wrote `buddy-glasses.mmpkg` (15723 bytes; `unzip -l`: manifest.json, buddy.js, index.html, plugin.js, style.css, vendor/gm-plugin-web-sdk.esm.js) and the plugin folder. Second run from the `.sdk/` cache also succeeded | PASS |
| 2. Served over MMAPP/1, import steps written | Not built (plan step 4): spike S1 showed Workbench refuses phone-served packages. Orchestrator decision in `decisions.md` ("code loop ended at round 3 ... F1 ... accepted"): install via Desktop Studio on N-MBP, which Buddy can drive (`bin/mac`). Steps in `glasses/README.md:16-26` and `docs/GUIDE.md:122`. Accepted deviation, not a failure | PASS (deviation accepted) |
| 3. Status and reply on the HUD (unit tests both sides) | `glasses/test/buddy.test.mjs`: 19/19 pass here (`node --test glasses/test/*.test.mjs`). `GlassesTest.java` (26 tests on `view`, states, priority, hidden/incognito, expiry, `v`) ran in CI. On glasses: pending | PASS |
| 4. Glasses click starts a voice turn (event path tested) | `Glasses.tap` tests in `GlassesTest`; Node tests for click posting. Real sender `ChatHub.sendTalk(text, true)` at `Glasses.java:492`; `HeadsetMic.start` unless `AudioRoute.picksInput` at `Glasses.java:452`; `Bubble.talk(Voice.Listener)` returns the start error (`Bubble.java:1873`). On glasses: pending | PASS |
| 5. Local only, token, off by default, buddy_settings | Route at `McpServer.java:375`, after the `remote` branches (`:352` returns for every remote caller). `Glasses.forget()` at bind (`McpServer.java:209`) and `stop()` (`:193`). `speakCard` skips the pairing card (`Bubble.java:3061`). Setting `glasses` in `SettingsTool.java:526` and in `keepsCard` (`:2092`); `SettingsCoverageTest` asserts default off. CSP `connect-src http://127.0.0.1:8765` only. Switch on Other devices (`OtherDevicesActivity.java:96`) | PASS |
| 6. CI green; GUIDE section | `gh run list`: run 49964097224 on `bd88ad7` (= the current code), `helper-tests` and `apk` (incl. F-Droid reproducibility) success; the new Node step is in `.github/workflows/build.yml:25`. GUIDE "MemoMind glasses" at `docs/GUIDE.md:116` and the security line at `:274` | PASS |

Plan steps: 1 spike done (decisions.md "spike results"); 2, 3, 5, 6, 7, 8 implemented as above; 4 dropped by the accepted
deviation (no `serve.py`, no ZIP with `web_bridge` files). Deviations from the plan are recorded in `decisions.md`
(origin `http://127.0.0.1:<port>`, no `createPage`, `MAX_TEXT = 280`, pairing socket stays a stranger).

Review findings: code-review rounds 1-2 all fixed (Coder responses, confirmed by round 3). Round 3 F1 (install needs a
computer) accepted by the orchestrator in `decisions.md`. Note: `brief.md`'s Clarifications section is still empty;
the acceptance lives only in `decisions.md`.

Not run here: JUnit (no Gradle on the phone; CI ran it), a Workbench import, anything on the glasses.

## Post-release checks (real phone and glasses, not failures)

From plan.md, "Pending until the release is on the phone":
1. Pairing card with "Read replies aloud" and "Answer cards by voice" on: not read out, mic stays off; deny, then approve; once with another card waiting.
2. Click and ask "what time is it": listening, thinking, reply on the glasses and spoken. Five times.
3. Another app in front, locked with screen on, screen off: `logcat -s BuddyGlasses` for silencing; the audio device set to the glasses (spike S7: auto picked the Arctis headset).
4. A card in a test chat shows as waiting and clears once answered.
5. Click during a phone call: nothing starts.
6. Tailscale: `/glasses/state` on the Tailscale address gives 404 (connection refused counts as "no listener", not a pass).
7. Off, on, restart Buddy: the plugin says off, asks to pair, re-pairs with one click and one tap.
8. An hour of wear: battery use of Buddy and MemoMind.

Also: the text size that fits (`Glasses.MAX_TEXT`), and whether Studio accepts the id `app.buddy.glasses` (else rename to
`app.buddy.spike039` in `glasses/plugin/manifest.json`).

VERDICT: PASS
