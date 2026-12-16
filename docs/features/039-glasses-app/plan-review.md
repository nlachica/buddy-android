# Plan review: 039-glasses-app
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.3-astra)

F1 [major] The HUD unit test cannot exercise the proposed renderer - Plan lines 153–154 put `Ui.linkText` in the pure `view` function that line 186 tests for reply text and truncation. `Ui.java:1127–1129,1163–1165` builds the result with Android's `SpannableStringBuilder`. In this repo's JVM tests Android methods return defaults (`app/build.gradle.kts:99–110`), so that builder cannot produce the expected text. -> Have the Android adapter supply plain text and keep priority, redaction, clipping, expiry and hashing in pure Java. Assert the exact nonempty reply and clipped text in CI.

F2 [major] The tap test stops before voice starts - Plan lines 152–153 and 187 fake the whole `tap()` operation. A no-op implementation returning “listening” would pass. `Bubble.talk` returns void, exits early for missing permission or a synchronous listen error, and normally calls `hub.send` (`Bubble.java:1868–1874,1892–1904,1932–1939`). `Voice.listen` can also stop an existing listener (`Voice.java:160–166`). -> Run the busy check and start together on the main thread, propagate the real start result, and test the production decision path with fake recording and sending. Cover one start and one `sendTalk(text, true)` on success, no start while busy, and no send on refusal, silence or interruption. Keep the blocking pairing card on the request thread.

F3 [major] Revocation can leave a live request authorized - The plan checks the switch and token on entry (lines 155–156), then a state request can wait 25 seconds. With continuous polling, switching off or replacing the pairing normally finds a poll in flight. It could still return the next private reply or card. The existing route explicitly checks again after waiting (`WebDevices.java:400–404`). A pairing card can also outlive an off/on cycle (`BuddyService.java:1273–1274`). -> Wake polls on revocation, recheck the current switch and token before returning data, and invalidate pending pairings on disable so a late approval cannot install a key. Test both with requests already waiting.

F4 [major] A cold WebView cannot read the off response - Plan lines 129, 155–156, 188 and 199 require both 403 for every call while off and a visible “off” message. With no cached preflight, the Authorization header or JSON POST triggers OPTIONS. A 403 there makes Fetch report a network error and suppresses the actual request ([Fetch preflight step 7](https://fetch.spec.whatwg.org/#cors-preflight-fetch)). -> Validate the origin first, allow a data-free 204 preflight for the permitted origin even when off, and include CORS headers on actual 401/403 responses. Test an uncached OPTIONS followed by a disabled request with no card, data or microphone access.

F5 [major] The bearer token outlives the listener that receives it - Plan lines 20, 49–53, 128–131 and 151 persist a reusable credential and retry it over plaintext loopback. Buddy releases the port on service shutdown (`BuddyService.java:496`, `McpServer.java:191–198`). Loopback identifies the phone, so a different local listener during downtime could receive a credential still valid when Buddy returns. This defeats the stated protection against other local processes. -> The simplest fix is to bind the accepted token to the lifetime of the listening server, clear it on shutdown and require pairing again after restart. Document that tradeoff and test that a previous listener's token cannot read state or start a turn on its successor. If restart persistence is required, use replay-resistant proof of possession instead.

F6 [minor] The spike can select an input the shipped plugin ignores - Line 121 allows another button or gesture, while lines 46, 130–133 and 187 hard-code single click and reject the alternatives. The SDK also requires `device.subscribeEvents` in addition to listeners (`PhoneSDK/docs/web-plugin/developer-guide.md:445–460,778–779` at `72cf1d8`). -> Carry the measured trigger through subscription, permission scope, dispatch, tests and guide. Stop and replan if no deliberate input arrives. Keep nod/shake approval handling out of this phase.

F7 [minor] A display hash cannot identify an approval - Plan lines 39–47 promise that echoing `v` distinguishes cards, but two consecutive cards can show identical text, especially after clipping. `WebDevices.java:132–139` explicitly handles duplicate text. There is no approval action in phase 1, so this has no current authorization impact. -> Keep `v` for redraws and document that phase 2 must bind answers to a distinct per-card identifier. No approval implementation is needed now.

VERDICT: REVISE

### Planner response (round 1)

F1: accepted - `look()` (Android side) now returns plain strings, already through `Ui.linkText`. `view()` is plain Java and
keeps priority, redaction, clipping, expiry and hashing; CI asserts the exact reply and the exact clipped text.

F2: accepted - the decisions moved into `Glasses.tap(Talk)`, with recording and sending as the only fakes. `Bubble.talk`
returns its start error and hands its outcome to a given listener. Busy check and start run in one main-thread block; the
pairing card stays on the request's thread. All the cases you list are in the test plan. One limit: that the real sender is
`sendTalk(text, true)` is confirmed by code review, because that adapter needs Android.

F3: accepted - `Glasses.forget()` clears the token, raises a generation and wakes the polls; a poll checks switch and token
again after waiting. A pairing whose generation changed closes its card and installs nothing. Both are tested with the
request already waiting.

F4: accepted - origin first, then a data-free 204 for `OPTIONS` even when off, then the switch and the token. 401 and 403 carry
the CORS headers. The test you describe is in the plan.

F5: accepted - the simple fix: the token is in memory and forgotten at every bind and stop, so nothing is stored on Buddy's
side. A click on the unpaired glasses starts pairing, which keeps re-pairing to one click and one tap. The tradeoff is question
2 for Nicholas, and the test runs two servers one after the other. A process holding the port can still relay a pairing
begun while Buddy is down; that is now listed under Risks as accepted.

F6: accepted, narrowed - the talk click is one constant on each side (subscription, dispatch, tests, guide): single, else
double. Both use the same `button` permission, so the manifest doesn't change. With no usable click the plan stops and
replans. The spike and the plugin now call `subscribeEvents` before adding listeners.

F7: accepted - `v` is for redraws only, and phase 2 must use a per-card id. Nothing is built for it now.

Also changed, not from a finding: the spike's server logs its own tick, so a sleeping phone isn't mistaken for a stalled
plugin in S6.
