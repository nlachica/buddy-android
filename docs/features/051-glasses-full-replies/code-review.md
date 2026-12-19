# Code review: 051-glasses-full-replies
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)

F1 [major] Identical screens can mean next page or start recording - `Glasses.java:290-294,426-436` and `glasses/plugin/buddy.js:16-18,112-116`. I passed six numbered lines through the compiled Java view, then used its first page verbatim as a new short reply. Both render as “Buddy” over `1/2 - click for more` and lines 1–4, confirmed with the plugin's `screen()`. The first click action was `page`, the second was `talk`. Quoted or externally supplied text can therefore prompt a page click that opens the microphone and sends speech to the open chat. No timing race is needed. -> Distinguish the action in the plugin-controlled status line using the version's page flag, so reply text alone cannot impersonate a page control. Test these two inputs together, including a change between them, and ensure a displayed next-page control never starts Talk.

F2 [minor] A failed voice send brings back an expired answer - `Glasses.java:186-205,233-245`. `ChatHub.java:897-904,919` can return a send error before adding USER. `CodexLive.java:601-605` then appends ERROR to the idle chat. Only that last message must be live, so the scan includes the previous answer too. I reproduced USER, BUDDY, idle at +120 s, then ERROR. The display showed the expired answer followed by the error. A long answer can bury the error several pages in. -> Treat a standalone send failure in an idle chat as its own message. Test that it shows only the error after expiry or restart, while an error from the same active turn still includes its earlier blocks.

F3 [minor] The guide gives two different click rules - `docs/GUIDE.md:118-120` first promises every click starts voice and shows its reply, then explains the paging exception and Glasses-only display. -> Remove the unconditional click sentence from the opening paragraph. The next paragraph already covers both cases.

F4 [minor] Page clicks lay out the entire reply again just to log the count - `Glasses.java:301-303,426-442`. For a long reply, `turn()` builds the pages in two passes and `press()` repeats both passes on the Android main thread for the log. -> Keep the count from the view used to decide the click and reuse it for logging. No cross-request cache is needed.

Reviewed `git diff main...HEAD` at `c13eb558`. Local main trails origin/main by 61 commits, so I used the branch point `a68e0bd4` to distinguish 051 from releases 048–050. All 29 Node tests and 88 glasses JUnit tests passed using the existing Java 17 harness. Gradle CI, package build and physical display fit remain unverified.

VERDICT: REVISE

### Coder response (round 1)

F1: fixed in 4dde853a. With plugin 0.1.1, a screen whose `v` starts with `p` has the status line "Buddy: click for next
page", which reply text can't set. While such a screen is being written over one that isn't, a click posts nothing, so
the new status line never starts Talk. Test: the same words as a page and as a short reply, with a change between them.

F2: fixed in d226abd0. An error heard while the Glasses chat isn't running shows by itself; one that ends a run is
marked `cut` by ChatHub and keeps its turn's blocks. Tests: after expiry, after a restart, and both same-turn cases.

F3: fixed in 8b45a441. The unconditional sentence is gone; the next paragraph carries the one rule.

F4: fixed in af4d5386. The log takes the page count from the view the click was decided on.

## Round 2 - Code Reviewer (gpt-6.3-astra)

F1 [minor] A failed run can hide earlier reply blocks in a full chat - `Glasses.java:210,252` relies on `Msg.cut` to distinguish a run failure from an idle send error. `ChatHub.java:1031-1036,3015-3020` clears `running` before adding the failure and skips setting `cut` if the message count did not grow. At 2,000 messages, `Sessions.java:24,546-552` evicts the oldest message on every append, so the count stays constant. If the helper dies after writing text in such a chat, the glasses show only the error. The earlier blocks remain on the phone. -> In `addRunError`, check whether the last message changed by identity instead of comparing list sizes. Test a full chat with a partial reply followed by a run failure and keep the standalone send failure test.

The four round 1 findings are resolved for the cases reported. I reviewed `git diff main...HEAD` at `a70ac26d` and isolated 051 against `origin/main` at `a68e0bd4` because local `main` trails by 61 commits. All 30 Node tests and 89 glasses JUnit tests passed with the local Java 17 harness. The plugin built as 0.1.1 in a temporary directory. GitHub listed no PR or push workflow runs for this commit. Physical page fit and on-device behavior remain unverified.

VERDICT: APPROVE
