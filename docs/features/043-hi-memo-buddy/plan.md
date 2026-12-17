---
type: plan
feature: 043-hi-memo-buddy
created: 2026-12-16
---
# Plan: 043-hi-memo-buddy

Code facts are from `feat/043-hi-memo-buddy` at f695e93. `S:<line>` = `/tmp/mm039/x/libapp.txt` (strings of the MemoMind
app). `OC:` = the public package `openclaw@2026.7.1-2`, unpacked in `/tmp/oc043-npm/x/package/dist`.

## Goal
With "Enable OpenClaw" on in the MemoMind app and pointed at Buddy on the same phone, "Hi Memo, <request>" (phone locked,
screen off) becomes a message in one dedicated **Glasses** chat, runs with that chat's agent, tools and approvals, and
Buddy's answer goes back to the MemoMind app, which shows and speaks it on the glasses. Requests without the glasses
token are refused; the token is made by Buddy through `buddy_settings` and kept in `Secrets`; the endpoint is up
whenever Buddy's accessibility service is, so after a Buddy restart or a reboot it needs nothing from Nicholas. The GUIDE
says which fields to fill and that Memo AI is replaced while it is on. Tests and CI are green; the check on the real
glasses follows the release.

Non-goals: changes to the glasses' firmware or the MemoMind app; streaming the glasses' microphone; feature 039's
files; calling the app as an OpenClaw *node* (`node.invoke`); pairing or device tokens; approving a card by voice; images;
access from another device.

## What the app needs
From the app's strings and OpenClaw's package. Nobody has seen the app's traffic yet; the list after the frames says
what that leaves open.
- **The WebSocket is required, and the app can chat over it.** The switch asks for "Gateway WS URL and Access Token"
  (S:16858) and the config page has "Test Connection" with a handshake log (S:42863, S:4330). The client's strings have
  `chat.send` (S:65836), `sessionKey`, `idempotencyKey` (S:41859, S:45548), `deltaText`, `aborted` (S:29723, S:45489),
  which are the request and the reply event of OpenClaw's chat, and no other chat or session method.
- **SSE exists next to it.** "SSE Chat URL", "Access Token (SSE)" and a "non-Gateway" fallback (S:20050, S:18927,
  S:4985). Which of the two carries a glasses turn can't be told from strings, so Buddy serves both; the POST route is
  small and also fits the app's separate Custom LLM page.
- **127.0.0.1 over cleartext is allowed.** The app's `network_security_config.xml` is one `domain-config` with
  `cleartextTrafficPermitted` for `127.0.0.1` and `localhost` (closes research's "unverified").
- **Frame shapes** (OC: `schema-BuOFpc7K.js:3093-3172` connect and hello-ok, `:3269` chat.send, `:3304-3360` chat
  events; `server-chat-wgxNCdC3.js:517-540` a delta as sent; `chat-pg-BxhF6.js:3030-3060` the ack):

```
S→C {"type":"event","event":"connect.challenge","payload":{"nonce":"<hex>","ts":<ms>}}
C→S {"type":"req","id":"1","method":"connect","params":{minProtocol,maxProtocol,client{},role,scopes,auth{token},device{}}}
S→C {"type":"res","id":"1","ok":true,"payload":{"type":"hello-ok","protocol":4,"server":{version,connId},
     "features":{"methods":["health","chat.send"],"events":["connect.challenge","chat","tick"]},
     "snapshot":{"presence":[],"health":{},"stateVersion":{"presence":0,"health":0},"uptimeMs":n,
       "sessionDefaults":{"defaultAgentId":"main","mainKey":"main","mainSessionKey":"agent:main:main"}},
     "auth":{"role":<asked>,"scopes":<asked>},
     "policy":{"maxPayload":1048576,"maxBufferedBytes":1048576,"tickIntervalMs":30000}}}
C→S {"type":"req","id":"2","method":"chat.send","params":{"sessionKey":k,"message":"…","idempotencyKey":r}}
S→C {"type":"res","id":"2","ok":true,"payload":{"runId":r,"status":"started"}}
S→C {"type":"event","event":"chat","payload":{"runId":r,"sessionKey":k,"seq":1,"state":"delta","deltaText":"It's 5.",
     "message":{"role":"assistant","content":[{"type":"text","text":"<all so far>"}],"timestamp":<ms>}}}
S→C … "state":"final" with the whole text in "message"
```

**Unknown until P2 and P3 show it** (each goes into `verify.md` from the log lines): which transport carries a glasses
turn; where the app puts the token; the roles and protocol range it asks for; whether it calls methods beyond the
three; the layout of its POST, if it sends one (system and user roles, string or parts, what identifies the
conversation); whether it shows and speaks deltas or only the final; how long it waits for an answer.

## Design
**One hook in `McpServer`, two new files, one setting.**

```
MemoMind app ──ws / POST──► McpServer.handle (127.0.0.1:8765, local only)
                              └─ GlassesLink.takes(path, headers) → GlassesLink.serve(…)   own token, own answer
GlassesLink: transport (WS gateway | SSE) ──ask(text, Reply)──► main thread: the Glasses chat, ChatHub.send
             ◄── Reply.text / Reply.end ── ChatHub.Listener (BUDDY and ERROR messages, the run's end)
```

1. **Host: `McpServer`'s port, before its own token check.** After the `remote` branches (which all return) and before
   `OpenRouterAuth`, a request that has `Upgrade: websocket`, or is a `POST` whose path ends in `/chat/completions` (not
   under `Relay.PATH` or `McpServers.PATH`), goes to `GlassesLink.serve` and returns. So it is never reachable over
   Tailscale, and it reuses the accept loop that restarts with the service, the header limits, the 30 s to show a token
   and the limit on strangers (`McpServer.java:140-170`). `known(s)` is passed in as a `Runnable`, as for
   `WebDevices.handle`. The glasses token is compared only here: it opens neither `/mcp` nor the relay, and Buddy's own
   token and run tokens don't open this. `serve` catches every exception itself and throws none, because
   `McpServer.handle` logs what reaches it with its message (`:459`), and Android's JSON errors quote the whole input.
2. **Token.** `Secrets` name `glasses_key`, 24 random bytes in hex. No key saved means the feature is off: every such
   request gets 401, the upgrade too. HTTP: `Authorization: Bearer`, checked before the body is read. WS:
   `params.auth.token` of the first frame, which must be `connect` and at most 64 KB; otherwise an `ok:false` response
   and close 1008. Both compares use `MessageDigest.isEqual`. Buddy issues no `deviceToken` and doesn't check the device
   signature: whoever holds the token is in, as with OpenClaw's shared token, and with no second credential a new key
   revokes everything. A change of the key closes the open sockets.
3. **`WebSocket.java`** (pure Java, no Android): the server's half of RFC 6455 over an `InputStream`/`OutputStream`: accept
   hash, masked client frames, fragments, ping/pong/close, a size limit (64 KB before connect, 1 MB after), text only.
   No extensions are accepted, so the client doesn't compress. No library: the repo has none and needs about 120 lines.
   *Timeouts:* the socket comes with `handle`'s 30 s read timeout, which would end a quiet connection. It stays until
   `connect` is accepted, and a connection that hasn't got that far 30 s after the upgrade is closed, however slowly it
   sends and whatever its writer is doing (the deadline in 4). Then
   `setSoTimeout(0)`: both ends are on this phone, so a client that dies closes the socket.
4. **`GlassesLink.java`**: the protocol and the turn.
   - *Writing.* Each request or connection has a queue; one thread takes from it with a timeout and writes (no socket
     writes on the main thread). On a timeout it writes the keep-alive: `: ping` every 10 s on SSE, a `tick` event every
     30 s on WS. For WS the request thread reads and a second thread writes; for SSE the request thread writes. A failed
     write marks the reply as gone and closes the socket, which also ends the waiting reader.
   - *A client that doesn't read.* A queue holds at most 256 frames and 1 MB. Putting one in never waits: what doesn't
     fit closes the connection. That close and the 30 s deadline for `connect` run on one daemon timer thread of
     `GlassesLink` (a `ScheduledExecutorService`), so neither needs the writer, which may be stuck in a write, or the main
     thread. The close ends a stuck write and the reader's read; the reader, on its way out, interrupts a writer that
     waits for the queue, so both threads end at once.
   - *Gateway methods.* `connect` (any role: the app may open a node connection too, which just stays open), `health`
     → `{"ok":true}`, `chat.send`. Anything else: `ok:false`, `INVALID_REQUEST`, "unknown method". Buddy
     speaks protocol 4 only: if the client's min to max includes it (or they are missing), `protocol` is 4; otherwise
     `ok:false`, `INVALID_REQUEST`, "protocol mismatch" with `details.code` `PROTOCOL_MISMATCH`, and close 1002, as
     OpenClaw does (`message-handler-CzwI6JjW.js:1011-1031`). Its exceptions for version 3 come only if the app turns
     out to need them. An `idempotencyKey` among the last 20 runs nothing again. Its turn still on:
     `status:"in_flight"`, and the replies move to the connection that asked. Its turn over: `status:"ok"` as in OpenClaw
     (`chat-pg-BxhF6.js:3845`), then a `final` with the text that turn ended with, the 2 min hand-over words included.
   - *Bad input.* A body or frame that doesn't parse gets a fixed answer (400; on WS `INVALID_REQUEST` and close 1008).
   - *HTTP.* The text is the last `user` message (a string, or its `text` parts); earlier messages are ignored, the chat
     has its own history. `stream:true` gives OpenAI chunks, `finish_reason:"stop"`, `data: [DONE]`; otherwise one JSON
     completion.
   - *The chat.* `Prefs.glassesChat` holds its id. Missing or deleted: `sessions.create(Prefs.backend, false,
     Prefs.devMode)`, named "Glasses" (`ChatHub.rename`). Always the same chat, so follow-ups have context and the
     approvals, model and tools Nicholas sets on it stay. It is an ordinary chat in every other way, its **Linux tools**
     switch included: it starts as Nicholas's new chats do (off unless he changed that), and Buddy doesn't turn it on.
   - *The turn* (main thread, at most one). `hub.send(ses, text)`; a chat already working takes it as a note
     (`ChatHub.java:754`), and the new request takes over the replies, the old one is ended with what it had.
     If the chat isn't running after a successful send, the turn ends there, with no wake lock and no `watch`: a chat on
     Auto whose agents are all busy or at their limits has only queued the request (`autoWaitAt != 0`,
     `ChatHub.java:817-834`), see "Queued" in 5. Otherwise
     `ses.watch = true` (no read-aloud and no end notification by ChatHub, `ChatHub.java:2923,3031`), a partial wake lock
     for at most 15 min as `WatchLink.holdWake`. Every BUDDY or ERROR message of the chat is sent as it comes, through
     `Voice.spoken`, cut at 3000 characters as for the watch. The end is seen as in `WatchLink.endCheck`: one main-thread
     turn after a change that leaves the chat not running.
   - *Refusals are words.* What `hub.send` refuses with, an empty transcript, and a run that ended without a reply are
     sent as a normal answer, not a protocol error: the app shows its own generic text for errors (S:31996), and
     Nicholas should hear why.
5. **Long runs and cards.** A 1 s timer runs while a turn is on:
   - nothing said after **6 s**: "Working on it."
   - a card of this chat waits (`BuddyService.cardWaiting`): "Buddy needs your OK on the phone.", once per card. The
     existing lock-screen notification has Approve and Deny.
   - still running after **2 min**: "Still working. I'll notify you when it's done.", and the reply ends. The run goes on.
   - at the run's end, if it took over **20 s**, was handed over like that, or the reply's client has gone:
     `KeepAwake.notifyEnded`, so the answer is on the phone even if the app had stopped waiting (its own timeout is not
     known). A hang-up never stops the run.
   - **Queued** (the chat isn't running and `autoWaitAt != 0`, right after the send or when a run ended on a limit):
     "Every agent is busy or at its limit. Your request is queued in the Glasses chat.", and the reply ends. `watch` is
     cleared and there is no `notifyEnded`: ChatHub tells of the wait and of the later run as for any chat.

   Which phrase is due, and how a turn ends (goes on, queued, answered, no reply), are pure functions of the elapsed time
   and flags, so they are tested without a phone.
6. **Setting `glasses/key`** (`SettingsTool`). `new` makes a key, puts it on the phone's clipboard marked sensitive, then
   saves it, then closes open connections. In that order a failed copy changes nothing: the old key and its connections
   go on, and the answer says so. If the save fails, it says the old key still holds and the copied one doesn't work.
   `""` removes the key, which turns the endpoint off. It reads as `set` or `none`. The
   answer names the fields to fill, never the key. `keepsCard` already covers names ending in `/key`, so it cards in
   Bypass too. Nicholas pastes it himself; an agent reading the clipboard needs his card as today.
7. **Log lines** (tag `BuddyGlasses`), because the app's real traffic is first seen after the release. Fixed words, yes/no
   flags, numbers and times only:
   - a POST: the expected path or "other path", `Authorization` as bearer, other or none, a token in the query or not,
     streaming asked or not. Once its token is accepted and the body parsed, also: how many messages, a `system` one
     or not, a `user` one or not, the last user content as string, parts or other, a `user` field or not, an
     `x-openclaw-session-key` header or not;
   - a `connect`: which of `token`, `deviceToken` and `password` are in `auth`, a `device` or not, role operator, node or
     other, the protocol range, accepted or refused and why (token, protocol);
   - a `chat.send`: which of `sessionKey`, `message` and `idempotencyKey` it has, new or repeated;
   - the first text, the end and a hang-up, with the milliseconds since the request; bad input as "bad JSON, <n> bytes".

   One thing the client wrote is logged: the name of a method Buddy doesn't know, because without it a mismatch can't be
   fixed. Only on a connection whose token was accepted, only from JSON that parsed, and only if it looks like a name
   (a letter, then at most 31 letters, digits, `.` or `_`; the 48-character key can't fit), otherwise "?".

The classes are plain Java in `src/main`. `buddy_settings` is in the GitHub build only, so an F-Droid build never has a key and the
endpoint stays closed there.

Alternatives, one line each:
- A port of its own (as `MicServer`): repeats the accept loop, limits and lifecycle; rejected.
- SSE only, or Custom LLM as the route: the brief and the app's switch need the WebSocket; SSE comes along as the fallback.
- A probe with a logging listener before coding: needs Nicholas and the glasses; both transports plus log lines instead.
- A real OpenClaw gateway in Linux with Buddy behind it: a daemon that dies with its session (brief); rejected.
- A new chat after some idle minutes: loses the chat's approvals and tools each time; rejected.
- Ending the run when the client hangs up (as OpenClaw does): would stop half-done actions; rejected.
- A hint to the agent to answer briefly: needs a new send path in `ChatHub`; the GUIDE says to tell the chat once.

## Steps
1. **WebSocket codec.** New `app/src/main/java/app/buddy/assistant/WebSocket.java` and
   `app/src/test/java/app/buddy/assistant/WebSocketTest.java`.
2. **Protocol.** New `GlassesLink.java` with `takes`, `serve`, the gateway and SSE transports, the capped writer queue, the
   timer, the log lines and the set of open sockets with `closeAll`. Two small interfaces: `Reply {text, end, gone}` and
   `Asker {ask(String, Reply)}`; the key is a `Supplier<String>`, the log a `Consumer<String>`. New
   `GlassesLinkTest.java` over real loopback sockets with a fake `Asker`.
3. **The turn.** In `GlassesLink.java`: the production `Asker` (chat, listener, timer, wake lock, notification) and the pure
   phrase and end functions with their tests. `Prefs.java`: `glassesChat` get/set. `Sessions.java`: the comment of `watch` names the
   glasses too. `res/values/strings.xml`: chat name and the phrases (English only, as 032-042).
4. **Hook and setting.** `McpServer.java`: the call in `handle`, `GlassesLink.closeAll()` in `stop()`.
   `SettingsTool.java`: `glasses/key` in `find`, a line in `listing`, a clause in the tool description.
   `SettingsKeysTest.java`: the setting's tests.
5. **Words.** `docs/GUIDE.md`: "Hi Memo on MemoMind glasses" under Using Buddy: say `buddy_settings glasses/key new`
   to an agent and approve; MemoMind → Settings → Memo Lab → OpenClaw Config: Gateway WS URL `ws://127.0.0.1:8765`, SSE
   Chat URL `http://127.0.0.1:8765/v1/chat/completions`, the copied key in both token fields, Auto Connect on, Enable
   OpenClaw on; Memo AI is replaced while it is on; the Glasses chat's approvals (cards need the phone); anything that
   runs commands, lights and scenes included, needs the **Linux tools** chip on in the Glasses chat, which appears with the
   first request; tapping in apps needs the phone unlocked; long answers come as a notification;
   telling the chat once to answer briefly; how to turn it off.
   `docs/PRIVACY.md`: one sentence: MemoMind's app hears and transcribes the request under its own terms, then hands Buddy the text on the phone.
6. **Release and checks on the phone** (orchestrator, after review): a normal fork release per AGENTS.md (release check
   first), `update_buddy install=true`, then P1-P9 and the wire record into `verify.md`.

## Test plan
JVM tests run in CI (`testGithubDebugUnitTest`); there is no JVM on the phone.

| Done-when | Proof |
|---|---|
| Frames are right | **T1** `WebSocketTest`: RFC 6455's accept example; masked text with 7, 16 and 64-bit lengths; a message in fragments with a ping between them; ping answered; close answered; unmasked, reserved-bit and oversized frames close the connection; UTF-8 both ways. |
| The app gets Buddy's answer | **T2** `GlassesLinkTest`, WS: challenge first; connect → hello-ok with every required field; chat.send → ack with the idempotency key as runId, deltas whose `message` is the text so far, one final; unknown method refused; offers of 3-4, 4-4 and 4-5 → 4, of 5-6 and 3-3 → "protocol mismatch" and closed; two connections at once. **Quiet connection:** the socket starts with a 200 ms read timeout, the client connects, says nothing for 1 s, then sends and gets its final on the same connection; one that never sends `connect`, and one that drips bytes, are closed at the deadline (a short one in the test). **Stalled writer:** with an output whose write blocks until the socket is closed, one ping before `connect` blocks the writer: the deadline still closes the socket and both threads end; more pings than the queue holds close it before the deadline; the same after `connect`, where `Reply.text` returns at once while the writer is stuck and the overflow closes the socket. Once over a real socket: a client that sends pings and never reads is closed, and both threads end. **Repeated key:** during the turn from a second connection → `in_flight` and the final arrives there; after the end, from a new connection → `ok` and the same final; the `Asker` is called once. A failed write ends the reader. **T3** SSE: chunks in order, `[DONE]`, `text/event-stream`; not streaming → one JSON; content as string and as parts; 400 without a user message, 413 over 1 MB; the log line has the right flags with and without a system message, a `user` field and a session header, and none of their values. |
| Unauthenticated requests refused | **T4**: no key saved, no header, wrong token → 401 on the POST, and on the upgrade when no key is saved; the `Asker` never called; wrong `auth.token`, or a first frame that isn't `connect` → refused and closed; Buddy's own token and a run token refused; `closeAll` ends an open connection. **Bad input:** a cut-off `connect` frame holding a marker as its token, a cut-off `chat.send` and POST body holding a marker as speech, a bad `Content-Length`: `serve` returns without throwing (so McpServer's own log line never runs), the answer is the fixed one, and the log is exactly the fixed line (the test JVM's JSON errors differ from Android's, so comparing the line is what proves it). An unknown method is logged by name after connect; one with spaces or 48 characters as "?". No test log or answer holds the token. `takes` is false for `/mcp`, `/event`, `/llm/…/chat/completions` and `/mcpx/…/chat/completions`. |
| Token via buddy_settings, stored like other keys | **T5** `SettingsKeysTest`: `new` stores 48 hex characters, replaces an old key, calls copy, save and close in that order; a copy that throws leaves the old key saved and the connections open, and says so; a save that throws too, with its own words; `""` removes; anything else and a key_file refused; the card, the read and the result never hold the key; `keepsCard("glasses/key")`. |
| Long runs, cards | **T6**: the phrase function at 5/6/119/120 s, with and without text said, a card that comes, stays, goes and comes again; the notification rule at 20 s, handed over, client gone; the end function: running → goes on; not running with `autoWaitAt` set, right after the send and after a run → queued, no end notification, whatever was said before; not running without it → answered or no reply. |
| CI green | `build.yml` on the PR: unit tests, GitHub and F-Droid APKs, the no-Google-code and reproducibility checks. |

After the release, on the phone. P1-P2 need only the phone, P3-P9 Nicholas with the glasses on; until done they are
**pending** in `verify.md` (`VERDICT: PARTIAL`). After each, `logcat -d -s BuddyGlasses`. Custom LLM stays off in the
MemoMind app for P2-P8.

| | Check | Pass |
|---|---|---|
| P1 | From Buddy's Linux: `curl` POST without a token, and with a wrong one; the same on the Tailscale address | 401, 401; not served |
| P2 | Key made and pasted, "Test Connection" in OpenClaw Config | "Handshake succeeded", and Buddy's log has the `connect` as accepted, with the range the app offered |
| P3 | Enable OpenClaw on, phone locked, screen off 5+ min: "Hi Memo, what time is it" | the answer is on the glasses; the log has the turn from request to end |
| P4 | Linux tools checked on in the Glasses chat, then "Hi Memo, turn off the living room lights" | the lights go off, the glasses say so, and the Glasses chat shows the step that did it |
| P5 | A follow-up that needs the last answer | same chat, right answer |
| P6 | A request that takes over 2 min, and one that needs a card | the spoken phrases; the end notification; Approve on the lock screen carries on |
| P7 | Buddy alone restarted after P3 has passed, MemoMind left connected: `am crash app.buddy.assistant` with `phone_shell` (shows a card), another `pidof` than before; then "Hi Memo, …" without opening or changing either app | a fresh answer |
| P8 | Reboot and first unlock, neither app opened: "Hi Memo, …" | a fresh answer |
| P9 | Enable OpenClaw off | Memo AI answers again |

**Wire record.** With P2 and P3, `verify.md` gets one line for each unknown listed under "What the app needs": what the
log showed, and what Nicholas saw and heard (partial text or only the end). What wasn't seen stays written as unknown;
if every turn came over the WebSocket, the SSE lines say "SSE unobserved".

**Sign-off.** A mismatch in P2 or P3 is fixed, released and both are run again; until a voice turn works through
OpenClaw Config the verdict stays PARTIAL. The app's Custom LLM page with the SSE URL and key (same endpoint, no code)
is only a stopgap and a clue, not a pass. If P7 or P8 works only after opening or reconnecting an app by hand, the
brief's "survives restarts and a reboot" stays open.

## Risks
- **The app may differ from the docs.** Its traffic has never been seen; a field it needs could be missing. Covered by
  tolerant parsing, complete hello-ok and the log lines; a second small release may be needed before sign-off.
- **The app's own answer timeout is unknown.** If it is under 6 s or it doesn't speak partial text, "Working on it" won't
  help; the answer still comes as a notification. The four times are constants to tune after P3 and P6.
- **Reconnecting is the app's job.** "Auto Connect" says "on app launch". If it doesn't reconnect after Buddy restarts
  (P7, P8), that done-when stays open: record it, tell Nicholas, and the GUIDE says to open MemoMind once meanwhile.
- **After a reboot** Buddy starts with the first unlock, as everything of Buddy's; before it the glasses get no answer.
- **The token can start work in the Glasses chat**, with whatever approvals that chat has. It stays on the phone, opens
  nothing else and is never put in Linux. If Nicholas sets that chat to Bypass, anything spoken to the glasses runs
  without cards except secrets and money; the GUIDE says so.
- **Upstream merges.** `McpServer` gets one call in `handle` and one in `stop`; the rest is in new files.
- **Battery.** An idle connection costs one waiting thread and a tick every 30 s of CPU-awake time; no wake lock when idle.

## Open questions
None that block. The unknowns above are settled by P2, P3, P7 and P8; the feature stays PARTIAL until then.
