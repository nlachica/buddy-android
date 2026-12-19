---
type: brief
feature: 052-glasses-voice-answers
created: 2026-12-19
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 052-glasses-voice-answers

## Ask (verbatim, never edit)
Answer Buddy questions by voice on the glasses

## Goal

Nicholas (2026-12-19): "Buddy needed clarification about something, and popped up an approval card asking me a question. On the glasses green text pane it said that I needed to open buddy to answer the question. I feel like it should be able to just talk to me when there's a question or approval card like that, and I could approve with voice so hands free without having to open my phone. Is this possible with a yagni, native method?" Then: "Yes."

Agreed scope (keep it YAGNI, reuse what exists):
- When the chat answering Hi Memo (glasses_chat; usually the Glasses chat) calls `ask` during a glasses turn, the glasses reply says the question and its options (spoken in the glasses and shown in the text pane), instead of "open Buddy to answer".
- The next Hi Memo utterance (with MemoMind Continuous Conversation, or after "Hi Memo") answers that pending question: an option by name/number ("the second one", "yes") or free text, exactly as the existing "Answer cards by voice" matching does (reuse that matcher). It resolves the card and is not started as a new turn.
- Real approval cards (confirm / Buddy's own approval cards: payments, banking, passwords, codes, keys, always-ask buttons) stay on the phone, as today. They may be announced in the glasses ("needs your OK on the phone"), but are never approved by voice. Reason: anyone nearby could speak, and locked-phone approvals use the fingerprint on purpose.
- Works with the phone locked (Hi Memo works locked).

Out of scope: answering approval cards by voice; changing the global "Answer cards by voice" / read-aloud behaviour for other chats.

Code: glasses OpenClaw endpoint (BuddyGlasses log tag; features 043, 045, 046, 049, 051) and the voice-card matcher (GUIDE "Cards by voice").

## Clarifications
<!-- Nicholas's later answers, dated, appended -->
