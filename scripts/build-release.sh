#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="$ROOT/.local/tsuyu-signing.env"
if [[ ! -f "$ENV_FILE" ]]; then
  echo "No local signing key configured. Run scripts/create-signing-key.sh first." >&2
  exit 1
fi
# shellcheck disable=SC1090
source "$ENV_FILE"
if [[ "$ANDROID_KEYSTORE_FILE" != /* ]]; then
  ANDROID_KEYSTORE_FILE="$ROOT/$ANDROID_KEYSTORE_FILE"
fi
export ANDROID_KEYSTORE_FILE ANDROID_KEYSTORE_PASSWORD ANDROID_KEY_ALIAS ANDROID_KEY_PASSWORD

if [[ ! -f "$ANDROID_KEYSTORE_FILE" ]]; then
  echo "Signing keystore not found: $ANDROID_KEYSTORE_FILE" >&2
  exit 1
fi
openssl pkcs12 -in "$ANDROID_KEYSTORE_FILE" -noout -passin "pass:$ANDROID_KEYSTORE_PASSWORD" >/dev/null

if [[ $# -gt 0 ]]; then
  version="$1"
else
  latest_tag="$(git -C "$ROOT" tag --list 'v[0-9]*' --sort=-version:refname | head -n 1 || true)"
  if [[ -n "$latest_tag" ]]; then
    version="$(python3 "$ROOT/scripts/release_version.py" --version "${latest_tag#v}" --next)"
  else
    version="$(python3 "$ROOT/scripts/release_version.py" --current "$ROOT/android/app/build.gradle")"
  fi
fi
version_code="$(python3 "$ROOT/scripts/release_version.py" --version "$version" --code)"

"$ROOT/android/gradlew" --no-daemon --stacktrace -p "$ROOT/android" :app:assembleRelease \
  -PappVersionName="$version" -PappVersionCode="$version_code"

APK_DIR="$ROOT/android/app/build/outputs/apk/release"
APK="$(find "$APK_DIR" -maxdepth 1 -type f -name '*.apk' -print -quit)"
if [[ -z "$APK" ]]; then
  echo "Gradle produced no APK in $APK_DIR" >&2
  exit 1
fi

APKSIGNER="$(command -v apksigner || true)"
if [[ -z "$APKSIGNER" && -n "${ANDROID_HOME:-}" && -x "$ANDROID_HOME/build-tools/36.0.0/apksigner" ]]; then
  APKSIGNER="$ANDROID_HOME/build-tools/36.0.0/apksigner"
fi
if [[ -z "$APKSIGNER" ]]; then
  echo "apksigner was not found; install Android build-tools 36.0.0 to verify the release." >&2
  exit 1
fi
"$APKSIGNER" verify --verbose --print-certs "$APK"

size="$(stat -c '%s' "$APK")"
if (( size > 5000000 )); then
  echo "Release APK is $size bytes; the required limit is 5,000,000 bytes." >&2
  exit 1
fi

mkdir -p "$ROOT/handoff"
APK_OUT="$ROOT/handoff/TSUYU-v${version}.apk"
ZIP_OUT="$ROOT/handoff/TSUYU-v${version}.zip"
cp "$APK" "$APK_OUT"
python3 "$ROOT/scripts/package_handoff.py" \
  --version "$version" \
  --apk "$APK_OUT" \
  --output "$ZIP_OUT"

echo "Release APK: $APK_OUT ($size bytes)"
echo "Source + APK + private update key bundle: $ZIP_OUT"
echo "Keep the ZIP/private key securely backed up. Never publish the signing material."
