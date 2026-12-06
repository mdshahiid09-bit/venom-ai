#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# Venom Ai — Publish New Forced Update to GitHub Releases
# Usage: ./scripts/publish_update.sh <version_name> <version_code> "<changelog>"
# Example: ./scripts/publish_update.sh 1.0.1 2 "Improved live audio latency"
# ==============================================================================

if [ $# -lt 2 ]; then
  echo "Usage: $0 <version_name> <version_code> [commit_message]"
  echo "Example: $0 1.0.1 2 \"New modular features and audio improvements\""
  exit 1
fi

VERSION_NAME="$1"
VERSION_CODE="$2"
MESSAGE="${3:-Release v${VERSION_NAME}}"
TAG="v${VERSION_NAME}"

sed -i "s/versionCode = [0-9]*/versionCode = ${VERSION_CODE}/" app/build.gradle.kts
sed -i "s/versionName = \"[^\"]*\"/versionName = \"${VERSION_NAME}\"/" app/build.gradle.kts

git add .
git commit -m "release: ${TAG} — ${MESSAGE}"
git push origin main
git tag -f "$TAG"
git push -f origin "$TAG"

echo ""
echo "Triggered GitHub Actions build & release for ${TAG}!"
echo "Once published, all installed Venom Ai apps will show the full-screen forced update."
