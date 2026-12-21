# Recorder trial

The trial is disabled by default and unavailable on F-Droid. On an eligible build, a local tap in About requests one read-only check. It reopens a Recorder entry and compares visible transcript rows in memory. It retains only counts and status codes. It neither records audio nor exports transcript text.

Navigation may change the app’s position or read state. A deferred check can leave an earlier result visible. If cleanup cannot be confirmed, guarded tools can remain blocked across restarts, even with the trial disabled. On all builds, use empty arguments for ordinary `device_status` calls.

## Offline tests

Use Bash, JDK 17, GNU coreutils and `aapt2`. Set `SDK_JAR` to the Android API 36 platform JAR and `LIB_DIR` to a directory containing ASM 9.7, Hamcrest Core 1.3, JSON 20240303 and JUnit 4.13.2 with their standard JAR filenames. From the tools directory, run

```bash
SDK_JAR="$SDK_JAR" bash memo-recorder-test.sh "$LIB_DIR"
```

The runner verifies dependency hashes, tests disabled and enabled builds with synthetic inputs, and checks F-Droid bytecode. It cannot verify device behavior.
