#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
TC="$HOME/workspace/android-toolchain"
export JAVA_HOME="$TC/jdk"
export PATH="$JAVA_HOME/bin:$TC/build-tools:$PATH"
BT="$TC/build-tools"
ANDROID_JAR="$TC/platform/android.jar"

rm -rf build && mkdir -p build/compiled build/gen build/classes build/dex
"$BT/aapt2" compile --dir res -o build/compiled/res.zip
"$BT/aapt2" link -o build/app-unsigned.apk \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --java build/gen \
  --min-sdk-version 26 --target-sdk-version 34 \
  build/compiled/res.zip

find src build/gen -name '*.java' > build/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR:$BT/core-lambda-stubs.jar" -d build/classes @build/sources.txt

"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output build/dex $(find build/classes -name '*.class')
cd build && zip -q app-unsigned.apk dex/classes.dex && cd ..
# classes.dex must be at APK root
cd build && zip -q -j app-unsigned.apk dex/classes.dex && zip -q -d app-unsigned.apk 'dex/classes.dex' && cd ..

"$BT/zipalign" -f 4 build/app-unsigned.apk build/app-aligned.apk

if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Task Alarm Debug,O=Personal,C=BD" >/dev/null 2>&1
fi

mkdir -p "$HOME/workspace/your_files/task-alarm"
OUT="$HOME/workspace/your_files/task-alarm/task-alarm.apk"
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out "$OUT" build/app-aligned.apk

echo "=== apksigner verify ==="
"$BT/apksigner" verify --verbose "$OUT"
echo "=== badging ==="
"$BT/aapt" dump badging "$OUT" | head -20
echo "=== permissions ==="
"$BT/aapt" dump permissions "$OUT"
ls -lh "$OUT"
