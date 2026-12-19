# Plan: 051-glasses-full-replies

Paths: `J/` = `app/src/main/java/app/buddy/assistant/`, `T/` = `app/src/test/java/app/buddy/assistant/`.
Revised after plan review rounds 1 to 3 (see `plan-review.md`) and the orchestrator ruling in `decisions.md`.

## Goal

Buddy's replies in the Glasses chat (`glasses_chat`) show in full on the MemoMind glasses through the Buddy plugin
(`/glasses/state`), for typed turns as well as spoken ones, and a long reply is read completely by paging with a click.
Done when: (1) a reply finished in the Glasses chat shows on the glasses whether or not a glasses click started the
turn, with 039's incognito rule intact; (2) a reply longer than one screen is split into pages instead of being cut at
280 characters, a click moves to the next page, the first page shows a count like "1/3" and the last page says it is
the last; (3) the 60 s expiry restarts on each page turn; (4) `GlassesTest` and `buddy.test.mjs` cover chat selection,
paging and expiry, CI green; (5) GUIDE.md describes it, the plugin version is bumped and `glasses/README.md` says
whether a re-import is needed.

Non-goals (from the brief): the phone-notification path and MemoMind's own notification display; spoken output; other
chats' replies on the glasses. Also not in this feature: pages for the plugin now on the glasses (0.1.0; it keeps the
280-character cut until 0.1.1 is imported), a way back to an earlier page or to an expired reply, paging of approval
cards and notes (they keep the cut), a settings key for the page size, keeping the pairing across Buddy restarts,
changing which chat a click talks to.

## Design

Buddy's side is all in `Glasses.java`; `ChatHub` is not touched. Buddy does the paging, and only for a plugin that
asks for it: plugin 0.1.1 says `pages=1` on its poll (Design 5). So **pages need the 0.1.1 import** (Desktop Studio on
a computer, research). Everything else here (the Glasses chat, typed turns, the whole turn, the clock) works with the
plugin already on the glasses, which shows a long reply cut at 280 characters as it does today.

**1. The glasses show the Glasses chat, and only it.** `Real.look()` takes the chat from
`sessions.find(Prefs.glassesChat(c))` and reads Thinking, `incognito` and the reply from it. No such chat (never made,
or deleted): no reply and no Thinking; nothing of another chat shows (brief non-goal). Listening, the note and a
waiting card from any chat are read as today. An incognito Glasses chat still shows "The reply is on the phone" (no
pages). Thinking is `Glasses.thinking(ses)` = `ses.running && !ses.turnOver`: a turn whose result is in while a
background job keeps the process alive (`ChatHub.trackTurn`) shows its reply, not Thinking.

**2. A click talks where it talks today** (settled: brief, Clarifications): the open chat, through the unchanged
`sendTalk(text, true)`, and its reply is read aloud. Cost: the click's reply (and its Thinking) shows on the glasses
only when the open chat is the Glasses chat. That follows from the non-goal; the guide says it.

**3. The reply is the whole turn, tied to one answer.** `Glasses.answer(messages)`: every message after the last USER
message that `GlassesLink.forGlasses` accepts (BUDDY or ERROR, not a team member's direct answer), non-empty, joined
by a blank line. (`Session.lastReply` is only the last text block and is empty after an error.)
Which answer, and since when, is `static volatile Shown shown`: `key` (the answer's last message, compared by
identity), `at` (when its 60 s began), `pending` (they have not begun), `coveredAt` (since when a card covers it, 0
for not), `page`, `turnedAt`, and `plain` (the text made plain, once). `Sessions.Msg` has no time and
`Session.updated` moves with every message, so neither is used. All writes are on the main thread.
The ChatHub listener `Real.look()` already registers calls `shown = Glasses.heard(shown, glassesChatId, ses, msg,
now)`, which is pure:
- another chat's message (or no Glasses chat id): unchanged;
- a USER message: null (a new question; the old pages are gone);
- an answer message (`forGlasses`, non-empty): a new `Shown` at `now`, page 1, `pending` when `thinking(ses)`;
- anything else (a step, a note such as "agent switched"): unchanged.

`Glasses.settle(shown, ses, card, now)`, also pure, runs the reply's clock: it counts only while the reply can be
seen, which is neither while its chat thinks nor while a card waits (a card from any chat is drawn in the reply's
place, and an approval can wait five minutes, `BuddyService.java:1273`). `card` is `pendingConfirmText() != null`, as
the look reads it.
- `pending`, the chat no longer thinking and no card: `at = now`, no longer pending. So the 60 s begin when the
  reply can first be seen, however long the steps after the last words took, whether or not the turn's end added a
  message (a result after text, and `buddy_done`, add none), and also when the turn ended behind a card.
- not pending, a card, `coveredAt` 0, and the reply still live (`now` is before `REPLY_MS` after the later of `at`
  and `turnedAt`): `coveredAt = now`.
- not pending, no card, `coveredAt` set: `at`, and `turnedAt` if set, move forward by `now - coveredAt`, and
  `coveredAt` is 0 again. The reply is back on the page it was on, with the time it had left.
- anything else: unchanged. A reply already expired when a card is first seen is never marked, so a card can't bring
  it back, and a stamped reply is never stamped again.

One private `Real.settle()` (the Glasses chat, the bubble's card, the time) is called from the same listener's
`onChatsChanged` and from `Real.look()` before `fill`. `ChatHub.changed()` closes every agent event (after
`trackTurn`), and a card's opening and every way it closes call it too (`Bubble.java:3054`, `:2835`, `:2944`,
`:3256`, `:3297`, `:3337`), so the clock stops and starts at the real moments even when no poll is waiting; the call
in the look covers a change that reached no listener.

`Glasses.fill(look, ses, shown, plain, now)` puts the values into the `Look`: `running` = `thinking(ses)`,
`incognito`, and, only when `shown.key` is the last answer message of the chat's current turn, `replyAt`, `page`,
`turnedAt`, `key` and `reply`. So an answer from history (after a restart, or from before the plugin's first look in
this process) never shows, and the same words asked twice are two answers. `reply` is made plain (`Ui.linkText`,
passed in as `plain` because it is Android code) only when it will be drawn: not incognito (there `reply` is the
unconverted text, which `view` never sends), not thinking, not behind a card, not expired; the result is kept in
`shown.plain`, so once per answer although every request makes a new `Real`.

**4. Pages.** `Glasses.pages(text)` is pure. Blank lines are dropped. Each line is counted in display rows by wrapping
its words at `LINE_CHARS` columns; a code point from U+1100 up (CJK, full-width forms, emoji) counts as two columns.
Up to `PAGE_LINES` rows: one page, shown as today with no count. More: pages of `PAGE_LINES - 1` rows, the count line
being the remaining row: `1/3 - click for more` (last page: `3/3 - end`), then the page's words. Inside a page the
text is the original: words of one line joined by one space, lines by a newline, and a word longer than a row stays
whole (the glasses wrap it). A word is cut only where it crosses a page end, never inside a surrogate pair, and no
space is added at a cut. The count is the first line, so it is still seen if the estimate is off and the bottom is
clipped. There is no page limit: nothing is dropped.
Defaults `PAGE_LINES = 5`, `LINE_CHARS = 30`, marked `shortcut:` like `MAX_TEXT`: what fits was never measured (039
S3). The SDK only says the display is 600 x 350 and the font is the firmware's (HUD_PROTOCOL.md, GRAPHICS.md), so the
body box of 580 x 260 holds an estimated 5 to 8 rows of 29 to 48 characters. The default is the small end of both;
whether it fits is unverified until device check 3.

**5. Pages only for a plugin that asks for them** (round 3 F2; settled, brief Clarifications). Plugin 0.1.1 adds
`&pages=1` to its state poll; `state()` reads it (`WebDevices.param(query, "pages")`) and calls
`view(look, pages, now)`. Without it the reply is `clip(reply)`, the 280-character cut of 039, with no count, never
"click for more", and a `v` that never starts with `p`. The two-argument `view(look, now)` stays and means "no
pages", so 039's view tests stand as they are and prove exactly that. Why the gate: 0.1.0 can post a click with the
`v` of a state it has not drawn (after a reconnect's redraw, with no failed write at all), and Buddy can't tell; if
0.1.0 never shows "click for more", no click is meant as "next page", and a click does what it did in 039. Until the
import, done-when 1 and 3 hold on the glasses and done-when 2 does not.

**6. Expiry.** `view` stays pure. The reply is live until `REPLY_MS` after the later of `replyAt` and `turnedAt`
(both already moved past any card by `settle`); the page drawn is `look.page`, clamped to the last one. The long poll
is unchanged: it already wakes for a changed `v` (`changed()`) and for `expiresIn`.

**7. What a click means.** A `View` knows whether it is a page that says "click for more" (`more`), and then its `v`
is `"p"` + the hash (a hash is hex, so no other `v` starts with `p`). In `event()`, for the talk click only: take the
look, then inside the existing main-thread block decide with a pure `Glasses.turn(look, v, now)`, which compares
with `view(look, true, now)`:
- `v` is that view's `v` and the view is `more`: next page (`shown` gets `page + 1` and `turnedAt = now`, if it
  is still `look.key`, else `"ignored"`; `changed()`; result `"page"`).
- any other `v` that starts with `p` (a "click for more" page that is no longer up: turned already by a double press,
  expired, or replaced by a card or a new reply): `"ignored"`. Such a click never opens the microphone.
- everything else: talk, as today. That is Idle, a one-page reply, the last page (`3/3 - end`), a click made on
  Idle or Thinking just as a reply landed (a click never skips a page the wearer has not seen), an empty `v`
  (plugin 0.1.1 with one of its own messages up), and every click of a plugin that did not ask for pages (it never
  got a `p`).
The event needs no `pages` flag of its own: a `p` is only ever handed to a `pages=1` poll. Two identical clicks
racing both give page + 1. Plugin 0.1.1 ignores every result except `failed`, so `"page"` needs nothing from it. A
page turn logs `click: page 2/3` on `BuddyGlasses` (no words). No look (main thread silent): `"failed"` as today.

Cost of this mapping, to be written in the guide: while a long reply has pages left, a click turns the page instead of
starting a voice turn. Talking again by click comes after the last page or once the reply is gone; "hey buddy" and
Hi Memo work at any time.

**8. Plugin 0.1.1: it asks for pages, and a click is only about what the display holds.** `buddy.js`:
- The state poll is `/glasses/state?v=<v>&pages=1`.
- `drawnV` is what the display holds: a state's `v` once its write succeeded, `''` once one of the plugin's own
  messages was written (pairing, not reachable, off, couldn't start), `null` after a failed write (unknown).
  `show(status, body, ver)` is the one place that sets it, when its write ends. So `redraw()` (a reconnect, the page
  waking) no longer forgets it: it is `() => cur && show(...cur)`, and after it `drawnV` is the redrawn screen's
  `v`. A write still going leaves the old value, which is what the display still holds.
- `press()` posts `v: drawnV`, and posts nothing while `drawnV` is `null`.
- After a failed state write the plugin forgets `v`, so the next poll answers at once and the write is tried again,
  until it succeeds (paced by `write()`'s own two 1 s waits). A failed redraw is drawn again when the poll in
  flight answers (25 s at most); a click does nothing until then.
The case round 3 found (page 1 up, a successful redraw, then a click while the idle or last-page write is still
going) now posts page 1's `p...`, which Buddy ignores. `plugin.js` is not touched.

Alternatives considered:
- Fall back to the open chat when there is no Glasses chat: shows another chat's reply (non-goal; review F1).
- The click talks to the Glasses chat: not needed for done-when 1, and a send into a background chat can drop a
  request Auto has queued (review F6). Ruled out by the orchestrator (question 1, a).
- Match the page state by the reply's text and time it by `Session.updated`: a repeated answer opens on its last
  page, and a note revives an expired reply (review F3).
- A time on `Sessions.Msg` or `Session`: a saved-format change in `ChatHub`'s path for what one listener can hold.
- Double click to page, single click always talks: whether the real glasses also send single events with a double
  click is unverified (the simulator doesn't, `INPUT.md`); if they do, every page turn opens the microphone, and the
  unattended run can't find out. It no longer costs an extra import (pages need 0.1.1 either way). Ruled out by the
  orchestrator (question 2, a).
- Tell a stale page click by comparing it with every page's `v`: misses a page that expired or was replaced (F5).
- Show only `lastReply`: loses all but the last text block.
- Page count in the status line: the status text is the plugin's; the count in the text needs nothing from it.
- Count characters only: lists and short lines overflow the box.
- A `buddy_settings` key for the page size: the size is measured once and then belongs in the constant.
- Move the reply's clock with each message of its turn: a turn that ends without a message after a long step shows
  nothing (review round 2, F1).
- Page for any plugin, 0.1.0 included: pages right after the Buddy update, but 0.1.0 posts an undrawn state's `v`
  after any redraw, so a "next page" click can open the microphone (round 3, F2).
- Let the reply win over a card, or start the 60 s again after one: a card is the more urgent thing, and a fresh
  60 s for a reply already read is not "pause" (round 3, F1; orchestrator ruling).
- A per-answer number in a page's `v`: differs only for a new answer with the same first page and count, where the
  delayed click turns to the page after the one the wearer sees; the number would drop that click (round 2, F3).

## Steps

1. **Paging in `Glasses`.** `J/Glasses.java`: `PAGE_LINES`, `LINE_CHARS`, `pages()`; `Look` gains `page`, `turnedAt`
   and `key`; `Shown` and `shown`; `View.more` and the `p` prefix; `view(look, pages, now)` with the count line and
   the page-turn expiry, the two-argument `view` calling it with no pages; `state()` reads `pages`; `turn()`; the
   page branch in `event()` and its log line. `T/GlassesTest.java`: reset `shown` in `fresh()`; `FakePhone.look()`
   builds its look from `Glasses.shown` so a page turn shows in the next state; 039's view tests
   (`aLongTextIsCutToTheLimit`, `aReplyAndANoteExpire`, ...) stay as they are; the paging, gate, stale-click and
   expiry tests of the Test plan.
2. **The Glasses chat, the whole turn and the clock.** `J/Glasses.java`: `thinking()`, `answer()`, `heard()`,
   `settle()`, `fill()`; `Real.look()` uses them: its listener's `onMessage` calls `heard` with
   `Prefs.glassesChat(c)`, its `onChatsChanged` calls `Real.settle()`, and the look reads the Glasses chat in place
   of `sessions.current` (`Real.settle()`, then `fill`). Update the class comment and `Look`'s.
   `T/GlassesTest.java`: the chat-selection, answer-identity, turn-end, card and conversion tests.
3. **Plugin package.** `glasses/plugin/buddy.js`: Design 8 (`pages=1` on the poll, `show()` records what the display
   holds, `redraw()` and `says()` no longer clear it, `press()` posts `drawnV` or nothing, a failed state write
   forgets `v`). `glasses/test/buddy.test.mjs`: the rig records poll URLs and can hold a draw open; the tests of the
   Test plan; "a refused write is ... given up until the next answer" becomes "tried again".
   `glasses/plugin/index.html`: the hint gains "A long reply comes in pages: click for the next one."
   `glasses/plugin/manifest.json`: `0.1.1`. `glasses/README.md`: a "Versions" note: **pages need 0.1.1, so a
   re-import is required for them** (build, "Import", pair again); with 0.1.0 left on the glasses everything else
   works and a long reply is cut at 280 characters as before; why: 0.1.0 can send a click for a screen it has not
   drawn yet (after a reconnect, or a failed write), which Buddy would take for a talk click on a page.
4. **Guide.** `docs/GUIDE.md`, "MemoMind glasses": replies come from the **Glasses** chat (the one Hi Memo made),
   typed or spoken, and from no other chat; with no Glasses chat (never made, or deleted) no reply shows, and
   `buddy_settings glasses_chat glasses` plus one Hi Memo question makes it; a click still talks to the open chat and
   its reply is read aloud, and shows when that chat is the Glasses chat; with plugin 0.1.1 a long reply comes in
   pages (`1/3 - click for more`, a click turns the page, `3/3 - end`, then a click talks again), with the older
   plugin it is cut short as before, and `glasses/README.md` says how to import the new one; the reply stays 60 s
   after the turn ended or after the last page turn, and a waiting card stops that clock while it is up; "hey buddy"
   and Hi Memo work while pages are up. Replaces the sentence "Replies come from the chat that Talk and "hey buddy"
   use".

## Test plan

`node --test glasses/test/*.test.mjs` runs on the phone. JUnit runs in CI only (`./gradlew testGithubDebugUnitTest` in
`.github/workflows/build.yml`, on the PR): there is no working `javac` here. Expected pages and bounds in the tests
are written out as literals, not computed with `pages()`'s own wrap. "Paged" below is `view(look, true, now)` or a
poll with `pages=1`.

| Done-when | Proof |
|---|---|
| 1. Glasses chat only | `GlassesTest`, with real `Sessions.Session`/`Msg`: `heard` with a BUDDY message of another chat leaves `shown` null, for a null Glasses id (unset) and for an id no chat has (deleted); `fill(look, null, ...)` gives `idle` although that other chat has a fresh reply and is running. Verifier: `git grep -n "sessions.current" J/Glasses.java` has no hit; `git diff main --stat` shows no `ChatHub.java`. |
| 1. Typed or spoken, whole turn | `answer()`: USER, BUDDY "a", STEP, BUDDY "b", ERROR "e" gives "a\n\nb\n\ne"; nothing after a newer USER message; a `direct` member answer and NOTE are left out. Messages fed through `heard` with no click involved, then `fill` and `view`: `reply` with that text, paged and not. |
| 1. Thinking | A chat with `running` and not `turnOver`: `thinking`. Its result in (`turnOver` true, `running` still true): `reply`. A new USER message and `turnOver` false: `thinking`, no old text. |
| 1. One answer, not history | The same long answer twice (USER, BUDDY x, clicks to the last page, USER, BUDDY x): `shown.page` is 0 and the paged view starts `1/n`. A NOTE heard in the idle chat 2 min after the answer: `idle`. A chat with an answer in its messages and `shown` null (restart): `idle`. |
| 3. The 60 s begin at the turn's end (round 2, F1) | USER, BUDDY "a" heard at T while thinking (`pending`), a STEP at T+1 s, nothing more; `settle` (no card) at T+91 s with the turn over, once as `turnOver` and `running` both true (a background job) and once as `running` false: `view` is `reply` with `expiresIn` 60 s. `settle` again and a NOTE heard at T+121 s: `expiresIn` is 30 s; `idle` at T+152 s. `settle` at T+30 s while still thinking: `thinking`, still `pending`. An answer heard with the turn already over is not `pending`. |
| 1, 3. A card stops the clock (round 3, F1) | **The turn ends behind a card:** a long answer heard at T while thinking; `settle` with a card at T+5 s and, the turn over, at T+10 s: still `pending`, and `view` with the card is `waiting`. `settle` without the card at T+100 s (answered 90 s after the turn's end): the paged view is `reply`, starts `1/n - click for more`, `expiresIn` 60 s; `idle` at T+160 s. **A card over a live reply:** live from T, page turned at T+10 s; `settle` with a card at T+20 s and T+60 s, without at T+110 s: `reply`, page 2, `expiresIn` 50 s; one more `settle` changes nothing. **No revival:** live from T, a card first seen at T+70 s, gone at T+160 s: `idle`, `coveredAt` stayed 0. Through `handle()`: a paged poll held on `waiting` answers page 1 once the card is gone and `settle` ran. |
| 1. Incognito | Existing `aHiddenCardAndAnIncognitoReplyGiveNoText` stays green; new: an incognito reply of 2,000 characters is the one line "The reply is on the phone", paged too, and a click on it talks. |
| 1. Conversion (F7) | A counting `plain`: three fills of one live answer call it once; an incognito, a thinking, a card-covered and an expired one never. |
| 2. Pages | `pages()`: text of at most 5 rows is one page, unchanged, no count. The lines "1" to "12": exactly "1\n2\n3\n4", "5\n6\n7\n8", "9\n10\n11\n12". 2,000 characters of words: no page over 120 columns, and the pages' words in order equal the text's words. A 100-digit token: one page, the token itself. A 200-character token: pages of 120 and 80 characters with no space in them, and joined they are the token. A surrogate pair at the cut: no lone surrogate. 8 lines of 16 full-width characters (32 columns, two rows each): 4 pages of 2 lines. Paged `view`: page 1 starts with `1/n - click for more` and its `v` starts with `p`; the last starts with `n/n - end` and its `v` does not. |
| 2. Only for a plugin that asks (round 3, F2) | The same 2,000-character reply through `handle()`: a poll with `v=` and no `pages` answers `reply` with 280 characters ending in `…`, no count line, a `v` without `p`; a click with that `v` starts listening once and `shown.page` stays 0. `pages=0` is the same. The same look with `pages=1`: `1/n - click for more`. 039's `aLongTextIsCutToTheLimit` is unchanged and green. |
| 2. Clicks, through `handle()`, polls with `pages=1` | State gives page 1 and `v1`; a click with `v1` answers `{"result":"page"}`, starts no listening, and the poll with `v=v1` answers at once with page 2; a second click with `v1` is `ignored` and the page stays 2; clicking through to `n/n`, then once more, starts listening once. A click with `v1` while the last page (`2/2 - end`) is up: `ignored`, zero listening starts (round 3 F2's case, Buddy's half). Page 1 up, then expired (idle): a click with `v1` is `ignored`, zero listening starts. Page 1 up, then replaced by a card and by a new reply: the same. A click with a `v` that has no `p` while page 1 is up starts listening and leaves the page. A one-page reply's click starts listening (039 tests unchanged). |
| 3. Expiry | Paged `view`: reply at T, page turned at T+50 s: still `reply` at T+70 s with `expiresIn` 40 s, `idle` at T+110 s. `aReplyAndANoteExpire` stays green. |
| 4. Tests, CI | The above, plus `buddy.test.mjs` (run here with `node --test`): every state poll's URL carries `pages=1`. With a state whose `v` is `p1` drawn, a press posts `{event:"button", action:"single", v:"p1"}`; the answer `{result:"page"}` draws nothing; the next state answer draws page 2's text as it is. **Redraw (round 3, F2):** `p1` drawn, `redraw()` resolved, then the next answer, once idle and once the last page, with its draw held open: a press posts `v: "p1"`; the draw let go, a press posts the new `v`. A press while a redraw's own write is still going posts `p1`. **Failed writes (round 2, F2),** one case each for the next state being a middle page (`p2`), the last page and idle: its three writes fail, a press posts nothing; the next poll has an empty `v`, its answer is drawn, and a press posts that `v`. A redraw whose three writes fail: a press posts nothing until the next answer is drawn. A press with "Couldn't start: ..." up posts an empty `v`. CI green on the PR (`helper-tests`, `apk`). |
| 5. Docs, version | `git diff main -- docs/GUIDE.md glasses/README.md glasses/plugin/manifest.json`: the README says the re-import is required for pages; `git grep -n "not required\|pages too" glasses/README.md` has no hit, and the guide's glasses section names plugin 0.1.1 for pages. `glasses/build.sh` builds `buddy-glasses.mmpkg` with 0.1.1 (verifier, needs network once for the SDK cache). |

**Device checks, pending for `verify.md`** (`VERDICT: PARTIAL` until done; they need Nicholas, the glasses, the
released app and, for check 5, the computer, so they are not a gate for the unattended run):
1. Setup: `buddy_settings glasses on` (it is off on this phone, research), open the Buddy plugin on the glasses, click
   and allow the pairing card (again after every Buddy update).
2. With the plugin now on the glasses (0.1.0): type a question in the Glasses chat on the phone, glasses not clicked:
   the reply shows. A long answer is cut with `…` as before, and a click talks.
3. Page fit, also with 0.1.0 (verify.md says "fit: unverified" until this is done): ask the Glasses chat to reply
   with exactly eight rows of 30 characters, each starting with its number: four of digits
   (`01 345678901234567890123456789`) and four of `W` (`05 WWWWWWWWWWWWWWWWWWWWWWWWWWW`). It is 247 characters, so it
   comes whole on one screen. Nicholas reads which numbered rows are visible and whether a row wraps. Fewer than
   five rows or a wrapped row: the two constants go down in the next release; room to spare: up (a one-line
   follow-up either way).
4. A Hi Memo question with the plugin open: note what MemoMind and the plugin each show (unverified today).
5. At the computer: build and import 0.1.1 (`glasses/README.md`, "Import"), pair. Ask for a long answer:
   `1/n - click for more`, clicks page to `n/n - end`, each page stays 60 s, one more click listens;
   `logcat -d -s BuddyGlasses` shows `click: page k/n` lines. The eight rows of check 3 come as 4 + 4, count line and
   all four rows visible. Done-when 2 is proven on the glasses only here.
6. With a page up, leave an approval card from another chat unanswered for over a minute, then answer it: the same
   page is back.

Run-time fallbacks, so none of these can break the phone side: no Glasses chat shows no reply and everything else as
before; a plugin that doesn't ask for pages gets 039's view; a page index beyond the pages is clamped; a stale "more"
click does nothing; any other unknown `v` talks as 039 did; the cautious page size; a reply still `pending` when
looked at with its turn over and no card is stamped then.

If Nicholas is at hand before the Coder starts, check 3 can be done on the current release instead (the eight rows
sent as a reply in the open chat and read off one screen), and the measured numbers ship in step 1.

## Risks

- **Pages wait for the import.** Until 0.1.1 is imported at the computer, a long reply is cut at 280 characters as
  today, and done-when 2 is proven by tests only (device check 5). Accepted by the ruling: the other way a click
  could open the microphone.
- **Page size is a guess.** Mitigated by the small default, two columns for wide characters and the count on the
  first line; settled by device check 3. A proportional font makes a row of `W` wider than a row of `i`, so 30 is an
  average, not a bound.
- **No Glasses chat, no replies.** A phone whose Hi Memo setting is `last_used` and that never needed the Glasses
  chat has none, and 039's "the open chat's reply" is gone. This phone has it (`glasses_chat` is `glasses`,
  research). The guide says how to get one.
- **A click's reply shows only when the open chat is the Glasses chat** (Design 2).
- **Replies show only while the plugin is open on the glasses, the switch is on and it is paired**, and only answers
  that came after the plugin's first look since Buddy started. The switch is off on this phone today, and pairing is
  lost at every Buddy restart (039 decision). Not changed here; the guide says it.
- **Only a card stops the clock.** Listening and a "didn't catch that" (10 s) cover the reply too and the 60 s run
  on, as in 039. A reply paused behind a card with the plugin closed comes back, with the time it had left, whenever
  the card is answered and the plugin next looks.
- **A dead click with 0.1.1.** While the plugin doesn't know what the display holds (before its first draw, after
  three failed writes, up to 25 s after a failed redraw) a click does nothing, where 0.1.0 would have talked.
- **Fewer talk clicks.** With pages left, a click pages (Design 7).
- **Narration.** A turn with many text blocks between tool steps shows all of them, so the final answer can be pages
  in. Accepted for "the whole thing"; if it annoys, the follow-up is newest block first.
- **A message object replaced under the listener** (a chat reloaded or edited): the reply stops showing, never a
  wrong one.
- **Hi Memo and the plugin together** may show the reply twice (MemoMind's own view and the plugin). Device check 4.

## Open questions

None that block. The page size and the Hi Memo overlap are device checks (Test plan), not research.
