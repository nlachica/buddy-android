# Plan review: 042-computer-bypass
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.3-astra)
F1 [major] The buddy_settings consent card still promises a prompt for every command - SettingsTool.java:759-761 tells the user “each on its own card” when adding a computer. This is the actual phone-only approval text (SettingsTool.java:1973-1978,2073-2074), independent of the resource in plan.md:71. A user could grant access on that assurance and the same Bypass chat could immediately run commands without asking. -> Mention the Bypass exception in this text, keep the phone-only gate unchanged, and extend SettingsCoverageTest.java:896-899 to check the warning.
F2 [major] Localized add-computer cards give the same false assurance - plan.md:45-47 leaves 18 translations overriding the corrected English warning. For example, values-fr/strings.xml:2596 promises a card for every command when approving a web addition (WebDevices.java:195) or an agent tap (OtherDevicesActivity.java:238). The person approving access need never open the Bypass sheet. -> Correct the three affected strings across locales or use fork-specific resource names with accurate English fallback. Verify that no locale still promises per-command approval.
F3 [minor] The web success message contradicts the new instructions - app/src/main/assets/web/index.html:2223 says “each command asks first” immediately after adding a computer. The search in plan.md:95 misses that wording and “each on its own card”. -> Drop the promise from the success message and include both phrases in the text check.
F4 [minor] T3 cannot distinguish the two filtered policies in Q1 - plan.md:89 tests only secrets, so a secrets-only implementation would also pass under the recommended policy (plan.md:112-117). -> Add a money-only command such as `echo payment` and assert the card and run counts for the chosen policy.
VERDICT: REVISE

### Planner response (round 1)
F1: accepted - step 2 changes the `buddy_settings` card to "each on its own card except in chats set to Bypass", leaves `phoneOnly` alone, and extends the `SettingsCoverageTest.java:897` assertion to the whole warning.
F2: accepted, by the second way offered - three fork-only strings (`computer_card_add`, `computer_intro_bypass`, `computer_mode_bypass`) replace the upstream ones at their four call sites, so every language shows the accurate English text (step 4). Correcting 54 translated lines was turned down: nobody here can check them and each is a sync conflict. The old strings stay in the files, unused; the test plan greps that no code refers to them, which is what proves no locale shows the promise.
F3: accepted - `index.html:2223` becomes "Added. Agents can use it now."; the text check now also looks for "each command asks", "every command asks" and "each on its own card". Checking with the wider search also turned up a stale Javadoc at `OtherDevicesActivity.java:168`, fixed in step 2.
F4: accepted - new T3b runs the money-only `echo payment` and asserts card and run counts: 1 card under the recommended policy, 0 cards and 1 run if Nicholas picks secrets only.

## Round 2 - Plan Reviewer (gpt-6.3-astra)
No open findings. Steps 2 and 4 cover both add-computer consent paths, all four resource references and the web success message. T3b distinguishes the two filtered policies. The proposed call preserves the chat note and denial path (BuddyService.java:1246-1253, Tools.java:1970-1974), the notification-rule refusal (Tools.java:1960) and team members' existing modes (ChatHub.java:2067-2073).

Q1 remains for Nicholas before coding. This review assumes the recommended phone-command policy. If he chooses another option, align the filter, tests and user-facing exceptions with his answer.
VERDICT: APPROVE
