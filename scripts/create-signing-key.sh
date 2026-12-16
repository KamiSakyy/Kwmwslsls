#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
KEY_DIR="$ROOT/android/keystore"
LOCAL_DIR="$ROOT/.local"
KEY_FILE="$KEY_DIR/tsuyu-release.p12"
ENV_FILE="$LOCAL_DIR/tsuyu-signing.env"
ALIAS="tsuyu-release"

if [[ -e "$KEY_FILE" || -e "$ENV_FILE" ]]; then
  echo "Signing material already exists; refusing to overwrite it." >&2
  echo "Key: $KEY_FILE" >&2
  echo "Environment: $ENV_FILE" >&2
  exit 1
fi

command -v openssl >/dev/null || { echo 'openssl is required.' >&2; exit 1; }
mkdir -p "$KEY_DIR" "$LOCAL_DIR"
chmod 700 "$KEY_DIR" "$LOCAL_DIR"
work="$(mktemp -d "$LOCAL_DIR/tsuyu-keygen.XXXXXX")"
trap 'rm -rf "$work"' EXIT
password="$(openssl rand -hex 32)"

openssl req -new -x509 -newkey rsa:3072 -nodes -sha256 -days 36500 \
  -keyout "$work/key.pem" \
  -out "$work/certificate.pem" \
  -subj '/CN=TSUYU Android Release/' \
  -addext 'keyUsage=critical,digitalSignature' \
  >/dev/null 2>&1

openssl pkcs12 -export \
  -inkey "$work/key.pem" \
  -in "$work/certificate.pem" \
  -name "$ALIAS" \
  -out "$KEY_FILE" \
  -passout "pass:$password" \
  -macalg sha256

chmod 600 "$KEY_FILE"
cat > "$ENV_FILE" <<EOF
# Private local signing configuration. Never commit this file or upload it as a CI secret.
ANDROID_KEYSTORE_FILE=android/keystore/tsuyu-release.p12
ANDROID_KEYSTORE_PASSWORD=$password
ANDROID_KEY_ALIAS=$ALIAS
ANDROID_KEY_PASSWORD=$password
EOF
chmod 600 "$ENV_FILE"

echo "Created a local PKCS#12 release key at android/keystore/tsuyu-release.p12"
echo "Alias: $ALIAS"
echo "SHA-256 certificate fingerprint:"
openssl x509 -in "$work/certificate.pem" -noout -fingerprint -sha256
echo "Credentials saved with mode 600 in .local/tsuyu-signing.env"
echo "Back up both files securely; the key is required to sign install-as-update releases."
