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
