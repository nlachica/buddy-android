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
grep -Fxq '    private static final int TRIAL_VERSION = -1;' "$pkg/MemoPhone.java"
if grep -nE 'Memo(Structure|Journal|Facts)|\b(Home|Intake|Grant|Pass|Row|drain|writer)\b' "$pkg"/Memo{Recorder,Collector,Phone}.java; then
    exit 1
fi
version=$(sed -n 's/.*VERSION_CODE = \([0-9]*\);/\1/p' "$pkg/BuildInfo.java")
test "$version" -gt 0
sed "s/TRIAL_VERSION = -1;/TRIAL_VERSION = $version;/" "$pkg/MemoPhone.java" > "$tmp/MemoPhone.java"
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
for mode in inert selected fdroid; do
    flavor=github
    phone=$tmp/MemoPhone.java
    eligible=false
    case $mode in
        inert) phone=$pkg/MemoPhone.java ;;
        selected) eligible=true ;;
        fdroid) flavor=fdroid ;;
    esac
    out=$tmp/$mode
    mkdir -p "$out/classes" "$out/tests"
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
    for marker in 'Use true alone for the read-only local Recorder summary' 'Run one read-only MemoMind check'; do
        if grep -Fq "$marker" "$out/code"; then test "$eligible" = true; else test "$eligible" = false; fi
    done
    echo "$mode eligibility, About, schema and routes passed"
    if [[ $mode == fdroid ]]; then continue; fi
    cp="$out/classes:$jars:$PWD/$src/resources"
    javac "${javac_opts[@]}" -cp "$cp" -d "$out/tests" "$fixtures/MemoRecorderTest.java"
    timeout 120 java -ea -cp "$out/tests:$cp" app.buddy.assistant.MemoRecorderTest
    mkdir "$out/files" "$out/dispatch"
    javac "${javac_opts[@]}" -cp "$out/tests:$cp" -d "$out/dispatch" \
        app/src/test/java/app/buddy/assistant/FakePrefs.java "$fixtures/MemoRecorderDispatchTest.java"
    timeout 120 java -ea -Djava.io.tmpdir="$out/files" -cp "$out/dispatch:$tmp/dispatch.jar:$out/tests:$cp" \
        org.junit.runner.JUnitCore app.buddy.assistant.MemoRecorderDispatchTest
    if [[ $mode == inert ]]; then
        find app/src/test/java -name '*.java' > "$out/tests.list"
        javac "${javac_opts[@]}" -cp "$cp" -d "$out/tests" @"$out/tests.list"
        sed -n 's|^app/src/test/java/\(.*Test\)\.java$|\1|p' "$out/tests.list" | tr / . | sort > "$out/classes.list"
        mapfile -t tests < "$out/classes.list"
        echo "JUnitCore: ${#tests[@]} classes"
        (cd app && timeout 180 java -ea -Djava.io.tmpdir="$tmp" -cp "$out/tests:$cp" org.junit.runner.JUnitCore "${tests[@]}")
    fi
done
