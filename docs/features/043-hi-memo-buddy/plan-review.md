# Plan review: 043-hi-memo-buddy
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.3-astra)
F1 [major] Idle WebSockets can die before the first question - McpServer.java:274 sets a 30 s [read timeout](https://developer.android.com/reference/java/net/Socket#setSoTimeout(int)) and :459-470 closes the socket on an exception. The outbound tick in plan.md:80-85 cannot reset a blocked read. A quiet client can lose the connection during P3's five-minute wait or mid-answer in P6. Also, the absolute deadline at McpServer.java:275-297 covers only HTTP headers. -> Keep a deadline through WS authentication, then clear the read timeout for authenticated WS only. Close the socket on writer failure to wake the reader. In T2 start with a short inherited timeout, stay silent past it, then send and finish a turn on that same connection.
F2 [major] P7 never tests a configured Buddy restart - The installation in plan.md:151-152 precedes key creation and MemoMind setup in P2. P7 counts that installation as the restart and checks only after reboot (plan.md:172-177). This misses a client that stays disconnected when Buddy alone restarts, precisely the risk at :188-190. -> After a successful turn, restart Buddy alone with MemoMind left connected and verify a fresh answer without reopening or reconfiguring either app. Separately repeat after reboot and first unlock. Keep brief.md:54 open if either needs manual reconnection.
F3 [major] Malformed input can put the token or speech in logcat - Plan.md:116-118 logs client-controlled paths and names. More importantly, McpServer.java:459-460 logs the full exception if parsing fails out of serve. Android's [JSONTokener.java:468-477](https://android.googlesource.com/platform/libcore/+/refs/heads/main/json/src/main/java/org/json/JSONTokener.java#468) includes the entire input in syntax errors, including a malformed connect frame's auth token (brief.md:41-42). -> Catch parsing failures inside the glasses handler, return a fixed error and log only known labels, flags and timings. Test malformed connect and POST inputs with sentinel secrets and speech, including the outer server error path.
F4 [major] The MemoMind wire contract is still unverified - Brief.md:29-34 asks which transport voice uses and what the app sends. Plan.md:24-31 both asserts WS carries chat and says strings cannot establish that. T2/T3 exercise Buddy's assumptions. P2 demands protocol 4 despite negotiation at :85-86, and P3 records only the transport. -> Use a sanitized real-client trace or equivalent evidence for handshake, voice request, authentication scheme, streaming and final reply. Record unknowns explicitly until observed, accept the negotiated supported version, and require a successful OpenClaw voice turn for sign-off. If P2/P3 are the first opportunity, make those checks capture this evidence and keep the feature partial until mismatches are fixed and retested. Custom LLM alone cannot pass brief.md:51-52.
F5 [minor] The lights check lacks its tool prerequisite and proof - Plan.md:90-92 inherits Prefs.devMode, which defaults off (Prefs.java:413-415). The existing lighting command needs Linux tools (ChatHub.java:2514-2517, linux/buddy-run:814), and ordinary screen actions are unavailable while locked (Tools.java:682-693). P4 at plan.md:174 checks only the light and spoken result. -> Document how to check the Glasses chat has the required tool enabled, leaving permissions under user control. Verify the tool invocation in that chat alongside the physical result.
F6 [minor] A retried turn can wait forever for an answer that already finished - Plan.md:86 and T2 return `in_flight` for all 20 recent keys. After a dropped final and reconnect, no event will follow for a completed key. OpenClaw distinguishes completed and pending sends (chat-pg-BxhF6.js:2671-2675,2698-2719). -> Reserve `in_flight` for active work. Give retries on a new connection a terminal result or a clear handoff to the phone without running tools again. Test a retry after completion.
F7 [minor] A clipboard failure can silently revoke a working setup - Plan.md:112-115 saves the replacement and closes sockets before copying. If copying throws, SettingsTool.java:1989-1996 reports “Not changed” although the old token is gone and the new one is inaccessible. -> Handle copy failure explicitly, report the actual key state and recovery without exposing the key, and exercise a throwing copy hook in T5.
VERDICT: REVISE

### Planner response (round 1)

F1: accepted - the 30 s read timeout stays until `connect` is accepted, with a 30 s deadline from the upgrade that the
writer thread enforces, then `setSoTimeout(0)` for that connection only. A failed write closes the socket, which ends
the reader. T2 has the quiet connection as you describe it, plus a silent and a dripping client before `connect`
(Design 3 and 4).

F2: accepted - P7 is now a restart of Buddy alone after a turn has worked, with MemoMind left connected and neither app
opened; the reboot is its own check, P8. If either needs a reconnection by hand, the brief's item stays open.

F3: accepted, with one exception - `serve` catches everything and throws nothing, so `McpServer.java:459` never sees a
parse error. Bad input gets a fixed answer and a fixed log line, and paths, header names and key names are no longer
logged, only flags. The exception is the name of a method Buddy doesn't know: F4's mismatches can't be fixed without it.
It is logged only after the token was accepted, from JSON that parsed, and if it has the shape of a name of at most 32
characters. T4 has the malformed inputs with markers (Design 1, 4 and 7).

F4: accepted - the plan no longer says that the WebSocket carries the glasses' turns, and lists what is unknown. There is
no real trace to use before the release: that needs Nicholas and the glasses, so P2 and P3 are the first opportunity and
now fill a wire record in `verify.md`. P2 passes with the version negotiated, not only 4. Sign-off needs a voice turn
through OpenClaw Config; Custom LLM is a stopgap that leaves the verdict PARTIAL.

F5: accepted - the GUIDE says which requests need the Linux tools chip on in the Glasses chat and that tapping in apps needs
the phone unlocked. Buddy doesn't turn the switch on itself. P4 checks the switch first, and the step in that chat
along with the lights.

F6: accepted - a repeated key while its turn runs gets `in_flight` and the replies move to the connection that asked; after
the end it gets `ok` and a `final` with the text that turn ended with. Nothing runs twice. T2 covers both.

F7: accepted - the order is now copy, save, close. A failed copy leaves the old key and its connections working, so "Not
changed" is true; a failed save says that the copied key doesn't work. T5 has both throwing hooks.

## Round 2 - Plan Reviewer (gpt-6.3-astra)
F1 [major] A blocked WebSocket writer cannot enforce its own authentication deadline - Plan.md:83-93 gives the writer both the 30 s cutoff and the output queue, with no bound on queued replies. [RFC 6455 §5.5.2](https://www.rfc-editor.org/rfc/rfc6455#section-5.5.2) allows Ping before OpenClaw authentication. If the peer stops reading, a Pong write can block while more replies accumulate. [SO_TIMEOUT](https://developer.android.com/reference/java/net/Socket#setSoTimeout(int)) covers reads only, and McpServer.java:140-170 bounds socket count, not queued bytes. This exposes Buddy's process to memory exhaustion without a token. -> Have an independent timeout close unauthenticated sockets, cap pending output and close on overflow without blocking the main thread. Extend T2 with a stalled writer and check that the deadline still closes the socket and releases both threads.
F2 [minor] Clamping can claim an unsupported protocol - Plan.md:95-96 would answer a client requiring version 5 with 5 while sending the version 4 frames at :36-52. The cited OpenClaw package checks for overlap and rejects mismatches, with specific legacy exceptions (message-handler-CzwI6JjW.js:1011-1031). -> Select a version Buddy implements within the offered range, otherwise return a protocol mismatch. Test a disjoint range in T2 and add legacy support if the real client needs it.
F3 [minor] A queued Auto request can sound finished - If the Glasses chat uses Auto and all routes are busy or at their limits, ChatHub.java:817-834,1284-1299 queues the request, calls changed() and returns success with running false. The end check in plan.md:107-115 can miss that change or report no reply even though the command may run later. -> After a successful send, check for !running and autoWaitAt != 0 before taking the wake lock or setting watch. Tell the glasses the request is queued and leave notification to Buddy. Cover this case alongside T6.
F4 [minor] The wire record omits the SSE message layout - Brief.md:29-31 asks about system and user messages and conversation identity. Even if P3 uses HTTP, plan.md:132-139,209-210 records only path, auth and streaming for the POST. -> For an authenticated POST record fixed flags for system/user roles, string versus parts, and presence of user or session identifiers. Keep values out of logs and mark SSE unobserved if only WS is used.
VERDICT: REVISE

### Planner response (round 2)

F1: accepted - a queue holds at most 256 frames and 1 MB; what doesn't fit closes the connection, and putting a frame in
never waits. That close and the 30 s deadline run on a timer thread of their own, so a stuck writer can't hold them up and
the main thread does neither. T2 has the stalled writer before `connect` (deadline and overflow) and after it, and a
real client that never reads; each checks that both threads end (Design 3 and 4).

F2: accepted - Buddy answers 4 if the offered range includes it, otherwise "protocol mismatch" and close 1002, as
OpenClaw does. No version 3 exceptions until the app is seen to need them; the log has the range. T2 has the disjoint
ranges, and P2 now passes on an accepted `connect`.

F3: accepted - after a successful send the turn checks `running` and `autoWaitAt` before the wake lock and `watch`; a
queued request is said to be queued and the reply ends. The same check is made when a run ends, since Auto can also
start to wait after a run hit its limit (`ChatHub.java:1366`): `watch` is cleared then and `notifyEnded` isn't called. How
a turn ends is a pure function, covered in T6 (Design 4 and 5).

F4: accepted - an authenticated POST that parsed logs the number of messages and fixed flags: system and user roles,
string or parts, a `user` field, a session header. Never values; T3 checks that. The wire record has the layout as an
unknown and says "SSE unobserved" if only the WebSocket was used.

## Round 3 - Plan Reviewer (gpt-6.3-astra)
VERDICT: APPROVE
