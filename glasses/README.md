# Buddy on MemoMind glasses

The plugin (`plugin/`) runs in the MemoMind app and talks to Buddy at `http://127.0.0.1:8765/glasses/*`. Buddy's side is
`Glasses.java`; the switch is Settings → Other devices → MemoMind glasses (`buddy_settings glasses on`).

## Versions

**Import 0.1.2 once for blank idle.** Use the built folder in signed-in Desktop Studio and scan its QR code
as described under [Import](#import). Approve only matching codes. Pair again after Buddy restarts.
Version 0.1.0 keeps its 280-character preview and talk click. Version 0.1.1 has pages and the idle prompt.
The phone controls page fit and narration, so those changes need no separate plugin import.

When paired and idle, the plugin clears both labels and the outline. The companion page's status area is
intentionally empty too. Keep the plugin open. One click starts talk, and replies and approvals appear
automatically. Forwarded notifications and Hi Memo’s OpenClaw preview are separate displays.

## Reading pages

Only replies heard live in the dedicated **Glasses** chat appear. Open that chat for plugin talk. Hi Memo can target
the last chat instead, so use `buddy_settings glasses_chat glasses` for a consistent destination. Silent replies wait
for clicks. When the status says **Buddy: click for next page**, one click advances and takes over from narration
for this answer. A click on the last page starts talk. After an automatic last turn, allow 1.5 seconds from the first
poll that confirms the draw.

Automatic turns need queued phone text-to-speech with useful playback ranges. Hi Memo forces the queue on all builds
that handle it. For plugin talk or enabled read-aloud on the GitHub release, select **Phone** as Voice output.
Direct reads on builds without the watch link, cloud playback and watch playback stay manual. Use clicks if the
engine gives no useful positions, speech skips text, drawing lags, or a card or interruption breaks the timing.

Each appended answer has a fresh 60 seconds from reveal. A page turn refreshes that time and a waiting card pauses it.
On wake or reconnect, 0.1.2 asks Buddy for the current view before redrawing phone content. Local pairing and
error messages can reappear immediately. The phone ignores stale clicks. Re-pairing clears the old view.

## Locked-phone checks

With the plugin open and paired, lock the phone. Try numbered lines in **Glasses** via Hi Memo and plugin talk.
Check the first and last lines, wide text, fit, visibility alongside notifications and timing over several pages.
Use a Hi Memo reply longer than 4,000 characters to cross a speech chunk. Try silent typed text, a mid-read click,
stopping speech, a card, wake and reconnect, and expiry. Compare what you hear and see with the `BuddyGlasses`
reading summary (engine, range presence and outcome). A successful poll cannot confirm physical fit or timing.

Check that pairing instructions are legible and that startup idle, an expired reply (60 seconds) and an expired
note (10 seconds) leave no header, text or outline, including at the corners. Try a single click from blank,
an incoming reply and an approval over it. Wake and reconnect both before and after expiry. Check for stale text,
accidental talk, missed events or changes to other apps' content. A bridge that rejects spaces may show generic
text without a border. That counts as a failed blanking check. Record the bridge version and any fallback
warning without personal text.

## Build (on the phone, in Buddy's Linux)

```
glasses/build.sh
```

Needs bash, curl, Node and sha256sum. It fetches three MemoMind SDK files at commit `72cf1d8` (checked against pinned
SHA-256, cached in `glasses/.sdk/`, so a second build is offline) and writes `glasses/out/buddy-glasses/` (the plugin
folder) and `glasses/out/buddy-glasses.mmpkg`. Tests of the plugin's logic: `node --test glasses/test/*.test.mjs`.

## Import

The spike (decisions.md, 2026-12-16) found that MemoMind's Developer Workbench accepts a plugin only from **Desktop
Studio signed in with your developer account** (ownership is checked on MemoMind's server by the manifest id). A package
served from the phone over MMAPP/1 is refused ("only accessible to its developer"), so there is no `serve.py`.

1. Copy `glasses/out/buddy-glasses/` to the Studio workspace on your computer, next to the other examples
   (`PhoneSDK/examples/buddy-glasses`, with `manifest.json` at its top level).
2. In Desktop Studio pick it as the web plugin, with the GM Web Bridge v2 glasses plugin, and show the QR code.
3. In the MemoMind app: Settings → Memo Lab → Developer Workbench → Scan to open app. Scan the QR, or type the
   computer's address and port 18765.
4. Open the plugin, click the glasses (or tap **Pair**), and allow the card on the phone when its code matches.
