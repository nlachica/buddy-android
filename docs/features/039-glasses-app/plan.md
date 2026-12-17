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
| `POST /glasses/event` `{event, action, v}` | token | `{result}`: `listening`, `busy`, `failed` (with a `reason`), `ignored` |

- `state` is one of `listening`, `waiting`, `thinking`, `reply`, `note`, `idle`, in that order of priority. (`note` is a
  10 s "didn't catch that" after a turn that heard nothing; it ranks above `reply`.)
- `v` is a hash of what is shown, not a counter. Buddy restarting, or a page waking after a long freeze, resyncs by
  itself, and a busy chat doesn't cause redraws that change nothing. Recomputed at most every 300 ms.
- The chat shown is `sessions.current`, the one Talk and "hey buddy" write to. A waiting card from any chat shows,
  because it blocks work. `WebDevices.hidden` cards (phone-only, which includes money, and incognito) show only as
  "waiting on the phone", and an incognito chat's reply text never leaves the phone.
- A reply stays 60 s after the run ends, then the state is `idle`. Buddy decides this: the poll's wait ends at the next
  expiry, so the plugin needs no timer.
- `event` is generic and Buddy gives it its meaning: the talk click starts a turn, everything else is `ignored`. The talk
  click is `button`/`single`, or `button`/`double` if S4 says so: one constant on each side.
- `v` is for redraws only. Two cards can read the same, so phase 2 must give each card its own id in `state` and have a
  nod send that id back. Nothing for it is built now.

**Token by pairing card, not by file.** Agents in Buddy's Linux share loopback and can read any file there, so a token
baked into the package would let an agent start the microphone now and approve its own cards in phase 2. Instead a click
on the unpaired plugin (or **Pair** on its page) makes a 6-digit code, shown on the glasses and the page. Buddy shows a
phone-only card with the same code (`WebDevices.askOnPhone`, which never auto-approves), and the token goes straight into
the plugin's private `storage`. One plugin at a time.

**The pairing card is answered by hand only.** With "Read replies aloud" and "Answer cards by voice" on, `Bubble.speakCard`
reads a card out and then listens, so a caller without a token could open the microphone, and a "yes" in the room could pair
it. So `Glasses.cardText` keeps the text of the last pairing card, and `speakCard` returns at once for that text; queued
cards and its own retry come through there too. The route clears `CALLER_CHAT`, `CALLER_KEY` and `CALLER_REMOTE` first, as
`/web/` does: the card then belongs to no chat, and Live voice only answers cards of its own chat. A code that isn't exactly
`[0-9]{6}` gets 400 and no card.

**The token lives as long as the listener.** While Buddy is down, another local process could take port 8765 and receive
the token the plugin keeps sending. So Buddy holds the token in memory only and forgets it each time `McpServer` binds the
port or stops. The price: after Buddy restarts (an update, a reboot, Android ending it) Nicholas pairs again, one click on
the glasses and one tap on the card. See question 2.

**Revoking.** `Glasses.forget()` clears the token, raises a generation number and wakes every waiting poll. It runs on
switching off, on a new pairing, on bind and on stop. A poll checks the switch and its token again after waiting, before it
builds an answer. A pairing remembers the generation it began with: if that changes, its card closes (through `CALLER_GONE`)
and a late approval installs nothing.

**Voice turn.** Not `Bubble.assist()` (it opens a panel when a chat runs or a card waits) and not `WakeWord.onWake` (it
needs the wake-word service running). The decisions are in `Glasses.tap(Talk)`, plain Java on the main thread: check busy,
start, then send, keep as a draft or show a note. `Talk` is the seam: `busy()`, `listen(Voice.Listener)` (null when started,
else why not), `draft(text)` (true if the listening was cut off), `send(text)`. The real one calls `Bubble.talk`, which now
returns its start error and can hand its outcome to a given listener, and `ChatHub.sendTalk(text, true)`, the call the wake
word uses, so the reply is read aloud in the glasses and shown. `HeadsetMic.start` runs first unless
`AudioRoute.picksInput`, as `AssistActivity` does for a headset button. Busy means Buddy already listens, Live voice is on,
or the phone is in a call; then nothing is stopped or started.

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

It settles the biggest risk before any Buddy code: can a plugin reach a server in Buddy's Linux at `http://127.0.0.1`, show
the answer on the glasses, and keep doing so with the MemoMind app in the background and the phone locked? Nothing after
this step starts before its result is in `decisions.md`. Code lives in
`/root/.buddy/work/tmp/039-spike/`, never in the repo. The SDK is already at `/tmp/mm039/repo` (`72cf1d8`; clone it again if
it's gone). S1, S2, S3, S5 and S6 are the gate; S4 and S7 ride along because the plugin is on the glasses anyway. Afterwards
the spike's plugin is removed in the MemoMind app and its folder deleted.

**Pieces**
- `server.py` (stdlib), two listeners:
  - `127.0.0.1:18790`, HTTP: answers `OPTIONS` with the CORS headers (`Allow-Origin` echoing `Origin`, `Allow-Headers:
    authorization, content-type`, `Allow-Private-Network: true`); `GET /state?v=` long-polls up to 25 s and returns
    `{v, text}`; `POST /ack` and `POST /event` log their body. The text becomes `marker N  hh:mm:ss` every 60 s. Every
    request is logged with time, `Origin`, `User-Agent` and headers. The server also logs a tick of its own every 10 s,
    which tells a sleeping phone from a stalled plugin.
  - port `18765`, MMAPP/1, serving `app.zip`.
- `plugin/`: `manifest.json` with `schemaVersion: 2` and `permissionPolicyVersion: 1` (the packer refuses it without
  them; checked), `bridgeVersion "2.0"`, permissions `display`, `device.events` (types `button`, `imuGesture`,
  `connection`), `network`, `storage`, and `deviceRequirements` preferring `com.gm.example.web-bridge` with `gm.scene` and
  `gm.device-events` 1.0. `index.html` has a CSP whose `connect-src` lists `http://127.0.0.1:18790
  http://localhost:18790`. `plugin.js` loops: fetch with an `Authorization` header (forces the preflight), `updateText`,
  `POST /ack` with the result and `document.visibilityState`. It calls `gm.device.subscribeEvents(['button', 'imuGesture',
  'connection'])` before adding listeners (listeners alone get nothing), sends every button, gesture and lifecycle event to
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
| S6 fails and the server's own ticks have gaps too | The phone slept, so the plugin isn't proven either way. Repeat on the charger; if it then passes, go on, and the guide says the glasses catch up when the phone wakes |
| Only S6 fails, ticks steady | Set the MemoMind app's battery use to Unrestricted and repeat. Still failing: go on, and the guide says the glasses follow Buddy while the phone's screen is on |
| S5 fails, or both loopback addresses are blocked in S2 | Stop, ask Nicholas, then replan. Recommended to offer: Buddy draws through its own Bluetooth connection to the running Web Bridge. Smaller option: ship it working only with the MemoMind app in front |
| Nothing shows in S3 although the display calls succeed | Import the stock `web_bridge.gmp` by itself and repeat. Still nothing: stop, ask Nicholas, then replan |
| S1 is refused in every form | Stop and park the feature. Nicholas asks MemoMind how Workbench takes unsigned packages |
| S4: single click never arrives, or the glasses' own menu takes it | The talk click becomes the double click: the one constant on each side, its tests and the guide. A long press is out (it closes the plugin) |
| S4: no usable click at all | Stop, ask Nicholas, then replan: a head movement would need its own permission and a guard against false starts |
| S7: text gone after a voice turn | Plugin redraws everything whenever the state changes away from `listening` |

### 2. Plugin: sources and logic
`glasses/plugin/{manifest.json,index.html,style.css,plugin.js,buddy.js}`, `glasses/test/buddy.test.mjs`,
`.github/workflows/build.yml` (`helper-tests`: `node --test glasses/test/*.test.mjs`).
- `buddy.js` is pure and takes `fetch`, `draw`, `sleep` as arguments: `screen(state)` gives the two boxes' text (status
  line and body; `idle` is just "Buddy"), `run()` is the loop. It draws only on change, and a state counts as drawn only
  once both boxes were written. A failed write (`BUSY`, `RATE_LIMITED`) is repeated up to twice, 1 s apart; after that the
  loop polls on with the received `v` and draws again at the next answer, 25 s later at most. A closed or replaced runtime
  ends the loop. It backs off 2, 5, 15, 30 s when Buddy is unreachable and says so once; on 401 it drops the token and
  shows "Click to pair"; on 403 `off` it says where the switch is and looks again every 30 s. `press(event)` ignores all
  but `TALK` (the click S4 proved): paired, it posts the event; unpaired, it pairs and shows the code.
- `plugin.js` wires it to the SDK: `createPage`, `subscribeEvents(['button', 'connection'])` and then the listeners, full
  redraw on `connection` and on lifecycle `running`, token in `gm.storage`, a **Pair** button with the code.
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
`J/Glasses.java`, `J/SettingsTool.java`, `J/WebDevices.java` (`hidden` and the key-making lines become package-private),
`GlassesTest.java`, `SettingsCoverageTest.java`.
- Preferences file `glasses` holds only `on`. Not in `Backup.PREFS`, like `web_devices`. The token is in memory.
- `handle(method, path, query, auth, origin, body, Phone)` returns code, headers and JSON. `Phone` is the seam for tests:
  `on()`, `look()`, `talk()` (the `Talk` above), `ask(code, gone)` (the card, on the request's thread) and `onMain(block)`:
  `WebDevices.onMain` in the app, run in place in tests, where Android's handler does nothing.
- `look()` is the Android side: it returns plain strings, the reply already through `Ui.linkText` (which needs Android's text
  classes, so it can't run in our tests). `view(look)` is plain Java: priority, hidden card, incognito, length cut to what S3
  measured, next expiry, hash.
- Order of checks: `Origin` not `https://<id>.plugin.invalid` → 403 without CORS headers; `OPTIONS` → 204 with them and
  no data, also when the setting is off (else the page only sees a network error, not "off"); setting off → 403 `off`; then
  the token in constant time → 401, except for `pair`. Every answer to an allowed origin has the CORS headers, errors too.
- Setting `glasses` (on/off, default off) in `SettingsTool.added`, and in `keepsCard`: it lets something in, so it cards even
  in a Bypass chat. Off calls `forget()`.

### 6. Buddy: wiring and the voice turn
`J/McpServer.java`, `J/Bubble.java`, `J/Voice.java`, `J/Glasses.java`.
- `McpServer.handle`: the `/glasses/` route goes after the two `remote` branches, so Tailscale callers never reach it, and
  before the general token check. Bodies are limited to `STRANGER_BODY`; `known(s)` only after the token is accepted, or
  once a pairing card is up (one at a time); `CALLER_GONE` is set, so the card closes if the page goes away or the pairing is
  revoked. `send` gets an overload for the CORS headers (`Max-Age` 600). `acceptLoop` calls `Glasses.forget()` right after
  each bind, `stop()` too.
- Change signals: a `ChatHub.Listener` (chats, messages, cards) and one line in `Voice.screenHold` (listening starts, ends).
- `Bubble.speakCard`: its first line leaves the pairing card alone (`Glasses.cardText`).
- `Bubble.talk`: returns null when it started, else the reason (no microphone permission, or `Voice.listen`'s error), and
  takes an optional `Voice.Listener` that gets the outcome instead of `hub.send` and the toasts. Other callers are unchanged.
- The event call runs `Glasses.tap` in one `Phone.onMain` block: switch and token once more, busy check, start. No answer
  from the block (it timed out or threw), or listening that ended before `listen` returned, is `failed`, not `listening`.
  Nothing heard, or an error: a note.
- Log tag `BuddyGlasses`: each event with its result, screen on, locked; 1.5 s into a turn, whether Android silenced any
  active recording (`isClientSilenced`); then heard, nothing or ended. Never the words.

### 7. Switch in Settings
`J/OtherDevicesActivity.java`, `app/src/main/res/values/strings.xml`: one row on **Other devices**, with a line saying whether
a plugin is paired, and the pairing card's text. English only, as the fork's other strings. This also gives the F-Droid
build a switch, as it has no `buddy_settings`.

### 8. Docs
`docs/GUIDE.md`: a short "MemoMind glasses" section under Other devices (turn on, build, import, pair and pair again after
a restart, what the click does, what is shown, limits from the spike) and a line in "Security in detail". `verify.md` gets
the pending device checks.

## Test plan

| Done when | Proof |
|---|---|
| Package builds on the phone with a script | Verifier runs `glasses/build.sh` in Buddy's Linux from a clean checkout, then again offline; `unzip -l` of both outputs. Not in CI, which would depend on MemoMind's repo |
| Served over MMAPP/1, steps written down | `serve_test.py` in CI: exact OK line, hash matches the bytes, both errors. Spike S1 proves the real import; `glasses/README.md` has the steps |
| Status and reply on the HUD | `GlassesTest`, on `view`: the exact text of a reply and of a clipped one, each state and its priority, card text, hidden card and incognito give no text, reply and note expiry, same content gives same `v`, changed content ends the wait. `buddy.test.mjs`: screen per state, draws only on change, redraw after reconnect, the second box refused once (the same state is drawn again without a reconnect), refused every time (the retries stop until the next answer), backoff, 401 and 403. On-glasses: pending |
| Click starts a voice turn | `GlassesTest`, event call through the real `tap` with a fake recorder and sender: the talk click starts one listening, and its words are sent once; busy starts and stops nothing; a start error gives `failed` with the reason; refused, nothing heard, an error or cut off sends nothing; the other click, `nod` and junk are `ignored`. `buddy.test.mjs`: only the talk click posts, with the shown `v`. Code review confirms the real sender is `sendTalk(text, true)`. On-glasses: pending |
| Local only, token, off by default, `buddy_settings` | `GlassesTest`: off → 403 for every call but the preflight, no or wrong token → 401, both readable (CORS headers); foreign `Origin` → 403. Off: `OPTIONS` gives 204 and no data, the call after it 403, with no card, look or microphone. Off, or a new pairing, while a poll waits: it ends at once with 403 or 401 and no text. Off and on while a pairing card waits, then approved: no token. Card denied: no token. A code of 5 or 7 digits, with letters or with non-ASCII digits: 400 and no card. After `forget()`, which is all that bind and stop call, the old token gets 401 for `state` and `event` and nothing records. `SettingsCoverageTest`: default off, reads, changes, denied stays, `keepsCard`. Code review confirms that the route is unreachable when `remote`, that `acceptLoop` and `stop()` call `forget()`, and that `speakCard` skips the pairing card before it speaks or listens. The real restart and the silent card: pending checks 1 and 7 |
| CI green, guide section | Build workflow, including the F-Droid reproducibility check; `docs/GUIDE.md` |

**Pending until the release is on the phone** (no blocking gate; `VERDICT: PARTIAL` until done):
1. `buddy_settings glasses on`, import, pair, with "Read replies aloud" and "Answer cards by voice" both on and the phone
   unlocked: the card shows the page's code, isn't read out, and the microphone stays off until it is answered by hand. Deny
   first: the plugin stays unpaired. Pair again and approve: it connects. Once more with another card already waiting.
2. Click, ask "what time is it": listening, thinking, then the reply on the glasses, also spoken. Five times.
3. The same with another app in front, then locked with the screen on, then screen off. `logcat -s BuddyGlasses` says whether the
   microphone was silenced. If it was, the glasses must show the note, and the guide gets the limit.
4. A card in a test chat shows as waiting, and disappears once answered.
5. Click during a phone call: nothing starts.
6. With Tailscale connected, **Other devices** (or Phone tools on Tailscale) on and the glasses switch on, `curl` to port 8765
   on the phone's Tailscale address for `/glasses/state`: 404. With both of those off nothing listens there, so "connection
   refused" is recorded as "no listener", not as a pass.
7. Setting off: the plugin says so. On again: it asks to pair. Restart Buddy: it asks to pair, and one click and one tap do it.
8. An hour of wearing it with the plugin on: battery use of Buddy and MemoMind, noted in `verify.md`.

## Risks

- **The plugin stalls in the background or when locked.** The biggest one; step 1 settles it before any Buddy code.
- **Silent microphone with the screen off.** Falls back to a note on the glasses and a log line (pending check 3).
- **The glasses' own menu also reacts to a click.** S4 shows it; the double click is then a one-line change on each side.
- **A process that holds Buddy's port while Buddy is down** can show false text on the glasses, and could pass on a pairing
  begun at that moment. Its token from before is worthless. Accepted: it needs Buddy down and Nicholas approving a card for a
  pairing he started then.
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
2. **Should the glasses stay paired when Buddy restarts (an update, a reboot)?**
   - **No, pair again with one click and one tap (recommended):** the simplest safe way, as nothing that could be stolen while
     Buddy is down is worth anything afterwards.
   - Yes, with signed requests: no re-pairing, but more security code on both sides to write and review.

## Coder blocker (step 4 only)
Step 4 (`glasses/serve.py` speaking MMAPP/1, and the ZIP with the `web_bridge` files that step 3 was to pack) is not built.
Spike S1 (decisions.md, "spike results") found that a package served from the phone is refused: "only accessible to its
developer"; the Workbench imports only from Desktop Studio signed in with Nicholas's developer account. Nothing else in the
plan depends on it. Steps 2, 3 and 5-8 were done; the import steps for Studio are in `glasses/README.md` and GUIDE.
Brief done-when 2 ("a script in Buddy's Linux serves it over MMAPP/1") needs a decision from Nicholas: accept the Studio route
(a Mac in the loop, which `run_on_computer` can drive), or ask MemoMind how Workbench takes unsigned packages from a phone.
