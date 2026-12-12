#!/usr/bin/env bash
# ==============================================================================
# Venom AI — Termux Setup, Optional ONNX Bundler & GitHub Release Publisher
# Repository: https://github.com/mdshahiid09-bit/venom-ai
# Release   : v1.0.189 (Build 167) — Owner Mode Voice Guardian
# ==============================================================================
# Usage:
#   bash termux_setup_and_publish.sh                 # Lightweight APK (in-app 1-tap ONNX download)
#   bash termux_setup_and_publish.sh --bundle-models # Pre-bundle silero_vad.onnx + nemo_en_titanet_small.onnx into assets/
# ==============================================================================

set -u

REPO_DIR="$(pwd)"
ASSETS_DIR="$REPO_DIR/app/src/main/assets"
SILERO_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx"
TITANET_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/nemo_en_titanet_small.onnx"
VERSION_TAG="v1.0.189"
BUNDLE_MODELS=false

for arg in "$@"; do
  if [ "$arg" = "--bundle-models" ]; then
    BUNDLE_MODELS=true
  fi
done

echo "============================================================"
echo " Venom AI Release Helper ($VERSION_TAG)"
echo " Working Dir: $REPO_DIR"
echo "============================================================"

if [ ! -f "$REPO_DIR/app/build.gradle.kts" ]; then
  echo "[ERROR] app/build.gradle.kts not found. Run this script from the venom-ai repo root."
  return 1 2>/dev/null || exit 1
fi

if [ "$BUNDLE_MODELS" = true ]; then
  echo "[1/4] Downloading official open-source ONNX models into app/src/main/assets/ ..."
  mkdir -p "$ASSETS_DIR"
  curl -fL --retry 3 "$SILERO_URL" -o "$ASSETS_DIR/silero_vad.onnx"
  if [ $? -ne 0 ]; then
    echo "[ERROR] Failed to download silero_vad.onnx"
    return 1 2>/dev/null || exit 1
  fi
  curl -fL --retry 3 "$TITANET_URL" -o "$ASSETS_DIR/nemo_en_titanet_small.onnx"
  if [ $? -ne 0 ]; then
    echo "[ERROR] Failed to download nemo_en_titanet_small.onnx"
    return 1 2>/dev/null || exit 1
  fi
  ls -lh "$ASSETS_DIR/silero_vad.onnx" "$ASSETS_DIR/nemo_en_titanet_small.onnx"
else
  echo "[1/4] Skipping asset pre-bundling (in-app 1-tap ONNX download active; APK stays lightweight)."
  echo "      Tip: Pass --bundle-models if you want to embed .onnx files directly in the APK."
fi

echo "[2/4] Checking git status..."
git status -s

echo "[3/4] Staging, committing, and pushing to origin main (triggers GitHub Actions Release APK + In-App Update)..."
git add -A
git commit -m "feat(voice-guardian): add 100% free offline ONNX Owner Mode Voice Guardian ($VERSION_TAG)" || echo "[INFO] Nothing new to commit."
git push origin main

if [ $? -eq 0 ]; then
  echo "[4/4] Push complete! GitHub Actions (.github/workflows/build-release.yml) will automatically:"
  echo "      1. Build signed Release APK for $VERSION_TAG"
  echo "      2. Publish GitHub Release $VERSION_TAG"
  echo "      3. Trigger Venom AI In-App Update check on installed devices."
  if command -v gh >/dev/null 2>&1; then
    echo "      Watching latest GitHub Actions run..."
    gh run list --limit 3
  fi
else
  echo "[ERROR] git push failed. Check your GitHub credentials/network in Termux."
fi
