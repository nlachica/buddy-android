# Plan: 057-no-work-notice-with-glasses

Java paths are relative to `app/src/main/java/app/buddy/assistant/`, tests to `app/src/test/java/app/buddy/assistant/`.

## Goal

While the MemoMind glasses are connected to the phone, Buddy does not post its ongoing *Working in the background*
notice (WorkNotice, ID 11), because MemoMind mirrors every post of it over the reply on the glasses (055's
`setLocalOnly` did not stop that). The notice is cancelled when the glasses connect and comes back when they
disconnect. Done when: a unit test shows WorkNotice posts nothing while the glasses are connected and posts again
after they disconnect, and Nicholas's device check passes (glasses on, phone locked, a Hi Memo reply while another
chat works: the reply stays on the glasses).

Non-goals:
- No change to completion, approval, pause, control-chip, waiting-list or wake-word notifications.
- No setting or toggle. 055's `setLocalOnly(true)` stays.
- No change to `Glasses.java`, `GlassesLink.java`, `GlassesAudio.java` or any glasses display code (056 is in flight there).
- No gating of the other progress notices (see Open questions).

## Design

Two small pieces and three lines of wiring.

**1. A pure gate inside `WorkNotice`.** `update()` today decides post / cancel / nothing with two fields, `shown` and
`fresh` (`WorkNotice.java:69-76`). Move that decision and those two fields into a nested class with no Android in it:

```java
/** What update() does with the notification next. No Android in it, so the tests run it. */
static final class Gate {
    static final int KEEP = 0, POST = 1, CANCEL = 2;
    private String shown;          // the chats named now (null: not showing)
    private boolean fresh = true;  // nothing posted or cleared yet: an earlier process may have left one
    int next(String want, boolean glasses) {
        if (glasses) want = null;  // 057: MemoMind puts every post on the glasses, over the reply
        if (!fresh && java.util.Objects.equals(want, shown)) return KEEP;
        fresh = false;
        shown = want;
        return want == null ? CANCEL : POST;
    }
}
```

`update()` builds `want` exactly as now (the 15 s recheck for outside sessions at lines 63-64 keeps running while
gated), then switches on `gate.next(want, glasses.getAsBoolean())`: KEEP returns, CANCEL calls `nm.cancel(ID)`, POST
builds and posts as today. `WorkNotice` gets a second constructor argument, a `BooleanSupplier glasses`. Because
`shown` and `fresh` no longer exist outside the gate, `update()` has no other way to decide, and the test exercises
the shipping logic. With `glasses` true the existing dedupe gives the wanted behavior for free: the first call cancels,
later name changes return KEEP (nothing posted, nothing cancelled again), and the first call after disconnect posts.

**2. `GlassesBt`, a new file (about 90 lines): whether MemoMind glasses are connected over Bluetooth.** Signal: a
device whose name passes `GlassesAudio.glasses(name)` is in the HEADSET profile's connected list (research's
recommendation; the phone links the glasses as HFP + A2DP + SPP). All of it runs on the main thread (profile
callbacks arrive there, as `GlassesAudio` and `HeadsetMic` assume).

State: `proxy` (kept until `stop()`), `asked` (Android accepted the request; never cleared), `up` (the headset service
is there now), `pending` (asked, first answer not in yet), `on` (what `connected()` returns), `stopped`.

- `GlassesBt(Context c, Runnable changed)`: stores its arguments and makes a main-looper `Handler` (it is a
  `BuddyService` field initializer, built before the service has a context).
- `boolean connected()`: calls `ensure()`, returns `on`.
- `ensure()` (idempotent, cheap): returns if stopped. If `!Events.bluetoothAllowed(c)`: sets `on` and `pending` false,
  drops the timeout, logs that once, returns (so a denial never leaves a stale true). Registers the receiver once for
  `BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED` (`RECEIVER_EXPORTED` on API 33+, as `Events.java:88` does: the
  broadcast comes from the Bluetooth app). If `!asked` and the adapter exists and is enabled:
  `asked = getProfileProxy(appContext, listener, HEADSET)`, and when that is true: `pending = true`, `on = true`,
  `postDelayed(giveUp, 5000)`, log "asked". It does not run `changed` (the caller reads `on` next, and the first
  answer always runs it). All in `try`/`catch SecurityException`.
- **Startup (review F1).** While `pending`, `connected()` is true, so nothing is posted until Android has said whether
  the glasses are there: a post made in that gap would be mirrored and a later cancel can't take it back.
  `first()` ends it: `pending = false`, drop the timeout, `on = up && listed()`, log the result with the milliseconds
  since the ask, and run `changed` **always**, also when no glasses are found, because `WorkNotice` may be holding a
  post back. It is called by the first `onServiceConnected` and by `giveUp` after 5 s without an answer (logged).
  A rejected request (`asked` false), Bluetooth off or a missing permission never set `pending`: posted at once, as today.
- Receiver `onReceive`: `ensure()`, then `check()`. It ignores the intent's contents.
- Listener: `onServiceConnected` closes the proxy and returns if already stopped; else keeps it, sets `up`, then
  `first()` if `pending`, else `check()`. `onServiceDisconnected` sets `up` false and calls `check()`; it keeps
  `proxy` and `asked` (review F3): Android keeps the registration across Bluetooth off/on and calls
  `onServiceConnected` again, so asking again would add a second registration and drop the handle `stop()` needs.
- `check()`: returns while `pending`. `now = up && listed()`. If `now != on`: set `on`,
  `Log.i("BuddyGlassesBt", "glasses connected" / "glasses gone")`, run `changed`.
- `listed()`: some `proxy.getConnectedDevices()` entry has a glasses name; `SecurityException` means false.
- `stop()`: marks stopped, drops the timeout, unregisters the receiver, `closeProfileProxy` on the kept proxy (also
  when Bluetooth is off), clears `on` and `pending`. Does not run `changed`.

The flag is recomputed from the proxy's list on every event and never set from an intent, so it cannot stick: service
loss, Bluetooth off, or a revoked permission all read as "not connected", and the notice is posted as today (fail
open). The one deliberate "true without proof" is the pending window, bounded at 5 s. Calling `ensure()` from
`connected()` means every `WorkNotice.update()` retries a start that could not happen yet (permission granted later,
Bluetooth switched on later) at the cost of one permission check.

**3. Wiring in `BuddyService`** (`:65`, `:500`): a `GlassesBt` field whose `changed` runs `workNotice.update()`,
`new WorkNotice(this, glassesBt::connected)`, and `glassesBt.stop()` after `workNotice.remove()` in `onDestroy`.
(Two field initializers that name each other need `this.` in the lambda, or javac reports a forward reference.)
The existing `workNotice.update()` in `onServiceConnected` (`:122`) is the first `connected()` call and starts the
watcher; no extra start call.

Alternatives considered:
- OpenClaw link socket (`GlassesLink`): MemoMind owns it, its set also holds one-off POSTs, its lifetime is
  unverified, and it would touch a file 056 changes.
- `ACL_CONNECTED`/`ACL_DISCONNECTED` broadcasts only: no initial state after a Buddy restart, so the flag could stick.
- `AudioManager` device list: the glasses are listed only while they are the active output.
- `GlassesAudio.Android.state()`: mixes in the Auto setting and call state; returns AWAY/PICKED for unrelated reasons.
- Also watch A2DP: a second proxy for no known gain; add it only if the device check shows HEADSET is not enough.
- Read the proxy on every `update()` instead of caching: a binder call on the main thread per chat change.
- Start the watcher before the first `update()` instead of a pending state: the answer is asynchronous either way.
- A pure state class inside `GlassesBt` so the pending/timeout handling is JVM-tested: a second abstraction for six
  booleans of Android glue; the gate tests cover what `WorkNotice` does with the signal's sequence.
- Bluetooth code inside `WorkNotice.java`: keeps one file, but mixes Android glue into the class the tests load.
- A separate channel or another forwarding hint: 055 tried the hint; MemoMind ignored it.

## Steps

1. **Gate and tests.** `WorkNotice.java`: add `Gate`, replace `shown`/`fresh` and lines 69-76 with it, add the
   `BooleanSupplier glasses` constructor argument, drop `shown = null` from `remove()`. `BuddyService.java:65`: pass
   `() -> false` for now. `WorkNoticeTest.java`: add the gate tests from the test plan. Behavior unchanged.
   The tests need Gradle (see test plan): push and let CI run them.
2. **Watcher and wiring.** New `GlassesBt.java` as designed. `BuddyService.java`: the field, `glassesBt::connected`
   in place of `() -> false`, `glassesBt.stop()` in `onDestroy`. Do not write the word `setLocalOnly` anywhere in the
   new file or comments: `WorkNoticeTest.onlyWorkNoticeRequestsLocalDelivery` greps every Java file for it.
3. **Guide.** `docs/GUIDE.md:195`: replace "Glasses such as MemoMind may ignore the request." with: MemoMind glasses
   ignore it, so while they are connected over Bluetooth Buddy doesn't show this notice (needs the Nearby devices
   permission); the bubble and the Sessions screen still show what is working and can stop it. Same edit in a
   translated guide only if one carries that sentence.
4. **verify.md.** Record test and CI results and the pending device check below; `VERDICT: PARTIAL` until Nicholas
   has done it.

## Test plan

| Done-when | Proof |
|---|---|
| WorkNotice posts nothing while the glasses are connected, posts again after | New JVM tests on `WorkNotice.Gate` in `WorkNoticeTest` (below) |
| Nothing else changed | The three existing `WorkNoticeTest` tests pass untouched; diff touches only `WorkNotice.java`, `GlassesBt.java`, `BuddyService.java` (field, constructor call, one `onDestroy` line), `WorkNoticeTest.java`, `docs/GUIDE.md`, the feature folder |
| Builds, tests pass, reproducible APK | `./gradlew --no-daemon testGithubDebugUnitTest` on a build host. This phone has no Android SDK, and 055's bare JDK + JUnit run can't compile `WorkNotice.Gate` (its file needs Android and app classes), so here the proof is CI: the PR's `apk` job runs that Gradle task (`build.yml:70`; before a PR, `gh workflow run build.yml -R nlachica/buddy-android --ref feat/057-no-work-notice-with-glasses`). Every check green, and verify.md quotes the run |
| The reply stays on the glasses | Device check by Nicholas, pending (below) |

Gate tests (`Gate g = new Gate()`; the gate sees the signal as a boolean, and a pending lookup reads as true):
- `postsNothingWhileGlassesAreConnectedAndAgainAfter`: `next("a", false)` POST; `next("a", true)` CANCEL (connect
  cancels); `next("a, b", true)`, `next(null, true)`, `next("b", true)` all KEEP (chats start, stop and change:
  nothing posted); `next("b", false)` POST (disconnect brings it back).
- `startupLookupThenGlasses` (pending → connected → disconnected, work already wanted): fresh gate, `next("a", true)`
  CANCEL, never POST (clears a leftover); `next("a, b", true)` KEEP (a due task starts before the answer);
  `next("a, b", true)` KEEP (the answer: glasses); `next("a, b", false)` POST (they disconnect).
- `startupLookupWithoutGlasses` (pending → absent or timeout): fresh gate, `next("a", true)` CANCEL; `next("a", false)`
  POST (the first answer, or the 5 s timeout, runs `update()` again).
- `withoutGlassesItBehavesAsBefore`: `next(null, false)` CANCEL (fresh); `next("a", false)` POST; same again KEEP;
  `next("b", false)` POST; `next(null, false)` CANCEL; again KEEP.

`GlassesBt` is Android glue like `GlassesAudio.Android` and `HeadsetMic` (no JVM test there either; unit tests run
with `isReturnDefaultValues`). Its name match is already covered by `GlassesAudioTest`. Its pending window, timeout,
kept proxy and denial handling have no JVM test: they are proven by code review against the design (the reviewer
walks: start with glasses on, start without, no answer, permission missing, Bluetooth off then on, `stop()` while
Bluetooth is off), by its log lines, and by the device check.

**Device check (Nicholas, after the release is installed; not a gate for the unattended run):**
1. Glasses on and connected, phone locked, one chat working in the background. Say a Hi Memo request. The reply
   appears on the glasses and stays; *Working in the background* never shows on the glasses.
2. Glasses still connected: the phone's shade shows no *Working in the background* while a chat works; the bubble and
   Sessions screen show it and can stop it.
3. Switch the glasses off (or disconnect them in Bluetooth settings) while a chat works: the notice appears on the
   phone within a few seconds. Switch them on: it goes. Then the same with the phone's Bluetooth switched off and on
   again (shows the kept registration comes back).
4. Startup: right after the update installs with the glasses connected, `adb logcat -d -s BuddyGlassesBt` shows
   "asked" and a first answer "glasses connected" with its milliseconds; nothing of Buddy's appeared on the glasses.
5. If step 1 or 2 fails, `adb logcat -s BuddyGlassesBt` tells which side: no "glasses connected" line means the
   HEADSET signal (or the Nearby devices permission) is the problem, a line present means MemoMind mirrors something
   else (see Open questions).

Run-time fallback if the signal is wrong or missing: the notice is posted as in fork.12 (no worse than today; its
first post after Buddy starts can come up to 5 s late), and the log line says what Buddy saw.

## Risks

- **HEADSET is a stand-in for MemoMind's own mirror link**, which Buddy cannot see. If hands-free is off for the
  glasses in Android's Bluetooth settings while MemoMind still mirrors, the gate never closes and the bug remains
  (fail open; device check step 5 shows it; follow-up would add A2DP).
- **Connected but not worn**: the phone shows no notice either. Accepted by the brief (bubble and Sessions remain);
  Stop from the lock screen is not available then.
- **Startup window**: nothing is posted until the first HEADSET answer (normally well under a second; unmeasured
  on this phone, the log line records it). If the answer takes over 5 s and the glasses are connected, one post can
  still reach them. If Bluetooth is switched on later, the notice may go and come back once on the phone.
- **Bluetooth off and on**: the watcher relies on Android reconnecting the kept HEADSET registration (AOSP does, per
  the source the reviewer cites; not checked on this phone). If it did not, the signal stays "not connected" until
  Buddy restarts: the notice shows as today (device check step 3).
- **Nearby devices permission not granted**: gate stays open, behavior as today, logged once. Glasses audio (047/048)
  needs the same permission, so it is very likely granted on Nicholas's phone (unverified).
- **Hands-free link flapping** makes the notice appear and go on the phone; it is silent (`setOnlyAlertOnce`, quiet channel).
- **The cancel on connect** is a removal, not a post; whether MemoMind reacts to removals is unverified. It happens
  once per connect, not during a reply.
- **056 overlap**: none in Java (`BuddyService`, `WorkNotice` untouched there); `docs/GUIDE.md` is changed by 056
  at lines 120-133, this edit is at line 195, so the merge is clean.

## Open questions

None block the build. Listed as the brief asks, for the device check and a possible follow-up:

- **Wake-word notice** (`WakeService.java:365-372`, only with "hey buddy" on). It is the app's one foreground-service
  notification and is posted again whenever its title flips between listening and "paused: microphone in use / call".
  A Hi Memo turn can take the microphone, so a repost could land during a reply. Whether MemoMind shows it is
  unverified, and it is not the same fix: a foreground service must keep its notification, so the fix would be to
  skip the title change while glasses are connected (in `WakeService`, with `GlassesBt` made reachable there). Left
  out; Nicholas watches for "Listening…"/"Paused…" on the glasses during the device check.
- **File-transfer and on-phone-model progress** (`LinuxFiles.java:470-487`, `WarmUp.java:295-309`). Both repost
  repeatedly, but only during a transfer or a model warm-up, from static code with no reference to the service-owned
  signal. Not reported, rare: left out. If seen on the glasses, the follow-up is to skip their posts on
  `GlassesBt.connected()`.
- Control chip and waiting list: unchanged, as the brief says.
