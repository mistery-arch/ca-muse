#!/usr/bin/env bash
# Build APK debug CA Muse tanpa Gradle, hanya JDK + Android SDK build-tools.
set -euo pipefail
cd "$(dirname "$0")"

export JAVA_HOME="$PWD/tools/jdk17"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="$PWD/tools/sdk"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
OUT="$PWD/build"
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/libs"

echo "== verify AndroidX libraries (Google Maven) =="
# SHA-1 resmi dari dl.google.com/dl/android/maven2 untuk tiap berkas di libs/.
cat > "$OUT/libs.sha1" <<'EOF'
952ea5c16ab05a40f3b95c68e38c56cdc1ef2e97  libs/webkit-1.12.1.aar
b8a16fe526014b7941c1debaccaf9c5153692dbb  libs/annotation-jvm-1.8.1.jar
7851235e2a16ce50270a74b555edaf9209b42864  libs/annotation-experimental-1.4.1.aar
b9addd897d6b9c8634fe789bdb82f993171432ae  libs/core-1.1.0.aar
EOF
sha1sum -c "$OUT/libs.sha1"
for aar in webkit-1.12.1 annotation-experimental-1.4.1 core-1.1.0; do
  unzip -p "libs/$aar.aar" classes.jar > "$OUT/libs/$aar.jar"
done
cp libs/annotation-jvm-1.8.1.jar "$OUT/libs/"
LIB_JARS="$OUT/libs/webkit-1.12.1.jar:$OUT/libs/annotation-jvm-1.8.1.jar:$OUT/libs/annotation-experimental-1.4.1.jar:$OUT/libs/core-1.1.0.jar"

echo "== compile resources =="
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"

echo "== link APK =="
"$BT/aapt2" link -o "$OUT/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  --java "$OUT/gen" \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  --version-code 7 \
  --version-name 1.6 \
  "$OUT/res.zip"

echo "== compile Java =="
find app/src/main/java "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 \
  -classpath "$ANDROID_JAR:$LIB_JARS" -d "$OUT/classes" @"$OUT/sources.txt"

echo "== dex =="
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') \
  "$OUT/libs/webkit-1.12.1.jar" \
  "$OUT/libs/annotation-jvm-1.8.1.jar" \
  "$OUT/libs/annotation-experimental-1.4.1.jar" \
  "$OUT/libs/core-1.1.0.jar"

echo "== package =="
cp "$OUT/unsigned.apk" "$OUT/with-dex.apk"
(cd "$OUT/dex" && zip -q "$OUT/with-dex.apk" classes*.dex)
"$BT/zipalign" -f 4 "$OUT/with-dex.apk" "$OUT/aligned.apk"

echo "== sign (debug) =="
KEYSTORE="$PWD/debug.keystore"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=CA Muse,C=ID" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android \
  --key-pass pass:android --out "$PWD/CA-Muse-debug.apk" "$OUT/aligned.apk"

echo "== verify =="
"$BT/apksigner" verify --verbose "$PWD/CA-Muse-debug.apk"
"$BT/aapt" dump badging "$PWD/CA-Muse-debug.apk" | head -20
ls -lh "$PWD/CA-Muse-debug.apk"
sha256sum "$PWD/CA-Muse-debug.apk"
