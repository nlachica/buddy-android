# Plan: 050-glasses-phone-voice

## Goal

Hi Memo replies that Buddy reads on the glasses (`GlassesLink` -> `Voice.speak`, feature 046) are spoken by the phone's
own speech engine (the `phone_speech_engine` setting, else Android's default), whatever `voice_output` says, so speech
starts right when the reply text arrives instead of after a cloud round trip. Done when: a glasses reply starts speaking
within about 0.5 s of its text being ready, on the phone engine, routed to the glasses as today; every other read-aloud
path behaves as before; a unit test covers what a JVM test can.

Non-goals:
- Speaking the first sentence while the rest streams. Reply text reaches Buddy in whole blocks (research: `buddy-run`
  drops text deltas), so this would need new plumbing in `buddy-run`, `ChatHub` and the listener. The brief's fallback
  applies: speak each block when it arrives, which is when `Voice.speak` already runs.
- A new setting. The brief says "whatever voice_output is".
- Any change to where the audio goes (047/048), to the status phrases, or to `voice_output` for other chats.
- Starting the glasses switch earlier (see Design, alternatives).

## Design

**One flag on the existing path.** `Voice.speak(Context, String)` stays and calls a new
`Voice.speak(Context, String, boolean phoneVoice)` with `false`. Only `GlassesLink` passes `true`. All of today's guards
stay in the one body (main-thread repost carrying the flag, `listening()` skip, `spoken()`, `SpeechPause.begin`,
`AudioRoute.use`).

**A phone-voice reading always goes through `ReadQueue`.** The queue already knows this item: `chatgpt=false, own=false`
is read by the phone's engine on the phone (`Out.tts(text, null)` -> `Voice.routed`) or, with a picked Watch, as phone
speech streamed to the watch. So:
- `Voice.speak`: the queue condition becomes `phoneVoice || AudioRoute.waiting(c) || link || WatchVoice.active()`.
  The github build takes the queue for every reading already; the F-Droid build takes it for glasses waits since 047.
  Going through the queue also means a glasses reply waits for a cloud reading that is still playing from another chat
  (`phoneBusy()`), instead of talking over it, which a direct `phoneSpeak` call would do in the F-Droid build.
- `WatchVoice.speak(c, clean, quiet, phoneVoice)` picks the item's two flags through a new pure helper next to `quiet()`:
  `voices(boolean phoneVoice, boolean chatgpt, boolean eleven)` -> `{chatgpt, own}`; `{false, false}` when `phoneVoice`,
  else today's `{chatgpt, chatgpt || eleven}`. The helper exists so CI can prove both halves (glasses use the phone
  engine; everything else is derived as before).

Routing is untouched: the same queue, `AudioRoute.use`, the glasses wait and `Voice.routed` as for any phone-voice
reading today, so 047/048's rules still hold.

**Warm the engine when the question arrives.** With `voice_output = chatgpt` the phone's `TextToSpeech` has usually
never been created in this process, and the first reply would pay its start (unmeasured; this is exactly the first test
after an update, when the app has just restarted). New `Voice.warm(Context)` (main thread):
`if (tts == null) phoneSpeak(c, null);`, the same call `routed` uses to start an engine without speaking.
`GlassesLink.Phone.deliver` calls it once the question was accepted (after `turn.listen(hub)`), seconds before the reply.
Only a never-started engine is touched, so a reading in progress is never cut; a stale engine is replaced at reply time
as today. A pinned engine that fails falls back to the default through the existing `initPhoneTts` path.

**Speak what is shown.** `GlassesLink` cuts the shown text at 3000 characters but speaks the full reply. Android's
engines refuse more than 4000 characters (`TextToSpeech.getMaxSpeechInputLength()`), and `submitRouted` ends such a
reading silently. So the glasses speak the same cut string they show. (Other read-aloud paths are not changed.)

**Two log lines, no text in them,** so the done-when can be measured on the phone from logcat timestamps:
- `BuddyGlasses`: `"speak"` in `GlassesLink` where the reply is handed to `Voice.speak`.
- `BuddyAudio`: `"voice start"` in `Voice`'s `UtteranceProgressListener.onStart` (now empty), for every phone-engine
  utterance. 047's `"glasses active after N ms"` between the two shows a switch was in the way.

Alternatives considered:
- Call `phoneSpeak` directly from a phone-only branch: skips the queue, so it can overlap another reading and ignores a
  picked Watch.
- `GlassesLink` calling `WatchVoice`/`ReadQueue` itself: loses `Voice.speak`'s guards.
- Change `Voice.here()`/`WatchVoice.Phone.here`: that is every chat's path, not only the glasses.
- First-sentence streaming: needs text deltas end to end (non-goal above).
- Also start the glasses switch (`AudioRoute.waiting`) when the question arrives: would remove up to 3 s when the
  glasses are not yet the active headset, but a try started that early times out before the reply and marks the switch
  failed (also while Android's headset service is still `PENDING` in a fresh process), so it needs new state in
  `GlassesAudio`, which took 047 and 048 to get right. The glasses stay the active headset after a reply (047), so the
  usual reply does not wait. Not in this feature; the log lines above show whether it is worth a follow-up.

## Steps

1. **Phone-voice flag.** `Voice.java`: `speak(c, text)` delegates to `speak(c, text, false)`; the new overload carries the
   flag through the repost and into the queue condition, and passes it to `WatchVoice.speak`. `WatchVoice.java`:
   `speak(c, clean, quiet, phoneVoice)` and the pure `voices(...)` helper. Tests in `ReadQueueTest.java` (see Test plan).
2. **Glasses use it.** `GlassesLink.java` (`Turn.onMessage`): one cut string for `reply.text` and
   `Voice.speak(app, cut, true)`, plus the `"speak"` log line. `deliver`: `Voice.warm(app)` after `turn.listen(hub)`.
   `Voice.java`: `warm(Context)`, and the `"voice start"` log line in `TAPS.onStart`.
3. **Docs.** `docs/GUIDE.md`, Hi Memo section: one sentence, "Hi Memo replies are read by the phone's own voice
   (Settings → Voice → phone speech engine), so they start at once; the voice picked for read aloud is for everything
   else." Add the same fact to the `voice_output` description where the settings are described for agents, if that
   text names what the setting covers (Coder: `grep -rn voice_output docs app/src/main/assets`; skip if nothing says it).

## Test plan

CI only (`javac` does not run on this phone): `./gradlew testGithubDebugUnitTest assembleGithubRelease
assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest` in `.github/workflows/build.yml`, on the PR.

| Done-when | Proof |
|---|---|
| On the phone engine | `ReadQueueTest`: `voices(true, true, true)`, `voices(true, true, false)`, `voices(true, false, true)` are all `{false, false}`. New queue test "a glasses reply waits for a cloud reading, then the phone's voice reads it": `watchWins=false`; `q.speak("a", true, true)` logs `here a`; `phoneBusy=true`; `q.speak("g", false, false, true)` adds nothing; `phoneBusy=false`, `runWait()` -> `[here a, phone g]`, and no `here g` or `chatgpt g` ever. Existing `thePhoneVoiceIsStillTheDefaultOnThePhone` and `quietReadingsWaitForTheGlassesInOrder` stay green. |
| Other paths unchanged | `voices(false, c, e)` equals `{c, c || e}` for all four combinations. `git grep -n "Voice.speak(" app/src/main` shows `true` only in `GlassesLink`. The whole existing unit suite passes unchanged. |
| Routed to the glasses as today | No routing code changes; `GlassesAudioTest`, `ReadQueueTest`, `GlassesLinkTest` pass unchanged. Device check below. |
| Starts within ~0.5 s of the text | Device check below (needs Nicholas and the released app). |
| Both builds compile | `assembleGithubRelease` and `assembleFdroidRelease` green. |

**Device check, pending for `verify.md`** (`VERDICT: PARTIAL` until done; not a gate for the unattended run): on the
released build, with `voice_output = chatgpt` and the glasses on, Nicholas asks "Hi Memo, what time is it?" twice (the
second run is the warm case). Then `logcat -d -v time -s BuddyGlasses BuddyAudio`: `voice start` at most about 0.5 s
after `speak`; no ChatGPT voice request after it; he confirms the voice came from the glasses and that a normal chat's
read-aloud still uses the ChatGPT voice. If `glasses active after N ms` sits between the two lines and the gap is over
0.5 s, the switch is the remaining cost: record N and propose the follow-up from Design.

Run-time fallbacks already in the path, no new ones needed: a pinned engine that fails drops to Android's default
(`initPhoneTts`); a failed glasses switch plays on Android's route after 3 s (047); an engine that fails entirely ends
the reading and the reply is still shown on the glasses.

## Risks

- The glasses switch (047) still runs at reply time when the glasses are not the active headset: up to 3 s, checked every
  300 ms. Unchanged by this feature, and it would then miss the 0.5 s; the log shows it.
- "Offline, instant" depends on the engine and voice installed on the phone; which one Nicholas's phone uses is unverified
  (research). A network voice in that engine would be slower. The log shows it.
- Language detection runs before each utterance (`withLanguage`); its first use in a process may be slow. Unmeasured.
- The glasses and the phone's other read-aloud now have different voices when `voice_output` is a cloud voice. That is
  what Nicholas chose on the question card.
- A reply over 3000 characters is now spoken cut, as shown. Before, the ChatGPT voice got the full text.

## Open questions

None.
