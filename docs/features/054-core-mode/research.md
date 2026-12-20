# Research: 054-core-mode
<!-- Researcher writes here. Sources on every claim. -->

## 2026-12-19 - Researcher (claude-sonnet-5-5)

`J/` = `app/src/main/java/app/buddy/assistant/`. Code reading only: nothing was built, run or driven on the phone.
I did not open the Claude app, so none of its UI tree is verified (opening it would pull work content into this run).

## Summary

- **Routing seam:** `GlassesLink.Phone.deliver(text, reply)` (`J/GlassesLink.java:557`), main thread. Branch there, before `target(...)` picks a chat: no ChatHub message and no model. Reply with `Reply.text/end` and speak with `Voice.speak(app, words, true)` as `Turn.onMessage` does (`:623-640`). UI work must move to a worker thread.
- **Hidden-screen lifetime is the main trap.** A chat's display closes **60 s after its run ends** (`J/ChatHub.java:2924-2936`, `:2873`). So today's "stay parked" in `work-core` lasts about a minute in the background Glasses chat. Core mode needs its own keep-alive.
- A display under a made-up key (for example `core`) is closed by the keeper within 2 minutes: it has no chat behind it (`J/Background.java:464-495`, `close` when `sessions.find` is null or `!s.background`). The helper also drops a display unused for 10 min (`J/Shell.java:62`, `:603-608`) and sleeps it after 5 min unattended (`:458`); any `start`/`gesture` wakes it again (`:396-401`).
- Locked phone: supported. The display is made trusted and "always unlocked" (`J/Shell.java:550-561`), and background tool calls skip the lock check (`J/Tools.java`, `Triggers.locked` guard is `!background()`; `docs/GUIDE.md:172,186`). Exception: phones whose hidden screen sleeps with the real one (`docs/GUIDE.md:185`, pref `bg_shared_power`, `J/Prefs.java:75`). This phone's value is unverified.
- **Send may raise an approval card** if driven through `Tools`: a send-labelled button asks unless the app is on Trust or the chat skips cards (`J/Tools.java` `guard`, `J/Guard.java:273,480-486`). Plain accessibility actions from Buddy's own code would bypass `Guard`; if so, the code itself must tap only the composer and Send.
- **The glasses' exit gesture is probably invisible to Buddy** (unverified). MemoMind handles the AI-page exit inside its own app. Plan for voice exit + idle timeout; do not rely on the gesture.
- **Continuous Conversation is app-driven (VAD)** and Buddy speaks the reply itself, so whether MemoMind's next listening round hears Buddy's TTS, or ends before a ~5 s Core answer, is unverified. Needs a device test.
- **Core replies kept out of chat history will not reach the 039/051 display plugin**, which only shows Glasses-chat messages (`J/Glasses.java:204-215`, `:235-256`). The text still goes back in the OpenClaw reply, which MemoMind shows (brief 046).
- The "Claude is typing" wait has a start race: right after Send the indicator may not be there yet, so "gone" is true at once. Wait for the sent message or the indicator first, then for it to go.
- JUnit runs only in CI (`.github/workflows/build.yml`, `testGithubDebugUnitTest`; `docs/features/043-hi-memo-buddy/verify.md:4`). Keep the parsing, phrase matching and state machine in pure static methods.

## Repo map

**Glasses voice turn**
- `J/GlassesLink.java`: WS gateway `chat` `:297-316` and SSE `post` `:318-433` both end in `asker.ask`. `Reply`/`Asker` `:33-40`. `Answer.text/end/gone` follow `post`. `reply.text` is synchronized, safe from any thread.
- `deliver` `:557-596`; spoken phrases `phrase()` `:475` (WORKING at 6 s, HANDOVER at 120 s); `notifyPhone` `:488` (>20 s).
- `Turn` holds a partial wake lock (`:618`). A Core turn needs its own: it has no `Turn`.
- Logs carry no speech (`:253`, `:304`, `:419`); keep it that way.
- Speech: `Voice.speak(c, text, true)` `J/Voice.java:716-738` (phone engine; drops the text if Buddy is listening); `Voice.warm` `:817`; `Voice.spoken` strips markdown and links.
- Settings: `glasses_chat` = `last_used|glasses` (`J/Prefs.java:40`, `J/SettingsTool.java:528`); Glasses chat id `Prefs.glassesChat` `:31`. New strings go beside `memo_*` in `res/values*`.

**Driving the app**
- `J/Tools.java`: `call` `:510` (instance made at `J/BuddyService.java:115`); needs `McpServer.CALLER_CHAT` set (`J/McpServer.java:501`); picks the display at `:660-678`. `openApp` `:3358` (hidden: helper `start <chat> <component>`), `typeNow` `:2935` (`ACTION_SET_TEXT`, no keyboard needed), `tapNow` `:2560`, `waitFor` `:1714` (250 ms poll, max 30 s per call), `windows()` `:1384`, `visibleTexts()` `:1663`, `findText` `:1684`, `step`/`do_steps` (same checks as single tools).
- Going through `Tools.call` also updates the bubble ("using your phone", `onToolActivity`/`showActivity`) and runs the guard/first-use cards (`firstUse` `:1237`).
- `J/Background.java`: `setUp` `:72`, `on` `:268`, `display(c, key)` `:278` (starts the helper if needed, throws `Unavailable` with a reason), `gesture` `:397`, `appOn(svc, key)` `:410` (front package on the display), `close` `:356`, `rest` `:374`.
- `J/TakeOver.java`: if the user opens the same app on the real screen, its task leaves the hidden screen; `hold(key, gone)` `:285` blocks up to 8 min. A Core turn should fail fast here, not wait.
- `J/Routines.java:34,119-136`: saved step sequences replayed without a model for each step. They replay taps/typing only; they cannot extract a reply. Not enough alone.
- `J/HiddenMute.java`: apps on hidden screens are muted (checked from `Background.display`).

**The work-core steps** (`/root/.agents/skills/work-core/SKILL.md`): open `com.anthropic.claude`; bottom tab Projects -> Core (header "Core"); tap "Ask Claude"; type; "Send"; wait for "Claude is typing" to go (30 s, repeat); read the newest reply under his message. Sign-in or personal account: stop. Never approve outward actions. It says to add "Keep it short" on voice turns. These labels are from the skill, not re-checked here.

**Tests**: `app/src/test/java/app/buddy/assistant/{GlassesLinkTest,GlassesTargetTest,GlassesTest,FakePrefs}.java`; CI also runs `node --test glasses/test/*.test.mjs`.

## Prior art

- `glasses-orchestrator/docs/features/001-glasses-orchestrator-design/research-direct-core.md` (2026-12-19): no API or deep link into a Project; no Enterprise voice mode; the GUI path is the only way. Estimate 7-8 s (2-3 s GUI + ~5 s Core + MemoMind STT), "medium" confidence on the number.
- MemoMind app strings (`/tmp/mm039/x/libapp.txt`): `memo_ai_continuous_conversation` (l.15196); `[kws] Ignore device KWS stop event because conversation end is app-driven by VAD` (l.12686); `[kws] start next round listening` (l.5896); `[kws] wait device answer display completed` (l.35652); `[kws] glasses AI page exited, cancel pending final end` (l.24619); `chat.send` (l.65836). No `chat.abort` string found, which suggests exit sends nothing to the gateway (unverified).
- 039: a long press closes the display plugin, not something Buddy binds (`docs/features/039-glasses-app/research.md:116`, `051-glasses-full-replies/research.md:45`). That is the plugin, not the Memo AI page.
- I did not search upstream `ghorbelhamdi/buddy-android` issues: MemoMind support is fork-only.

## Constraints and risks

- **Exit signal:** if MemoMind did send something on exit, it would show as `BuddyGlasses: unknown method X` (`J/GlassesLink.java:253`, WS) or a `hang-up` line mid-request (`:101`). A device test with logcat settles it. A hang-up mid-turn is visible as `Reply.gone()`; it is not proof of a user exit.
- **Which transport carries a turn** (WS `chat.send` or SSE) was never recorded in the repo (043 decisions: both served, unverified). Handle mode in `deliver`, which both share.
- **Phrase matching:** STT text may carry punctuation, capitals, a "Hi Memo" prefix, or mishear "core" (all unverified). Match the whole normalised utterance, not a substring, so "stop core dumping on the server" is sent to Core.
- **Exit must work while a turn is in flight** (up to 60 s), so the exit check cannot sit behind the UI worker's queue. A second question during a turn needs a rule (refuse, like `memo_busy`).
- **Reading the reply:** `visibleTexts()` sees only on-screen nodes, so a long reply or one split into several nodes needs scrolling or joining. Compose node structure in the Claude app is unverified; the hidden screen has the phone's size (`J/Background.java:278-280`). The reply must be told apart from Core's thread/status cards and from the previous reply.
- **Late replies:** after a 60 s timeout Core's answer can still arrive; the next turn must not read it as its own answer.
- **One Claude app, one task:** if Nicholas uses the Claude app (personal account) on the phone, it takes the task off the hidden screen and may switch account. The work-account check must run each turn; how the account shows in the UI is unverified (finding the Core project is the proxy the skill uses).
- **Destroy on close:** closing the display destroys its content (flag `1 << 8`, `J/Shell.java:553`), so reopening is a cold-ish start: Projects -> Core navigation must be handled on the first turn and after any close. Whether the app reopens on Core by itself is unverified.
- **Shared display with the Glasses chat:** using its chat id as the key satisfies the keeper (chat must have `background` on) but a Glasses-chat run would use the same screen, and its `runEnded` closes it 60 s later. Outside Core mode that is unchanged; entering Core mode while that chat runs needs a rule.
- **Work content surfaces:** Buddy's thumbnail/"Screens" view can show hidden screens, also to paired devices (`docs/GUIDE.md:112`); money-app screens are held back, the Claude app is not (unverified). Using `Tools` calls could also leave step text in a chat's log. Keeping replies out of history also keeps them out of `KeepAwake.notifyEnded`.
- **State:** mode held in memory is lost on a Buddy restart or update (acceptable; it falls back to the normal route).
- **minSdk 30, targetSdk 36** (`app/build.gradle.kts:22-23`); `getWindowsOnAllDisplays` is available. Background mode must be set up (`Background.setUp`); otherwise the hidden screen is unavailable and a locked phone cannot be driven.
- **Idle timeout:** 10 min matches the helper's own display timeout; a spoken "Core mode off" on timeout needs a timer, not only a check on the next turn.

## Device checks to run (not done here)

1. Claude app on a hidden screen, phone locked: node labels for Ask Claude, Send, "Claude is typing", reply bubbles; does ACTION_SET_TEXT + click work; time per turn.
2. Glasses: with Continuous Conversation, does the next round start after a Buddy-spoken reply, does it hear the TTS, how long before it gives up; what logcat `BuddyGlasses` shows on long-press exit.
