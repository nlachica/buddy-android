# Decisions: 051-glasses-full-replies
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-18 - The glasses show one chat: the Glasses chat, else the current one
- Options: the Glasses chat only (nothing shown when there is none); the Glasses chat with the current chat as the
  fallback; the chat `glasses_chat = last_used` would pick, as Hi Memo does.
- Choice: the fallback. The brief names `glasses_chat`; a phone with no Glasses chat yet keeps 039's behaviour for one
  line of code. `last_used` would make the shown chat move with every typed message. An incognito Glasses chat is still
  the shown chat and gives "The reply is on the phone" (039's rule), not a fallback to another chat.
- By: Planner (claude-fable-5-2)

## 2026-12-18 - A glasses click talks to the chat the glasses show (changes 039 "a click sends like hey buddy")
- Options: click to the shown chat; click stays on the current chat (its reply shows only if that is the Glasses chat);
  the view also follows the click's chat.
- Choice: the shown chat, through `ChatHub.sendTalk(ses, text, spoken)`. Otherwise done-when 1 fails for a click made
  with another chat open, or the glasses show another chat's reply (a non-goal). Put to Nicholas as question 1.
- By: Planner (claude-fable-5-2)

## 2026-12-18 - "The whole thing" is every BUDDY and ERROR message since the last USER message
- Options: `Session.lastReply` (last text block, cleared at run start, empty after an error); all of the turn's
  answer messages (`GlassesLink.forGlasses`), joined by a blank line.
- Choice: the turn. A long answer followed by a tool step and "Done." would otherwise show only "Done.". It is what
  Hi Memo gets already. Cost: narration between steps is paged too.
- By: Planner (claude-fable-5-2)

## 2026-12-18 - Paging is done by Buddy; a single click turns the page while pages are left
- Options: single click pages (Buddy only, installed plugin 0.1.0 works); double click pages (plugin change, re-import
  through Desktop Studio, double/single behaviour on the glasses unverified); nod or shake (needs a new subscription
  and a guard against false triggers).
- Choice: single click. The click's `v` decides: the shown page's `v` turns it (last page: talk), another page's `v`
  of the same reply is ignored (a double press must not open the microphone), any other `v` talks (a click never
  skips an unseen page). Put to Nicholas as question 2.
- By: Planner (claude-fable-5-2)

## 2026-12-18 - Page size 5 rows x 30 characters, count on the first line, as constants
- Options: constants; a `buddy_settings` key; measure on the glasses before coding.
- Choice: constants `PAGE_LINES = 5`, `LINE_CHARS = 30`, the small end of what a 580 x 260 box holds for 24 to 40 px
  fonts (display 600 x 350 per the SDK's HUD_PROTOCOL.md; the font is the firmware's and can't be read). Too small
  costs clicks, too large loses text silently. The count line is first so a clipped bottom doesn't hide it. A ruler
  reply in verify gives the real numbers; they go into the constants, so no setting.
- By: Planner (claude-fable-5-2)

## 2026-12-18 - Plugin 0.1.1 changes only its hint text; no re-import required
- Options: no plugin change at all; version bump with the hint; page count in the status line (needs a re-import).
- Choice: bump to 0.1.1 with the hint on the plugin's phone page (done-when 5 asks for the bump). `buddy.js` is not
  touched; a new test pins what paging relies on (the click carries the drawn `v`, a `page` result draws nothing).
- By: Planner (claude-fable-5-2)

## 2026-12-18 - The glasses show the Glasses chat only; no fallback (replaces "the Glasses chat, else the current one")
- Options: fall back to the open chat when no Glasses chat is saved or it was deleted; show no reply then.
- Choice: no reply. The brief's non-goal is other chats' replies on the glasses, and after deleting the Glasses chat
  the fallback would put the open chat on the display. Cost: a phone without a Glasses chat loses 039's reply view;
  the guide says how to get the chat. Thinking is `running && !turnOver`, so a finished turn with a live background
  job shows its reply. (plan review round 1, F1, F2)
- By: Planner (claude-fable-5-2)

## 2026-12-18 - A glasses click keeps talking to the open chat (replaces "a click talks to the chat the glasses show")
- Options: keep 039's destination; send to the Glasses chat with `GlassesLink.refuses` as a guard.
- Choice: keep. Done-when 1 is about turns in the Glasses chat and does not need the redirect; a send into a
  background chat ends an Auto wait and replaces its queued request (`ChatHub.send`, `endWait`). `ChatHub` is not
  touched. Cost: a click's reply shows only when the open chat is the Glasses chat. Question 1 for Nicholas, with
  the redirect as the other option. (F6)
- By: Planner (claude-fable-5-2)

## 2026-12-18 - The shown answer is one message heard live, not text plus `Session.updated`
- Options: page state keyed by the reply's text, timed by `Session.updated`; a time saved on `Sessions.Msg`;
  `Glasses.shown` fed by the ChatHub listener `Real` already has.
- Choice: `shown` (the answer's last message by identity, when it was heard, page, page-turn time, plain text).
  A USER message clears it, an answer message starts a new one, later steps of the same turn move its clock, a note
  in an idle chat does not. So a repeated answer starts at page 1, a note can't revive an expired reply, history
  never shows, and the markdown is converted once per answer. No saved-format change. (F3, F7)
- By: Planner (claude-fable-5-2)

## 2026-12-18 - A "click for more" page's `v` starts with `p`; a stale one is ignored (refines the single-click rule)
- Options: compare a click's `v` with every page of the current reply; mark the pages that ask for a click.
- Choice: the mark. The installed plugin echoes `v` unchanged, so Buddy can tell a click meant as "next page" after
  that page expired or was replaced, and never opens the microphone for it. Hashes are hex, so nothing else starts
  with `p`. The last page and every other state keep talking on a click. (F5)
- By: Planner (claude-fable-5-2)

## 2026-12-18 - Pages keep the original text; wide characters count double
- Options: rejoin estimated rows with spaces; keep words whole inside a page and cut only at a page end.
- Choice: keep the text. A space inside a cut word changes it (a 60-digit ruler would measure wrong). Code points
  from U+1100 count as two columns. Tests state pages and bounds as literals. 5 x 30 stays; fit is unverified until
  the device check with numbered 30-character rows of digits and of `W`. (F4)
- By: Planner (claude-fable-5-2)

## 2026-12-18 - The reply's 60 s begin when its turn ends (refines "the shown answer is one message heard live")
- Options: move the clock with every message of the turn; mark an answer heard while thinking as `pending` and stamp
  it once when the chat stops thinking.
- Choice: `pending` plus a pure `Glasses.settle`, called from the listener's `onChatsChanged` and from the look. A turn
  can end with no message (a result after text, `buddy_done`) long after its last step, and Thinking hides the reply
  until then. Stamped once, so later changes can't renew the expiry. (plan review round 2, F1)
- By: Planner (claude-fable-5-2)

## 2026-12-18 - Plugin 0.1.1 changes `buddy.js`; re-import recommended, paging not gated on it (replaces "0.1.1 changes only its hint text")
- Options: leave the plugin; fix it and page for any plugin; fix it and page only for a plugin that says it is 0.1.1.
- Choice: fix it, no gate. 0.1.0 posts a click with the `v` of a state it failed to draw, so with page 1 still up a
  click can talk or pass over a page; Buddy can't tell. 0.1.1: `drawnV` is what the display holds, a click posts it
  or nothing while it is unknown, and a failed state write is tried again at once. A gate would leave paging off
  until a re-import through Desktop Studio on a computer, for a case that needs three failed writes in a row and at
  worst opens the microphone as a 039 click did. Question 3 for Nicholas, with the gate as the other option. (F2)
- By: Planner (claude-fable-5-2)

## 2026-12-18 - No per-answer number in a page's `v`
- Options: `v` from the page's text and count only; add a number per answer.
- Choice: text and count. Two answers share a `v` only when their first page and count are identical; a delayed
  click then turns to the page after the one on the display, and nothing unseen is skipped. (F3, rejected)
- By: Planner (claude-fable-5-2)

## Orchestrator ruling after plan round 3 (no APPROVE)
- Round 3 F1 accepted: keep card priority, pause the reading clock while a card covers a pending or live reply; a card never revives an expired answer. Add the 90 s card test.
- Round 3 F2 accepted: paging only for plugin 0.1.1 (pages=1 gate by default); Question 3 answered (b). Until 0.1.1 is imported, long replies stay as today. Fix the re-import guidance.
- Questions 1 and 2: orchestrator picks the planner's recommendations (a) and (a) (Nicholas asked to decide small things; neither changes the goal). Recorded in brief Clarifications.

## 2026-12-18 - A waiting card stops the reply's clock (refines "the reply's 60 s begin when its turn ends")
- Options: the reply wins over a card; a fresh 60 s after every card; stop the clock while a card is up.
- Choice: stop it, in `Glasses.settle(shown, ses, card, now)`. A `pending` answer is stamped only when its chat no
  longer thinks and no card waits; a live one gets `coveredAt`, and `at` and `turnedAt` move forward by the covered
  time when the card goes (same page, the time it had left). An answer already expired when the card is first seen
  is not marked, so a card never brings one back. Card open and close already call `hub.changed()`, so the existing
  listener sees both. Listening and the 10 s note do not stop the clock (039's behaviour, seconds).
  (plan review round 3, F1; orchestrator ruling)
- By: Planner (claude-fable-5-2)

## 2026-12-18 - Pages only for a poll with `pages=1`; plugin 0.1.1 is required for them (replaces "re-import recommended, paging not gated")
- Options: page for any plugin; page only for a plugin that asks.
- Choice: the gate. 0.1.0 posts an undrawn state's `v` after any `redraw()` (a reconnect), with no failed write, so
  a click on "click for more" could start listening. Without `pages=1` Buddy gives 039's view (280-character cut,
  no `p`), so 0.1.0 clicks mean what they meant. `view(look, pages, now)`; the two-argument `view` stays as "no
  pages" and 039's tests with it. The click event needs no flag: a `p` is only handed to a `pages=1` poll. In 0.1.1
  only `show()` sets `drawnV`, when its write ends, so `redraw()` and `says()` no longer clear it. Cost: done-when 2
  holds on the glasses only after the import at a computer; done-when 1 and 3 hold with 0.1.0.
  (round 3, F2; orchestrator ruling; question 3 answered b)
- By: Planner (claude-fable-5-2)

## 2026-12-18 - Single click still pages, for a different reason (refines "a single click turns the page")
- Options: single click pages; double click pages and single always talks.
- Choice: single, as ruled (question 2, a). Its first reason, "works with the plugin already on the glasses", ended
  with the gate: both options now need the 0.1.1 import. What is left: whether the real glasses send single events
  with a double click is unverified, and if they do every page turn would open the microphone; the unattended run
  can't check it. If Nicholas wants talk on every single click, double click is a follow-up after one device check.
- By: Planner (claude-fable-5-2)

## 2026-12-18 - How `pages()` lays out text (settles Design 4's "unchanged")
- Options: a one-page reply keeps its raw text; it is laid out like the pages (blank lines dropped, words joined by one space).
- Choice: laid out. A whole turn is joined by blank lines, which would take rows that the five-row count doesn't see.
  A word that doesn't fit in the row starts a new one, also a word longer than a row; it is cut only at a page end.
- By: Coder (claude-sonnet-5-5)

## 2026-12-18 - A next-page screen has its own status line (refines "no page count in the status line")
- Options: mark the body text; mark the status line from the `p` in `v`.
- Choice: the status line, "Buddy: click for next page", set by plugin 0.1.1 only. A reply can contain the same words as
  a page but can't set the status line. A write going from a non-`p` screen to a `p` one forgets `drawnV` until it ends.
  `plugin.js` is still not touched. (code review round 1, F1)
- By: Coder (claude-sonnet-5-5)

## 2026-12-18 - An error heard in an idle chat is shown by itself
- Options: tell a failed send apart in `ChatHub`; decide in `Glasses` from `running` and `Msg.cut`.
- Choice: `Glasses` (`ChatHub` stays untouched). Known limit: an error Auto held back during a try and adds after the run
  also shows alone; the turn's earlier text stays in the chat on the phone. (code review round 1, F2)
- By: Coder (claude-sonnet-5-5)

## 2026-12-18 - Code review round 2 F1 (full chat hides a failed run's earlier blocks) deferred
- Options: fix `ChatHub.addRunError` to compare the last message by identity now; defer.
- Choice: defer, as a known limit. It needs a `ChatHub` change, which this feature keeps untouched; it only happens in a
  chat already at the 2,000-message cap when the helper dies after writing text; the glasses then show the error alone
  and the full turn stays on the phone. Reviewer graded it minor and approved. Follow-up if it is ever seen.
- By: Verifier (claude-opus-5-5)
