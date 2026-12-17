# Plan: 047-glasses-audio-first

`J` = `app/src/main/java/app/buddy/assistant`. Line numbers are from `b743769`.

## Goal

With **Audio device = Auto**, connected MemoMind glasses are first: read aloud (including 046's Hi Memo replies), live
voice and dictation go to them, ahead of any other headset, the Galaxy Watch and the speaker. Done when: (1) with the
glasses and another Bluetooth headset connected, read aloud and live voice play on the glasses; (2) with the glasses
disconnected, behaviour is identical to today, with tests on the pick order; (3) unit tests for the new order, CI green.

Non-goals: a worn or awake signal (none reaches the phone, so connected = on); a user-editable order; changes to an
explicit pick (speaker, LS2, Watch, or the glasses themselves); moving a live call that already plays on the watch when
the glasses connect mid-call (031 R3 F3); Android 11 and older; a version bump or release.

## Design

**Auto resolves to the glasses' call device, as if the user had picked it.** Picked devices already work on every path
(`setCommunicationDevice` plus call mode). That is also the route MemoMind documents for speech, and the only one an
app can force. One function replaces the direct reads of `Prefs.audioDevice` inside `AudioRoute`:

```java
private static String chosen(Context c, boolean live)   // the saved key, or the glasses' key when Auto puts them first
```

1. Below API 31: the saved value.
2. The saved device is here (in `choices()`): the saved value. A pick always wins.
3. Auto, or a pick that is away: the key of the communication device whose product name starts with `MemoMind` (ignoring
   case). None listed: the saved value, so all later code runs exactly as today.
4. Two exceptions, for `live == false` only; both return the saved value:
   - **Android already plays Buddy's voice on the glasses** and Buddy isn't capturing. On API 33+, the routed device is a
     `headset()` type with a MemoMind name. The glasses alone, or as the latest headset, keep today's media link: better
     sound and no connection wait. This can't flip-flop: once forced, the routed device is a SCO, which isn't a
     `headset()` type.
   - **The glasses' call link failed recently** (see Fallback).

**Who uses it**

| Path | Change |
|---|---|
| Read aloud, dictation | `want(Context)` passes `chosen(c, false)` to the pure `want(...)`, which is unchanged |
| Phone or watch for a reading | `target()` uses `chosen(c, false)`; a glasses key is never `watch`, so the watch isn't asked |
| Live voice | `live()` and `liveTarget()` use `chosen(c, true)`; `liveDevice`'s saved-first rule and `liveRefused` do the rest |
| What Settings shows | `autoNow()` and `SettingsTool.audioNow()` name the glasses when they are Auto's answer |

`pick()`, `livePick()`, `liveDevice()`, `liveAttempt()`, the pure `want()`, and 033's worn rule stay as they are.

**Hold the first words.** A Bluetooth call link takes about 1-3 s to come up (LS2: 2.7 s), and Android plays on the
earpiece meanwhile. A short reply ("Done.") would never reach the glasses, which fails done-when 1. `ReadQueue.start`
already waits in 300 ms steps while `phoneBusy()`, so `WatchVoice.Phone.phoneBusy()` becomes
`Voice.phoneSpeaking() || AudioRoute.connecting(app)`. The queue already keeps order and handles Stop. It is true only for
glasses that Auto forced. The F-Droid build has no queue, so there the first words can be lost, as with a picked headset today.

**Fallback.** If Android doesn't report the glasses as the communication device within `EARPIECE_MS` (5 s), or stops
reporting them for 5 s, or `setCommunicationDevice` returns false:
- release the route (`drop`), and log it with `Log.w("BuddyAudio", ...)`;
- Auto uses today's order for 5 minutes, or until the glasses leave the device list, whichever is first.

One clock, `glassesFrom` (first poll that found them forced but not reported; 0 once reported, not wanted, or at
`finish()`), is checked from both `reconcile()` and `connecting()`. The hold is therefore bounded even if `reconcile` never
applies anything. `use()` must not reset it, because `use()` runs for every reading. Live voice keeps its own rule.

`use()` sets `applied = null` to force a pick to apply again. It skips that when Auto's glasses are applied and reported
(`applied(key)`), so the call link isn't requested again just after the hold.

Alternatives considered:
- Always force the call link, even when Android already plays on the glasses: simpler, but worse sound and a wait on
  every reply in the glasses-only case that works today.
- `setPreferredDevice` to the glasses' media output: not available for Android's text-to-speech or the WebView voices.
- A `glasses` argument on `pick()`: covers only `target`/`liveTarget`; `want` and `live` would need their own copy.
- Reordering candidates inside `liveDevice` and `want`: two more rules, and read aloud would still not be forced.
- No hold (031's choice for a picked headset): loses short replies. 031 refused it because it needed code in four
  classes; here it is one condition in an existing wait.

## Steps

1. **Merge `origin/main`** into the branch: it has 046 (`GlassesLink` speaks Hi Memo replies). Only `GlassesLink`,
   `BuildInfo` and the 046 docs change; no conflict expected.
2. **Pure rules and their tests** (`J/AudioRoute.java`, `AudioRouteTest.java`), no callers yet:
   - `glassesKey(int[] comm, String[] commName)`: the key, or null.
   - `first(String saved, boolean savedHere, String glasses)`: saved if non-empty and here; else glasses if not null;
     else saved.
   - `onGlasses(int[] routed, String[] routedName)`: a `headset()` type with a MemoMind name; false for null.
   - `glassesSince(boolean reported, long from, long now)`: 0 if reported, `now` if `from` is 0, else `from`; and
     `glassesFailed(long from, long now)`: `from > 0 && now - from >= EARPIECE_MS`.
3. **Route by them** (`J/AudioRoute.java`): `chosen()`, its use in `want(Context)`, `target`, `liveTarget` and `live`;
   `forced(c)` (the `chosen(c, false)` key when it differs from the saved value, else null); the clock and failure window
   in `reconcile()`, `finish()` and the `setCommunicationDevice` false branch; the `use()` exception; the two log lines
   (link up after N ms; link failed). Update the class header's order. The window's end is `volatile`: `target()` is also
   called off the main thread by the settings read.
4. **Hold** (`J/AudioRoute.java`, `J/WatchVoice.java`): `connecting(Context)`, main thread. It returns false when
   `forced(c)` is null, a live call is on, the session latched `other`, or the phone is in a mode Buddy doesn't own.
   Otherwise it returns true until the glasses are reported. On failure it drops the route and returns true once more, so the next
   check (300 ms later) sees Android's restored routing; without that, a connected Arctis could be missed and the watch asked.
   The first call comes before `use()`'s posted work has run, so it must not depend on `applied`.
5. **Display** (`J/AudioRoute.java` `autoNow`, `J/SettingsTool.java` `audioNow` and `allowed()`, `strings.xml`
   `setup_audio_device_info` and `_watch`, `AudioRouteTest`): `audioNow` says `auto → <label>` when the target is a listed
   device other than the saved one. The texts put the glasses first.
6. **Docs**: README's "Audio device Auto" bullet (`README.md:127`): the order, connected = on, the call link's phone-call
   sound when another headset is connected, and the 5 s fallback. `docs/GUIDE.md:125`: replace "Set Audio device to the glasses ..."
   with Auto choosing them, and picking another device to keep the voice off them.

## Test plan

Unit tests run in CI only (no Gradle on the phone). Device names: `MemoMind One-DFB3`, `Arctis Pro Wireless`, `LS2 Freecom`,
`Galaxy Watch4`.

| Done-when | Proof |
|---|---|
| 1: glasses before another headset | `first` + `want`: Auto gives the glasses' key with the Arctis listed first, both while capturing and while not. `first` + `liveDevice`/`liveAttempt`: live takes the glasses; refused, then the Arctis, then the speaker, never the earpiece. `first` + `pick`: never `watch` |
| 1: picks still win | `first` with saved LS2, speaker or Watch here: unchanged; LS2 away: the glasses |
| 1: media link kept | `onGlasses`: A2DP + MemoMind true; SCO + MemoMind false (no flip-flop); Arctis, speaker and null false |
| 1: hold and fallback | `glassesSince`/`glassesFailed`: 4999 ms no, 5000 ms yes; a report resets it; a later loss counts from its first missed poll. `ReadQueueTest`: a quiet reading waits while busy, then starts once and in order; Stop during the wait drops it (add only what isn't covered) |
| 2: identical without glasses | `glassesKey` is null for COMM/COMM_N, and `first(saved, here, null)` returns `saved` for Auto, a pick that is here, a pick that is away, and Watch. Every existing `AudioRouteTest` case passes unedited |
| Name match | `MemoMind One-DFB3`, another suffix and lower case match; `My MemoMind`, empty and `"null"` don't |
| Settings text | `audioNow("", glassesKey, ...)` is `auto → MemoMind One-DFB3`; existing cases unchanged |
| 3 | `gh pr checks`: every check green, both flavors |

**Device checks, pending for verify.md** (need the released app and Nicholas's ears; `VERDICT: PARTIAL` until done, not a
gate). Evidence: `logcat -s BuddyAudio`, `dumpsys audio`, and the live call log.
1. Glasses and Arctis connected, Auto: the Settings voice sample and a short Hi Memo reply play whole on the glasses.
2. The same setup: a live voice call plays on the glasses.
3. Glasses only: read aloud plays on the glasses over the media link (no "link up" line in the log).
4. Glasses and Arctis: dictate a phrase near the glasses and note whether their microphone was used.
5. Glasses folded or in the case: do they stay connected, and does the reply move to the next device after about 5 s?
6. Glasses off: Arctis, then the worn watch, then the speaker, as today.

## Risks

1. **Phone-call sound quality** for read aloud when another headset is also connected. Unavoidable: apps can't force the
   media link. The glasses-only case keeps it.
2. **Connected but not worn.** If the glasses stay connected in their case and accept the call link, speech plays there
   unheard. No phone-side signal exists. Device check 5 tells; the way out is picking another device.
3. **The glasses' media link is unproven.** If it is silent, glasses-only read aloud stays as it is today. The fix is to
   delete the `onGlasses` exception, so the call link is always used. Device check 3 decides.
4. **A reply shorter than the fallback** on a link that never connects: the github build holds it, then plays it on the next
   device after about 5 s. The F-Droid build can play it on the earpiece.
5. **A renamed device** that no longer starts with "MemoMind" isn't recognised, and Auto behaves as today.
6. **Call mode side effects** (volume keys follow the call volume, other media ducks) now reach Auto users with glasses
   and another headset. They are the same as for a picked headset, and end about 1.5 s after the voice.

## Open questions

None.
