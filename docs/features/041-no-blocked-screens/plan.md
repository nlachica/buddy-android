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
- The Team setup sheet stays `protect`, so it is carded. Starting a team through a carded tap still needs Nicholas's yes.
- `Guard.offLimits` is deleted. If upstream changes it, the sync conflicts and someone looks.

Rejected: relaxing `offLimits` itself (opens the approval card); renaming `protect` everywhere (about 60 conflicts per
sync); a list of screens by activity name (misses sheets and new screens).

### 2. The card is its own path
Going through the normal tap checks would skip the card in several cases (research, Constraint 1). So `Tools.guard`
decides on `OwnScreens` first, right after the "a card is waiting" check, and an `ASK` action never reaches them. Not
consulted: the app's Trust mode, the never-ask list, run rules, the smart reviewer, an earlier `confirm`, Bypass.

- `Tools.askOwn(what, summary)` sets `CARD_SHOWN` and calls the existing `Tools.ask(summary, false, what, false)`: no
  self-approval, no Bypass, money words still phone-only.
- `OwnScreens.ask(asker, outsideRun, what, summary)` turns the answer into the result and is what the tests drive
  (`SettingsTool.Asker` is reused):
  - approved by the user: `null`, go ahead
  - changes: "Not tapped: the user wants changes first. ..."
  - anything else (denied, timed out, not now, self-approved): "DENIED: the user did not approve “...” in Buddy. Don't
    retry it; ask what they want."
  - notification-rule run: refused before any card, as `buddy_settings` is
- Every refusal starts with a word in `Tools.NOT_DONE`, so `do_steps` and routines stop there.

What each tool does on an `ASK` part:

| Tool | Behaviour |
|---|---|
| `tap`, `long_press`, a swipe too short to scroll | card "Tap “Add a computer” in Buddy" (existing string `tools_card_tap_in`) |
| `type_text` | password check first (refused, no card), then a card "Type in Buddy" with the text. With `submit`, the card says "Press Enter to send in Buddy" with the text, and the later Enter check doesn't ask again |
| `scroll`, longer `swipe` | goes ahead without a card, unless it starts on a slider: then a card "Swipe in Buddy" |
| `open_app` Buddy, `open_url` into Buddy, switch off | card "Open Buddy" (existing `tools_card_open_url`) |

A slider is a start node with `getRangeInfo() != null`. The only draggable setting in the app is the `SeekBar` at
`EngineUi.java:492`. A stroke that touches a `NEVER` part stays blocked.

New strings are `tools_card_type_in` and `tools_card_swipe_in`, English only with a translator comment, as the fork's
other strings are.

### 3. After the card: is it still the same screen?
`tap()` already re-checks after a card. Three changes there:
- `Tools.java:2566` (an off-limits node means "no verdict, tap anyway") goes. It would switch the check off on exactly
  these screens. Instead, a `NEVER` node at the final point answers "the screen changed", for element and coordinate taps.
- The off-screen path (`performAction`) gets the same check: `CARD_SHOWN` is reset at the top of `tap()`, and after a
  card the node must refresh and keep its label.
- `typeText` refreshes its field after the card. If the field is gone or is now `NEVER`: "Not typed: the screen changed".

### 4. The card must be visible over Buddy
On the Chats list, Buddy doesn't open the bubble for a chat's card; it only lists the chat as waiting
(`Bubble.showCard`, `Bubble.java:3019`). Nicholas would have to open the chat to answer, the screen would change, and
the approved tap would be refused. So while `askOwn` waits, `OwnScreens.asking()` is true and `showCard` opens the panel
there. In the chat's own screen the inline card stays as it is: `hub.onScreen` is already false when a sheet covers it.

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
- **Answer:** the public key line, where it goes (`~/.ssh/authorized_keys`), that a Mac needs Remote Login on and Windows
  needs OpenSSH Server, and to try `run_on_computer` next. Reading `computer/<name>` later shows the line again.
- **No SSH test before saving.** It can't pass until the key is on the computer.
- **Private key:** `Computers.publicKey` puts raw command output in its error. If that output contains `PRIVATE KEY`, the
  error becomes a fixed text.
- **Bypass:** `computer/` joins `keepsCard`, because it gives agents a new machine.
- Without Buddy's Linux installed, it says so before any card.

Rejected: JSON (more to get wrong for three fields); running `Computers.check` first, as the app does (always fails here).

### 6. Other refusals that become cards
- `phone_commands_ask` and `chat/<id>/shell_ask` become on/off settings. The card for "off" says phone commands then run
  without a card. Both join `keepsCard`. The unused `readOnly` helper goes.
- `phone_shell`: `SHELL_NO` splits in two.
  - Touch commands (`input`, `sendevent`, `monkey`, `uiautomator`) stay refused. They could press Approve on a later card.
  - Commands that name Buddy's package or the accessibility settings become `SHELL_OWN`. They always card, whatever the
    chat's ask setting, an earlier `confirm` or Bypass say.
- Everything else is kept, with the reason, in the audit table in `decisions.md`.

### 7. Texts
Each says what is true now: Buddy's screens can be used when the user asks, a card shows for the parts that need one,
the bubble and cards are never touched, and `buddy_settings` is usually the shorter way.

- **Prompt:** `linux/system-prompt.md` (the "Never tap or type in Buddy's own bubble, cards or screens" sentence and the
  notification-rule line) and the switch-on paragraph in `Helper.writePermissions`.
- **Tool descriptions:** `buddy_settings` (computers), `run_on_computer`, and the "no computer" answer.
- **Refusal messages:** "only the user signs in/pairs/turns it on" in `SettingsTool` and `phone_shell` become what is
  missing and which setting or screen fixes it.
- **Switch text:** a new English string `own_agents_tap_info`, used in `SetupActivity.java:1576`. Upstream's
  `setup_agents_tap_info` stays in its 19 files, unused, so syncs don't conflict and no language shows the old claim.
- **GUIDE:** lines 55, 99, 114, 269 and 278, including why cards are the one exception.
- **Agent docs:** the Bypass sentence in the root `AGENTS.md`, and a computers line in `linux/AGENTS.md`.

## Steps
One commit each.

1. **Marks and verdict.** `Ui.java`: `forbid`, javadoc of `protect`. `ChatActivity.java:425` and `WaitingActivity.java:57`
   use `forbid`. New `OwnScreens.java` with `Part`, the pure rule, the node walk, the stroke rule, `ask` and `asking`. New
   `OwnScreensTest`.
2. **Taps, strokes, opening.** `Tools.java`: `guard`, `askOwn`, `guardStroke`, `open_app`, `openUrl`, the re-checks in
   `tap()`; `ownScreen` shrinks to the `NEVER` text. Delete `Guard.offLimits`. `Bubble.showCard` condition. String
   `tools_card_swipe_in`.
3. **Typing.** `Tools.typeText`: order, card, refresh, no second card on `submit`. String `tools_card_type_in`.
4. **Add a computer.** `Computers.java`: `parse`, saved public key, safe error. `SettingsTool.java`: `computer()` with an
   injectable Linux check and key source for tests, listing, description, `keepsCard`. `SettingsCoverageTest`,
   `SettingsReplacedEntryTest`, `ChatApprovalsSettingTest`.
5. **Phone-command settings and the shell split.** `SettingsTool.java`, `Tools.java`; `ApprovalGateTest`,
   `SettingsCoverageTest`.
6. **Texts.** The files in Design 7. Finish with a grep for "only the user", "stays the user's" and "own screens" in
   agent-facing text, and correct the audit table if the code ended up different.

## Test plan

| Done when | Proof |
|---|---|
| Listed screens card; approve and deny | `OwnScreensTest`, below |
| Add and remove a computer | `SettingsCoverageTest`, `SettingsReplacedEntryTest`, below |
| Audit | the table in `decisions.md`, checked by the code reviewer against a grep for refusals |
| Texts | step 6's grep, plus a test that `system-prompt.md` and `Helper.java` no longer contain the old sentences |
| CI green | `gh pr checks --watch` |
| His Mac | post-release check, below |

**`OwnScreensTest`** (JVM; Android node classes can't be built there, so the rule is pure):
- every combination of Buddy or not, forbidden, protected, and switch on or off
- strokes: free, slider, forbidden
- `ask`: approved, denied, changes, timed out, not now, self-approved, rule run (no card shown at all)
- every refusal counts as not done
- source scan, as `BypassTest` already does: each screen in the brief's list has its `protect` call, `forbid` is used in
  exactly the two places, and only `ChatActivity` can answer a card from a screen (`answerFromApp`, `pickFromApp`)

**Computers:**
- parsing: host, port, IPv6, bad user, leading `-`, port 0 and 65536
- add after one card saves the computer and returns the key line
- deny saves nothing and never makes a key; a key failure saves nothing and never shows `PRIVATE KEY`
- no Linux: refused before the card
- same value again: "Already"
- replaced while the card is open: not written; remove still works

**Settings and shell:** both ask settings change after a card and keep it in Bypass. `SHELL_NO` still matches touch
commands, `SHELL_OWN` matches the Buddy ones, and plain commands match neither.

**Pending on the device** (needs the released app and Nicholas; list in `verify.md`, `VERDICT: PARTIAL` until done):
1. Add his Mac (N-MBP) with `buddy_settings`, put the key line on it, and run a command with `run_on_computer`.
2. Settings → Other devices → Add a computer by taps: a card each time, approve works, and the app stays on that screen.
3. A tap in Chat options of the agent's own chat: the card is visible over the sheet, and the sheet is still open after.
4. With the switch off, a tap on the Chats list: the panel opens with the card there.
5. While a card waits, an agent's tap on Approve is still refused.

If a screen moves while the card is open, the tap isn't made and the agent is told to read the screen again, so a
failure here is safe.

## Risks
- **More cards.** Filling in a form by taps is one card per tap and per field. That is what the brief asks for. The
  prompt points agents to `buddy_settings` first.
- **A vague card.** "Tap “this” in Buddy" for a button without a label. Nicholas sees the screen behind it, except for a
  chat in background mode.
- **Menus that close on an outside touch** could close when he answers. Then the tap is refused, not misplaced.
- **System UI.** A waiting card's notification has Approve and Deny buttons outside Buddy's windows. All taps are refused
  while a card waits, which covers it. Not changed here.
- **Upstream syncs** will conflict in `Tools.guard`, `Guard` and `Helper`. Upstream keeps these parts blocked on purpose
  (issue #33). A new upstream screen that answers approvals needs `forbid`; the source-scan test catches the known calls.

## Open questions
None blocking.

## Questions for Nicholas
1. Should scrolling on these Buddy screens ask every time?
   - **No, only sliders ask (recommended):** scrolling changes nothing, agents can already read these screens, and a card
     per scroll would bury the ones that matter.
   - Yes, every scroll and swipe shows a card.
