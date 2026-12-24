#!/usr/bin/env bash
# Periksa APK rilis dan cetak perintah gh release. Tidak mengunggah apa pun.
set -euo pipefail
cd "$(dirname "$0")/.."
TAG="${1:-}"
if [[ ! "$TAG" =~ ^v[0-9]+\.[0-9]+(\.[0-9]+)?$ ]]; then
  echo "Pakai: bash scripts/prepare-release.sh v1.4" >&2
  exit 1
fi
APK="CA-Muse-debug.apk"
if [ ! -f "$APK" ]; then
  echo "APK belum ada. Jalankan bash build.sh dulu." >&2
  exit 1
fi
export JAVA_HOME="$PWD/tools/jdk17"
export PATH="$JAVA_HOME/bin:$PATH"
BT="tools/sdk/build-tools/34.0.0"
"$BT/apksigner" verify "$APK"
"$BT/aapt" dump badging "$APK" | head -5
ls -lh "$APK"
sha256sum "$APK"
echo
echo "Unggah manual sebagai asset rilis $TAG bernama CA-Muse-debug.apk,"
echo "atau bila gh sudah login sebagai pemilik repo:"
echo "gh release create $TAG $APK --repo mistery-arch/ca-muse --title \"CA Muse $TAG\" --notes \"Catatan rilis\""
