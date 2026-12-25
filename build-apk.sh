#!/usr/bin/env bash
# Gradle'sız APK derleme: aapt2 + kotlinc + d8 + zipalign + apksigner
set -euo pipefail
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk-17.0.21.1+2}"
ANDROID_HOME="${ANDROID_HOME:-$HOME/workspace/android-sdk}"
KOTLINC_HOME="${KOTLINC_HOME:-$HOME/workspace/tools/kotlinc}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$ANDROID_HOME/build-tools/34.0.0"
ANDROID_JAR="$ANDROID_HOME/platforms/android-34/android.jar"
OUT="build"; rm -rf "$OUT"; mkdir -p "$OUT/res" "$OUT/dex"
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"
sed 's|<manifest |<manifest package="com.ducknet53.skydive" |' app/src/main/AndroidManifest.xml > "$OUT/AndroidManifest.xml"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" \
  --manifest "$OUT/AndroidManifest.xml" "$OUT/res.zip" \
  --min-sdk-version 26 --target-sdk-version 34 --version-code 1 --version-name 1.0.0
"$KOTLINC_HOME/bin/kotlinc" app/src/main/java/com/ducknet53/skydive/*.kt \
  -classpath "$ANDROID_JAR" -jvm-target 17 -d "$OUT/classes.jar"
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" \
  "$OUT/classes.jar" "$KOTLINC_HOME/lib/kotlin-stdlib.jar"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
    -alias skydive -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=SkyDive Mobil, O=ducknet53, C=TR"
fi
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/SkyDiveMobil-1.0.0.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs "$OUT/SkyDiveMobil-1.0.0.apk" | head -n 3
"$BT/aapt" dump badging "$OUT/SkyDiveMobil-1.0.0.apk" | head -n 5
ls -lh "$OUT/SkyDiveMobil-1.0.0.apk"
