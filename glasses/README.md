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

Only new replies in the dedicated **Glasses** chat appear, including typed replies. Open that chat for plugin talk.
Hi Memo can target the last chat instead, so use `buddy_settings glasses_chat glasses` for a consistent
destination. Silent replies wait for clicks. When the status says **Buddy: click for next page**, one click advances
and takes over from narration for this answer. A click on the last page starts talk. After an automatic last turn,
allow 1.5 seconds from the first poll that confirms the draw.

Automatic turns need queued phone text-to-speech with useful playback ranges. Hi Memo forces the queue on all builds
that handle it. For plugin talk or enabled read-aloud on the GitHub release, select **Phone** as Voice output.
Direct reads on builds without the watch link, cloud playback and watch playback stay manual. Use clicks if the
engine gives no useful positions, speech skips text, drawing lags, or a card or interruption breaks the timing.

Buddy keeps the reply through queued phone narration and watch playback, even between speech chunks.
The phone starts a **30-second** clock at the final audible phone completion or the watch's playback
acknowledgement. If Thinking or an approval still hides the answer, the full time starts at reveal.
An approval pauses a running clock. Advancing a page after speech gives another 30 seconds.
The latest spoken addition sets the clock. Silent text gets **60 seconds** from reveal or a turn.
When silent text arrives during speech, the combined answer stays for the longer of the two periods.

Direct speech and phone playback with ChatGPT or ElevenLabs keep the ordinary 60 seconds and can still
be speaking when the reply disappears. A failure or stop, including a stop to listen, restores the original
60-second clock. A long reply can clear immediately. Missing end signals can keep a reply up for as long as
11 minutes per part, including route waits, plus the time for earlier items in the queue.

Keep the existing 0.1.2 installation. Pair again after a restart or reboot.
On wake or reconnect, 0.1.2 asks Buddy for the current view before redrawing phone content. Local pairing and
error messages can reappear immediately. The phone ignores stale clicks. Re-pairing clears the old view.

## Page fit check

Buddy estimates eight rows of 30 columns in the 580×260 green box. On longer replies the count uses one
of those rows on every page. The status has its own box above it. These estimates still need checking on
real glasses. A successful draw tells the phone that the plugin wrote the text. It cannot detect clipping.

With the Buddy display open and paired, use the **Glasses** chat. Start with silent replies. Paste the first
eight lines below and ask Buddy to “repeat this verbatim, nothing else”. Then try all fourteen as a new
reply. Check the phone reply first. Each line must have matching numbers around exactly 24 W characters,
with no added spaces or blank lines. Repeat the request if the phone text differs.

```text
R01WWWWWWWWWWWWWWWWWWWWWWWWE01
R02WWWWWWWWWWWWWWWWWWWWWWWWE02
R03WWWWWWWWWWWWWWWWWWWWWWWWE03
R04WWWWWWWWWWWWWWWWWWWWWWWWE04
R05WWWWWWWWWWWWWWWWWWWWWWWWE05
R06WWWWWWWWWWWWWWWWWWWWWWWWE06
R07WWWWWWWWWWWWWWWWWWWWWWWWE07
R08WWWWWWWWWWWWWWWWWWWWWWWWE08
R09WWWWWWWWWWWWWWWWWWWWWWWWE09
R10WWWWWWWWWWWWWWWWWWWWWWWWE10
R11WWWWWWWWWWWWWWWWWWWWWWWWE11
R12WWWWWWWWWWWWWWWWWWWWWWWWE12
R13WWWWWWWWWWWWWWWWWWWWWWWWE13
R14WWWWWWWWWWWWWWWWWWWWWWWWE14
```

- **Eight lines** should show R01 through E08 on one page without a count. Estimate how many more whole
  lines of the same height would fit below E08 and above the border. Record zero if full.
- **Fourteen lines** should show `1/2 - click for more` and R01 through E07. Click once for `2/2 - end`
  and R08 through E14. Another click starts talk.
- Check both ends of every row exactly once, the bottom of the last line, clearance at the right and bottom
  borders, the status and the count. Record any wrapped, split or missing row separately from spare space.
  Repeat with the W characters replaced by `012345678901234567890123`, then 12 copies of 界, then 12 of 😀.
  The expected page breaks stay the same.

Send each of these as a separate verbatim reply. Each should stay on one page.

```text
012345678901234567890123456789012345678901234567890123456789
```

```text
WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW
```

Record **digit wrap** and **W wrap** separately. Count the characters on the first visual line and add one
for the position of the first character on line two. If all 60 fit on line one, record “at least 60”.
Keep both widths and the spare-row estimate even if every marker fits. Use them to adjust and retest
the phone estimate in a follow-up. The current estimate stays fixed during calibration.

For prose, try “Checkpoint one. Your phone should now be locked.” repeated 12 times with a single space
between copies. Expect four pages beginning with “Checkpoint”, “should”, “Checkpoint” and “should”.
Compare with the complete phone reply for omissions or repeats. For the longer six-page sample and exact
page endings, see the [Studio inputs](../docs/features/060-glasses-page-fit/studio-inputs.md).
If anything is cut off, read the full answer on the phone and record the first missing marker or extra wrap
along with the Buddy, plugin and glasses firmware versions.

## Locked-phone checks

With the plugin open and paired, select **Phone** as Voice output. Ask for a silent typed reply with several
pages, then lock the phone. Check that the status, count and both ends of the text stay visible alongside
notifications.

1. Turn a silent page and check it clears after 60 seconds. Try Hi Memo, plugin talk and typed read-aloud
   with **Phone** selected. Include a Hi Memo reply over 4,000 characters and a minute long. Check that
   the page stays up across the split and compare each automatic turn with the first words on the new page.
2. Compare the last audible word, the `BuddyGlasses` timing outcome and blanking about 30 seconds later.
   The separate paging summary reports the engine and whether ranges arrived. Record any Bluetooth or
   redraw delay without personal text. Click mid-read to take over, then advance a page 20 seconds after
   speech and check for a fresh 30 seconds. A stale click must never start the microphone.
3. Cover a live page with an approval for over a minute. Check private card text stays hidden. Expect
   30 seconds on uncover if speech ended under the card, or 20 if the card opened 10 seconds afterwards.
4. Stop a long reading after its original 60 seconds and check for immediate expiry. Wake and reconnect
   before and after expiry. After restarting Buddy, pair again and check that only new answers appear.

Physical fit, timing and visibility remain pending until checked on the glasses.

Check that pairing instructions are legible and that startup idle, an expired reply and an expired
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
