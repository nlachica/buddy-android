# Decisions: 043-hi-memo-buddy
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-16 - Serve both the OpenClaw WebSocket gateway and the SSE chat URL, without a probe first
- Options: SSE only; WebSocket only; a logging probe with the glasses before coding; both at once with log lines.
- Choice: both, because the app's switch needs a Gateway WS URL and its strings hold `chat.send`, `idempotencyKey` and `deltaText`, while SSE sits beside it as a fallback; which one carries a glasses turn can't be told from strings, and a probe needs Nicholas and the glasses. Log lines without values or speech settle it after the release.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - Host on McpServer's port 8765, with a token of its own
- Options: a second port and server class; a route in McpServer; a gateway process in Linux.
- Choice: a route in McpServer for local connections only, because it reuses the accept loop, limits and lifecycle that already survive restarts. The glasses token is checked there and opens nothing else. The MemoMind app's network config allows cleartext to 127.0.0.1.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - No deviceToken and no check of the device signature
- Options: full pairing with Ed25519; accept the token and issue a deviceToken; the token alone.
- Choice: the token alone, because the endpoint is loopback only and OpenClaw's schema makes deviceToken optional; a second credential would outlive a changed key.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - `glasses/key` = new makes the token and copies it to the clipboard
- Options: key_file as for other keys; show it once in the chat; a Settings screen with a copy button; the clipboard.
- Choice: the clipboard, because the brief wants Buddy to make it and Nicholas must paste it into another app, and this way no agent or log sees it. No key means the endpoint is off, so there is no separate switch.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - One lasting Glasses chat
- Options: the current chat, as hey buddy; a new chat after idle minutes; one fixed chat.
- Choice: one fixed chat, because its approvals, tools and model are set per chat and would be lost with each new one.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - Long runs: words at 6 s, hand over to a phone notification at 2 min, never stop the run
- Options: keep the reply open until the end; stop the run when the client hangs up; hand over.
- Choice: hand over, because the app's own timeout is unknown. A run over 20 s, or whose client has gone, also ends with Buddy's usual notification, so no answer is lost.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - Refusals and failures are sent as a normal answer
- Options: protocol errors (`state: error`, SSE `error`); words.
- Choice: words, because the app maps errors to its own generic text and Nicholas should hear the reason.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - Sign-off needs a voice turn through OpenClaw Config; its wire record comes from P2 and P3
- Options: a trace of the real app before coding; accept Custom LLM as a pass; log lines after the release, PARTIAL until an OpenClaw turn works.
- Choice: the last, because a trace needs Nicholas and the glasses, and the brief asks for the OpenClaw route. Custom LLM is only a stopgap.
- By: Planner (claude-fable-5-2), after plan review round 1 (F4)

## 2026-12-16 - Glasses log lines hold fixed words, flags and numbers, plus unknown method names
- Options: names of paths, headers and JSON keys as sent; fixed words only; fixed words plus the name of an unknown method.
- Choice: the last, because names the client sends could hold a token or speech, but a method Buddy lacks can't be added without its name. Only after the token was accepted, from parsed JSON, at most 32 characters. `serve` throws nothing, since McpServer logs exception messages and Android's JSON errors quote the input.
- By: Planner (claude-fable-5-2), after plan review round 1 (F3)

## 2026-12-16 - A repeated idempotencyKey gets its turn's answer, never a second run
- Options: always `in_flight`; run again; move a running turn's replies to the asking connection and replay the final of a finished one.
- Choice: the last, because after a lost connection `in_flight` for a finished turn would leave the app waiting for nothing.
- By: Planner (claude-fable-5-2), after plan review round 1 (F6)

## 2026-12-16 - Protocol 4 or a refusal
- Options: clamp to the client's range; 4 only; 4 plus OpenClaw's exceptions for version 3.
- Choice: 4 only, because Buddy's frames are version 4 and a clamped answer would claim otherwise. The log shows the offered range, so version 3 can be added if the app needs it.
- By: Planner (claude-fable-5-2), after plan review round 2 (F2)

## 2026-12-16 - A client that doesn't read is closed, from a timer thread
- Options: an unbounded queue; wait for room; drop frames; a capped queue that closes on overflow.
- Choice: the last, at 256 frames and 1 MB, because waiting would block the main thread and dropped frames would garble the answer. The close and the 30 s deadline run on one timer thread, since the writer may be the one that is stuck.
- By: Planner (claude-fable-5-2), after plan review round 2 (F1)

## 2026-12-16 - A request that Auto queued ends the glasses' turn
- Options: keep the turn open until an agent is free; say it is queued and end.
- Choice: the last, because the wait can last hours. The later run and its notification are ChatHub's, as for any chat.
- By: Planner (claude-fable-5-2), after plan review round 2 (F3)

## 2026-12-16 - Reuse McpServer’s HTTP helpers
- Options: duplicate body parsing and HTTP errors in GlassesLink, or give the existing helpers package access.
- Choice: reuse readBody, TooLarge, send and gone. This keeps chunked requests and body limits consistent. While waiting for an HTTP answer, check for a hang-up once a second so a silent non-streaming client can also trigger the phone notification.
- By: Coder (gpt-6.3-astra)

## 2026-12-16 - Check for a replaced key while the approval card is open
- Options: compare only set or none, or compare the key digest as other key settings do.
- Choice: use SettingsTool.digest for the snapshot and show only set or none. A second approval cannot overwrite a key that changed while the first card was open.
- By: Coder (gpt-6.3-astra)
