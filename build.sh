#!/usr/bin/env bash
# Builds CallMediaFix.apk with plain SDK tools (no Gradle, no Kotlin).
set -euo pipefail
cd "$(dirname "$0")"

SDK="/c/Users/Kuek/AppData/Local/Android/Sdk"
BT="$SDK/build-tools/36.1.0"
JAR="$SDK/platforms/android-36/android.jar"
KS="keystore/callmediafix.jks"

rm -rf build && mkdir -p build/classes build/dex build/gen

"$BT/aapt2.exe" compile --dir res -o build/res.zip
"$BT/aapt2.exe" link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml \
  --java build/gen build/res.zip

javac --release 11 -encoding UTF-8 -Xlint:-options -classpath "$JAR" -d build/classes \
  $(find src build/gen -name '*.java')

"$BT/d8.bat" --release --min-api 31 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')

cp build/base.apk build/unsigned.apk
(cd build/dex && "$BT/aapt.exe" add ../unsigned.apk classes.dex >/dev/null)

"$BT/zipalign.exe" -f -p 4 build/unsigned.apk build/aligned.apk

if [ ! -f "$KS" ]; then
  mkdir -p keystore
  "/c/Program Files/Java/jdk-21.0.12/bin/keytool.exe" -genkeypair -keystore "$KS" -alias callmediafix \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass callmediafix -keypass callmediafix -dname "CN=CallMediaFix" >/dev/null
fi

"$BT/apksigner.bat" sign --ks "$KS" --ks-pass pass:callmediafix --key-pass pass:callmediafix \
  --out CallMediaFix.apk build/aligned.apk
"$BT/apksigner.bat" verify CallMediaFix.apk && echo "Built $(pwd)/CallMediaFix.apk"
