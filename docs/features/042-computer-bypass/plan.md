# Plan: 042-computer-bypass

## Goal

`run_on_computer` follows the calling chat's approval mode like Buddy's other actions. In a Bypass chat a command runs
without a card and the chat notes it ("✓ Approved by Bypass, without asking: Run on ..."). In Ask, Routine allowed and
Always ask it cards as today, and a deny runs nothing. Notification-rule runs and team members keep the mode they
already get for every other action. The tool description, GUIDE, AGENTS.md and the UI lines that promise "a card first"
match. Unit tests cover each mode; CI is green.

Non-goals: the card for adding a computer, other cards, SSH (`Computers.run`), what team members inherit
(`ChatHub.approvalsFor`), the words `Bypass.secretOrMoney` knows, the release itself.

## Design

**One opt-in.** `runOnComputer` (`Tools.java:1970`) calls the two-argument `askConfirm`, which never opts into Bypass.
It switches to the three-argument form every 020 site uses, with the same test as `phone_shell` (`Tools.java:927-929`):

    svc.askConfirm(card, false, !Bypass.secretOrMoney(command))

`askConfirm` already does the rest: it skips only when the mode is `bypass`, writes the chat note, and answers
`BYPASSED` (starts with `APPROVED`). So nothing is needed for:

- **Routine allowed:** it covers app taps and sends (`Guard.runRule`), not commands; `phone_shell` cards there too.
- **Notification rules:** `runOnComputer` refuses `outsideRun()` before the card, and `Bypass.skips` is false for a rule run.
- **Team members and working sub-agents:** `approvalsFor` gives them `strict` or `""`, never `bypass`, so they card.
- **Sessions outside Buddy and paired computers:** no calling chat, so the mode is `""` and they card.

**Secrets and money still card** (Q1 below). GUIDE and the Bypass sheet promise this for every Bypass action, and
`phone_shell` does it. Only `command` is checked, not the whole card, so a computer's name never forces a card.

**A small testable core.** `runOnComputer` needs the service, so no unit test can reach it. Its decision moves to a
package-private static in `Tools`:

    interface CommandCard { String ask(boolean bypass) throws Exception; }

    static String computerRun(String command, CommandCard card, Callable<String> run) throws Exception {
        String answer = card.ask(!Bypass.secretOrMoney(command)); // 042: as phone_shell
        return answer.startsWith("APPROVED") ? run.call() : "Not run. " + answer;
    }

`runOnComputer` keeps its checks, then passes a lambda that calls `askConfirm` and one that does `showActivity` and
`Computers.run`. Tests then run the shipping logic, including "a deny runs nothing".

**Text.** No text may still promise a card for every command, least of all the cards that let a computer in. Three
upstream strings do (`web_card_computer`, `computers_intro`, `computers_mode_each`), each with 18 translations. They get
fork-only replacements in `values/strings.xml`, English only like the fork's other strings, and the four call sites use
those. Every language then shows the accurate English text, and no upstream string or translation changes. Text written
in Java, `index.html` and the docs is edited in place. `mcp-bridge/tools.json` stays: it serves sessions outside Buddy,
which always card.

Alternatives considered:
- Pass `true` (no card ever in Bypass): breaks the "passwords, codes and keys, money still ask" promise. Offered in Q1.
- Check the mode in `runOnComputer`: duplicates `askConfirm` and its note.
- A per-computer "don't ask" switch (`Computer.mode`): new setting, not asked for.
- Test `Bypass.skips` only: already tested, and proves nothing about this tool.
- Correct the three strings in all 19 locales: 54 machine-translated safety sentences nobody here can check, and a merge
  conflict at each upstream sync that touches them.

## Steps

1. **Code and tests.** `app/src/main/java/app/buddy/assistant/Tools.java`: add `CommandCard` and `computerRun`, use them
   in `runOnComputer`, fix its Javadoc ("after their OK" → "after their OK, or in a Bypass chat without it"). New
   `app/src/test/java/app/buddy/assistant/ComputerBypassTest.java` with T1-T5 (T3b included).
2. **What agents and the code say.** `Tools.java:182`: "The user approves commands on a card first, unless this chat is
   set to Bypass (a command that names a secret or money still asks)." `Computers.java:26` comment: "Every command shows
   on an approval card first, except in a Bypass chat (042)." `OtherDevicesActivity.java:168` Javadoc: drop "(every
   command asks)". `SettingsTool.java:761`, the `buddy_settings` card for adding a computer: "...agents can then run
   commands there, each on its own card except in chats set to Bypass". `phoneOnly` (`:773`) is not touched. Extend the
   card assertion at `SettingsCoverageTest.java:897` to the end of that sentence.
3. **Docs.**
   - `docs/GUIDE.md:114`: "Every command shows on a card first, except in a chat set to Bypass: there it runs at once, as
     your user on that computer, and is noted in the chat (a command that names a password, code, key or money still
     shows a card)."
   - `docs/GUIDE.md:276` (Bypass): say that commands on your computers run without a card too.
   - `AGENTS.md:44`: after the `buddy_settings` sentence, add that in a Bypass chat `run_on_computer` runs without a card
     unless the command names a secret or money. Leave the "adding a computer still cards" exception.
4. **UI text.**
   - `app/src/main/res/values/strings.xml`, new strings under one "042 (fork)" comment that says which upstream strings
     they replace and why:
     - `computer_card_add`: "Add the computer “%1$s” (%2$s)? Agents could then run commands on it; each command still
       shows on a card first, except in chats set to Bypass." Used at `WebDevices.java:195` and
       `OtherDevicesActivity.java:238` instead of `web_card_computer`.
     - `computer_intro_bypass`: "Agents run commands on your own computers over SSH, the way you would in a terminal. The
       commands show on a card first, except in chats set to Bypass." Used at `OtherDevicesActivity.java:126` instead of
       `computers_intro`.
     - `computer_mode_bypass`: "Asks before each command, except in Bypass chats". Used at `OtherDevicesActivity.java:134`
       instead of `computers_mode_each`.

     The three upstream strings stay in every locale, unused.
   - Same file, the fork's own strings, in place: `chat_approvals_bypass_goes` gets the item "Commands on your computers"
     after "Phone commands"; in `chat_approvals_bypass_info`, "running phone commands" → "running commands on the phone
     and your computers".
   - `app/src/main/assets/web/index.html:2174`: "Every command shows on a card first, except in chats set to Bypass."
     `:2223`: "Added. Agents can use it now."

## Test plan

The test's card stand-in does what `askConfirm` does: if `Bypass.skips(bypass, mode, ruleRun)` it returns
`BuddyService.BYPASSED`, else it counts a card and returns the user's answer (the pattern of `bypassEdit`,
`ChatApprovalsSettingTest.java:170`). The run stand-in counts runs.

| # | Test | Proves |
|---|---|---|
| T1 | Mode `bypass`, `git status`: 0 cards, 1 run, the result is the command's output | Bypass runs without a card |
| T2 | Modes `""`, `routine`, `strict`: 1 card each; approved gives 1 run; denied gives 0 runs and "Not run. DENIED..." | The other modes card; a deny runs nothing |
| T3 | Mode `bypass`, secrets: `cat ~/.ssh/id_ed25519`, `gh auth token`, `cat .env`: 1 card each; denied gives 0 runs, approved 1 | Secrets still ask (Q1) |
| T3b | Mode `bypass`, money only: `echo payment`: 1 card; denied gives 0 runs, approved 1. If Nicholas picks "only for secrets" in Q1: 0 cards, 1 run | Money words still ask; tells the two filtered policies apart |
| T4 | Mode `bypass` with `ruleRun` true: 1 card | No way around cards for a rule's run |
| T5 | Source check (as `OwnScreensTest` does): `runOnComputer` refuses `outsideRun()` before `computerRun(`, and passes `bypass` through to `askConfirm` | The wiring the stand-ins replace |

- **Chat note:** by reading: `askConfirm` calls `noteBypassed` before it returns `BYPASSED`, unchanged by this feature.
- **Team members:** by reading `ChatHub.approvalsFor`, unchanged; T2's `""` and `strict` are the only modes they get.
- **The add-computer card:** `SettingsCoverageTest` checks the whole warning, Bypass exception included; its existing
  phone-only tests stay as they are and pass.
- **Text:** two checks, results in verify.md.
  - `grep -rnE "R\.string\.(web_card_computer|computers_intro|computers_mode_each)\b" app/src` finds nothing, so no
    language can show the old promise.
  - `grep -rniE "card first|before each command|each command asks|every command asks|each on its own card" docs/GUIDE.md
    AGENTS.md app/src/main/java app/src/main/assets/web app/src/main/res/values` shows no claim about computer commands
    without the Bypass exception, apart from the three unused upstream strings. `phone_shell`'s lines are not ours.
- **CI:** the Build workflow on the PR (unit tests, both APKs, helper tests) is green.
- **On the phone, pending for verify.md** (needs the released app and the Mac, not a blocking gate): in a Bypass chat
  `run_on_computer` with `uname -a` shows no card and leaves the note; in an Ask chat it cards and Deny runs nothing.

## Risks

- **Some cards remain in Bypass.** The word list also hits harmless commands: `order`, `confirm`, `submit`, `transfer`,
  `token`, `.ssh`. `git commit -m "fix sort order"` still cards. Same as `phone_shell`; Q1 decides.
- **The check reads the command line only.** `./deploy.sh` can read secrets unseen. 020 accepted this for `phone_shell`.
- **Wider reach for a tricked agent.** In Bypass, injected text can lead to commands on the Mac with no card, as the
  user's account. That is the request; the GUIDE sentence says so. The command is always noted in the chat.
- **Upstream sync.** `Tools.java` and `values/strings.xml` are upstream files; the edits are a few lines each.
  The three upstream strings we stop using can change upstream without our copies following; the comment names them.
- **English in other languages.** The add-computer card and the Computers section show three English lines in a translated
  app. Accurate English beats a translated promise that is false.

## Questions for Nicholas

1. In a Bypass chat, should a computer command that mentions a secret or money (`.ssh`, `.env`, "token", "order") still
   show a card?
   - **Yes, same as phone commands (recommended).** Keeps Bypass's one rule, "passwords, keys and money still ask". The
     cost is an occasional card on a harmless command.
   - **No, never a card for computer commands.** Fewest prompts, but an agent could read your keys on the Mac unasked.
   - **Only for secrets, not money words.** Drops most false alarms, but computer and phone commands then differ.
