# Plan: 039-glasses-app

## Goal

Nicholas's MemoMind glasses become a front end for Buddy. A phone web plugin (`.mmpkg`) running in the MemoMind app
shows Buddy's state (listening, thinking, waiting for approval) and the short reply on the glasses, and a click on the
glasses starts a voice turn, as saying "hey buddy" does. Buddy gets one small local endpoint for it: loopback only,
token required, off by default, switchable through `buddy_settings`. The package is built, served (MMAPP/1) and
imported on the phone, with no computer. Done when: the six items of the brief, proven as in the Test plan.

**Non-goals:** nod/shake approvals (only the event path is shaped for them); speech recognition on the glasses or in
the plugin; replacing Memo AI or Memo Agent; "Hey Hub" (040). Also left out: our own glasses `.gmp`, paging through
long replies, sending messages to other chats, streaming the heard words.

## Design

```
glasses ⇄ (Bluetooth, MemoMind app) ⇄ stock GM Web Bridge .gmp
                       MemoMind app: Buddy plugin page (our .mmpkg)
                          │  http://127.0.0.1:8765/glasses/*   Bearer token, CORS
                          ▼
                       Buddy: McpServer → Glasses.java → Bubble.talk / ChatHub / Voice
```

**Plugin.** Plain JS on MemoMind's web SDK, drawing with `gm.display.updateText`; the stock Web Bridge does the glasses
side, so there is no C code. The loop is clocked by Buddy, not by timers: one long poll, draw if it differs, poll again.
Hidden WebViews slow JS timers down; `setTimeout` is only used for backoff when Buddy can't be reached.

**Buddy endpoint**, three calls under `/glasses/` on the existing `McpServer` port:

| Call | Auth | Answer |
|---|---|---|
| `POST /glasses/pair` `{code}` | none; a phone-only approval card showing the same 6 digits | `{token}` |
| `GET /glasses/state?v=<last>` | token | `{v, state, text}` once it differs from `v`, or after 25 s |
| `POST /glasses/event` `{event, action, v}` | token | `{result}`: `listening`, `busy`, `failed`, `ignored` |

- `state` is one of `listening`, `waiting`, `thinking`, `reply`, `note`, `idle`, in that order of priority. (`note` is a
  10 s "didn't catch that" after a turn that heard nothing; it ranks above `reply`.)
- `v` is a hash of what is shown, not a counter. Buddy restarting, or a page waking after a long freeze, resyncs by
  itself, and a busy chat doesn't cause redraws that change nothing. Recomputed at most every 300 ms.
- The chat shown is `sessions.current`, the one Talk and "hey buddy" write to. A waiting card from any chat shows,
  because it blocks work. `WebDevices.hidden` cards (phone-only, money, incognito) show only as "waiting on the phone",
  and an incognito chat's reply text never leaves the phone.
- A reply stays 60 s after the run ends, then the state is `idle`. Buddy decides this: the poll's wait ends at the next
  expiry, so the plugin needs no timer.
- `event` is generic and Buddy gives it its meaning: `button`/`single` starts a turn, everything else is `ignored`. Phase
  2 adds `gesture`/`nod` with the `v` that was on screen, which lets Buddy refuse a nod meant for another card.

**Token by pairing card, not by file.** Agents in Buddy's Linux share loopback and can read any file there, so a token
baked into the package would let an agent start the microphone now and approve its own cards in phase 2. Instead the
plugin page shows a code, Buddy shows a phone-only card with the same code (`WebDevices.askOnPhone`, which never
auto-approves), and the token goes straight into the plugin's private `storage`. Buddy keeps only its hash. One plugin
at a time; switching the setting off forgets the token, which is also how to revoke it.

**Voice turn.** Not `Bubble.assist()` (it opens a panel when a chat runs or a card waits) and not `WakeWord.onWake` (it
needs the wake-word service running). `Bubble.talk` gets a "spoken" variant that sends with `ChatHub.sendTalk(text, true)`,
the call the wake word uses, so the reply is read aloud in the glasses and shown. `HeadsetMic.start` runs first unless
`AudioRoute.picksInput`, as `AssistActivity` does for a headset button. Refused as `busy` while Buddy already listens,
during Live voice, or in a call.

**Microphone from the background.** No activity is involved, but none is for a tap on the bubble either: both run in the
accessibility service's process. So it should work with the screen on; with the screen off it is unproven. Fallback: a
turn that hears nothing shows a `note` on the glasses, and the log says why (see step 6).

**Alternatives, rejected:**
- Own server on another port: a second copy of `McpServer`'s header limits, stranger limits and long-poll handling.
- Reusing `/web/*`: it refuses the phone itself on purpose, and exposes far more than the glasses need.
- Our own `.gmp`: needs a RISC-V toolchain on the phone and gains nothing for two text boxes.
- Buddy drawing over Bluetooth itself (the SDK documents the protocol for native clients): more code, and it shares a
  link with the MemoMind app. It is the fallback if the spike fails, see step 1.
- MemoMind's DevKit ZIP as the only download: it is still Bridge 1.0; the app wants 2.0.
- Committing SDK files: the repo is public and MemoMind's terms govern them. They are fetched at a pinned commit.

## Steps

### 1. Spike on the real glasses (throwaway; the orchestrator runs it with Nicholas)

Nothing after this step starts before its result is in `decisions.md`. Code lives in
`/root/.buddy/work/tmp/039-spike/`, never in the repo. The SDK is already at `/tmp/mm039/repo` (`72cf1d8`).

**Pieces**
- `server.py` (stdlib), two listeners:
  - `127.0.0.1:18790`, HTTP: answers `OPTIONS` with the CORS headers (`Allow-Origin` echoing `Origin`, `Allow-Headers:
    authorization, content-type`, `Allow-Private-Network: true`); `GET /state?v=` long-polls up to 25 s and returns
    `{v, text}`; `POST /ack` and `POST /event` log their body. The text becomes `marker N  hh:mm:ss` every 60 s. Every
    request is logged with time, `Origin`, `User-Agent` and headers.
  - port `18765`, MMAPP/1, serving `app.zip`.
- `plugin/`: `manifest.json` with `schemaVersion: 2` and `permissionPolicyVersion: 1` (the packer refuses it without
  them; checked), `bridgeVersion "2.0"`, permissions `display`, `device.events` (types `button`, `imuGesture`,
  `connection`), `network`, `storage`, and `deviceRequirements` preferring `com.gm.example.web-bridge` with `gm.scene` and
  `gm.device-events` 1.0. `index.html` has a CSP whose `connect-src` lists `http://127.0.0.1:18790
  http://localhost:18790`. `plugin.js` loops: fetch with an `Authorization` header (forces the preflight), `updateText`,
  `POST /ack` with the result and `document.visibilityState`. It sends every button, gesture and lifecycle event to
  `/event`, shows errors on its page, and falls back to `localhost` if `127.0.0.1` fails.
- Pack with `node /tmp/mm039/repo/PhoneSDK/tools/build-mmpkg.mjs`. `app.zip` holds, at its root, the `.mmpkg`,
  `web_bridge.gmp`, `review.json` and `source.enc` (the prebuilt files renamed as in MemoMind's paired sample).

**Checks, in order**

| # | Do | Pass |
|---|---|---|
| S1 | Import in Settings › Memo Lab › Developer Workbench › Scan to open app, typing `127.0.0.1` and `18765`; if refused, the phone's Wi-Fi IP; if the ZIP is refused, the `.mmpkg` alone (`A`) | It installs and starts. Note which address, which letter (`A`/`B`/`AB`) and which ZIP contents worked |
| S2 | Watch the log | Preflight and GET arrive. Note `Origin` and the WebView version |
| S3 | Look at the glasses | Marker readable. Send a 600-character text once: note how many characters and lines fit, and whether a `" "` text blanks a box |
| S4 | Click, double-click, hold; nod, shake | Which events arrive, and whether the glasses' own menu reacts too |
| S5 | Another app in front, screen on, 15 min | Every marker acknowledged within 5 s |
| S6 | Phone locked, screen off, unplugged, 15 min, with one click on the glasses halfway | The same, and the click arrives |
| S7 | With the plugin showing, say something to Buddy through the glasses' microphone | Buddy hears it; the text is still there afterwards (Web Bridge hides it during phone calls) |

S5 and S6 are judged from the server log, so Nicholas only starts them and glances at the glasses a few times. 15 minutes
is deliberate: Chromium stops hidden pages after about 5.

**What the result changes**

| Result | Then |
|---|---|
| All pass | Go on as written; put the measured address, `Origin` and text size into steps 2-5 |
| Only S6 fails | Set the MemoMind app's battery use to Unrestricted and repeat. Still failing: go on, and the guide says the glasses follow Buddy while the phone's screen is on |
| S5 fails, or both loopback addresses are blocked in S2 | Stop, ask Nicholas, then replan. Recommended to offer: Buddy draws through its own Bluetooth connection to the running Web Bridge. Smaller option: ship it working only with the MemoMind app in front |
| S1 is refused in every form | Stop and park the feature. Nicholas asks MemoMind how Workbench takes unsigned packages |
| S4: single click never arrives | Use the input that does arrive, preferring a button over a head movement |
| S7: text gone after a voice turn | Plugin redraws everything whenever the state changes away from `listening` |

### 2. Plugin: sources and logic
`glasses/plugin/{manifest.json,index.html,style.css,plugin.js,buddy.js}`, `glasses/test/buddy.test.mjs`,
`.github/workflows/build.yml` (`helper-tests`: `node --test glasses/test/*.test.mjs`).
- `buddy.js` is pure and takes `fetch`, `draw`, `sleep` as arguments: `screen(state)` gives the two boxes' text (status line
  and body; `idle` is just "Buddy"), `run()` is the loop. It draws only on change; backs off 2, 5, 15, 30 s when Buddy is
  unreachable and says so once; on 401 it stops and asks to pair; on 403 `off` it says where the switch is.
- `plugin.js` wires it to the SDK: `createPage`, button events to `/glasses/event`, full redraw on `connection` and on
  lifecycle `running`, token in `gm.storage`, a **Pair** button with the code.
- CSP: `connect-src http://127.0.0.1:8765` and nothing else. Permissions: `display`, `device.events` (`button`,
  `connection`), `network`, `storage`. No `imuGesture` until phase 2 uses it.

### 3. Build script
`glasses/build.sh`, `.gitignore` (`glasses/.sdk/`, `glasses/out/`). It downloads six files from the SDK at commit `72cf1d8`
and checks a pinned SHA-256 for each: `build-mmpkg.mjs`, `permission-policy.js` (the packer's only import), the web SDK
bundle from `examples/life-desk/vendor/`, and the three `web_bridge` files. They are cached in `glasses/.sdk/`, so a second
build is offline. It then packs `glasses/out/buddy-glasses.mmpkg` and `buddy-glasses.zip` in the layout S1 proved. Needs
only bash, curl, Node and Python 3.

### 4. Install server
`glasses/serve.py`, `glasses/test/serve_test.py` (added to the same CI job), `glasses/README.md` with the import steps from
S1. It speaks MMAPP/1: OK line with size, SHA-256, letter and name, then the bytes; `invalid-request` and
`invalid-package` errors. It binds to the narrowest address S1 proved, prints the address to type, and stops after 15
minutes. The package holds no secret.

### 5. Buddy: `Glasses.java` and its setting
`J/Glasses.java`, `J/SettingsTool.java`, `J/WebDevices.java` (`hidden`, `hash` and the key-making lines become
package-private), `GlassesTest.java`, `SettingsCoverageTest.java`.
- Preferences file `glasses`: `on` and the token's hash. Not in `Backup.PREFS`, like `web_devices`.
- `handle(method, path, query, auth, origin, body, Phone)` returns code and JSON. `Phone` is the seam for tests: `look()`,
  `tap()`, `pair(code)`. `view(look)` is the pure state function: priority, hidden card, incognito, plain text through
  `Ui.linkText`, length cut to what S3 measured, next expiry.
- Order of checks: setting off → 403 `off`; `Origin` not `https://<id>.plugin.invalid` → 403; `OPTIONS` → 204; then the token
  in constant time, except for `pair`.
- Setting `glasses` (on/off, default off) in `SettingsTool.added`, and in `keepsCard`: it lets something in, so it cards even
  in a Bypass chat.

### 6. Buddy: wiring and the voice turn
`J/McpServer.java`, `J/Bubble.java`, `J/Voice.java`, `J/Glasses.java`.
- `McpServer.handle`: the `/glasses/` route goes after the two `remote` branches, so Tailscale callers never reach it, and
  before the general token check. Bodies are limited to `STRANGER_BODY`; `known(s)` only after the token is accepted, or
  once a pairing card is up (one at a time); `CALLER_GONE` is set, so the card closes if the page goes away. `send` gets an
  overload for the CORS headers (`Max-Age` 600).
- Change signals: a `ChatHub.Listener` (chats, messages, cards) and one line in `Voice.screenHold` (listening starts, ends).
- `Bubble.talk`: the "spoken" variant; its `onNothing` and `onEnd` messages also go to `Glasses.note`.
- Log tag `BuddyGlasses`: each event with its result, screen on, locked; 1.5 s into a turn, whether Android silenced any
  active recording (`isClientSilenced`); then heard, nothing or ended. Never the words.

### 7. Switch in Settings
`J/OtherDevicesActivity.java`, `app/src/main/res/values/strings.xml`: one row on **Other devices**, with a line saying whether
a plugin is paired, and the pairing card's text. English only, as the fork's other strings. This also gives the F-Droid
build a switch, as it has no `buddy_settings`.

### 8. Docs
`docs/GUIDE.md`: a short "MemoMind glasses" section under Other devices (turn on, build, import, pair, what the click does,
what is shown, limits from the spike) and a line in "Security in detail". `verify.md` gets the pending device checks.

## Test plan

| Done when | Proof |
|---|---|
| Package builds on the phone with a script | Verifier runs `glasses/build.sh` in Buddy's Linux from a clean checkout, then again offline; `unzip -l` of both outputs. Not in CI, which would depend on MemoMind's repo |
| Served over MMAPP/1, steps written down | `serve_test.py` in CI: exact OK line, hash matches the bytes, both errors. Spike S1 proves the real import; `glasses/README.md` has the steps |
| Status and reply on the HUD | `GlassesTest`: each state and its priority, card text, hidden card and incognito give no text, length cut, reply and note expiry, same content gives same `v`, changed content ends the wait. `buddy.test.mjs`: screen per state, draws only on change, redraw after reconnect, backoff, 401 and 403. On-glasses: pending |
| Click starts a voice turn | `GlassesTest`: `button`/`single` calls `tap` once and returns its result; `double`, `nod` and junk are `ignored`. `buddy.test.mjs`: a click posts the event with the shown `v`. On-glasses: pending |
| Local only, token, off by default, `buddy_settings` | `GlassesTest`: off → 403 for every call, no or wrong token → 401, foreign `Origin` → 403, preflight headers, a new pairing replaces the old token, off forgets it. `SettingsCoverageTest`: default off, reads, changes, denied stays, `keepsCard`. Code review confirms the route is unreachable when `remote` |
| CI green, guide section | Build workflow, including the F-Droid reproducibility check; `docs/GUIDE.md` |

**Pending until the release is on the phone** (no blocking gate; `VERDICT: PARTIAL` until done):
1. `buddy_settings glasses on`, import, pair: the card shows the page's code, and the plugin connects.
2. Click, ask "what time is it": listening, thinking, then the reply on the glasses, also spoken. Five times.
3. The same with another app in front, then locked with the screen on, then screen off. `logcat -s BuddyGlasses` says whether the
   microphone was silenced. If it was, the glasses must show the note, and the guide gets the limit.
4. A card in a test chat shows as waiting, and disappears once answered.
5. Click during a phone call: nothing starts.
6. `curl` to port 8765 on the phone's Tailscale address for `/glasses/state`: 404, with the switch on.
7. Setting off: the plugin says so. On again: it asks to pair.
8. An hour of wearing it with the plugin on: battery use of Buddy and MemoMind, noted in `verify.md`.

## Risks

- **The plugin stalls in the background or when locked.** The biggest one; step 1 settles it before any Buddy code.
- **Silent microphone with the screen off.** Falls back to a note on the glasses and a log line (pending check 3).
- **The glasses' own menu also reacts to a click.** S4 shows it; another button action is a one-line change.
- **A MemoMind update breaks loopback, the origin or Workbench.** The plugin shows "Buddy not reachable" and Buddy is
  unaffected. The SDK commit and hashes are pinned.
- **MemoMind app holds the network permission for any address.** Only our CSP limits the plugin to Buddy's port.
- **Merges with official Buddy.** The upstream files get a few lines each; the logic is in `Glasses.java`.

## Questions for Nicholas

1. **Which replies should the glasses show?**
   - **Only the chat Talk and "hey buddy" use, plus approval cards from any chat (recommended):** calm, and it matches what
     a click talks to. Long-running work in other chats stays quiet until it needs you.
   - Every chat's replies as they finish: you miss nothing, but pipelines and scheduled tasks will pop up in your view.
   - Only answers to questions asked from the glasses: the quietest, but a question typed on the phone doesn't show.
