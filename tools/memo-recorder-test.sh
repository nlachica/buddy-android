#!/bin/bash
# Offline API 36 check. Supply the four jars listed below in one directory.
set -euo pipefail
cd "$(dirname "$0")/.."
export PATH="/usr/lib/jvm/java-17-openjdk/bin:$PATH"
lib=$(realpath "${1:-build/lib}")
sdk=$(realpath "${SDK_JAR:-$HOME/android-sdk/android-36/android.jar}")
(cd "$lib" && sha256sum -c - <<'HASHES'
adf46d5e34940bdf148ecdd26a9ee8eea94496a72034ff7141066b3eea5c4e9d  asm-9.7.jar
66fdef91e9739348df7a096aa384a5685f4e875584cce89386a7a47251c4d8e9  hamcrest-core-1.3.jar
3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed  json-20240303.jar
8e495b634469d64fb8acfa3495a065cbacc8a0fff55ce1e31007be4c16dc57d3  junit-4.13.2.jar
HASHES
)
mkdir -p build
tmp=$(mktemp -d "$PWD/build/recorder.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
src=app/src/main
pkg=$src/java/app/buddy/assistant
fixtures=tools/memo-recorder
trial=$(sed -nE 's/^    private static final int TRIAL_VERSION = (-1|[1-9][0-9]*);$/\1/p' "$pkg/MemoPhone.java")
[[ $trial =~ ^(-1|[1-9][0-9]*)$ ]]
if grep -nE 'Memo(Structure|Journal|Facts)|\b(Home|Intake|Grant|Pass|Row|drain|writer)\b' "$pkg"/Memo{Recorder,Collector,Phone}.java; then
    exit 1
fi
version=$(sed -n 's/.*VERSION_CODE = \([0-9]*\);/\1/p' "$pkg/BuildInfo.java")
test "$version" -gt 0
selected() { [[ $1 == "$2" && $1 -gt 563 ]]; }
if [[ ${2:-} == --require-selected ]]; then
    selected "$trial" "$version" || { echo "Recorder trial not selected for a new release (code $version, trial $trial)" >&2; exit 1; }
    [[ -z $(git status --porcelain) ]] || { echo "Use a clean release checkout" >&2; exit 1; }
    git rev-parse HEAD
elif [[ $# -gt 1 ]]; then exit 2
fi
mkdir "$tmp/gen" "$tmp/api36" "$tmp/tool"
aapt2 compile --dir "$src/res" -o "$tmp/res.zip"
sed 's/<manifest /<manifest package="app.buddy.assistant" /' "$src/AndroidManifest.xml" > "$tmp/AndroidManifest.xml"
aapt2 link -I "$sdk" --manifest "$tmp/AndroidManifest.xml" --min-sdk-version 30 --target-sdk-version 36 \
    --version-code "$version" --version-name "$(sed -n 's/.*VERSION = "\(.*\)";/\1/p' "$pkg/BuildInfo.java")" \
    -A "$src/assets" --java "$tmp/gen" -o "$tmp/base.apk" "$tmp/res.zip"

# Android's InputStream.readAllBytes is used only by WakeService and isn't in Java SE 8.
(cd "$tmp/api36" && jar xf "$sdk" java/io/InputStream.class)
javac_opts=(-J-XX:TieredStopAtLevel=1 -encoding UTF-8)
javac "${javac_opts[@]}" -cp "$lib/asm-9.7.jar" -d "$tmp/tool" "$fixtures/Mockable.java"
timeout 120 java -ea -cp "$tmp/tool:$lib/asm-9.7.jar" Mockable "$sdk" "$tmp/mockable.jar"
timeout 120 java -ea -cp "$tmp/tool:$lib/asm-9.7.jar" Mockable "$sdk" "$tmp/dispatch.jar" dispatch
jars="$lib/junit-4.13.2.jar:$lib/hamcrest-core-1.3.jar:$lib/json-20240303.jar:$tmp/mockable.jar"
modes=(source)
[[ $trial == -1 ]] || modes+=(inert)
[[ $trial == "$version" ]] || modes+=(selected)
for mode in "${modes[@]}" fdroid; do
    flavor=github
    choice=$version
    case $mode in
        source) choice=$trial ;;
        inert) choice=-1 ;;
        fdroid) flavor=fdroid ;;
    esac
    eligible=false
    if [[ $choice == "$version" && $flavor == github ]]; then eligible=true; fi
    out=$tmp/$mode
    mkdir -p "$out/classes" "$out/tests"
    phone=$pkg/MemoPhone.java
    if [[ $choice != "$trial" ]]; then
        sed "s/TRIAL_VERSION = $trial;/TRIAL_VERSION = $choice;/" "$phone" > "$out/MemoPhone.java"
        phone=$out/MemoPhone.java
    fi
    echo "Compiling $mode (main + $flavor, code $version)"
    javac "${javac_opts[@]}" -source 8 -target 8 -Xbootclasspath/p:"$tmp/api36" -cp "$sdk" -implicit:none \
        -sourcepath "$src/java:app/src/$flavor/java:third_party/jlatexmath/java:$tmp/gen" \
        -d "$out/classes" "$pkg/WakeService.java"
    find "$src/java" "app/src/$flavor/java" third_party/jlatexmath/java "$tmp/gen" -name '*.java' \
        ! -path "$pkg/WakeService.java" ! -path "$pkg/MemoPhone.java" > "$out/sources"
    javac "${javac_opts[@]}" --release 8 -cp "$sdk:$out/classes" -d "$out/classes" @"$out/sources" "$phone"
    javap -p -constants -c -classpath "$out/classes" app.buddy.assistant.{MemoPhone,PhoneTools,Tools,SetupActivity} > "$out/code"
    for marker in "boolean ELIGIBLE = $eligible;" 'MemoPhone.about:' 'Method summary:' 'MemoPhone.summary:' \
            'Buddy is waiting for the private screen to clear' 'MemoRecorder.allowed:' 'Method deviceStatus:'; do
        grep -Fq "$marker" "$out/code"
    done
    for marker in 'Use true alone for the read-only local Recorder summary' 'Run one read-only MemoMind check' \
            'Check existing MemoMind Recorder rows once'; do
        if grep -Fq "$marker" "$out/code"; then test "$eligible" = true; else test "$eligible" = false; fi
    done
    echo "$mode eligibility, About, schema and routes passed"
    cp="$out/classes:$jars:$PWD/$src/resources"
    javac "${javac_opts[@]}" -cp "$cp" -d "$out/tests" "$fixtures/MemoRecorderTest.java"
    timeout 120 java -ea -cp "$out/tests:$cp" app.buddy.assistant.MemoRecorderTest
    mkdir "$out/files" "$out/dispatch"
    javac "${javac_opts[@]}" -cp "$out/tests:$cp" -d "$out/dispatch" \
        app/src/test/java/app/buddy/assistant/FakePrefs.java "$fixtures/MemoRecorderDispatchTest.java"
    timeout 120 java -ea -Djava.io.tmpdir="$out/files" -cp "$out/dispatch:$tmp/dispatch.jar:$out/tests:$cp" \
        org.junit.runner.JUnitCore app.buddy.assistant.MemoRecorderDispatchTest
    if [[ $mode == source ]]; then
        find app/src/test/java -name '*.java' > "$out/tests.list"
        javac "${javac_opts[@]}" -cp "$cp" -d "$out/tests" @"$out/tests.list"
        sed -n 's|^app/src/test/java/\(.*Test\)\.java$|\1|p' "$out/tests.list" | tr / . | sort > "$out/classes.list"
        mapfile -t tests < "$out/classes.list"
        echo "JUnitCore: ${#tests[@]} classes"
        (cd app && timeout 180 java -ea -Djava.io.tmpdir="$tmp" -cp "$out/tests:$cp" org.junit.runner.JUnitCore "${tests[@]}")
    fi
done

# Exercise the same strict check and compiled constant across two disposable bumps.
next=$((version + 1))
for pair in "563 $next false" "$next $next true" "$next $((next + 1)) false"; do
    read -r choice code expected <<< "$pair"
    if selected "$choice" "$code"; then test "$expected" = true; else test "$expected" = false; fi
    sed "s/VERSION_CODE = $version;/VERSION_CODE = $code;/" "$pkg/BuildInfo.java" > "$tmp/BuildInfo.java"
    sed "s/TRIAL_VERSION = $trial;/TRIAL_VERSION = $choice;/" "$pkg/MemoPhone.java" > "$tmp/MemoPhone.java"
    javac "${javac_opts[@]}" --release 8 -cp "$sdk:$tmp/source/classes" -d "$tmp" "$tmp/"{BuildInfo,MemoPhone}.java
    javap -constants -classpath "$tmp" app.buddy.assistant.MemoPhone | grep -F "boolean ELIGIBLE = $expected;"
done
