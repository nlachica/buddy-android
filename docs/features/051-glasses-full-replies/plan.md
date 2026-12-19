# Plan: 051-glasses-full-replies

Paths: `J/` = `app/src/main/java/app/buddy/assistant/`, `T/` = `app/src/test/java/app/buddy/assistant/`.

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
across Buddy restarts.

## Design

Everything is on Buddy's side, in `Glasses.java`. The plugin installed on the glasses (0.1.0) already posts a single
click with the `v` of what it drew and draws whatever text the next state answer carries, so paging needs **no plugin
code change and no re-import** (research: re-import needs Desktop Studio on a computer).

**1. One chat for the glasses.** `Glasses.chat(glasses, current)`: the Glasses chat
(`sessions.find(Prefs.glassesChat(c))`) when it exists, else the current chat, which is 039's behaviour and stays for
anyone who has no Glasses chat yet. `Real.look()` reads `running`, `incognito`, the reply and its time from that chat
only, so a run in another chat no longer hides the reply behind "Thinking". Listening, the note and a waiting card
from any chat are read as today. An incognito Glasses chat still shows "The reply is on the phone" (no pages).

**2. The click talks to the same chat.** `Talk.send` calls a new `ChatHub.sendTalk(ses, text, spoken)` with that chat
(`sendTalk(text, spoken)` keeps its meaning by passing `sessions.current`). Without this, a click made while another
chat is open would send the words there and the reply would never show (done-when 1), unless the glasses showed
another chat's reply (a non-goal). The reply is still read aloud (`spokenAsk` is per chat). See Questions for Nicholas.

**3. The reply is the whole turn.** `Glasses.answer(messages)`: every message after the last USER message that
`GlassesLink.forGlasses` accepts (BUDDY or ERROR, not a team member's direct answer), non-empty, joined by a blank
line. `Session.lastReply` is only the last text block, so "Here is the long answer", a tool step, "Done." would show
only "Done."; it is also empty after an error. This is the same set of messages Hi Memo already gets. A new USER
message empties it, and the chat is then running, so the glasses show Thinking. The reply's time stays `s.updated`
(039). The markdown is made plain with `Ui.linkText` as today; `Real` keeps the last raw/plain pair so an unchanged
reply is not converted again on every look (every message in any chat wakes the polls).
`Glasses.fill(look, session, plain)` puts the four values into the `Look`; `plain` is a parameter because
`Ui.linkText` is Android code and the tests pass the identity.

**4. Pages.** `Glasses.pages(text)` is pure. Blank lines are dropped. Each line of the text is counted in display
rows by wrapping its words at `LINE_CHARS` (a word longer than that is cut into pieces, never inside a surrogate
pair). Up to `PAGE_LINES` rows: one page, shown as today with no count. More: pages of `PAGE_LINES - 1` rows, and the
shown text is a first line `1/3 - click for more` (last page: `3/3 - end`) and then the page's words. Rows of one text
line are joined by a space again, so the glasses do their own wrapping; the row count is only an estimate of it. The
count is on the first line, not the last, so it is still seen if the estimate is off and the bottom is clipped. There
is no page limit: nothing is dropped. `clip()` and `MAX_TEXT` stay for cards and notes only.
Defaults `PAGE_LINES = 5`, `LINE_CHARS = 30`, marked `shortcut:` like `MAX_TEXT`: what fits was never measured (039
S3). The SDK only says the display is 600 x 350 and the font is the firmware's (HUD_PROTOCOL.md, GRAPHICS.md), so the
body box of 580 x 260 holds 5 to 8 rows of 29 to 48 characters for font sizes of 24 to 40 px. The default is the
small end: too small costs extra clicks, too large loses text silently.

**5. Page state and expiry.** `static volatile Turned turned` (the reply text it belongs to, page index, when it was
turned), replaced whole like `note`. `view(look, turned, now)` stays pure: the page is `turned.page` when
`turned.reply` equals the look's reply, else 0, so a new reply starts at page 1; the reply expires `REPLY_MS` after the
later of the reply's time and the page turn. `view(look, now)` remains as `view(look, null, now)`. `state()` passes
`turned`. The long poll already wakes for a changed `v` (`changed()`) and for `expiresIn`.

**6. What a click means.** In `event()`, for the talk click only, before the existing talk block: take the look and
decide with a pure `Glasses.turn(look, turned, v, now)`:
- The shown state is not `reply`, the chat is incognito, or the reply has one page: talk, as today.
- The click's `v` is the `v` of the page shown now: next page (`turned` = page + 1, now; `changed()`; result
  `"page"`). On the last page: talk.
- The click's `v` is another page of this reply (a second click sent before the next page was drawn): `"ignored"`.
  Without this a double press would open the microphone.
- The `v` is anything else (the wearer saw Idle, Thinking or an older reply when a new one landed): talk. A click
  never skips a page the wearer has not seen.
Each page's text differs by its count line, so each has its own `v`. Two identical clicks racing both give page + 1.
The installed plugin ignores every result except `failed`, so `"page"` needs nothing from it. A page turn logs
`click: page 2/3` on `BuddyGlasses` (no words). No look (main thread silent): the talk path answers "failed" as today.

Cost of this mapping, to be written in the guide: while a long reply has pages left, a click turns the page instead of
starting a voice turn. Talking again by click comes after the last page or after the 60 s; "hey buddy" and Hi Memo work
at any time.

Alternatives considered:
- Double click to page, single click always talks: needs a plugin change, a rebuild and a re-import through Desktop
  Studio, and whether a double click also sends single events on the real glasses is unverified.
- Leave the click on the current chat: its reply would not show unless that chat is the Glasses chat.
- Follow the click's chat as a second source: more state, and it shows another chat's reply.
- Follow `glasses_chat = last_used` like Hi Memo does: the brief names the Glasses chat; a moving target would show
  whichever chat was typed in last.
- Show only `lastReply`: loses all but the last text block.
- Page count in the status line: the status text is the plugin's, so it needs a re-import.
- Count characters only: lists and short lines overflow the box.
- A `buddy_settings` key for the page size: the size is measured once and then belongs in the constant.
- Create the Glasses chat on the first click when there is none: the current chat already works there.

## Steps

1. **Paging in `Glasses`.** `J/Glasses.java`: `PAGE_LINES`, `LINE_CHARS`, `pages()`, `Turned`/`turned`,
   `view(look, turned, now)` with the count line and the page-turn expiry, `turn()`, the page branch in `event()` and
   its log line. `T/GlassesTest.java`: reset `turned` in `fresh()`; `aLongTextIsCutToTheLimit` now proves the cut on
   a card; the paging and expiry tests of the Test plan. Still the current chat's `lastReply` after this step.
2. **The Glasses chat and the whole turn.** `J/Glasses.java`: `chat()`, `answer()`, `fill()`; `Real.look()` and
   `Real.talk().send` use them (one private `Real.chat()`), with the raw/plain pair kept in `Real`.
   `J/ChatHub.java`: `sendTalk(Sessions.Session, String, boolean)`, the old one delegating. Update the class comment
   and `Look`'s. `T/GlassesTest.java`: the chat-selection tests.
3. **Plugin package.** `glasses/test/buddy.test.mjs`: the page-turn contract test (Test plan). `glasses/plugin/
   index.html`: the hint gains "A long reply comes in pages: click for the next one." `glasses/plugin/manifest.json`:
   `0.1.1`. `glasses/README.md`: a "Versions" note: 0.1.1 changes only the hint on the plugin's phone page; **no
   re-import is needed**, 0.1.0 pages too because Buddy does the paging; re-import only to get the new hint.
   `buddy.js` and `plugin.js` are not touched.
4. **Guide.** `docs/GUIDE.md`, "MemoMind glasses": replies come from the Glasses chat (the one Hi Memo made), typed or
   spoken, and until there is one from the chat Talk uses; a click's voice turn goes to that same chat; a long reply
   comes in pages (`1/3 - click for more`, a click turns the page, `3/3 - end`, then a click talks again); the reply
   stays 60 s after it came or after the last page turn; "hey buddy" and Hi Memo work while pages are up. Replaces the
   sentence "Replies come from the chat that Talk and "hey buddy" use".

## Test plan

`node --test glasses/test/*.test.mjs` runs on the phone. JUnit runs in CI only (`./gradlew testGithubDebugUnitTest` in
`.github/workflows/build.yml`, on the PR): there is no working `javac` here.

| Done-when | Proof |
|---|---|
| 1. Glasses chat, typed or spoken | `GlassesTest`: `chat(g, cur)` is `g`, and `cur` when `g` is null. `answer()` on real `Sessions.Msg` lists: USER, BUDDY "a", STEP, BUDDY "b", ERROR "e" gives "a\n\nb\n\ne"; nothing after a newer USER message; a `direct` member answer and NOTE are left out; a typed turn (no click involved) gives the same. `fill()` from a Glasses chat that is idle while nothing else is passed in: `view` is `reply`, not `thinking`; from a running one: `thinking`. Verifier: `git grep -n "sessions.current" J/Glasses.java` shows it only as `chat()`'s fallback; `sendTalk(` in `Glasses.java` passes the chat. |
| 1. Incognito | Existing `aHiddenCardAndAnIncognitoReplyGiveNoText` stays green; new: an incognito reply of 2,000 characters is the one line "The reply is on the phone", and a click on it talks. |
| 2. Pages | `pages()`: text of at most `PAGE_LINES` rows is one page, unchanged, no count. 2,000 characters of words: every page at most `PAGE_LINES - 1` rows by the same wrap, and the pages' words in order equal the text's words (nothing lost, nothing cut at 280). Twelve short lines: split by rows, not by characters. A 100-character word and one with a surrogate pair at the cut: no piece over `LINE_CHARS`, no lone surrogate. `view`: page 1 starts with `1/n - click for more`, the last with `n/n - end`. Through `handle()`: state gives page 1 and `v1`; a click with `v1` answers `{"result":"page"}`, starts no listening, and the poll with `v=v1` answers at once with page 2; a second click with `v1` is `ignored` and the page stays 2; clicking through to `n/n`, then once more, starts listening once; a click with an unknown `v` while page 1 is up starts listening and leaves the page; a one-page reply's click starts listening (039 tests unchanged). |
| 3. Expiry | `view`: reply at T, page turned at T+50 s: still `reply` at T+70 s with `expiresIn` 40 s, `idle` at T+110 s. A `turned` that belongs to other text: page 1 and the reply's own expiry. `aReplyAndANoteExpire` stays green. |
| 4. Tests, CI | The above, plus `buddy.test.mjs`: with page 1 drawn, a press posts `{event:"button", action:"single", v:<page 1's v>}`; the answer `{result:"page"}` draws nothing; the next state answer draws page 2's text as it is. CI green on the PR (`helper-tests`, `apk`). |
| 5. Docs, version | `git diff main -- docs/GUIDE.md glasses/README.md glasses/plugin/manifest.json`; `glasses/build.sh` builds `buddy-glasses.mmpkg` with 0.1.1 (verifier, needs network once for the SDK cache). |

**Device checks, pending for `verify.md`** (`VERDICT: PARTIAL` until done; they need Nicholas, the glasses and the
released app, so they are not a gate for the unattended run):
1. Setup: `buddy_settings glasses on` (it is off on this phone, research), open the Buddy plugin on the glasses, click
   and allow the pairing card (again after every Buddy update).
2. Type a question in the Glasses chat on the phone, glasses not clicked: the reply shows. Ask for a long answer:
   `1/n - click for more`, clicks page to `n/n - end`, each page stays 60 s, one more click listens.
   `logcat -d -s BuddyGlasses` shows `click: page k/n` lines.
3. Page size: ask the Glasses chat to reply with exactly a ruler (one line of 60 digits, then the numbers 2 to 12 on
   lines of their own). With the shipped 5 x 30 it pages; Nicholas reads where the digit line wraps and whether every
   page shows its bottom row. If rows or characters are to spare or clipped, the two constants change in the next
   release (a one-line follow-up).
4. A Hi Memo question with the plugin open: note what MemoMind and the plugin each show (unverified today).

Run-time fallbacks, so none of these can break the phone side: no Glasses chat falls back to the current chat; a
page index beyond the pages is clamped; an unknown `v` talks as 039 did; the cautious page size.

If Nicholas is at hand before the Coder starts, check 3 can be done on the current release instead (the ruler is under
280 characters, sent as a reply in the open chat), and the measured numbers ship in step 1.

## Risks

- **Page size is a guess.** Mitigated by the small default and the count on the first line; fixed by device check 3.
  Wide scripts (Chinese, Japanese) are about two columns a character and would overflow; Nicholas's replies are in
  Latin script.
- **Replies show only while the plugin is open on the glasses, the switch is on and it is paired.** The switch is off
  on this phone today, and pairing is lost at every Buddy restart (039 decision). The brief's "installed and working"
  holds for the import only. Not changed here; the guide says it.
- **Fewer talk clicks.** With pages left, a click pages. Covered in Design; Nicholas is asked.
- **Narration.** A turn with many text blocks between tool steps shows all of them, so the final answer can be pages
  in. Accepted for "the whole thing"; if it annoys, the follow-up is newest block first.
- **Hi Memo and the plugin together** may show the reply twice (MemoMind's own view and the plugin). Device check 4.
- **Main-thread cost** of converting a long reply to plain text: bounded by the raw/plain pair kept in `Real`.

## Open questions

None that block. The page size and the Hi Memo overlap are device checks (Test plan), not research.

## Questions for Nicholas

1. **Should a glasses click talk to the Glasses chat?** The glasses will show the Glasses chat's replies. Today a
   click sends your words to whichever chat is open.
   - (a) Recommended: the click talks to the Glasses chat, so its reply always shows. One rule: the glasses are the
     Glasses chat.
   - (b) The click keeps talking to the open chat; its reply shows on the glasses only when that is the Glasses chat.
2. **Is one click for "next page" fine?** While a long reply has pages left, a click turns the page; a click talks
   again after the last page or after 60 s ("hey buddy" and Hi Memo always work).
   - (a) Recommended: single click pages. It works with the plugin already on the glasses, no computer needed.
   - (b) Double click pages and single click always talks: needs the plugin rebuilt and imported again through
     Desktop Studio on the Mac, and it is untested whether the glasses also send a single click with a double one.
