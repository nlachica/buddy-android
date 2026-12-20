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

**2. `GlassesBt`, a new file (about 70 lines): whether MemoMind glasses are connected over Bluetooth.** Signal: a
device whose name passes `GlassesAudio.glasses(name)` is in the HEADSET profile's connected list (research's
recommendation; the phone links the glasses as HFP + A2DP + SPP).

- `GlassesBt(Context c, Runnable changed)`: stores its arguments only (it is a `BuddyService` field initializer, built
  before the service has a context).
- `boolean connected()`: calls `ensure()`, returns the cached flag `on`. Main thread.
- `ensure()` (idempotent, cheap): returns if stopped or `!Events.bluetoothAllowed(c)` (logs that once). Registers the
  receiver once for `BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED` (`RECEIVER_EXPORTED` on API 33+, as
  `Events.java:88` does: the broadcast comes from the Bluetooth app). If there is no proxy and none is asked for, and
  the adapter exists and is enabled, calls `getProfileProxy(appContext, listener, HEADSET)`; `asked` is the call's
  result. All in `try`/`catch SecurityException`.
- Receiver `onReceive`: `ensure()`, then `check()`. It ignores the intent's contents.
- Listener: `onServiceConnected` keeps the proxy (closes it instead if already stopped) and calls `check()`;
  `onServiceDisconnected` clears the proxy and `asked`, then `check()` (same shape as `GlassesAudio.java:148-159`).
- `check()`: `now` = proxy present and some `getConnectedDevices()` entry has a glasses name; `SecurityException` or
  no proxy means false. If `now != on`: set `on`, `Log.i("BuddyGlassesBt", "glasses connected" / "glasses gone")`,
  run `changed`.
- `stop()`: marks stopped, unregisters the receiver, `closeProfileProxy`, clears `on`. Does not run `changed`.

The flag is recomputed from the proxy's list on every event and never set from an intent, so it cannot stick: proxy
loss, Bluetooth off, or a revoked permission all read as "not connected", and the notice is posted as today (fail
open). Calling `ensure()` from `connected()` means every `WorkNotice.update()` retries a start that could not happen
yet (permission granted later, Bluetooth switched on later) at the cost of one permission check.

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
- Bluetooth code inside `WorkNotice.java`: keeps one file, but mixes Android glue into the class the tests load.
- A separate channel or another forwarding hint: 055 tried the hint; MemoMind ignored it.

## Steps

1. **Gate and tests.** `WorkNotice.java`: add `Gate`, replace `shown`/`fresh` and lines 69-76 with it, add the
   `BooleanSupplier glasses` constructor argument, drop `shown = null` from `remove()`. `BuddyService.java:65`: pass
   `() -> false` for now. `WorkNoticeTest.java`: add the gate tests from the test plan. Behavior unchanged.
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
| Builds, reproducible APK | `./gradlew --no-daemon testGithubDebugUnitTest` (or, where Gradle can't run on the phone, compile and run `WorkNoticeTest` with JDK 17 + JUnit as 055 did) and the PR's CI, every check green |
| The reply stays on the glasses | Device check by Nicholas, pending (below) |

Gate tests (`Gate g = new Gate()`):
- `postsNothingWhileGlassesAreConnectedAndAgainAfter`: `next("a", false)` POST; `next("a", true)` CANCEL (connect
  cancels); `next("a, b", true)`, `next(null, true)`, `next("b", true)` all KEEP (chats start, stop and change:
  nothing posted); `next("b", false)` POST (disconnect brings it back).
- `freshGateWithGlassesClearsALeftover`: first call `next("a", true)` is CANCEL, never POST.
- `withoutGlassesItBehavesAsBefore`: `next(null, false)` CANCEL (fresh); `next("a", false)` POST; same again KEEP;
  `next("b", false)` POST; `next(null, false)` CANCEL; again KEEP.

`GlassesBt` is Android glue like `GlassesAudio.Android` and `HeadsetMic` (no JVM test there either; unit tests run
with `isReturnDefaultValues`). Its name match is already covered by `GlassesAudioTest`. It is proven by code review
against the design's fail-open rules and by the device check.

**Device check (Nicholas, after the release is installed; not a gate for the unattended run):**
1. Glasses on and connected, phone locked, one chat working in the background. Say a Hi Memo request. The reply
   appears on the glasses and stays; *Working in the background* never shows on the glasses.
2. Glasses still connected: the phone's shade shows no *Working in the background* while a chat works; the bubble and
   Sessions screen show it and can stop it.
3. Switch the glasses off (or disconnect them in Bluetooth settings) while a chat works: the notice appears on the
   phone within a few seconds. Switch them on: it goes.
4. If step 1 or 2 fails, `adb logcat -s BuddyGlassesBt` tells which side: no "glasses connected" line means the
   HEADSET signal (or the Nearby devices permission) is the problem, a line present means MemoMind mirrors something
   else (see Open questions).

Run-time fallback if the signal is wrong or missing: the notice is posted exactly as in fork.12 (no worse than
today), and the log line says what Buddy saw.

## Risks

- **HEADSET is a stand-in for MemoMind's own mirror link**, which Buddy cannot see. If hands-free is off for the
  glasses in Android's Bluetooth settings while MemoMind still mirrors, the gate never closes and the bug remains
  (fail open; device check step 4 shows it; follow-up would add A2DP).
- **Connected but not worn**: the phone shows no notice either. Accepted by the brief (bubble and Sessions remain);
  Stop from the lock screen is not available then.
- **One early post after a Buddy restart** with a chat already running: the profile proxy arrives a moment after the
  first `update()`, so the notice can be posted once and cancelled right after.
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
