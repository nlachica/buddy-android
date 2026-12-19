# Plan: 051-glasses-full-replies

Paths: `J/` = `app/src/main/java/app/buddy/assistant/`, `T/` = `app/src/test/java/app/buddy/assistant/`.
Revised after plan review rounds 1 and 2 (see `plan-review.md`).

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
chats' replies on the glasses. Also not in this feature: a way back to an earlier page or to an expired reply, paging
of approval cards and notes (they keep the 280-character cut), a settings key for the page size, keeping the pairing
across Buddy restarts, changing which chat a click talks to.

## Design

Buddy's side is all in `Glasses.java`; `ChatHub` is not touched. The plugin installed on the glasses (0.1.0) already
posts a single click with a `v`, as it got it, and draws whatever text the next state answer carries, so paging works
with it and **needs no re-import** (research: re-import needs Desktop Studio on a computer). Plugin 0.1.1 closes a gap
in how 0.1.0 handles a failed display write (Design 7); importing it is recommended, not required (question 3).

**1. The glasses show the Glasses chat, and only it.** `Real.look()` takes the chat from
`sessions.find(Prefs.glassesChat(c))` and reads Thinking, `incognito` and the reply from it. No such chat (never made,
or deleted): no reply and no Thinking; nothing of another chat shows (brief non-goal). Listening, the note and a
waiting card from any chat are read as today. An incognito Glasses chat still shows "The reply is on the phone" (no
pages). Thinking is `Glasses.thinking(ses)` = `ses.running && !ses.turnOver`: a turn whose result is in while a
background job keeps the process alive (`ChatHub.trackTurn`) shows its reply, not Thinking.

**2. A click talks where it talks today**: the open chat, through the unchanged `sendTalk(text, true)`, and its reply
is read aloud. Cost: the click's reply (and its Thinking) shows on the glasses only when the open chat is the Glasses
chat. That follows from the non-goal; the guide says it; Nicholas is asked (question 1).

**3. The reply is the whole turn, tied to one answer.** `Glasses.answer(messages)`: every message after the last USER
message that `GlassesLink.forGlasses` accepts (BUDDY or ERROR, not a team member's direct answer), non-empty, joined
by a blank line. (`Session.lastReply` is only the last text block and is empty after an error.)
Which answer, and since when, is `static volatile Shown shown`: `key` (the answer's last message, compared by
identity), `at` (when its 60 s began), `pending` (they have not begun), `page`, `turnedAt`, and `plain` (the text
made plain, once). `Sessions.Msg` has
no time and `Session.updated` moves with every message, so neither is used. All writes are on the main thread.
The ChatHub listener `Real.look()` already registers calls `shown = Glasses.heard(shown, glassesChatId, ses, msg,
now)`, which is pure:
- another chat's message (or no Glasses chat id): unchanged;
- a USER message: null (a new question; the old pages are gone);
- an answer message (`forGlasses`, non-empty): a new `Shown` at `now`, page 1, `pending` when `thinking(ses)`;
- anything else (a step, a note such as "agent switched"): unchanged.
`Glasses.settle(shown, ses, now)`, also pure: a `pending` answer whose chat is no longer thinking gets `at = now` and
stops being pending; anything else is unchanged. So the 60 s begin when the turn ends and the reply can first be seen
(Thinking hid it until then), however long the steps after the last words took and whether or not the end added a
message (a result after text, and `buddy_done`, add none), and only once: no later change renews them. The same
listener's `onChatsChanged` calls it with the Glasses chat (`ChatHub.changed()` closes every agent event, after
`trackTurn`), and `Real.look()` calls it before `fill`, so a turn end that reached no listener still counts.
`Glasses.fill(look, ses, shown, plain, now)` puts the values into the `Look`: `running` = `thinking(ses)`,
`incognito`, and, only when `shown.key` is the last answer message of the chat's current turn, `replyAt`, `page`,
`turnedAt`, `key` and `reply`. So an answer from history (after a restart, or from before the plugin's first look in
this process) never shows, and the same words asked twice are two answers. `reply` is made plain (`Ui.linkText`,
passed in as `plain` because it is Android code) only when it will be drawn: not incognito (there `reply` is the
unconverted text, which `view` never sends), not thinking, not expired; the result is kept in `shown.plain`, so
once per answer although every request makes a new `Real`.

**4. Pages.** `Glasses.pages(text)` is pure. Blank lines are dropped. Each line is counted in display rows by wrapping
its words at `LINE_CHARS` columns; a code point from U+1100 up (CJK, full-width forms, emoji) counts as two columns.
Up to `PAGE_LINES` rows: one page, shown as today with no count. More: pages of `PAGE_LINES - 1` rows, the count line
being the remaining row: `1/3 - click for more` (last page: `3/3 - end`), then the page's words. Inside a page the
text is the original: words of one line joined by one space, lines by a newline, and a word longer than a row stays
whole (the glasses wrap it). A word is cut only where it crosses a page end, never inside a surrogate pair, and no
space is added at a cut. The count is the first line, so it is still seen if the estimate is off and the bottom is
clipped. There is no page limit: nothing is dropped. `clip()` and `MAX_TEXT` stay for cards and notes only.
Defaults `PAGE_LINES = 5`, `LINE_CHARS = 30`, marked `shortcut:` like `MAX_TEXT`: what fits was never measured (039
S3). The SDK only says the display is 600 x 350 and the font is the firmware's (HUD_PROTOCOL.md, GRAPHICS.md), so the
body box of 580 x 260 holds an estimated 5 to 8 rows of 29 to 48 characters. The default is the small end of both;
whether it fits is unverified until device check 3.

**5. Expiry.** `view(look, now)` stays pure and keeps its signature. The reply is live until `REPLY_MS` after the
later of `replyAt` and `turnedAt`; the page drawn is `look.page`, clamped to the last one. `state()` is unchanged: the
long poll already wakes for a changed `v` (`changed()`) and for `expiresIn`.

**6. What a click means.** A `View` knows whether it is a page that says "click for more" (`more`), and then its `v`
is `"p"` + the hash (a hash is hex, so no other `v` starts with `p`). In `event()`, for the talk click only: take the
look, then inside the existing main-thread block decide with a pure `Glasses.turn(look, v, now)`:
- `v` is the shown view's `v` and that view is `more`: next page (`shown` gets `page + 1` and `turnedAt = now`, if it
  is still `look.key`, else `"ignored"`; `changed()`; result `"page"`).
- any other `v` that starts with `p` (a "click for more" page that is no longer up: turned already by a double press,
  expired, or replaced by a card or a new reply): `"ignored"`. Such a click never opens the microphone.
- everything else: talk, as today. That is Idle, a one-page reply, the last page (`3/3 - end`), a click made on
  Idle or Thinking just as a reply landed (a click never skips a page the wearer has not seen), and an empty `v`
  (plugin 0.1.1 with one of its own messages up).
Two identical clicks racing both give page + 1. The installed plugin ignores every result except `failed`, so
`"page"` needs nothing from it. A page turn logs `click: page 2/3` on `BuddyGlasses` (no words). No look (main thread
silent): `"failed"` as today.

Cost of this mapping, to be written in the guide: while a long reply has pages left, a click turns the page instead of
starting a voice turn. Talking again by click comes after the last page or once the reply is gone; "hey buddy" and
Hi Memo work at any time.

**7. Plugin 0.1.1: a click is only about what the display holds.** In 0.1.0 a state whose three writes failed (`BUSY`,
`RATE_LIMITED`) stays undrawn until the next change or the poll's 25 s, and a click meanwhile posts that undrawn
state's `v` (`drawnV || v`). With page 1 still on the display Buddy then takes the click for one on the unseen last
page or on Idle (it talks) or on an unseen middle page (it turns). Buddy can't see this: the poll and the click only
say what the plugin received. So `buddy.js` changes:
- `drawnV` is what the display holds: a state's `v` once its write succeeded, `''` once one of the plugin's own
  messages was written (pairing, not reachable, off, couldn't start), `null` after a failed write (unknown). `show()`
  sets it when its write ends, so `redraw()` restores it too and an unfinished write leaves the old value.
- `press()` posts `v: drawnV`, and posts nothing while `drawnV` is `null`.
- After a failed state write the plugin forgets `v`, so the next poll answers at once and the write is tried again,
  until it succeeds (paced by `write()`'s own two 1 s waits).
Buddy needs no change for it, and nothing is gated on it: 0.1.0 pages too, with the gap above until it is replaced.

Alternatives considered:
- Fall back to the open chat when there is no Glasses chat: shows another chat's reply (non-goal; review F1).
- The click talks to the Glasses chat: not needed for done-when 1, and a send into a background chat can drop a
  request Auto has queued (review F6). Kept as question 1's other option.
- Match the page state by the reply's text and time it by `Session.updated`: a repeated answer opens on its last
  page, and a note revives an expired reply (review F3).
- A time on `Sessions.Msg` or `Session`: a saved-format change in `ChatHub`'s path for what one listener can hold.
- Double click to page, single click always talks: needs a plugin change, a rebuild and a re-import through Desktop
  Studio, and whether a double click also sends single events on the real glasses is unverified.
- Tell a stale page click by comparing it with every page's `v`: misses a page that expired or was replaced (F5).
- Show only `lastReply`: loses all but the last text block.
- Page count in the status line: the status text is the plugin's, so it needs a re-import.
- Count characters only: lists and short lines overflow the box.
- A `buddy_settings` key for the page size: the size is measured once and then belongs in the constant.
- Move the reply's clock with each message of its turn: a turn that ends without a message after a long step shows
  nothing (review round 2, F1).
- Page only for a plugin that says it is 0.1.1 (`pages=1` on its poll): 0.1.0's failed-write gap can't happen, but
  nothing pages until a re-import at a computer. Question 3's other option (round 2, F2).
- A per-answer number in a page's `v`: differs only for a new answer with the same first page and count, where the
  delayed click turns to the page after the one the wearer sees; the number would drop that click (round 2, F3).

## Steps

1. **Paging in `Glasses`.** `J/Glasses.java`: `PAGE_LINES`, `LINE_CHARS`, `pages()`; `Look` gains `page`, `turnedAt`
   and `key`; `Shown` and `shown`; `View.more` and the `p` prefix; `view()` with the count line and the page-turn
   expiry; `turn()`; the page branch in `event()` and its log line. `T/GlassesTest.java`: reset `shown` in `fresh()`;
   `FakePhone.look()` builds its look from `Glasses.shown` so a page turn shows in the next state;
   `aLongTextIsCutToTheLimit` now proves the cut on a card; the paging, stale-click and expiry tests of the Test plan.
2. **The Glasses chat and the whole turn.** `J/Glasses.java`: `thinking()`, `answer()`, `heard()`, `settle()`,
   `fill()`; `Real.look()` uses them: its listener's `onMessage` calls `heard` with `Prefs.glassesChat(c)` and its
   `onChatsChanged` calls `settle`, and the look reads the Glasses chat in place of `sessions.current` (`settle`,
   then `fill`). Update the class comment and `Look`'s. `T/GlassesTest.java`: the
   chat-selection, answer-identity and conversion tests.
3. **Plugin package.** `glasses/plugin/buddy.js`: Design 7 (`show()` records what the display holds, `press()` posts
   `drawnV` or nothing, a failed state write forgets `v`). `glasses/test/buddy.test.mjs`: the failed-write and
   page-turn tests (Test plan); "a refused write is ... given up until the next answer" becomes "tried again".
   `glasses/plugin/index.html`: the hint gains "A long reply comes in pages: click for the next one."
   `glasses/plugin/manifest.json`: `0.1.1`. `glasses/README.md`: a "Versions" note: **a re-import is not required**,
   0.1.0 pages too because Buddy does the paging; it is recommended, because with 0.1.0, when the display misses an
   update (three failed writes), a click can start listening instead of turning the page, or pass over a page; 0.1.1
   tries the write again and sends no click meanwhile. `plugin.js` is not touched.
4. **Guide.** `docs/GUIDE.md`, "MemoMind glasses": replies come from the **Glasses** chat (the one Hi Memo made),
   typed or spoken, and from no other chat; with no Glasses chat (never made, or deleted) no reply shows, and
   `buddy_settings glasses_chat glasses` plus one Hi Memo question makes it; a click still talks to the open chat and
   its reply is read aloud, and shows when that chat is the Glasses chat; a long reply comes in pages (`1/3 - click
   for more`, a click turns the page, `3/3 - end`, then a click talks again); the reply stays 60 s after the turn ended
   or after the last page turn; "hey buddy" and Hi Memo work while pages are up; if a click on a page starts listening
   instead of turning it, the display missed an update, which plugin 0.1.1 prevents (`glasses/README.md`). Replaces
   the sentence "Replies come from the chat that Talk and "hey buddy" use".

## Test plan

`node --test glasses/test/*.test.mjs` runs on the phone. JUnit runs in CI only (`./gradlew testGithubDebugUnitTest` in
`.github/workflows/build.yml`, on the PR): there is no working `javac` here. Expected pages and bounds in the tests
are written out as literals, not computed with `pages()`'s own wrap.

| Done-when | Proof |
|---|---|
| 1. Glasses chat only | `GlassesTest`, with real `Sessions.Session`/`Msg`: `heard` with a BUDDY message of another chat leaves `shown` null, for a null Glasses id (unset) and for an id no chat has (deleted); `fill(look, null, ...)` gives `idle` although that other chat has a fresh reply and is running. Verifier: `git grep -n "sessions.current" J/Glasses.java` has no hit; `git diff main --stat` shows no `ChatHub.java`. |
| 1. Typed or spoken, whole turn | `answer()`: USER, BUDDY "a", STEP, BUDDY "b", ERROR "e" gives "a\n\nb\n\ne"; nothing after a newer USER message; a `direct` member answer and NOTE are left out. Messages fed through `heard` with no click involved, then `fill` and `view`: `reply` with that text. |
| 1. Thinking | A chat with `running` and not `turnOver`: `thinking`. Its result in (`turnOver` true, `running` still true): `reply`. A new USER message and `turnOver` false: `thinking`, no old text. |
| 1. One answer, not history | The same long answer twice (USER, BUDDY x, clicks to the last page, USER, BUDDY x): `shown.page` is 0 and the view starts `1/n`. A NOTE heard in the idle chat 2 min after the answer: `idle`. A chat with an answer in its messages and `shown` null (restart): `idle`. |
| 3. The 60 s begin at the turn's end (round 2, F1) | USER, BUDDY "a" heard at T while thinking (`pending`), a STEP at T+1 s, nothing more; `settle` at T+91 s with the turn over, once as `turnOver` and `running` both true (a background job) and once as `running` false: `view` is `reply` with `expiresIn` 60 s. `settle` again and a NOTE heard at T+121 s: `expiresIn` is 30 s; `idle` at T+152 s. `settle` at T+30 s while still thinking: `thinking`, still `pending`. An answer heard with the turn already over is not `pending`. |
| 1. Incognito | Existing `aHiddenCardAndAnIncognitoReplyGiveNoText` stays green; new: an incognito reply of 2,000 characters is the one line "The reply is on the phone", and a click on it talks. |
| 1. Conversion (F7) | A counting `plain`: three fills of one live answer call it once; an incognito, a thinking and an expired one never. |
| 2. Pages | `pages()`: text of at most 5 rows is one page, unchanged, no count. The lines "1" to "12": exactly "1\n2\n3\n4", "5\n6\n7\n8", "9\n10\n11\n12". 2,000 characters of words: no page over 120 columns, and the pages' words in order equal the text's words. A 100-digit token: one page, the token itself. A 200-character token: pages of 120 and 80 characters with no space in them, and joined they are the token. A surrogate pair at the cut: no lone surrogate. 8 lines of 16 full-width characters (32 columns, two rows each): 4 pages of 2 lines. `view`: page 1 starts with `1/n - click for more` and its `v` starts with `p`; the last starts with `n/n - end` and its `v` does not. |
| 2. Clicks, through `handle()` | State gives page 1 and `v1`; a click with `v1` answers `{"result":"page"}`, starts no listening, and the poll with `v=v1` answers at once with page 2; a second click with `v1` is `ignored` and the page stays 2; clicking through to `n/n`, then once more, starts listening once. Page 1 up, then expired: a click with `v1` is `ignored`, zero listening starts. Page 1 up, then replaced by a card and by a new reply: the same. A click with a `v` that has no `p` while page 1 is up starts listening and leaves the page. A one-page reply's click starts listening (039 tests unchanged). |
| 3. Expiry | `view`: reply at T, page turned at T+50 s: still `reply` at T+70 s with `expiresIn` 40 s, `idle` at T+110 s. `aReplyAndANoteExpire` stays green. |
| 4. Tests, CI | The above, plus `buddy.test.mjs` (run here with `node --test`): with a state whose `v` is `p1` drawn, a press posts `{event:"button", action:"single", v:"p1"}`; the answer `{result:"page"}` draws nothing; the next state answer draws page 2's text as it is. Failed writes (round 2, F2), one case each for the next state being a middle page (`p2`), the last page and idle: its three writes fail, a press posts nothing; the next poll has an empty `v`, its answer is drawn, and a press posts that `v`. A press while that state's writes are still going posts `p1`. A press with "Couldn't start: ..." up posts an empty `v`; a press after a `redraw()` posts the state's `v`. CI green on the PR (`helper-tests`, `apk`). |
| 5. Docs, version | `git diff main -- docs/GUIDE.md glasses/README.md glasses/plugin/manifest.json`; `glasses/build.sh` builds `buddy-glasses.mmpkg` with 0.1.1 (verifier, needs network once for the SDK cache). |

**Device checks, pending for `verify.md`** (`VERDICT: PARTIAL` until done; they need Nicholas, the glasses and the
released app, so they are not a gate for the unattended run):
1. Setup: `buddy_settings glasses on` (it is off on this phone, research), open the Buddy plugin on the glasses, click
   and allow the pairing card (again after every Buddy update).
2. Type a question in the Glasses chat on the phone, glasses not clicked: the reply shows. Ask for a long answer:
   `1/n - click for more`, clicks page to `n/n - end`, each page stays 60 s, one more click listens.
   `logcat -d -s BuddyGlasses` shows `click: page k/n` lines.
3. Page fit (verify.md says "fit: unverified" until this is done): ask the Glasses chat to reply with exactly eight
   rows of 30 characters, each starting with its number: four of digits (`01 345678901234567890123456789`) and four
   of `W` (`05 WWWWWWWWWWWWWWWWWWWWWWWWWWW`). It pages as 4 + 4. Nicholas reads, per page, whether the count line and
   all four numbered rows are visible and whether a row wraps. A wrapped or missing row: the two constants go down in
   the next release; room to spare: up (a one-line follow-up either way).
4. A Hi Memo question with the plugin open: note what MemoMind and the plugin each show (unverified today).
5. When next at the computer: import 0.1.1 (`glasses/README.md`, "Import"), pair, and repeat check 2.

Run-time fallbacks, so none of these can break the phone side: no Glasses chat shows no reply and everything else as
before; a page index beyond the pages is clamped; a stale "more" click does nothing; any other unknown `v` talks as
039 did; the cautious page size; a reply still `pending` when looked at with its turn over is stamped then.

If Nicholas is at hand before the Coder starts, check 3 can be done on the current release instead (the eight rows
are 247 characters, under today's 280 cut, sent as a reply in the open chat and read off one screen), and the
measured numbers ship in step 1.

## Risks

- **Page size is a guess.** Mitigated by the small default, two columns for wide characters and the count on the
  first line; settled by device check 3. A proportional font makes a row of `W` wider than a row of `i`, so 30 is an
  average, not a bound.
- **No Glasses chat, no replies.** A phone whose Hi Memo setting is `last_used` and that never needed the Glasses
  chat has none, and 039's "the open chat's reply" is gone. This phone has it (`glasses_chat` is `glasses`,
  research). The guide says how to get one.
- **A click's reply shows only when the open chat is the Glasses chat** (Design 2). Question 1.
- **Replies show only while the plugin is open on the glasses, the switch is on and it is paired**, and only answers
  that came after the plugin's first look since Buddy started. The switch is off on this phone today, and pairing is
  lost at every Buddy restart (039 decision). Not changed here; the guide says it.
- **Plugin 0.1.0 and a missed display update.** Until 0.1.1 is imported, three failed writes in a row at a page
  change leave the old page up, and the next click can open the microphone (as any click did in 039) or pass over a
  page. How often writes fail on the glasses is not known (039 only met it in the SDK's guide). The guide and the
  README say it; question 3 offers the gate.
- **Fewer talk clicks.** With pages left, a click pages. Covered in Design; Nicholas is asked.
- **Narration.** A turn with many text blocks between tool steps shows all of them, so the final answer can be pages
  in. Accepted for "the whole thing"; if it annoys, the follow-up is newest block first.
- **A message object replaced under the listener** (a chat reloaded or edited): the reply stops showing, never a
  wrong one.
- **Hi Memo and the plugin together** may show the reply twice (MemoMind's own view and the plugin). Device check 4.

## Open questions

None that block. The page size and the Hi Memo overlap are device checks (Test plan), not research.

## Questions for Nicholas

1. **Should a glasses click keep talking to the chat that is open?** The glasses will show only the Glasses chat's
   replies.
   - (a) Recommended: yes, as today. The reply is read aloud; it shows on the glasses when the open chat is the
     Glasses chat. Nothing about talking changes, and nothing is sent to a chat you are not looking at.
   - (b) A click always talks to the Glasses chat, so its reply always shows. It answers "busy" when that chat
     can't take a message (a request waiting for a free agent, a rule's run), and needs a Glasses chat to exist.
2. **Is one click for "next page" fine?** While a long reply has pages left, a click turns the page; a click talks
   again after the last page or after 60 s ("hey buddy" and Hi Memo always work).
   - (a) Recommended: single click pages. It works with the plugin already on the glasses, no computer needed.
   - (b) Double click pages and single click always talks: needs the plugin rebuilt and imported again through
     Desktop Studio on the Mac, and it is untested whether the glasses also send a single click with a double one.
3. **Should pages wait until the new plugin (0.1.1) is on the glasses?** The plugin on them now has a gap: if the
   display misses an update, a click meant as "next page" can start listening, or pass over a page. 0.1.1 fixes it
   but has to be imported through Desktop Studio on the Mac.
   - (a) Recommended: no. Pages work right after the Buddy update; import 0.1.1 when you are next at the Mac. Until
     then the gap needs three failed display writes in a row, and at worst the microphone opens as on any click.
   - (b) Yes. Buddy pages only for 0.1.1 (the plugin says so in its poll); until the import, long replies stay cut
     at 280 characters as today. One more flag in `Glasses.view` and a test.
