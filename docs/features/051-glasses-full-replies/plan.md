# Plan: 051-glasses-full-replies

Paths: `J/` = `app/src/main/java/app/buddy/assistant/`, `T/` = `app/src/test/java/app/buddy/assistant/`.
Revised after plan review round 1 (see `plan-review.md`).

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

Everything is in `Glasses.java`; `ChatHub` is not touched. The plugin installed on the glasses (0.1.0) already posts a
single click with the `v` of what it drew, as it got it, and draws whatever text the next state answer carries, so
paging needs **no plugin code change and no re-import** (research: re-import needs Desktop Studio on a computer).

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
identity), `at` (when it was heard), `page`, `turnedAt`, and `plain` (the text made plain, once). `Sessions.Msg` has
no time and `Session.updated` moves with every message, so neither is used. All writes are on the main thread.
The ChatHub listener `Real.look()` already registers calls `shown = Glasses.heard(shown, glassesChatId, ses, msg,
now)`, which is pure:
- another chat's message (or no Glasses chat id): unchanged;
- a USER message: null (a new question; the old pages are gone);
- an answer message (`forGlasses`, non-empty): a new `Shown` at `now`, page 1;
- any other message while `thinking(ses)`: the same `Shown` with `at = now` (steps after the last words must not use
  up the 60 s before the turn ends);
- anything else (a note in an idle chat, such as "agent switched"): unchanged.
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
- everything else: talk, as today. That is Idle, a one-page reply, the last page (`3/3 - end`), and a click made on
  Idle or Thinking just as a reply landed: a click never skips a page the wearer has not seen.
Two identical clicks racing both give page + 1. The installed plugin ignores every result except `failed`, so
`"page"` needs nothing from it. A page turn logs `click: page 2/3` on `BuddyGlasses` (no words). No look (main thread
silent): `"failed"` as today.

Cost of this mapping, to be written in the guide: while a long reply has pages left, a click turns the page instead of
starting a voice turn. Talking again by click comes after the last page or once the reply is gone; "hey buddy" and
Hi Memo work at any time.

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

## Steps

1. **Paging in `Glasses`.** `J/Glasses.java`: `PAGE_LINES`, `LINE_CHARS`, `pages()`; `Look` gains `page`, `turnedAt`
   and `key`; `Shown` and `shown`; `View.more` and the `p` prefix; `view()` with the count line and the page-turn
   expiry; `turn()`; the page branch in `event()` and its log line. `T/GlassesTest.java`: reset `shown` in `fresh()`;
   `FakePhone.look()` builds its look from `Glasses.shown` so a page turn shows in the next state;
   `aLongTextIsCutToTheLimit` now proves the cut on a card; the paging, stale-click and expiry tests of the Test plan.
2. **The Glasses chat and the whole turn.** `J/Glasses.java`: `thinking()`, `answer()`, `heard()`, `fill()`;
   `Real.look()` uses them: its listener's `onMessage` calls `heard` with `Prefs.glassesChat(c)`, and the look reads
   the Glasses chat in place of `sessions.current`. Update the class comment and `Look`'s. `T/GlassesTest.java`: the
   chat-selection, answer-identity and conversion tests.
3. **Plugin package.** `glasses/test/buddy.test.mjs`: the page-turn contract test (Test plan). `glasses/plugin/
   index.html`: the hint gains "A long reply comes in pages: click for the next one." `glasses/plugin/manifest.json`:
   `0.1.1`. `glasses/README.md`: a "Versions" note: 0.1.1 changes only the hint on the plugin's phone page; **no
   re-import is needed**, 0.1.0 pages too because Buddy does the paging; re-import only to get the new hint.
   `buddy.js` and `plugin.js` are not touched.
4. **Guide.** `docs/GUIDE.md`, "MemoMind glasses": replies come from the **Glasses** chat (the one Hi Memo made),
   typed or spoken, and from no other chat; with no Glasses chat (never made, or deleted) no reply shows, and
   `buddy_settings glasses_chat glasses` plus one Hi Memo question makes it; a click still talks to the open chat and
   its reply is read aloud, and shows when that chat is the Glasses chat; a long reply comes in pages (`1/3 - click
   for more`, a click turns the page, `3/3 - end`, then a click talks again); the reply stays 60 s after it came or
   after the last page turn; "hey buddy" and Hi Memo work while pages are up. Replaces the sentence "Replies come
   from the chat that Talk and "hey buddy" use".

## Test plan

`node --test glasses/test/*.test.mjs` runs on the phone. JUnit runs in CI only (`./gradlew testGithubDebugUnitTest` in
`.github/workflows/build.yml`, on the PR): there is no working `javac` here. Expected pages and bounds in the tests
are written out as literals, not computed with `pages()`'s own wrap.

| Done-when | Proof |
|---|---|
| 1. Glasses chat only | `GlassesTest`, with real `Sessions.Session`/`Msg`: `heard` with a BUDDY message of another chat leaves `shown` null, for a null Glasses id (unset) and for an id no chat has (deleted); `fill(look, null, ...)` gives `idle` although that other chat has a fresh reply and is running. Verifier: `git grep -n "sessions.current" J/Glasses.java` has no hit; `git diff main --stat` shows no `ChatHub.java`. |
| 1. Typed or spoken, whole turn | `answer()`: USER, BUDDY "a", STEP, BUDDY "b", ERROR "e" gives "a\n\nb\n\ne"; nothing after a newer USER message; a `direct` member answer and NOTE are left out. Messages fed through `heard` with no click involved, then `fill` and `view`: `reply` with that text. |
| 1. Thinking | A chat with `running` and not `turnOver`: `thinking`. Its result in (`turnOver` true, `running` still true): `reply`. A new USER message and `turnOver` false: `thinking`, no old text. |
| 1. One answer, not history | The same long answer twice (USER, BUDDY x, clicks to the last page, USER, BUDDY x): `shown.page` is 0 and the view starts `1/n`. A NOTE heard in the idle chat 2 min after the answer: `idle`. A chat with an answer in its messages and `shown` null (restart): `idle`. A STEP heard while thinking 90 s after the last words, then the turn ends: `reply` with about 60 s left. |
| 1. Incognito | Existing `aHiddenCardAndAnIncognitoReplyGiveNoText` stays green; new: an incognito reply of 2,000 characters is the one line "The reply is on the phone", and a click on it talks. |
| 1. Conversion (F7) | A counting `plain`: three fills of one live answer call it once; an incognito, a thinking and an expired one never. |
| 2. Pages | `pages()`: text of at most 5 rows is one page, unchanged, no count. The lines "1" to "12": exactly "1\n2\n3\n4", "5\n6\n7\n8", "9\n10\n11\n12". 2,000 characters of words: no page over 120 columns, and the pages' words in order equal the text's words. A 100-digit token: one page, the token itself. A 200-character token: pages of 120 and 80 characters with no space in them, and joined they are the token. A surrogate pair at the cut: no lone surrogate. 8 lines of 16 full-width characters (32 columns, two rows each): 4 pages of 2 lines. `view`: page 1 starts with `1/n - click for more` and its `v` starts with `p`; the last starts with `n/n - end` and its `v` does not. |
| 2. Clicks, through `handle()` | State gives page 1 and `v1`; a click with `v1` answers `{"result":"page"}`, starts no listening, and the poll with `v=v1` answers at once with page 2; a second click with `v1` is `ignored` and the page stays 2; clicking through to `n/n`, then once more, starts listening once. Page 1 up, then expired: a click with `v1` is `ignored`, zero listening starts. Page 1 up, then replaced by a card and by a new reply: the same. A click with a `v` that has no `p` while page 1 is up starts listening and leaves the page. A one-page reply's click starts listening (039 tests unchanged). |
| 3. Expiry | `view`: reply at T, page turned at T+50 s: still `reply` at T+70 s with `expiresIn` 40 s, `idle` at T+110 s. `aReplyAndANoteExpire` stays green. |
| 4. Tests, CI | The above, plus `buddy.test.mjs`: with a state whose `v` is `p1` drawn, a press posts `{event:"button", action:"single", v:"p1"}`; the answer `{result:"page"}` draws nothing; the next state answer draws page 2's text as it is. CI green on the PR (`helper-tests`, `apk`). |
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

Run-time fallbacks, so none of these can break the phone side: no Glasses chat shows no reply and everything else as
before; a page index beyond the pages is clamped; a stale "more" click does nothing; any other unknown `v` talks as
039 did; the cautious page size.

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
