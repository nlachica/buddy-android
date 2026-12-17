# Decisions: 039-glasses-app
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-16 - A spike on the real glasses comes first and gates the rest
- Options: build Buddy's side and the plugin, then test after release; spike first.
- Choice: spike first (orchestrator's instruction). Import, loopback access, background and locked running can each sink
  the design, and none of them needs Buddy code to test. The plan lists what each result changes.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - Stock GM Web Bridge and our own phone plugin, no glasses code
- Options: own `.gmp` in C; the stock Web Bridge; Buddy speaking the documented Bluetooth protocol itself.
- Choice: the stock bridge. It already draws text and forwards clicks and gestures, and needs no RISC-V toolchain on the
  phone. Buddy's own Bluetooth connection is the fallback to offer if the plugin stalls in the background.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - Route on McpServer's loopback port, long poll with a content hash
- Options: own server and port; `/web/*`; `/glasses/*` on McpServer. Version counter or content hash.
- Choice: `/glasses/*` before the general token check and after the Tailscale branches: it reuses the header, stranger
  and long-poll handling, and can't be reached remotely. A hash resyncs after a restart or a frozen page, and skips
  redraws that change nothing.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - The plugin gets its token through a pairing card
- Options: baked into the package; pasted from Settings; a code on the plugin's page and a phone-only card in Buddy.
- Choice: the card, as Other devices pairs. A token in Buddy's Linux could be read by any agent there, which could then
  start the microphone and, in phase 2, approve its own cards. Buddy keeps the hash; switching off forgets it.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - A click sends like "hey buddy", through Bubble.talk
- Options: `Bubble.assist()`; `WakeWord.onWake`; a spoken variant of `Bubble.talk`.
- Choice: the variant, with `ChatHub.sendTalk(text, true)`. `assist()` opens a panel while a chat runs or a card waits, and
  `onWake` only works with the wake word switched on.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - Generic event call, only the button for now
- Options: `/glasses/talk`; `/glasses/event` whose meaning Buddy decides.
- Choice: the event call, carrying the `v` on screen, so phase 2 can add nod/shake and tell which card was meant. The
  plugin doesn't subscribe to head gestures until then.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - SDK files are fetched at a pinned commit, not committed
- Options: commit them; MemoMind's DevKit ZIP; six files at `72cf1d8` with pinned SHA-256.
- Choice: the six files. Buddy's repo is public and MemoMind's terms cover the SDK; the DevKit ZIP is still Bridge 1.0.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - The glasses token lives as long as Buddy's listener (changes "the plugin gets its token through a pairing card")
- Options: keep the token's hash across restarts; in memory, forgotten at each bind and stop; signed requests.
- Choice: in memory. With Buddy down, another local process could take the port and collect a token that still works later
  (plan review F5). Cost: pairing again after a restart, so a click on the unpaired glasses starts it. Signed requests avoid
  that but need more code; Nicholas is asked.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - The click's decisions are plain Java in Glasses.tap, Bubble.talk only starts and reports
- Options: fake the whole tap in tests; a "spoken" variant inside `Bubble.talk`; a small `Talk` seam under `Glasses.tap`.
- Choice: the seam. Busy, start error, silence and cut-off are then tested without a phone (plan review F2), and `Bubble.talk`
  only gains a return value and an optional listener. The words still go out with `ChatHub.sendTalk(text, true)`.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - The talk click is single, else double; `v` never identifies a card
- Options: any input the spike sees; a button click only.
- Choice: button clicks only, one constant on each side. Long press closes the plugin, head movements need a guard against
  false starts, so with no usable click the plan stops. Phase 2 gives cards their own id, as two can read the same.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - The glasses pairing card is never read aloud or answered by voice
- Options: as other cards; silence every phone-only card; only this one, by a flag passed down to `Card` or by its text.
- Choice: only this one, by its text (`Glasses.cardText`, checked first in `Bubble.speakCard`). Read aloud, it would open the
  microphone for a caller without a token and take a "yes" from the room without the codes being compared (plan review round 2,
  F2). Silencing all phone-only cards would also change payments, which nobody asked for. The text holds the code, so it
  tells the card apart, and another card with the same text would only stay silent.
- By: Planner (claude-fable-5-2)

- 2026-12-16 (orchestrator, Nicholas prefers small calls decided for him): Questions for Nicholas answered with the planner's
  recommendations: glasses show the Talk chat / hey-buddy replies plus approval cards from any chat; re-pair after a Buddy
  restart (no signed requests). He can change either later.

## 2026-12-16 spike results (S1-S4)
- S1 PASS: import works only via Desktop Studio signed in with Nicholas's developer account (ownership check is server-side by manifest id). Studio on N-MBP, workspace ~/memomind/plugin-open-platform, plugin at PhoneSDK/examples/buddy-spike (manifest at that folder's top level), paired with GM Web Bridge v2; QR at 192.168.1.68:18765. Phone-served MMAPP/1 import is refused ("only accessible to its developer").
- S2 PASS: plugin runs in a Gecko 146 WebView (Android 16), origin http://127.0.0.1:<random port>; CORS preflight + GET/POST to 127.0.0.1:18790 work with Bearer auth.
- S3 PASS (partial): Nicholas sees the marker text on the glasses. Character/line limits not measured yet.
- S4 PASS: button single, double and release events arrive; nod = imuGesture headLower; shake = left/right. Single click is usable for talk.
- S5 PASS: Keep in front, screen on, 18:15-18:39: 25 acks, one per marker (markers every 60 s), no gap over 61 s.
- S6 PASS: phone locked, screen off, 18:40-18:56: 15 acks, one per minute throughout; a glasses click at 18:45:57 arrived (single). Background and locked delivery work without Unrestricted battery.
- S7 PASS (text): after a "hey buddy" voice turn the marker text stays on the glasses. Nicholas heard no spoken reply: audio_device is auto and picked the Arctis Pro Wireless headset, so replies may not have gone to the glasses. The guide must tell him to pick the glasses as audio device (or auto must prefer the glasses while they're connected); check during verify.
- Spike verdict: all checks pass; go on with step 2 as planned. Talk = single click.

## 2026-12-16 - Coder: no MMAPP/1 install server (step 4 not built); the import is Desktop Studio
- Options: build `serve.py` as planned; skip it and document the Studio route the spike proved.
- Choice: skip. Spike S1: "Phone-served MMAPP/1 import is refused (only accessible to its developer)"; the Workbench import works
  only from Desktop Studio signed in with Nicholas's developer account. A server that can't import anything is dead code, and the
  web_bridge files and ZIP it needed (build.sh) are dropped too. `glasses/README.md` has the Studio steps. This leaves brief
  done-when 2 ("a script in Buddy's Linux serves it over MMAPP/1") unmet: see `## Coder blocker` in plan.md.
- By: Coder (claude-sonnet-5-5)

## 2026-12-16 - Coder: the plugin's origin is `http://127.0.0.1:<port>` (measured), not `https://<id>.plugin.invalid`
- Choice: the plan's step 5 origin check used a guess. S2 measured `http://127.0.0.1:<random port>` (Gecko 146). `Glasses` accepts
  exactly `http://127.0.0.1:<digits>` and `http://localhost:<digits>`; a missing or other Origin gets 403 with no CORS headers.
  This does not authenticate anything (any local page has such an origin); the token does.
- By: Coder (claude-sonnet-5-5)

## 2026-12-16 - Coder: small calls the plan left open
- `plugin.js` does not call `display.createPage` (the spike drew with `updateText` alone and it worked on the glasses).
- Boxes never get empty text (updateText refuses it, and "does a `" "` blank a box" was not measured): idle shows "Click to talk",
  listening "Speak now", thinking "...". No blank-box assumption.
- Text limit `Glasses.MAX_TEXT = 280` characters: S3 did not measure how many fit. One constant; set it after the on-glasses check.
- The plugin id is `app.buddy.glasses`. Spike S1 says ownership is checked by manifest id on MemoMind's server: if Studio refuses a
  new id for Nicholas's account, rename it to the spike's (`app.buddy.spike039`) in `glasses/plugin/manifest.json`.
- Event shape: `/glasses/event` gets `{event:"button", action:"single", v}`; the plugin sends the SDK's button `data`
  (`{button:"primary", action:"single"}`) to `press()`, which maps it. Pairing refused: 403 `{error:"denied"}`, 409 `busy` when
  one is already waiting, 503 `busy` when the main thread didn't answer a poll.
- "Reply stays 60 s after the run ends" uses `Session.updated` (set when a message lands) as the end time.
- The pairing request's socket stays a "stranger" in McpServer (only a request that shows a valid token is made `known`): under a
  flood of 32 other strangers it could be dropped, and its card then closes. The plan's "known once a card is up" is not built.
- Logging goes through `Glasses.logger` (tests replace it; the harness without Gradle has no Android `Log`).
- Bubble.talk's new return value and listener, and `speakCard`'s skip of the pairing card, are in the step 5 commit with
  `Glasses.java` (it would not compile without them); the McpServer route, `Glasses.forget()` at bind/stop and `Voice.screenHold`'s
  signal are step 6.
- By: Coder (claude-sonnet-5-5)

## 2026-12-16 orchestrator: code loop ended at round 3 (exit 3), only F1 left
F1 (install needs a computer) is accepted, not fixed. The spike (S1) proved MemoMind's server checks app
ownership, which only Desktop Studio signed in with Nicholas's developer account grants. Nothing on the
phone can do that. Nicholas already imported via Studio on his Mac, and Buddy can now drive the Mac itself
(bin/mac: screenshots + clicks over SSH), so the one-time Studio import costs him only the QR scan.
Acceptance test for import: package built here, imported through Studio on N-MBP, scanned on the phone.
