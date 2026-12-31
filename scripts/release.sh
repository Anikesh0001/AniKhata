#!/usr/bin/env bash
# Publish an update that installed copies of AniKhata will offer to install.
#
#   scripts/release.sh 1.1.0 "What is new, in a line or two"
#
# Runs the tests, builds and checks the signed APK, commits, tags, pushes and
# creates the GitHub release. Nothing is published if an earlier step fails.
set -euo pipefail
VERSION="${1:?usage: scripts/release.sh <version> \"notes\"}"
NOTES="${2:?say what is new, people see it in the app}"
REPO="Anikesh0001/AniKhata"
# The key's certificate. A release signed with any other key cannot be installed as an update.
CERT="bf7da8519b3cdda60924367fb30f969105c841d5fa59b099389b1e7f75ba3b4b"
cd "$(dirname "$0")/.."
G=app/build.gradle.kts
[[ "$VERSION" =~ ^[0-9]+(\.[0-9]+){1,2}$ ]] || { echo "version must look like 1.1.0" >&2; exit 1; }
[[ -f keystore.properties ]] || { echo "keystore.properties is missing (a copy is in ~/anikhata-keys)" >&2; exit 1; }
[[ -z "$(git status --porcelain)" ]] || { echo "commit your changes first" >&2; exit 1; }
git rev-parse "v$VERSION" >/dev/null 2>&1 && { echo "v$VERSION already exists" >&2; exit 1; }

trap 'git checkout -- "$G"' ERR
CODE=$(( $(grep -oP 'versionCode = \K\d+' "$G") + 1 ))
sed -i -E "s/versionCode = [0-9]+/versionCode = $CODE/; s/versionName = \"[^\"]*\"/versionName = \"$VERSION\"/" "$G"
./gradlew :app:testDebugUnitTest :app:assembleRelease --console=plain -q

SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
APK=app/build/outputs/apk/release/app-release.apk
SIGNED=$("$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)/apksigner" verify --print-certs "$APK" | grep -oP 'SHA-256 digest: \K\w+' | head -1)
[[ "$SIGNED" == "$CERT" ]] || { echo "signed with the wrong key: $SIGNED" >&2; false; }
mkdir -p dist && cp "$APK" "dist/AniKhata-$VERSION.apk"

git commit -qam "release: AniKhata $VERSION" --allow-empty
trap - ERR
git tag "v$VERSION"
git push -q origin HEAD "v$VERSION"
gh release create "v$VERSION" "dist/AniKhata-$VERSION.apk" --repo "$REPO" --title "AniKhata $VERSION" --notes "$NOTES"
