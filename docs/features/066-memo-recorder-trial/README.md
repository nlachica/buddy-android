# Recorder trial

On a selected GitHub build, either About or an authorized local chat can request one read-only comparison of visible rows in an existing MemoMind Recorder entry. About uses the saved Glasses chat. Chat requests use the requesting chat’s own permissions, including when Hi Memo uses a different chat. Navigation can change app position or read state. Only counts and status codes survive. The trial does not record or replay audio, export text or identify speakers.

## From chat

Use a top-level local chat with **Linux tools** (developer mode), paired **Background mode**, non-strict approvals, MemoMind **Trust**, no conflicting notification rule, and the check, phone status, open app, read screen, tap and scroll tools enabled. Bypass requires no separate tap or card. See the [user guide](../../GUIDE.md#read-only-memomind-recorder-check).

Call `memo_recorder_check` with `{"action":"request"}`. Keep the ID, relay the wait warning and end the run. The worker waits for successful run end and all chats to be idle. Stop, failure, handoff or taking control back can cancel pending work. Repeating an outstanding request in the same chat preserves its ID and five-minute expiry.

After this run ends, allow about 90 seconds before asking for the result. The background screen can take about 60 seconds to close and the check has a 30-second budget. A new message in any chat, even a status question, can delay or stop the check. Other activity can delay the start until the request expires.

Use `{"action":"status","request_id":"<id>"}` or `{"action":"cancel","request_id":"<id>"}` in the same chat. About can cancel either kind of pending work. Once consumed, an attempt runs through cleanup even on interruption. Inspect the stop code and cleanup flags in a finished report. Only a newly accepted chat request replaces the in-memory receipt. Restart loses it.

Lock, other activity, Core, playback, recording indicators and ambiguous windows can prevent a pass. A private-screen hold can block guarded tools across restarts, even with the trial disabled. Recovery checks for absence of both the mapping and MemoMind on other screens. It never reopens the entry or accepts a chat override. Follow About’s recovery instructions. Ordinary `device_status` takes `{}`. On eligible builds `{"memo_recorder":true}` returns About’s three-line summary. Build currency alone cannot distinguish an older result from the requested one.

## Offline tests and release selection

Use Bash, JDK 17, GNU coreutils and `aapt2`. Set `SDK_JAR` to the Android API 36 platform JAR and `LIB_DIR` to a directory containing ASM 9.7, Hamcrest Core 1.3, JSON 20240303 and JUnit 4.13.2 with their standard JAR filenames. From the repository root run

```bash
SDK_JAR="$SDK_JAR" bash tools/memo-recorder-test.sh "$LIB_DIR"
sh tools/release-check-test.sh
```

The runner checks dependency hashes, compiles the unchanged tree and disposable variants, runs the GitHub unit suite, and exercises discovery, dispatch and recovery with synthetic inputs. F-Droid stays excluded even with matching codes.

Development uses `MemoPhone.TRIAL_VERSION = -1`. Follow the mandatory release check in [AGENTS.md](../../../AGENTS.md) before a bump or tag. For the first GitHub release with chat initiation and each release continuing the trial, set that literal to the new numeric `BuildInfo.VERSION_CODE` in the bump commit or in the sync PR before merge. From a clean checkout of the exact commit to tag (the merge SHA for a sync), run

```bash
SDK_JAR="$SDK_JAR" bash tools/memo-recorder-test.sh "$LIB_DIR" --require-selected
```

The strict check rejects inert, mismatched and old code 563 selections. Record the tested revision and code locally. A changed code requires reselection and retesting. A missed sync selection needs a fix-forward release before tagging. Check actual chat discovery, yield, comparison, cancellation and recovery separately after installation.
