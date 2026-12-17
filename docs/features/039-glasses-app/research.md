# Research: 039-glasses-app

## 2026-12-16 (Researcher, claude-sonnet-5-5)

Short names: **SDK** = github.com/memomind-open/plugin-open-platform at `72cf1d8` (2026-12-15); paths under it are written `SDK:…`.
**J** = `app/src/main/java/app/buddy/assistant`. **APK** = MemoMind app `com.memomind.ai.aphrodite` 1.3.85 (135) on the
phone, read with `dexdump` on its `classes8.dex`.

## Summary

- A phone web plugin (`.mmpkg`) is required: only it can reach Buddy. A glasses `.gmp` talks to the App alone. The
  stock **GM Web Bridge** `.gmp` already draws `gm.display.*` text and forwards button and head-gesture events, so no
  C code is needed (`SDK:GlassSDK/examples/web_bridge/README.md`). A prebuilt one is in the SDK.
- **The App lets a plugin call `http://127.0.0.1:<port>`** if the `network` permission is granted: it adds
  `http: https: ws: wss:` to the CSP `connect-src` and un-blocks network loads (APK `PluginWebViewNetworkPolicy`).
  Cleartext is allowed for `127.0.0.1` and `localhost` (APK `res/xml/network_security_config.xml`). Not yet run.
- The plugin's origin is `https://<sessionId>.plugin.invalid` (APK `PluginWebViewSession`), so Buddy must answer a
  CORS preflight (`OPTIONS`, `Access-Control-Allow-Origin`, `Authorization` header), and the origin changes per session.
- Buddy's `McpServer` (127.0.0.1:8765) has no CORS and returns 401 to anything without its token before routing
  (`J/McpServer.java`, the `if (!known && !sshKey)` check), so a glasses route must sit before that check, or be its
  own server.
- Whether the plugin **keeps running with the App in the background or the phone locked is unknown**. The App has a
  `connectedDevice` foreground service, but also calls `WebView.onPause()` from a `setActive` method (APK). This is the
  biggest product risk. Prior art lists the same as untested.
- Voice turn: `Bubble.assist()` is the tap-equivalent entry, but while a chat runs or a card waits it opens the panel
  instead of listening (`J/Bubble.java:1810-1832`). `WakeWord.onWake` only works with "Hey buddy" on
  (`J/WakeWord.java:150`).
- State and reply already have readers: `WebDevices.state()` (long poll with a version number, chats, running,
  waiting, card) is the pattern to copy (`J/WebDevices.java:251-300, ~750-790`). Listening and speaking have no
  change listener.
- Install: a ZIP with the `.mmpkg` (and optionally `.gmp`) at its root, served by a tiny raw-TCP `MMAPP/1` server
  (`SDK:PhoneSDK/docs/web-plugin/lan-install.md`). Python 3 and Node 24 are in Buddy's Linux.
- An agent in Buddy's Linux shares loopback and can read its files. A glasses token stored there would let an agent
  start voice turns, and in phase 2 **approve its own cards** (compare the guard comment in `McpServer.handle`, `/web/`).

## Repo map

**Voice turn entry points**
- `J/Bubble.java:1810` `assist()`: locked, card, running, Live voice, panel open, else `talk(true)`.
- `J/Bubble.java:1868` `void talk(boolean assist, WakeWord.Turn turn, int window)`: listens beside the bubble, sends to
  `sessions.current` (creates one if none). With `assist` true the reply opens the panel.
- `J/AssistActivity.java`: same path from outside; calls `HeadsetMic.start` first for a headset button unless
  `AudioRoute.picksInput`. It already handles `VOICE_COMMAND` from Bluetooth headsets. Whether any glasses control
  sends that is unverified.
- `J/WakeWord.java:150` `onWake`: needs `WakeService` and its loop; also does barge-in (stops speech).
- `J/WakeService.java` `inputs()`: `Voice.listening() || CodexLive.on() || MicServer.serving()` = Buddy has the mic.
- Phone glasses are connected as HFP + A2DP + SPP (`dumpsys bluetooth_manager`: `MemoMind One-DFB3 … SPP,AudioSink,
  Avrcp,Handsfree`).

**State and replies**
- `J/ChatHub.java:16` `Listener { onChatsChanged(); onMessage(ses, msg) }`, `addListener` at `:194`; `latestRunning()`
  at `:2753`; `changed()` at `:3129`. `ses.running`, `ses.lastReply` (set at `:2292`, `:2360`, cleared `:2861`).
- `J/Voice.java:93` `listening()`, `:1147` `isSpeaking()`.
- Cards: `J/Bubble.java:2734` `pendingConfirmText()`, `:2740` `pendingOptions()`, `openCards()`, `waitingIn(s)`,
  `cardCount()`. `showCard` calls `hub.changed()`.
- `J/WebDevices.java:149` `hidden(b)`: phone-only and incognito cards are never sent off the phone; incognito chats are
  left off the list. Reuse both rules.
- Phase 2: `J/WebDevices.java:969` `answer()` checks the card text still matches, then `answerFromApp` /
  `pickFromApp`. Same shape works for nod/shake.

**Local server**
- `J/McpServer.java:31` port 8765, bound to 127.0.0.1; a second Tailscale listener (`remote=true`) serves only paired
  computers, `/pair` and `/web/`. Has bounded headers and bodies, long-poll handling (`known(s)`), `send()` helpers.
  Started in `J/BuddyService.java:125`, so it lives only while the accessibility service does.
- `J/MicServer.java:122` another loopback server (port 8766) with a random token written into Buddy's Linux.

**Settings**
- `J/SettingsTool.java`: `flag(name, get, set, after)` entries (e.g. `other_devices` `:525`); `keepsCard` (`:2001`)
  lists the settings that still card in Bypass, including "what lets someone else in": a glasses switch belongs there.
- Secrets use `Secrets` (`Secrets.get(svc, …)`); buddy_settings never shows tokens (its description at `:1935`).
- Tests: `app/src/test/java/app/buddy/assistant/SettingsCoverageTest.java` (lists such settings, `:596-674`),
  `FakePrefs.java` for Context-free prefs.
- Strings exist in `app/src/main/res/values` plus 18 `values-*` locales.
- `buddy_settings` is github flavor only (`J/Tools.java:445`).

**Build, test, CI**
- `.github/workflows/build.yml`: job `helper-tests` runs `linux/test/run.sh` and `tools/upstream-sync-test.sh`; `apk`
  needs it and runs `./gradlew testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:…`, then checks
  F-Droid has no Google code and is reproducible. A Node test for the plugin would be a step in `helper-tests`.
- No Gradle or JUnit runs on the phone; Java unit tests are CI-only (`docs/features/032-hey-buddy-wake-word/verify.md:4`).
  Some pure classes have `javac` scripts (`tools/limits-test.sh`).
- `build.sh` (on-device APK) compiles `src/main/java` + `src/github/java` with no Maven.

**Plugin SDK facts**
- Manifest: `bridgeVersion "2.0"`, `permissionPolicyVersion 1`, permission objects; at most 10
  (`SDK:PhoneSDK/docs/web-plugin/package-format.md`). Needed here: `display`, `device.events` (`scope.types`:
  `button`, `imuGesture`, `connection`), `network`, `storage`.
- Packer: `node SDK:PhoneSDK/tools/build-mmpkg.mjs <dir> <out.mmpkg>`: pure Node, no npm install seen in its imports
  (it imports `../packages/bridge-contract`). Deterministic ZIP, per-file SHA-256. 10 MB cap.
- Bridge: the SDK is `SDK:PhoneSDK/packages/web-sdk/src/index.js`; `SDK:PhoneSDK/examples/app-counter/plugin.js` shows
  the raw protocol (`window.MemoPluginBridge.postMessage`, `__memoPluginBootstrap/Resolve/Emit`) with no SDK, though
  the SDK skill says not to treat it as a general template.
- Inputs: `onButton` `single|double|long` (`triple` needs newer firmware, `SDK:GlassSDK/docs/INPUT.md`); `onGesture`
  `headRaise, headLower, left, right, nod, shake, headRaiseTimeout, headLowerTimeout`, with `active`
  (`SDK:PhoneSDK/docs/web-plugin/developer-guide.md` 8.2-8.3).
- Display: 600×350, GRAY_4; `createPage`, `updateText({id,x,y,width,height,border,radius,text})`, `closePage`. Web
  Bridge keeps 16 objects, wraps text, has no font or alignment field (`SDK:GlassSDK/docs/HUD_PROTOCOL.md`).
- Lifecycle: `starting|running|suspended|stopped|failed`, event `runtime.lifecycleChanged`.
- LAN install: the app sends `MMAPP/1 GET - -\n`; reply `MMAPP/1 OK <size> <sha256> <A|B|AB> <pct-encoded name.zip>\n`
  then the bytes. Default port 18765; errors `invalid-request`, `invalid-package`. The doc does not say which of A/B is
  phone vs glasses; presumably A = phone, B = glasses (unverified).
- App path: Settings › Memo Lab › Developer Workbench › Scan to open app; manual IPv4 + port is accepted
  (`SDK:GlassSDK/docs/INSTALLATION.md`). Whether it accepts `127.0.0.1` is unverified; the Wi-Fi IP is the fallback,
  which means the server binds beyond loopback while installing.
- Paired sample ZIP `SDK:PhoneSDK/dist/pixel-image-viewer-0.1.13-paired.zip` holds `.mmpkg`, `.gmp`, `review.json`,
  `source.enc`. The prebuilt `SDK:GlassSDK/build-host/.build/web_bridge/` has `web_bridge.gmp`,
  `web_bridge.review.json`, `web_bridge.review-source.enc`. The App also bundles a `web_bridge.gmp`
  (APK `assets/flutter_assets/packages/module_developer_workbench/assets/plugin_device/`); whether it is used
  automatically for a phone-only package is unverified.

## Prior art

- **github.com/dvreno/agent-dashboard** (MIT, last commit 2026-11-10): Claude Code on MemoMind with HUD text, nod/shake
  approvals, button, voice. Web plugin long-polls a relay (`phone/relay-client.js` also allows
  `http://127.0.0.1`), manifest has `network`, CSP lists `http://127.0.0.1:8787`. Useful: ignore gestures 0.8 s after a
  card appears; high-risk needs nod + button; long press exits the plugin, so don't bind it; the glasses cache `.gmp` by
  `manifest.name`; falls back to stock `web_bridge`. Its README says it has **not run on real glasses**, and
  background/locked polling is unknown. It generates MemoMind's SDK at build time and does not commit it
  (`scripts/sync-sdk.mjs`, citing Developer Platform Terms §10.1).
- SDK examples `app-counter` (subscribe + draw) and `life-desk` (fetch + events).
- WebSearch 2026-12-16 found no official document on localhost access from plugins.

## Constraints and risks

- **Background/lock (unverified):** JS timers and long polls may stall when the App is not in front. Check on glasses
  before building much on it; design for reconnect and a full-state resync.
- **Mic from the background (unverified):** a turn started by a socket request has no visible activity. Today's paths
  start from a tap, a headset button (via an activity) or the wake word's microphone service. Android may give silence.
  `AssistActivity`-style launch or the wake service's recorder are the candidates.
- **Loopback from WebView (unverified on device):** https page to `http://127.0.0.1` relies on Chromium treating
  loopback as trustworthy for mixed content, and on Local Network Access not being enforced in WebView
  (phone has WebView 159). A Chromium thread says WebView grants it unconditionally, older statement
  (groups.google.com/a/chromium.org/g/blink-dev/c/lRnFRIfzDMU). The APK also has a GeckoView variant of the same policy;
  which engine runs Workbench plugins is unverified. The plugin's own `<meta>` CSP must list the Buddy URL too.
- **Token delivery:** the plugin needs it once (typed/pasted on its phone page and kept with `storage`, or baked into
  the locally built package). Any phone app can try the loopback port, so require the token on every request.
- **Network permission is broad:** the App can't restrict a plugin to loopback; only our CSP does.
- **Licensing:** the SDK `LICENSE` only points to open-platform.memo-mind.com/terms (effective 2026-12-10). Buddy's repo
  is public: fetch the SDK and `web_bridge.gmp` at a pinned commit in the build script rather than committing them.
  §10.1 itself not read here (unverified).
- **Sideloading:** `package-format.md` says unsigned `.mmpkg` installs only in Debug builds; the phone's App is not
  debuggable. Nicholas's Workbench access is presumably what enables it (unverified until the first import).
- A successful display call confirms delivery, not that anything is visible (`HUD_PROTOCOL.md`).
- `headRaise`/`left`/`right` fire in normal head movement; a single button click is the safer talk trigger.
- F-Droid reproducibility and `build.sh` must keep building: keep Buddy-side code plain Java.

## Answers to open questions

None: `plan.md` had no `## Open questions`.
