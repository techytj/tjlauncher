#!/usr/bin/env bash
# Builds TJLauncher without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
#   ./build.sh   ->  build/tjlauncher.apk
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
BT="$SDK/build-tools/${BUILD_TOOLS:-34.0.0}"
JAR="$SDK/platforms/android-${COMPILE_SDK:-34}/android.jar"
if [[ -z "${JAVA_HOME:-}" ]] && command -v mise >/dev/null; then
  JAVA_HOME="$(mise where java@temurin-17 2>/dev/null || true)"
fi
[[ -n "${JAVA_HOME:-}" ]] && export PATH="$JAVA_HOME/bin:$PATH"

VERSION_CODE="${VERSION_CODE:-$(git rev-list --count HEAD 2>/dev/null || echo 1)}"
VERSION_NAME="${VERSION_NAME:-0.1.$VERSION_CODE}"

OUT=build
rm -rf "$OUT"; mkdir -p "$OUT"/{res,gen,classes,dex}

# Generated PNG assets (banner + launcher icon)
java tools/GenAssets.java res

MANIFEST=AndroidManifest.xml

"$BT/aapt2" compile --dir res -o "$OUT/res/res.zip"
"$BT/aapt2" link -o "$OUT/app.unsigned.apk" -I "$JAR" --manifest "$MANIFEST" \
  --java "$OUT/gen" --min-sdk-version 28 --target-sdk-version 30 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" "$OUT/res/res.zip"

javac -nowarn -Xlint:-options -source 11 -target 11 -encoding UTF-8 -classpath "$JAR" -d "$OUT/classes" \
  $(find src "$OUT/gen" -name '*.java')
"$BT/d8" --release --min-api 28 --lib "$JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
(cd "$OUT/dex" && zip -q ../app.unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/app.unsigned.apk" "$OUT/app.aligned.apk"

KS="${KEYSTORE:-keystore/debug.jks}"
if [[ ! -f "$KS" ]]; then
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias tjlauncher \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=TJLauncher Debug" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:${KS_PASS:-android}" --key-pass "pass:${KS_PASS:-android}" \
  --out "$OUT/tjlauncher.apk" "$OUT/app.aligned.apk"
echo "Built $OUT/tjlauncher.apk ($VERSION_NAME)"
