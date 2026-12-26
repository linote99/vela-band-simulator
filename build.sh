#!/bin/bash
set -euo pipefail
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
SDK=${ANDROID_SDK_ROOT:-$HOME/workspace/hid-android/sdk}
BUILD_TOOLS="$SDK/build-tools/35.0.0"
ANDROID_JAR="$SDK/platforms/android-35/android.jar"
export JAVA_HOME=${JAVA_HOME:-$HOME/workspace/hid-android/jdk17}
export PATH="$JAVA_HOME/bin:$PATH"
OUT="$ROOT/build"
rm -rf "$OUT/classes" "$OUT/dex" "$OUT/res.zip"
mkdir -p "$OUT/classes" "$OUT/dex"
find "$ROOT/src" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 17 -target 17 -classpath "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BUILD_TOOLS/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" @"$OUT/classes.txt"
"$BUILD_TOOLS/aapt2" compile --dir "$ROOT/res" -o "$OUT/res.zip"
"$BUILD_TOOLS/aapt2" link -o "$OUT/unsigned.apk" -I "$ANDROID_JAR" --manifest "$ROOT/AndroidManifest.xml" "$OUT/res.zip" --min-sdk-version 26 --target-sdk-version 35 --version-code 5 --version-name 1.3.1 -A "$ROOT/assets"
(cd "$OUT/dex" && zip -q -j "$OUT/unsigned.apk" classes*.dex)
"$BUILD_TOOLS/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
KEYSTORE="$ROOT/build/release.keystore"
KEYSTORE_PASS=${KEYSTORE_PASS:?请设置环境变量 KEYSTORE_PASS 为签名密码}
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KEYSTORE_PASS" -keypass "$KEYSTORE_PASS" \
    -alias velasimulator -dname "CN=Lino Vela Simulator,O=Lino,C=CN" \
    -keyalg RSA -keysize 2048 -validity 36500 >/dev/null 2>&1
fi
"$BUILD_TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$KEYSTORE_PASS" \
  --key-pass "pass:$KEYSTORE_PASS" --out "$OUT/vela-simulator.apk" "$OUT/aligned.apk"
"$BUILD_TOOLS/apksigner" verify --verbose "$OUT/vela-simulator.apk"
echo "$OUT/vela-simulator.apk"
