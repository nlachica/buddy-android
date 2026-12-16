# Research: 041-no-blocked-screens
<!-- Researcher writes here. Sources on every claim. -->

## 2026-12-16 - Researcher (claude-sonnet-5-5)

Paths without a directory are under `app/src/main/java/app/buddy/assistant/`.

## Summary
- One predicate makes the screen block: `Guard.offLimits` (`Guard.java:660-670`): Buddy node, and (switch off, or an
  ancestor marked `Ui.PROTECTED`, or an overlay window). Three callers answer BLOCKED through `ownScreen()`
  (`Tools.java:2789`): tap/long-press `guard()` (`:2667`), `typeText` (`:2846`), scroll/swipe `guardStroke` (`:3027-3030`).
- `Ui.protect()` (`Ui.java:567`) marks BOTH things to be carded and things that must stay untouchable (approval cards).
  The two need separating: relaxing `offLimits` wholesale would open the inline approval card (`ChatActivity.java:425`),
  the Waiting list (`WaitingActivity.java:57`, frame-level only) and the Team setup card (`TeamUi.java:61`).
- The normal card path would silently SKIP the card in several cases (see Constraints 1). A protected-screen card
  must be its own path: not trust mode, allow list, run rule, smart reviewer, earlier `confirm` approval or Bypass.
- "Protected" is far more than the brief's list (Files, Storage, Tools, Other devices, Routines, App permissions,
  developer switches, key sheets, Update button, etc.; see Repo map).
- `buddy_settings computer/<name>` today can only remove (`SettingsTool.java:685-693`). Reusable add code:
  `WebDevices.addComputer` (`WebDevices.java:183-208`), `Computers.publicKey/add/validHost/validUser`.
- Both existing add flows run `Computers.check` (SSH login) BEFORE saving. The brief returns the key line after adding,
  before it is on the computer, so the tool must save without that check.
- With "Let agents tap Buddy's screens" OFF, all of Buddy is blocked, including `open_app`/`open_url`
  (`Tools.java:2790, 3213-3214, 3569-3571`). The brief only discusses the switch ON (open question 1).
- `phone_shell`'s `SHELL_NO` block (`Tools.java:877-879, 912`) cannot be carded without breaking the card non-goal
  (Constraint 3).
- Pre-existing gap: Buddy's locked-phone approval notification has Approve/Deny buttons (`Triggers.java:1040-1046`)
  in System UI, which `offLimits` does not cover.
- No Android SDK found at `~/android-sdk` here, so tests and the build are CI's (local Gradle unverified). Tests are
  JVM-only with `android.*` stubbed (`app/build.gradle.kts` `isReturnDefaultValues`), so "unit-tested" needs the card
  decision in a pure function.

## Repo map

### Tap guard
- `Guard.offLimits` `Guard.java:660`; `Guard.nodeAt` skips accessibility overlays (bubble, its card) `Guard.java:618-647`.
- `Tools.guard` `Tools.java:2663-2704`: "card is waiting" `:2664`, offLimits `:2667`, `firstUse` `:2673`, trust return
  `:2675`, user allow list `:2679`, smart reviewer `:2701-2703`.
- `Tools.guardAction` `:2765-2783` (card, then APPROVED/CHANGES/BLOCKED); `Tools.ask` `:2751`; after a card the tap
  is re-checked for a changed screen `:2551-2569`.
- `typeText` `:2840`: offLimits `:2846`, password refusal `:2849` (agent rule, kept by the brief).
- `guardStroke` `:3023-3031` (scroll, and swipes longer than the touch slop; a short swipe goes through `guard`).
- Switch: `Prefs.agentsTapBuddy` (`Prefs.java:279`), `buddy_settings agents_tap_buddy` (`SettingsTool.java:162`).

### `protect()` sites (from `grep protect(`)
- Whole screens: AppPermissions `:73`, Connection `:56`, AddConnection `:100`, GitHub `:48`, Backup `:47`,
  Background `:81`, McpServers `:57`, Rules `:86`, Schedules `:49`, Skills `:51`, Routines `:73`, Files `:271`,
  Storage `:111`, Tools `:59`, OtherDevices `:46`, OnPhone `:52`, Check `:87`, Search `:73`, Steps `:48`,
  Waiting `:57` (all `*Activity.java`).
- Sheets: `ServiceEditor.java:165,291`, `SignInActivity.java:394,645,692`, plus sheets in Files, Storage, McpServers,
  Skills, Routines, OtherDevices (`:203`, Add a computer), `OpenCodeGo.java:150`, `CommandSheet.java:79`, `Ui.java:1936`.
- Parts of screens: ChatActivity agent chip, Linux chip, background chip, options, approvals line `:199-261`, inline
  approval card `:425`, sheets `:1751, 2191, 2387, 2524, 2611, 3041, 3431, 5014`; `MainActivity.java:658`;
  `SetupActivity.java:593, 1006, 1022, 1553-1576`; `EngineUi.java:492, 706, 725`; `TeamUi.java:61`; `Updates.java:338`.

### Cards
- `BuddyService.askConfirm(summary, canAuto, bypass)` `BuddyService.java:1246`: `bypass=false` keeps the card in
  Bypass chats; a look-only helper is DENIED; a rule run on a locked phone gets NOT_NOW; 5 min timeout.
- The card is the bubble overlay (`Bubble.askConfirm` `Bubble.java:2814`), mirrored inline in the chat
  (`ChatActivity.java:3999-4064`, inside the protected `approval` box).
- While any card waits, taps, strokes and browser clicks answer "BLOCKED: a card is waiting" (`Tools.java:2665, 3025`,
  `BrowserTools.java:236`). Keep: this is what stops an agent approving its own card.

### buddy_settings
- Entry `SettingsTool.call` `SettingsTool.java:1958` area; `change()` (check, snapshot, card, write if unchanged)
  `:1882-1913`; `find()` `:2016`; `computer/` `:2038` and `:685`; listing `:2350`; `keepsCard` `:1998`
  (020: which changes card even in Bypass).
- `Computers.java`: store `:57-91`, `publicKey` `:108-129` (may `apk add` ssh in Buddy's Linux; 60 s, so do it off the
  main thread, e.g. in `Setting.prepare`), `add` replaces a same-name entry `:80-85`, `validHost`/`validUser`
  `:196-202`. App flow: `OtherDevicesActivity.java:152-246` (needs `Linux.installed`, port default 22).
- `run_on_computer` cards every command with no Bypass skip (`Tools.java:1954`); refused in rule runs (`:1945`).
- `Setting.set` returns a note appended to "Changed X: old → new" (`SettingsTool.java:1905`): the place for the key line.

### Text that calls these screens off limits
- `Helper.java:150-161` (permissions.md put in the agent's prompt).
- `Tools.java:2790-2794` (`ownScreen`), `:3214`, `:3571`.
- `SettingsTool.java:1938-1951` (tool description: "not by tapping Buddy's screens"; computers listed remove-only
  `:2350`).
- `docs/GUIDE.md:269` (the "agent can never tap or type" paragraph; `linux/GUIDE.md` is a symlink to it), `:114`
  (computers).
- `res/values*/strings.xml` `setup_agents_tap_info` (19 files; English `values/strings.xml:1712`).

### Build and tests
- CI `.github/workflows/build.yml`: `bash linux/test/run.sh`, `bash tools/upstream-sync-test.sh`, then
  `./gradlew testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:...` plus F-Droid checks.
- Tests in `app/src/test/java/app/buddy/assistant/`: `SettingsCoverageTest` (drives `SettingsTool.change` with a fake
  `Asker`), `SettingsReplacedEntryTest.java:58-62` (computer removal, `FakePrefs`), `ApprovalGateTest`, `BypassTest`.
  No existing test references `offLimits` or `Ui.PROTECTED`.
- Fork convention: keep fork logic in its own file so upstream's `Guard` stays as is (`Bypass.java:8-10`).

## Audit: hard refusals in agent-facing tools
"Recommend" is the Researcher's suggestion; the Planner/decisions.md records the final outcome.

| Refusal | Source | Recommend |
|---|---|---|
| Tap/type/scroll/swipe on protected Buddy parts | `Tools.java:2667, 2846, 3030` | Card (brief) |
| Same on approval/question cards, bubble, Waiting list, Team setup card | same, plus overlay rule `Guard.java:666` | Keep (non-goal) |
| Any Buddy screen, `open_app`, `open_url` with the switch off | `Tools.java:2790, 3214, 3571` | Open question 1 |
| Password field: `type_text`, `browser_type` | `Tools.java:2849`, `BrowserTools.java:333` | Keep (non-goal, agent rule) |
| `phone_shell` touch/Buddy commands | `Tools.java:877, 912` | Keep (Constraint 3) |
| `phone_commands_ask`, `chat/<id>/shell_ask` read-only | `SettingsTool.java:176, 823, 2138` | Card (brief; keep card in Bypass) |
| `app/`-allow for money, Settings, store, installer apps (`chat/<id>/allowed/<pkg>` on) | `SettingsTool.java:2186-2191`, `Guard.java:558` | Planner: the app's picker does not offer it either, so arguably not "something Nicholas can do" |
| Approvals of a notification rule's chat | `SettingsTool.java:2150` | Keep: the screen hides it too |
| No `computer/` add | `SettingsTool.java:685` | Card (brief) |
| No add/remove of API-key services, service addresses; MCP address change; `service/opencode-on-phone` | `SettingsTool.java:2073`, `:1805` area, description `:1950` | Planner: in-app they are reachable by taps once carded (adding the tool form is extra scope). MCP address change is refused so a saved key can't follow to a new host |
| `tool/confirm`, `tool/ask` cannot be turned off | `SettingsTool.java:2261` area | Keep: the app locks them too; turning them off removes cards/questions |
| Signing in, pairing background mode, team setup in a chat with no past team, "not signed in / not set up" | `SettingsTool.java:836-852`, `:1116` | Keep: needs a human step or does not exist yet; taps on those screens become carded |
| Linux tools needed for `key_file`, `phone_shell` | `SettingsTool.java:1971`, `Tools.java:905` | Keep: a setup state; `chat/<id>/linux_tools` is already a carded setting |
| Phone commands off; a tool turned off; background browser off | `Tools.java:901`, `ToolSwitch.java:93`, `BrowserTools.java:113` | Keep: the user's switch, each changeable through a carded setting |
| `install_apk` of Buddy itself | `Tools.java:3411, 3476` | Keep: redirect to `update_buddy`, which cards |
| `reply_notification`/rule on Buddy's own notifications | `Tools.java:3159` | Keep: would feed Buddy to itself |
| Sub-agent (helper) refusals | `Tools.java:620-636, 1097-1108` | Keep: not the chat the user talks to |
| Notification-rule run refusals (`run_on_computer`, `phone_shell`, settings, install...) | `Tools.java:796, 899, 1945`, `PhoneTools.java:134` | Keep: run is driven by untrusted notification text, user may be away |
| Card waiting; Stop/pause; loop cap; phone locked; F-Droid build; blocked by a website | `Tools.java:2665, 601-604`, `BrowserTools.java:220` | Keep: state or platform, not a permission |

## Prior art
- Upstream `ghorbelhamdi/buddy-android` issue #33 (closed): owner added the "which parts are yours" message in 2.3.4
  and wrote "Chat options and a chat's scheduled task stay yours on purpose, even with the switch on" (`gh issue view
  33 --comments`). So this is a deliberate fork divergence; upstream syncs will touch `Guard`, `Tools.guard`,
  `Helper`, `strings.xml`.
- 005 kept secrets, user-only flows and the approval gate out of `buddy_settings`
  (`docs/features/005-settings-coverage/brief.md` non-goals); 011 later added keys through `key_file`.
- The web page already adds a computer with a phone-only card (`WebDevices.java:183-208`).

## Constraints and risks
1. Ways the existing tap path would skip the card on a Buddy screen: (a) Buddy's package resolves to `trust` if
   `autonomousDefault` or an `app/<buddy>` choice says so (`Guard.java:278-299`, `Tools.java:2675`); (b) a "never ask"
   button rule (`:2679`); (c) a pending `confirm` approval is spent (`:2768`, 5 min, `Guard.java:85`); (d) run rule /
   "Routine allowed" (`:2770`; `allowable` excludes Buddy, `Guard.java:560`, so only via `byRule` false); (e) Bypass
   (`ask(..., bypass)` `:2778`). Approvals modes, safety settings and allowed apps are reachable by tapping, and 020
   promises they card in Bypass (`SettingsTool.java:1998`, `effect()` text), so use `bypass=false` there.
   `firstUse` on Buddy's package also needs checking (`Tools.java:1207`; it asks only for `launchable && allowable`,
   so Buddy is excluded).
2. After a card, `Tools.java:2566` treats any off-limits node under the finger as "Buddy's own panel" and skips the
   changed-screen check. Once protected screens are tappable this disables the check for coordinate taps there: it
   must test only for the card/overlay. The inline card also shifts the chat layout while it shows
   (`ChatActivity.java:3999-4064`); element taps follow the element (`:2555-2563`), coordinate taps may answer
   "screen changed".
3. `phone_shell` runs as Android's shell user (via background mode's helper): a carded `input tap` or delayed
   `sleep; input tap` could answer a later card. Keep `SHELL_NO` (the Planner should note the reason in decisions.md).
4. The notification Approve/Deny buttons (`Triggers.java:1040-1054`) live in System UI, so `offLimits` misses them.
   The "card is waiting" check (`Tools.java:2664`) covers cards the bubble holds; reachability of a notification
   without a pending bubble card is unverified. Approve asks for fingerprint/PIN on Android 12+; Deny does not.
5. `long_press`, `do_steps`, routines, `find`/`collect` scrolling all end in the same guards, so a multi-step run can
   raise one card per action on a Buddy screen; "one card for that one action" is what the brief asks. A card for every
   scroll may be noisy (open question 2).
6. The card shows on top of the screen being acted on, also in background mode (screen on another display); the card
   is still on the phone's screen. Behaviour of Buddy's own screens on a background display is unverified.
7. `computer/<name>` add: card should show `user@host:port` (`Computer.where()`, `Computers.java:40`) and say when it
   replaces an existing one; consider adding `computer/` to `keepsCard` (it lets agents reach a new machine).
   The value format "address and user" is undefined: e.g. `user@host[:port]` matches `where()`, or JSON.
   `Computers.check` cannot pass before the key is installed (see Summary), so the reply should say to add the line and
   then run a command. `publicKey` needs Buddy's Linux installed (`OtherDevicesActivity.java:153`).
8. Releases: `tools/release-check.sh` is mandatory before a version bump or tag (repo `AGENTS.md`); not part of coding.

## Open questions (for the Planner / Nicholas)
1. Switch off (`agents_tap_buddy` off): should Buddy's screens stay BLOCKED, or also card? "Nothing should be outright
   blocked" suggests card; it changes the default for every user of the fork. Recommendation: card.
2. Scroll/swipe on protected parts: card each, or let them go without a card (scrolling changes nothing)? Sliders are
   moved by swipe (`EngineUi.java:492`), so a free pass would need that exception. Recommendation: card, as the brief says.
3. Team setup card: treat as a question card (untouchable)? Recommendation: yes, with the Waiting list.
