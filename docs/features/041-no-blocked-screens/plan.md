---
type: plan
feature: 041-no-blocked-screens
created: 2026-12-16
---
# Plan: 041-no-blocked-screens

Paths without a directory are under `app/src/main/java/app/buddy/assistant/`. Nothing was built or run: there is no
Android SDK here, so CI is the first compile.

## Goal
An agent can do in Buddy's own app what Nicholas can do there. Where Buddy answers BLOCKED today, one approval card
asks for that one action, and the agent goes on after he approves. `buddy_settings` can add a computer
(`computer/<name>` with user and address) after one card and returns the public key line.

Done when:
- every screen in the brief's list cards instead of blocking; approve lets the tap through, deny does nothing and tells
  the agent (unit-tested)
- adding a computer works, removing still works, covered by `SettingsCoverageTest`
- a written audit covers every remaining hard refusal (it is in `decisions.md`)
- the system prompt, tool descriptions and GUIDE say "a card shows" instead of "off limits"
- CI is green
- after the release, Nicholas's Mac is added this way and `run_on_computer` works on it

Non-goals:
- agents answering approval or question cards, or using the bubble
- agents typing passwords, codes or payment details
- changing how cards work for other apps on Trust or in Bypass chats
- new `buddy_settings` forms for things that become reachable by tapping (adding an API service, for example)

## Design

### 1. Three answers instead of two
`Guard.offLimits` says yes or no. A new fork file, `OwnScreens.java`, gives one of three answers for a node:

| Part | When | What happens |
|---|---|---|
| `NEVER` | an accessibility overlay of Buddy's (bubble, its cards), or inside a view marked `Ui.forbid` | BLOCKED, as today |
| `ASK` | inside a view marked `Ui.protect`, or anywhere in Buddy while "Let agents tap Buddy's screens" is off | one card for this action |
| `OPEN` | not Buddy, or the rest of Buddy with the switch on | today's path, unchanged |

- The walk up the parents must reach the top before it answers `ASK`: a `forbid` further up wins over a `protect` below.
- `Ui.protect` keeps its name and its roughly 60 call sites. Only its meaning changes, so upstream's new protected
  screens become carded by themselves at the next sync. Its javadoc says that call-site comments such as "only the
  user" now mean "with the user's card".
- `Ui.forbid` is new (second extra, `app.buddy.forbidden`) and has exactly two uses: the inline approval box
  (`ChatActivity.java:425`) and the Waiting list (`WaitingActivity.java:57`). Both are approval cards.
- **Sheets inherit the mark.** `Ui.bottomSheet` copies the mark of its activity's content view onto the sheet's
  scroll view, so every sheet and confirm dialog of a marked screen is covered in one place (Restore, Sign out, the rule
  editor's app picker). `protect` and `forbid` share one delegate class, so the mark can be read back from a view.
- Marks that are missing today: the root of `SignInActivity`, and the folder sheet behind Chat options
  (`ChatActivity.java:2894`) with its two confirm dialogs (2903, 2929) and the new-folder sheet (2993).
- **Finding things by text.** `visibleTexts`, `findText`, `findAll` and `byId` in `Tools.java` skip every Buddy window, so
  a `do_steps` tap on "Add a computer", a routine step or `wait_for` never sees Buddy's screens. They share one check
  instead: overlay windows are skipped, and so is anything inside a `forbid` mark. The chat's message list and its working
  line are skipped too (`Ui.unsearched`, a third extra with those two uses). They repeat the agent's own words, so
  `wait_for "Sent"` would be true at once. A tap found by text then goes through Design 2 as a coordinate tap.
- The Team setup sheet stays `protect`, so it is carded. Starting a team through a carded tap still needs Nicholas's yes.
- `Guard.offLimits` is deleted. If upstream changes it, the sync conflicts and someone looks.

Rejected: relaxing `offLimits` itself (opens the approval card); renaming `protect` everywhere (about 60 conflicts per
sync); a list of screens by activity name (misses sheets and new screens).

### 2. The card is its own path
Going through the normal tap checks would skip the card in several cases (research, Constraint 1). So `Tools.guard`
decides on `OwnScreens` first, right after the "a card is waiting" check, and an `ASK` action never reaches them. Not
consulted: the app's Trust mode, the never-ask list, run rules, the smart reviewer, an earlier `confirm`, Bypass.

- `Tools.askOwn(what, summary)` sets `CARD_SHOWN` and calls `WebDevices.askOnPhone(svc, summary, false)`: no
  self-approval, no Bypass, and answered on the phone only. A tap can't tell what it changes, and it could be the one that
  adds a computer or lets a device in, which GUIDE line 112 reserves for the phone. A paired browser says a card waits there.
- `OwnScreens.ask(asker, outsideRun, what, summary)` turns the answer into the result and is what the tests drive
  (`SettingsTool.Asker` is reused):
  - approved by the user: `null`, go ahead
  - changes: "Not tapped: the user wants changes first. ..."
  - anything else (denied, timed out, not now, self-approved): "DENIED: the user did not approve “...” in Buddy. Don't
    retry it; ask what they want."
  - notification-rule run: refused before any card, as `buddy_settings` is
- `ask` first drops the caller's pending `confirm` approval (`Guard.takeApproval(true)`), so it can't be spent on another
  tap later, whatever the user answers here.
- Every refusal starts with a word in `Tools.NOT_DONE`. `Tools.step` has its own list, which misses "Not typed"; it will
  stop on `NOT_DONE` as well. The stop rule moves to a pure `Tools.stops(...)` so it can be tested.

**The card is about the control that gets pressed,** not the element the agent named. The centre of a list can lie on its
Save button. `OwnScreens.control(hit)` is the node under the finger, or the nearest one around it that is clickable or
long-clickable. Its label and note go on the card, and Design 3 checks that same control. The verdict is the stricter of
the named element's and the hit node's. For an off-screen element the control is the one `performAction` will press.

What each tool does on an `ASK` part:

| Tool | Behaviour |
|---|---|
| `tap` | card "Tap “Add a computer” in Buddy" (existing string `tools_card_tap_in`) |
| `long_press` | card "Press and hold “Groceries” in Buddy", because on a chat row that opens its menu |
| `type_text` | password check first (refused, no card), then a card "Type in Buddy" with the text. With `submit`, the card says "Press Enter to send in Buddy" with the text, and the later Enter check doesn't ask again |
| `scroll` | no card and no touch: `ACTION_SCROLL_UP/DOWN/LEFT/RIGHT` on the nearest scrollable part that has no `getRangeInfo()` (so never a slider). Nothing scrollable: it says so |
| `swipe`, any length | card "Swipe in Buddy", then the re-check in Design 3 |
| `open_app` Buddy, `open_url` into Buddy, switch off | card "Open Buddy" (existing `tools_card_open_url`) |

A raw stroke can press what it starts on: a sideways swipe inside a switch row still clicks it. So every swipe asks, and
only a real scroll action is free. A stroke that touches a `NEVER` part stays blocked.

**A saved key going to a new address.** Check and Save in the service editor, and Save in the MCP editor, send the saved
key to whatever address is in the field. `Ui.cardNote(view, text)` puts a line on such a button (an extra on its
accessibility node, worked out when it is read). It is there only when the key field is empty, a key is saved and the
address differs from the saved one: "This sends the saved key to https://new.example/v1". `askOwn` refreshes the control
before asking and adds the line to the card. The re-check compares it, so a changed address stops the tap.

New strings are `tools_card_hold_in`, `tools_card_type_in`, `tools_card_swipe_in` and `tools_card_saved_key`, English only
with a translator comment, as the fork's other strings are.

### 3. After the card: is it still the same screen?
`tap()` already re-checks after a card. For an `ASK` target one rule, `OwnScreens.still(...)`, replaces that check: the
control refreshes, has the same label and the same card note, and isn't `NEVER`. If not: "Not tapped: the screen changed".
- **Element tap:** the tap follows the element if it moved, as today. The control at its new centre must be the one the
  card named.
- **Coordinate tap and swipe:** the control found before the card must still be the one under the finger (a swipe: under
  its start and its end). Comparing labels alone would accept another row's "Pause".
- **Off-screen path** (`performAction`): the same rule. `CARD_SHOWN` is reset at the top of `tap()`.
- **Typing:** the field must pass the rule, else "Not typed: the screen changed".
- `Tools.java:2566` (an off-limits node means "no verdict, tap anyway") goes, for every app: a `NEVER` node at the final
  point answers "the screen changed".

**Buddy redraws its own lists when a card shows and when it is answered** (`hub.changed()`), which would fail this check
every time. Three fixes:
- `SchedulesActivity.onChatsChanged` redraws only if what it shows changed: a pure key of each chat's id, name, agent,
  running state, schedule and reminders, in order. A real change still redraws, so the old row's tap is refused.
- `ChatActivity` rebuilds three rows on every refresh: scheduled messages (`renderLater`), an interrupted chat
  (`renderInterrupted`) and waiting for a limit (`renderAutoWait`). Each gets a key of what it shows, as `renderApproval`
  in the same file already has (for scheduled messages: id, time shown and text). The rest of the chat, the approval card
  included, stays live.
- `MainActivity.onChatsChanged` skips the redraw while `OwnScreens.asking()`. Its rows do change when a card waits, so a
  key won't do. A row opens its own chat by id, so a row that is a moment old still does what the card said. `asking()` runs
  from before the card until the tap, typing or swipe has ended (a `finally`), then `hub.changed()` redraws it.

### 4. The card must be visible over Buddy
On the Chats list, Buddy doesn't open the bubble for a chat's card; it only lists the chat as waiting
(`Bubble.showCard`, `Bubble.java:3019`). Nicholas would have to open the chat to answer, the screen would change, and
the approved tap would be refused. So `showCard` opens the panel there while `OwnScreens.asking()`. In the chat's own
screen the inline card stays as it is: `hub.onScreen` is already false when a sheet covers it.

The brief says the app "snapped back to the chat". I found nothing in the refusal code that navigates. The likely cause
is `open_app`: Buddy's icon reopens the last chat (#133, `Prefs.setLeftChat`). This is unconfirmed and is on the device
list below.

### 5. `buddy_settings computer/<name>`
- **Value:** `user@address` or `user@address:port`; an IPv6 address with a port as `user@[address]:port`. Port 22 is the
  default. This matches how Buddy shows a computer (`Computer.where()`). Parsing is a pure `Computers.parse`, using
  `validHost`, `validUser` and a port range check. Names are 1-40 characters without control characters, as on the web page.
- **Card:** now "(none)", new "add n@mac.tail.ts.net; agents can then run commands there, each on its own card". For an
  existing name: old address → new address. Removing: address → "(deleted)".
- **Snapshot:** id plus address, so a computer added or replaced while the card is open makes the write stale. The id is
  never shown. A replacement gets a new id and keeps the existing name's spelling.
- **Key:** made in `prepare()`, after approval and off the main thread. It can take up to 60 s the first time. If it
  fails, nothing is saved.
- **One source for the key line.** A private key in OpenSSH's format carries its public half in plain text.
  `Computers.publicLine(privateKey)`, pure Java, reads the `ssh-ed25519 … buddy-phone` line from it (checked here against
  `ssh-keygen`: the same line). So the saved public line and the `===PUB===` part of the script go, and no bad cached line
  can exist.
  - A key file is there: the line comes from it. **It is never overwritten**, because every computer uses that one key. If
    it can't be read, the answer is the fixed error text and nothing is written.
  - No key file: make one, take BEGIN to END from the output, and save it only if `publicLine` can read it. It is written
    to a temporary file and renamed, so a stop halfway leaves no broken key.
  - Every failure gives one fixed text without raw output. Settings → Other devices and the paired page use the same code.
- **Answer:** the public key line, where it goes (`~/.ssh/authorized_keys`), that a Mac needs Remote Login on and Windows
  needs OpenSSH Server, and to try `run_on_computer` next. Reading `computer/<name>` later shows the line again.
- **No SSH test before saving.** It can't pass until the key is on the computer.
- **Who answers:** adding or replacing goes through `WebDevices.askOnPhone`: on the phone only, also in Bypass. Removing
  keeps today's rule. A pure `SettingsTool.phoneOnly(name, value)` decides; `computer/` is not added to `keepsCard`.
- Without Buddy's Linux installed, it says so before any card.

Rejected: JSON (more to get wrong for three fields); running `Computers.check` first, as the app does (always fails here).

### 6. Other refusals that become cards
- `phone_commands_ask` and `chat/<id>/shell_ask` become on/off settings. The card for "off" says phone commands then run
  without a card. Both join `keepsCard`. The unused `readOnly` helper goes.
- `phone_shell`: `SHELL_NO` splits in two.
  - Touch commands (`input`, `sendevent`, `monkey`, `uiautomator`) stay refused. They could press Approve on a later card.
  - Commands that name Buddy's package or the accessibility settings become `SHELL_OWN`. They always card, whatever the
    chat's ask setting, an earlier `confirm` or Bypass say. A pending `confirm` approval is dropped first.
- Everything else is kept, with the reason, in the audit table in `decisions.md`.

### 7. Texts
Each says what is true now: Buddy's screens can be used when the user asks, a card shows for the parts that need one,
the bubble and cards are never touched, and `buddy_settings` is usually the shorter way.

- **Prompt:** `linux/system-prompt.md` (the "Never tap or type in Buddy's own bubble, cards or screens" sentence and the
  notification-rule line) and the switch-on paragraph in `Helper.writePermissions`. Its line 25 gets an exception for
  `buddy_settings` only, which asks by itself. For taps the paragraph depends on the switch (a pure
  `Helper.ownScreens(boolean on)`). Off: every tap in Buddy shows its own card, so no `confirm` first. On: the listed parts
  show their own card, so no `confirm` there; the Chats list, a chat and the main Settings screen don't, so before a change
  there `confirm` as usual, or use `buddy_settings`.
- **Tool descriptions:** `buddy_settings` (computers), `run_on_computer`, the "no computer" answer, `phone_shell`
  (`Tools.java:400-407`: commands that name Buddy always ask), and `shell_ask (read-only)` in the settings list
  (`SettingsTool.java:2333`).
- **Refusal messages:** "only the user signs in/pairs/turns it on" in `SettingsTool` and `phone_shell` become what is
  missing and which setting or screen fixes it.
- **Switch text:** a new English string `own_agents_tap_info`, used in `SetupActivity.java:1576`. Upstream's
  `setup_agents_tap_info` stays in its 19 files, unused, so syncs don't conflict and no language shows the old claim.
- **GUIDE:** lines 55, 99, 112 (own-screen cards are answered on the phone), 114, 162 ("or Buddy itself are refused"),
  269 and 278, including why cards are the one exception.
- **Agent docs:** the Bypass sentence in the root `AGENTS.md`, and a computers line in `linux/AGENTS.md`.

## Steps
One commit each.

1. **Marks and verdict.** `Ui.java`: `forbid`, `unsearched`, shared delegate, `cardNote`, inherited mark in `bottomSheet`, javadoc of
   `protect`. `ChatActivity.java:425` and `WaitingActivity.java:57` use `forbid`. The missing marks in `SignInActivity` and
   `ChatActivity`. New `OwnScreens.java` with `Part`, the pure rule, the node walk, `control`, `ask`, `asking` and `still`. New
   `OwnScreensTest`.
2. **Taps, strokes, opening.** `Tools.java`: `guard`, `askOwn`, `guardStroke`, scroll by action, `open_app`, `openUrl`,
   the re-checks, and the four lookups by text or id; `ownScreen` shrinks to the `NEVER` text. Delete `Guard.offLimits`. `Bubble.showCard` condition. The redraw
   fixes in `SchedulesActivity`, `ChatActivity` and `MainActivity`. Strings `tools_card_hold_in`, `tools_card_swipe_in`.
3. **Typing and batches.** `Tools.typeText`: order, card, re-check, no second card on `submit`. `Tools.stops`. String
   `tools_card_type_in`.
4. **Saved key and new address.** `cardNote` on the three buttons in `ServiceEditor` and `McpServersActivity`. String
   `tools_card_saved_key`.
5. **Add a computer.** `Computers.java`: `parse`, `publicLine`, `publicKey`. `SettingsTool.java`: `computer()` with an injectable Linux
   check and key source for tests, listing, description, `phoneOnly`. `SettingsCoverageTest`, `SettingsReplacedEntryTest`,
   `ChatApprovalsSettingTest`.
6. **Phone-command settings and the shell split.** `SettingsTool.java`, `Tools.java`; `ApprovalGateTest`,
   `SettingsCoverageTest`.
7. **Texts.** The files in Design 7. Finish with a grep for "only the user", "stays the user's" and "own screens" in
   agent-facing text, and correct the audit table if the code ended up different.

## Test plan

| Done when | Proof |
|---|---|
| Listed screens card; approve and deny | `OwnScreensTest`, below |
| Add and remove a computer | `SettingsCoverageTest`, `SettingsReplacedEntryTest`, below |
| Audit | the table in `decisions.md`, checked by the code reviewer against a grep for refusals |
| Texts | step 7's grep, plus a test that the prompt, `Helper.java`, the tool descriptions and GUIDE no longer contain the old sentences (including "or Buddy itself are refused" and "shell_ask (read-only)") |
| CI green | `gh pr checks --watch` |
| His Mac | post-release check, below |

**`OwnScreensTest`** (JVM; Android node classes can't be built there, so the rule is pure):
- every combination of Buddy or not, forbidden, protected, and switch on or off
- `ask`: approved, denied, changes, timed out, not now, self-approved, rule run (no card shown at all). After each answer
  no `confirm` approval is left for that caller
- `still`: same control; gone; another label; another row with the same label; changed card note; now `NEVER`; the named
  element unchanged but another control under its centre
- the rule for `control`, on a list of (clickable, long-clickable) flags from the hit node up: Save inside a scroll
  container gives Save, for a long press too; nothing clickable gives the hit node
- tap and long press give different card texts
- `Helper.ownScreens`: on keeps `confirm` for the main Settings screen and names the parts that ask by themselves; off
  says every tap asks
- Scheduled key: the same after a card and its step notes; different when a schedule is paused, edited, removed or
  reordered, or a reminder goes
- scheduled-message key in a chat: the same for the same reminders; different when one is removed or its text or time
  changes
- card note: there for an empty key field, a saved key and a new address; not for the same address, a typed key or no
  saved key; never contains the key
- `Tools.stops`: every `NOT_DONE` word stops a batch, "Not typed" included; "Typed 5 characters." doesn't
- source scan, as `BypassTest` already does, naming each site: the root of every listed screen, `SignInActivity`'s
  included; both service sheets; the Add a computer sheet; the Linux chip and its sheet; the Chat options button, sheet,
  schedule sheet and folder sheets; the inheritance in `bottomSheet`. `forbid` is used in exactly the two places, only
  `ChatActivity` can answer a card from a screen (`answerFromApp`, `pickFromApp`), `askOwn` uses `askOnPhone`, `swipe`
  has no path around the card, the four lookups have no filter on Buddy's package left and use the shared check, and
  `unsearched` is on the message list and the working line only

**Computers:**
- parsing: host, port, IPv6, bad user, leading `-`, port 0 and 65536
- `publicLine`: a key built in the test (no real key in the repo) gives its line; cut off, another key type, an encrypted
  key and plain text give nothing
- making a key: output ending in the real `\n[exit 0]` works; no key in it, an error text or a timeout before the END line
  saves no key and no computer, and the answer has none of the output
- a key file that is there already: its line comes back and no key is made; an unreadable one gives the error. Its bytes
  are the same after both
- add after one card saves the computer and returns the key line
- deny saves nothing and never makes a key
- adding and replacing are phone-only; removing isn't, and still follows Bypass as today
- no Linux: refused before the card
- same value again: "Already"
- replaced while the card is open: not written; remove still works

**Settings and shell:** both ask settings change after a card and keep it in Bypass. `SHELL_NO` still matches touch
commands, `SHELL_OWN` matches the Buddy ones, and plain commands match neither.

**Pending on the device** (needs the released app and Nicholas; list in `verify.md`, `VERDICT: PARTIAL` until done):
1. Add his Mac (N-MBP) with `buddy_settings`, put the key line on it, and run a command with `run_on_computer`.
2. Settings → Other devices → Add a computer by taps: a card each time, approve works, and the app stays on that screen.
3. A tap in Chat options of the agent's own chat: the card is visible over the sheet, and the sheet is still open after.
4. With the switch off, a tap on a chat in the Chats list: the panel opens with the card, and after Approve the chat opens.
5. While a card waits, an agent's tap on Approve is still refused.
6. Scheduled with two chats that each have a schedule: an approved Pause on the second one pauses that one only; denying
   changes nothing.
7. `scroll` on a carded screen moves the list without a card.
8. `do_steps` with a tap on the text "Add a computer": a card, approve opens the sheet, deny stops the batch. The same tap
   replayed from a routine, and `wait_for` with that text, find it too.
9. With the switch off, Cancel on a scheduled message in a chat: after Approve that one is gone.

If a screen moves while the card is open, the tap isn't made and the agent is told to read the screen again, so a
failure here is safe.

## Risks
- **More cards.** Filling in a form by taps is one card per tap and per field. That is what the brief asks for. The
  prompt points agents to `buddy_settings` first.
- **Phone only.** A card for Buddy's own screens can't be answered from a paired browser. `buddy_settings` cards still can,
  except adding a computer.
- **The Chats list stands still** while such a card waits, at most 5 minutes. It redraws right after.
- **An unreadable key file** can't be repaired from the app. That takes a damaged file, and a
  clear error is better than a new key that locks Buddy out of every computer.
- **The address menu** in the service editor is a system popup without a mark. It only fills in the form; Save asks.
- **A vague card.** "Tap “this” in Buddy" for a button without a label. Nicholas sees the screen behind it, except for a
  chat in background mode.
- **Menus that close on an outside touch** could close when he answers. Then the tap is refused, not misplaced.
- **System UI.** A waiting card's notification has Approve and Deny buttons outside Buddy's windows. All taps are refused
  while a card waits, which covers it. Not changed here.
- **Upstream syncs** will conflict in `Tools.guard`, `Guard` and `Helper`. Upstream keeps these parts blocked on purpose
  (issue #33). A new upstream screen that answers approvals needs `forbid`; the source-scan test catches the known calls.

## Open questions
None blocking.
