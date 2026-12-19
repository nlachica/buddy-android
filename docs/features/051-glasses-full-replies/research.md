# Research: 051-glasses-full-replies
<!-- Researcher writes here. Sources on every claim. -->

## 2026-12-18 - Researcher (claude-sonnet-5-5)

Paths: `J/` = `app/src/main/java/app/buddy/assistant/`.

## Summary

- The plugin path shows the **current** chat (`sessions.current`), not the Glasses chat (`J/Glasses.java:424-431`). Selecting `Prefs.glassesChat(c)` is the core change. The id can be null or point to a deleted or incognito chat (`J/Prefs.java:31`, `J/GlassesLink.java:568-573`).
- **The `glasses` switch is off on this phone** (`buddy_settings glasses` -> `off`, read 2026-12-18), so the plugin gets 403 "off" (`J/Glasses.java` `handle`) and nothing shows. The brief's "installed and working" should be confirmed (which plugin, last paired when). The token also dies on every Buddy restart, so an update means pairing again (`docs/GUIDE.md:123`).
- `glasses_chat` is set to `glasses` on this phone (read 2026-12-18), so Hi Memo goes to the Glasses chat. The default is `last_used` (`J/Prefs.java:39-41`), so the brief's "the chat Hi Memo questions go to" is not true by default.
- Conflict to decide: the glasses click sends to `sessions.current` (`J/ChatHub.java:390-399`). If only the Glasses chat's replies show, a click turn made while another chat is current never shows its reply (against done-when 1 as worded, and the non-goal on other chats). Either the click targets the Glasses chat, or the view also follows the click's chat.
- `lastReply` is only the **last** text block of a run (`J/ChatHub.java:2318`), is cleared at run start (`:2890`) and is not saved (`J/Sessions.java:288`, `:681-684`). "The whole thing" likely means all BUDDY messages since the last USER message. Errors are `Kind.ERROR` and are not in `lastReply`.
- Expiry uses `s.updated` (`J/Glasses.java:430`), which any added message moves (`J/Sessions.java:553`). A page turn needs its own timestamp and page index in `Glasses`.
- **Paging can be done in Buddy alone, with no re-import**, if a single click means "next page" while a multi-page reply is on screen: the plugin already posts single clicks with the `v` on screen and draws whatever text Buddy returns. Any other gesture needs a plugin change, because `press()` drops everything but `button/single` (`glasses/plugin/buddy.js`, `press`).
- How many characters or lines fit the 580x260 body box was never measured (`MAX_TEXT = 280` is a guess: `docs/features/039-glasses-app/decisions.md`, "Text limit"). The page size must be one tunable constant, counted in lines as well as characters.
- Plugin re-import needs Desktop Studio on a computer (`glasses/README.md`, "Import"). Avoiding plugin code changes avoids that.

## Repo map

- `J/Glasses.java`
  - constants `REPLY_MS=60_000`, `NOTE_MS`, `MAX_TEXT=280`, `TALK_EVENT/ACTION` (top).
  - `Look` (plain values), `view(Look, now)`: priority listening > waiting > thinking > note > reply > idle; `v` = hash of state+text; `expiresIn` wakes the long poll. `clip()` cuts at 280.
  - `event()`: only `button/single` acts, calling `tap()`; returns `{result}`. The posted `v` is currently ignored.
  - `Real.look()` (`:390-437`): registers a `ChatHub.Listener` once, then reads current chat, pending card and voice state on the main thread.
- `J/ChatHub.java`: `sendTalk` `:390`; `sendGlasses` `:447`; BUDDY text sets `lastReply` `:2318`, `:2387-2391`.
- `J/GlassesLink.java` (Hi Memo/OpenClaw, a separate path): `deliver` `:555-600`; creates the Glasses chat, names it `R.string.memo_chat` and saves its id; sets `chat.watch`; speaks replies. It sends MemoMind its own text, capped at 3000 chars. Spoken output is out of scope.
- `J/McpServer.java:375-392`: the `/glasses/*` route, loopback only.
- `glasses/plugin/buddy.js`: long poll `/glasses/state?v=`, `screen()` maps state to [status, body], `press()` posts the click; only `result == 'failed'` is shown, other results are ignored (so a new `"page"` result is harmless to the installed plugin).
- `glasses/plugin/plugin.js`: two `updateText` boxes, status 580x60 and body 580x260 at y=80; subscribes to `button` and `connection`.
- `glasses/plugin/manifest.json`: version `0.1.0` (done-when 5 wants a bump).
- Docs: `docs/GUIDE.md:116-125` (MemoMind glasses; `:118` says replies come from the Talk chat, so it must change), `glasses/README.md`.
- Tests: `app/src/test/java/app/buddy/assistant/GlassesTest.java` (`FakePhone`, `FakeTalk`, `reply(text, at)`, `aLongTextIsCutToTheLimit` and `aReplyAndANoteExpire` will need updating); `glasses/test/buddy.test.mjs`.
- Commands: `node --test glasses/test/*.test.mjs` (run here 2026-12-18: 19 pass, 0 fail; CI step in `.github/workflows/build.yml`). JUnit runs in CI only (`./gradlew testGithubDebugUnitTest`): no Gradle and no working `javac` on the phone (`docs/features/047-glasses-audio-first/decisions.md`). `glasses/build.sh` builds the `.mmpkg`.
- Reusable: the `Glasses.note/noteAt` static-state pattern plus `changed()` for page state; `Ui.linkText` (`J/Ui.java:1163`) for markdown to plain text; `GlassesLink.saved()` for the incognito/deleted rule.

## Prior art

- MemoMind SDK, pinned `72cf1d8` (https://github.com/memomind-open/plugin-open-platform):
  - `GlassSDK/docs/HUD_PROTOCOL.md`: text wraps within its box; no font selection, alignment or scroll field; at most 16 objects.
  - `GlassSDK/examples/web_bridge/plugin.c` `draw_text`: an LVGL label with `LABEL_WRAP` and a fixed box; no scrolling is set up. Overflow is therefore presumably clipped (unverified on device).
  - `GlassSDK/docs/GRAPHICS.md`: fonts, measurement and line height belong to the Host, so capacity can't be computed from the SDK.
- Current upstream `main` (2026-12-18, `ba2a892`): the novel-reader example does paging with its own `.gmp`, measured on the glasses (`GlassSDK/examples/novel_reader/README.md`). The stock Web Bridge offers no measurement. Triple click needs newer firmware (`GlassSDK/docs/INPUT.md`).
- Inputs: single, double, release, nod and shake all arrived in the 039 spike (S4, `docs/features/039-glasses-app/decisions.md`). Long press closes the plugin (same file, "The talk click is single, else double").

## Constraints and risks

- **Remapping single click** removes "click to talk" while pages are up (up to the expiry). Needs a rule for the last page (click talks again, or wraps). Done-when 2 allows a documented mapping change. The plugin's page text says "click the glasses" (`glasses/plugin/index.html`).
- **Double click** keeps talk unchanged but needs `press()` changed, a re-import, and Buddy to accept `action:"double"`. It was not checked whether a double click also produces single events on the real glasses (unverified; Studio's simulator does not, per `INPUT.md`).
- **Stale clicks:** the click carries `v` (`drawnV || v`), so Buddy can tell which page the wearer saw. A click that races a new reply should not skip a page.
- **Newlines:** replies are markdown turned to plain text, with lists and blank lines. A character count alone overflows the box. No measurement of characters per line exists; a post-release glasses check is needed.
- **Status line:** done-when 2 wants "1/3" on the first page and a last-page marker. It can be part of the `text` Buddy sends (no plugin change); putting it in the status box needs one.
- **Incognito:** keep "The reply is on the phone" (`J/Glasses.java`, `view`), with no pages. `GlassesLink.saved()` treats an incognito Glasses chat as gone and creates a new one on the next Hi Memo question, so then the id moves.
- **Thinking/waiting:** `running` and `card` outrank the reply in `view`. They must use the Glasses chat's `running`, or typing in another chat hides the reply behind "Thinking". Cards from any chat must still show (039 behaviour).
- **Hi Memo turns:** MemoMind shows OpenClaw replies itself (comment at `J/GlassesLink.java:633`). How that interacts with an open plugin screen is unverified.
- **Plugin must be running:** replies show only while the Buddy plugin is open on the glasses; delivery worked with the phone locked (spike S5/S6).
- Loopback only; token is in memory (039 decisions). No new permissions needed.
