#!/usr/bin/env bash
# Builds the APK with plain SDK tools (no Gradle, no Kotlin).
# Needs JDK 17+ and an Android SDK (any build-tools + platform >= 35).
#   SDK:  $ANDROID_HOME, else ~/.androidtools/sdk
#   JDK:  $JAVA_HOME, else ~/.androidtools/jdk-*, else javac on PATH
# Signs with keystore/$KEY.jks (created on first build; never committed).
# Output: build/$NAME-<versionName>.apk
set -euo pipefail
cd "$(dirname "$0")"

NAME=CallMediaFix
KEY=callmediafix
# Optional override of the signing key (path, store password), e.g. to keep an existing signature:
# (none: keystore/callmediafix.jks)

SDK="${ANDROID_HOME:-$HOME/.androidtools/sdk}"
BT="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"
JAR="$(ls -d "$SDK"/platforms/android-* | sort -V | tail -1)/android.jar"
if [ -z "${JAVA_HOME:-}" ] && ls -d "$HOME"/.androidtools/jdk-* >/dev/null 2>&1; then
  export JAVA_HOME="$(ls -d "$HOME"/.androidtools/jdk-* | tail -1)"
fi
JBIN="${JAVA_HOME:+$JAVA_HOME/bin/}"
win() { if command -v cygpath >/dev/null; then cygpath -w "$1"; else echo "$1"; fi; }
bat() { if [ -f "$1.bat" ]; then cmd //c "$(win "$1.bat")" "${@:2}"; else "$1" "${@:2}"; fi; }

VER=$(grep -o 'versionName="[^"]*"' AndroidManifest.xml | cut -d'"' -f2)
OUT="build/$NAME-$VER.apk"
rm -rf build && mkdir -p build/classes build/dex build/gen

"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml --java build/gen build/res.zip

"${JBIN}javac" --release 11 -encoding UTF-8 -nowarn -Xlint:-options -classpath "$(win "$JAR")" \
    -d build/classes $(find src build/gen -name '*.java')

bat "$BT/d8" --release --min-api 31 --lib "$(win "$JAR")" --output "$(win build/dex)" \
    $(find build/classes -name '*.class')

cp build/base.apk build/unsigned.apk
(cd build/dex && "$BT/aapt" add ../unsigned.apk classes.dex >/dev/null)
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk

KS="${KS:-keystore/$KEY.jks}"; KS_PASS="${KS_PASS:-$KEY}"
if [ ! -f "$KS" ]; then
  mkdir -p keystore
  "${JBIN}keytool" -genkeypair -keystore "$KS" -alias "$KEY" -keyalg RSA -keysize 3072 \
    -validity 10000 -storepass "$KS_PASS" -keypass "$KS_PASS" -dname "CN=$NAME" >/dev/null
fi
bat "$BT/apksigner" sign --ks "$(win "$KS")" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
    --out "$(win "$OUT")" "$(win build/aligned.apk)"
echo "Built $OUT"
