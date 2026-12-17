# Code review: 042-computer-bypass
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)
F1 [minor] README still implies a prompt for every SSH command - README.md:58 says “each one approved first”. In a Bypass chat, `git status` runs immediately and the user gets a note (Tools.java:1966-1968, BuddyService.java:1250-1252). The actual consent screens explain the exception. -> Qualify that sentence with the fork’s Bypass exception or link to the Computers section of the GUIDE.

Checked all four modes, denial, the chat note, notification-rule refusal, team and outside-session modes, and the phone-only add-computer gate. No old computer warning resource is still referenced. The review assumes the recorded Q1 default. Commands matching the existing secret or money filter still ask, and the filter only sees the command line.

Both ComputerBypassTest and SettingsCoverageTest passed locally on each flavor (58 tests per flavor). [Build #238](https://github.com/nlachica/buddy-android/actions/runs/49946298774) passed for b61f27c, including helper-tests, apk and F-Droid reproducibility. The live phone/Mac check remains for post-release verification.

VERDICT: APPROVE
