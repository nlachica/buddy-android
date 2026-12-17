# Verification: 043-hi-memo-buddy

Scope: `git diff origin/main...HEAD` without `docs/features` (12 files, +1442/-10). Last code commit 15aae4b; CI run
49971585133 on 15aae4b (headSha checked): success. Previous run 49969313571: success. JUnit can't run on the phone, so
the tests were read, not run, and CI is the proof that they pass.

## Plan steps

| Step | Evidence | Result |
|---|---|---|
| 1 WebSocket codec | `WebSocket.java` (+111); `WebSocketTest` covers accept example and all lengths, split UTF-8 with ping/pong, close and protocol errors (T1) | pass |
| 2 Protocol | `GlassesLink.java` `takes`/`serve`/gateway/SSE, capped queue (256 frames / 1 MB), timer, `closeAll`, `Reply`/`Asker`, `Supplier` key, `Consumer` log; `GlassesLinkTest` handshake, protocol range, quiet connection, deadline, blocked writer, real peer, replay, SSE/plain, auth, malformed input (T2-T4) | pass |
| 3 The turn | `GlassesLink.Phone` (chat, listener, 1 s timer, 15-min wake lock, `KeepAwake.notifyEnded`), pure `phrase`/`end`/`notifyPhone` with tests `progressCardAndHandover`, `queuedNowOrAfterARunLeavesNotificationToChatHub` (T6); `Prefs.glassesChat`; `Sessions.watch` comment; 7 strings | pass |
| 4 Hook and setting | `McpServer.java:394-397` hook after every `remote` branch and after 039's `/glasses/`; `closeAll` in `stop()`; `SettingsTool` `glassesKey`, `find`, listing line, description; `SettingsKeysTest` three glasses tests (T5) | pass |
| 5 Words | `docs/GUIDE.md` "Hi Memo on MemoMind glasses" has every item the plan lists; `docs/PRIVACY.md` one sentence | pass |
| 6 Release + P1-P9 | orchestrator, after this | post-release |

Nothing in the diff is outside the plan. The `McpServer` visibility changes (`send`, `gone`, `readBody`, `TooLarge`)
are what `GlassesLink` needs. `SettingsTool`'s `Executor main = r -> svc.runOnMain(r)` and the `KeyStore` comment are
small cleanups.

## Done-when

| Done-when item | Evidence | Result |
|---|---|---|
| "Hi Memo, what time is it" (locked) answered on the glasses; lights via Buddy's tools | Code path above; T2/T3/T6 in CI | post-release (P3, P4) |
| Unauthenticated requests refused | `GlassesLink.java` `post`: no Bearer or wrong key gives 401 before the body is read; upgrade with no key saved gives 401 before the 101; `connect` with a wrong `auth.token` is refused and closed with 1008; a first frame that isn't `connect` is refused. Constant-time `MessageDigest.isEqual`, empty key never matches. Tested in `pathsAuthAndLimits`, `handshakeHealthUnknownAndProtocolRange` | pass (P1 on device) |
| Token via buddy_settings, stored like other keys | `glasses/key` `new`/`""`, `Secrets.put/remove(KEY)`, approval card, digest snapshot, `keepsCard`; `SettingsKeysTest` | pass (P2 on device) |
| Survives Buddy restarts and reboot | Same McpServer listener that starts with BuddyService; reconnecting is the MemoMind app's job | post-release (P7, P8) |
| GUIDE setup and trade-off; tests; CI green | GUIDE section; T1-T6; run 49971585133 green | pass |
| Post-release check on the real glasses | | post-release (P1-P9 + wire record) |

## Security

- **Key required.** As above: every POST, upgrade and gateway session checks `glasses_key` alone; Buddy's MCP token
  is never accepted here (by construction: `GlassesLink` compares only against `Secrets.get(KEY)` and the hook returns
  before McpServer's token logic; review F2 notes the test uses placeholder strings).
- **Key never reaches Linux or logs.** It is made on the phone in `SettingsTool.glassesKey.set`, put on the phone
  clipboard (marked `IS_SENSITIVE`) and in `Secrets`; the card shows "set"/"none", `get()` holds only a digest, the
  result text is instructions without the key, and no `key_file` is taken (refused, tested). Log lines in
  `GlassesLink` hold only fixed words, booleans, sizes, times and a name-shaped method; `serve` swallows exceptions so
  parser text never reaches McpServer's `Log.w`. `malformedInputNeverReachesServerLog` and the "no log or answer holds
  the token" asserts cover it. Residual, accepted in the plan: anything that can read the phone clipboard while the
  key sits there (including an agent's `clipboard_read`) could see it; the GUIDE says to paste it at once.
- **Loopback only.** The local listener binds `127.0.0.1:8765` (`McpServer.java:208`). The Tailscale listener calls
  `handle(s, true)`, and every `remote` branch returns before the `GlassesLink.takes` hook (`McpServer.java:301-372`
  vs `:394`), so the gateway is never served on the tailnet address. Buddy's Linux shares loopback but needs the key.

## Review findings

- F1 [minor] progress phrases land in `all` (final/non-stream answer): deferred by the reviewer to P3's wire record.
  Record there whether the app speaks only the final or uses non-streaming POST; if so, fix as F1 says.
- F2 [nit] no change needed (see Security).

## Post-release (not failures)

P1-P9 and the wire record from plan.md's test plan, on the real phone and glasses, after the fork release.

VERDICT: PASS
