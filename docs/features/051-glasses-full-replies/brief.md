---
type: brief
feature: 051-glasses-full-replies
created: 2026-12-18
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 051-glasses-full-replies

## Ask (verbatim, never edit)
when you reply to me in this chat it will have the text come up [on the glasses], the whole thing / show replies from the Glasses chat and page through long ones

## Goal

Buddy's replies in the "Glasses" chat (the chat Hi Memo questions go to, `glasses_chat`) show in full on the MemoMind
glasses' display through the Buddy glasses display plugin (feature 039, `glasses/plugin/`, `Glasses.java`), including
replies to messages Nicholas typed in the bubble, not only voice turns started from a glasses click. Long replies can be
read completely by paging on the glasses. Context: the plugin is already installed on the glasses and working (imported
via MemoMind Studio earlier). Today a typed reply only reaches the glasses as a phone notification while the phone is
locked, and the glasses cut that text off. Notification Style in the MemoMind app is already "Full Text".

## Non-goals

- Changing the phone-notification path or MemoMind's own notification display.
- Spoken output changes (Hi Memo replies stay as they are).
- Showing other chats' replies on the glasses.

## Done when

1. A reply finished in the Glasses chat (typed or spoken turn) appears on the glasses display via `/glasses/state`,
   whether or not the turn started from a glasses click. Incognito rules from 039 still hold.
2. A reply longer than one screen is not clipped at `MAX_TEXT` (280) and lost: it is split into pages that fit the
   display, and a click/gesture on the glasses (one that 039 doesn't already use, or a documented change of mapping)
   moves to the next page; the last page says so, and the first page shows a page count like "1/3".
3. A reply stays readable long enough to page through (the 60 s expiry restarts on each page turn, or similar).
4. Unit tests (GlassesTest, buddy.test.mjs) cover chat selection, paging and expiry; CI green.
5. GUIDE.md's MemoMind glasses section describes the new behaviour; the plugin package version is bumped so it can be
   re-imported if needed, and `glasses/README.md` says whether a re-import is required.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->
- Orchestrator (2026-12-18): Q1 (a) a click keeps talking to the open chat; Q2 (a) single click pages; Q3 (b) paging only with plugin 0.1.1, after round-3 review F2.
