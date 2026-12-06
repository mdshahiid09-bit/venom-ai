#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# Venom Ai — 100% Automated CLI Setup, Keystore, Public Repo, Secrets & Release
# Works directly in Termux (Android) or Linux/macOS shells.
# ==============================================================================

REPO_NAME="${1:-venom-ai}"
INITIAL_TAG="${2:-v1.0.0}"
KEYSTORE_PATH="./venom-release.jks"
KEY_ALIAS="venom_release_key"

echo "==> [1/7] Checking required CLI tools (git, gh, keytool)..."
for cmd in git gh keytool base64; do
  if ! command -v "$cmd" >/dev/null 2>&1; then
    echo "Missing required tool: $cmd"
    echo "On Termux install with: pkg install git gh openjdk-17 coreutils"
    exit 1
  fi
done

echo "==> [2/7] Checking GitHub CLI authentication..."
if ! gh auth status >/dev/null 2>&1; then
  echo "Not logged in to GitHub. Launching interactive CLI sign-in..."
  gh auth login --web --git-protocol https
fi

GH_USER="$(gh api user -q .login)"
echo "Authenticated as GitHub user: $GH_USER"

echo "==> [3/7] Updating gradle.properties with GitHub owner/repo..."
sed -i "s/^VENOM_GITHUB_OWNER=.*/VENOM_GITHUB_OWNER=${GH_USER}/" gradle.properties
sed -i "s/^VENOM_GITHUB_REPO=.*/VENOM_GITHUB_REPO=${REPO_NAME}/" gradle.properties

echo "==> [4/7] Generating Android Release Keystore..."
if [ ! -f "$KEYSTORE_PATH" ]; then
  read -rsp "Enter new Keystore Password (min 6 chars): " KEYSTORE_PASSWORD
  echo ""
  read -rsp "Confirm Keystore Password: " KEYSTORE_PASSWORD_CONFIRM
  echo ""
  if [ "$KEYSTORE_PASSWORD" != "$KEYSTORE_PASSWORD_CONFIRM" ] || [ ${#KEYSTORE_PASSWORD} -lt 6 ]; then
    echo "Error: Passwords did not match or were shorter than 6 characters."
    exit 1
  fi
  KEY_PASSWORD="$KEYSTORE_PASSWORD"

  keytool -genkeypair -v \
    -keystore "$KEYSTORE_PATH" \
    -storetype PKCS12 \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -alias "$KEY_ALIAS" \
    -storepass "$KEYSTORE_PASSWORD" \
    -keypass "$KEY_PASSWORD" \
    -dname "CN=Venom Ai, OU=Mobile, O=Venom Ai, L=Patna, S=Bihar, C=IN"
  echo "Keystore created at $KEYSTORE_PATH (kept out of git via .gitignore)."
else
  echo "Existing keystore found at $KEYSTORE_PATH."
  read -rsp "Enter existing Keystore Password: " KEYSTORE_PASSWORD
  echo ""
  KEY_PASSWORD="$KEYSTORE_PASSWORD"
fi

echo "==> [5/7] Creating Public GitHub Repository ($GH_USER/$REPO_NAME)..."
if [ ! -d ".git" ]; then
  git init -b main
fi

if ! gh repo view "$GH_USER/$REPO_NAME" >/dev/null 2>&1; then
  gh repo create "$GH_USER/$REPO_NAME" --public --source=. --remote=origin
else
  git remote remove origin >/dev/null 2>&1 || true
  git remote add origin "https://github.com/$GH_USER/$REPO_NAME.git"
fi

echo "==> [6/7] Uploading Keystore Secrets to GitHub Actions..."
base64 "$KEYSTORE_PATH" | tr -d '\n' | gh secret set KEYSTORE_BASE64 --repo "$GH_USER/$REPO_NAME"
printf "%s" "$KEYSTORE_PASSWORD" | gh secret set KEYSTORE_PASSWORD --repo "$GH_USER/$REPO_NAME"
printf "%s" "$KEY_ALIAS" | gh secret set KEY_ALIAS --repo "$GH_USER/$REPO_NAME"
printf "%s" "$KEY_PASSWORD" | gh secret set KEY_PASSWORD --repo "$GH_USER/$REPO_NAME"

echo "==> [7/7] Committing, Pushing & Triggering First Debug + Release APK Build ($INITIAL_TAG)..."
git add .
git commit -m "feat: initial Venom Ai enterprise release ($INITIAL_TAG)" || true
git push -u origin main
git tag -f "$INITIAL_TAG"
git push -f origin "$INITIAL_TAG"

echo ""
echo "========================================================================"
echo "DONE! GitHub Actions is now building VenomAi-debug.apk & VenomAi-release.apk"
echo "Track build live: gh run watch --repo $GH_USER/$REPO_NAME"
echo "Releases page:    https://github.com/$GH_USER/$REPO_NAME/releases"
echo "========================================================================"
