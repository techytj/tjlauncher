#!/usr/bin/env bash
# Builds a signed release and publishes it on GitHub with its checksum file.
# Settings → Updates on the TV refuses any APK that isn't listed in SHA256SUMS-<ver>.txt.
#   tools/release.sh            (version 0.1.<commit count>, from build.sh)
# Signing key: ~/opencode/tjlauncher-android-signing/release.keystore (+ release.pass),
# outside the repo. Every release must use this same key or updates won't install.
set -euo pipefail
cd "$(dirname "$0")/.."
K="${SIGNING_DIR:-$HOME/opencode/tjlauncher-android-signing}"
export KEYSTORE="$K/release.keystore" KS_PASS="$(cat "$K/release.pass")"
export JAVA_HOME="${JAVA_HOME:-$HOME/Android/jdk}"
export BUILD_TOOLS="${BUILD_TOOLS:-36.1.0}" COMPILE_SDK="${COMPILE_SDK:-36}"
[[ -z "$(git status --porcelain)" ]] || { echo "Commit your changes first." >&2; exit 1; }
VER=$(./build.sh | sed -n 's/^Built .*(\(.*\))$/\1/p')
APK="build/tjlauncher-$VER.apk"
cp build/tjlauncher.apk "$APK"
SUMS="build/SHA256SUMS-$VER.txt"
(cd build && sha256sum "tjlauncher-$VER.apk") > "$SUMS"
gh release create "v$VER" "$APK" "$SUMS" --title "TJLauncher $VER" --target "$(git rev-parse HEAD)" \
  --notes "${NOTES:-TJLauncher $VER}"
echo "Released v$VER"
