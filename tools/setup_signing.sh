#!/usr/bin/env bash
# Rynpace Local Signing & GitHub Release Secret Helper
# Runs strictly on YOUR local machine (works with keytool OR built-in openssl — no Android Studio or Java needed).
# Never commit generated keystores or passwords to Git.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEFAULT_KEYSTORE="$ROOT_DIR/my-upload-key.jks"
DEFAULT_ALIAS="upload"

usage() {
  cat <<'USAGE'
Usage:
  bash tools/setup_signing.sh generate [keystore_path] [key_alias]
      Generate a new RSA-4096 (25-year) production upload keystore locally
      (uses keytool if present, otherwise built-in openssl — no Java/Android Studio required),
      print its SHA-256 certificate fingerprint, and optionally push secrets
      into your GitHub protected 'release' environment via 'gh'.

  bash tools/setup_signing.sh inspect <keystore_path> [key_alias]
      Print SHA-256 fingerprint and GitHub secret upload commands for an existing keystore.

  bash tools/setup_signing.sh community-keystore [keystore_path] [key_alias]
      Generate a personal self-signing keystore + gitignored keystore.properties
      for compiling Rynpace Community (./gradlew :app:assembleCommunity) from source.
USAGE
}

find_keytool() {
  if [[ "${RYNPACE_USE_OPENSSL:-0}" == "1" ]]; then
    return 1
  fi
  if command -v keytool >/dev/null 2>&1; then
    command -v keytool
    return 0
  fi
  if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/keytool" ]]; then
    echo "$JAVA_HOME/bin/keytool"
    return 0
  fi
  local candidate
  for candidate in /usr/lib/jvm/*/bin/keytool /opt/android-studio/jbr/bin/keytool "$HOME/android-studio/jbr/bin/keytool"; do
    if [[ -x "$candidate" ]]; then
      echo "$candidate"
      return 0
    fi
  done
  return 1
}

generate_keystore() {
  local ks="$1"
  local alias="$2"
  local store_pass="$3"
  local key_pass="$4"
  local dname_keytool="$5"
  local dname_openssl="$6"

  local kt
  if kt="$(find_keytool)"; then
    "$kt" -genkeypair -v \
      -keystore "$ks" \
      -storetype PKCS12 \
      -keyalg RSA \
      -keysize 4096 \
      -validity 9125 \
      -alias "$alias" \
      -storepass "$store_pass" \
      -keypass "$key_pass" \
      -dname "$dname_keytool"
  elif command -v openssl >/dev/null 2>&1; then
    echo "Using built-in openssl to generate PKCS12 Android keystore (no Java required)..."
    local tmpdir
    tmpdir="$(mktemp -d)"
    trap 'rm -rf "$tmpdir"' RETURN
    openssl req -x509 -newkey rsa:4096 -nodes \
      -keyout "$tmpdir/key.pem" -out "$tmpdir/cert.pem" \
      -days 9125 -subj "$dname_openssl" 2>/dev/null
    RYNPACE_KS_PASS="$store_pass" openssl pkcs12 -export \
      -inkey "$tmpdir/key.pem" -in "$tmpdir/cert.pem" \
      -name "$alias" -out "$ks" -passout env:RYNPACE_KS_PASS
  else
    echo "Neither keytool nor openssl was found. Install openssl or openjdk-21-jdk-headless." >&2
    exit 1
  fi
}

print_cert_sha256() {
  local ks="$1"
  local alias="$2"
  local pass="$3"
  local kt
  if kt="$(find_keytool)"; then
    "$kt" -list -v -keystore "$ks" -alias "$alias" -storepass "$pass" 2>/dev/null \
      | awk '/SHA256:/ { gsub(/:/, "", $2); print tolower($2); exit }'
  elif command -v openssl >/dev/null 2>&1; then
    RYNPACE_KS_PASS="$pass" openssl pkcs12 -in "$ks" -clcerts -nokeys -passin env:RYNPACE_KS_PASS 2>/dev/null \
      | openssl x509 -noout -fingerprint -sha256 \
      | sed 's/.*=//; s/://g' \
      | tr '[:upper:]' '[:lower:]'
  else
    echo "Neither keytool nor openssl was found." >&2
    exit 1
  fi
}

cmd="${1:-help}"
shift || true

case "$cmd" in
  generate)
    if ! command -v base64 >/dev/null 2>&1; then
      echo "Missing required command: base64" >&2
      exit 1
    fi
    KS_PATH="${1:-$DEFAULT_KEYSTORE}"
    ALIAS="${2:-$DEFAULT_ALIAS}"
    if [[ -e "$KS_PATH" ]]; then
      echo "Refusing to overwrite existing keystore at $KS_PATH." >&2
      echo "Use 'bash tools/setup_signing.sh inspect \"$KS_PATH\" \"$ALIAS\"' instead." >&2
      exit 1
    fi
    umask 077
    read -rsp "Enter NEW keystore password (min 8 chars): " STORE_PASS; echo
    read -rsp "Confirm keystore password: " STORE_PASS_2; echo
    if [[ "$STORE_PASS" != "$STORE_PASS_2" || ${#STORE_PASS} -lt 8 ]]; then
      echo "Passwords did not match or were shorter than 8 characters." >&2
      exit 1
    fi
    KEY_PASS="$STORE_PASS"
    if find_keytool >/dev/null 2>&1; then
      read -rsp "Enter key password (press Enter to reuse keystore password): " INPUT_KEY_PASS; echo
      KEY_PASS="${INPUT_KEY_PASS:-$STORE_PASS}"
    fi

    generate_keystore "$KS_PATH" "$ALIAS" "$STORE_PASS" "$KEY_PASS" \
      "CN=Rynpace,O=Rynpace,C=US" "/CN=Rynpace/O=Rynpace/C=US"

    SHA256="$(print_cert_sha256 "$KS_PATH" "$ALIAS" "$STORE_PASS")"
    echo
    echo "Created upload keystore: $KS_PATH (alias: $ALIAS)"
    echo "Certificate SHA-256:     $SHA256"
    echo "IMPORTANT: Back up $KS_PATH and its password in a secure offline password manager!"
    echo

    if command -v gh >/dev/null 2>&1; then
      read -rp "Push these signing secrets directly to GitHub environment 'release' using gh? [y/N] " PUSH_GH
      if [[ "${PUSH_GH,,}" == "y" || "${PUSH_GH,,}" == "yes" ]]; then
        base64 -w0 "$KS_PATH" | gh secret set UPLOAD_KEYSTORE_B64 --env release
        printf '%s' "$STORE_PASS" | gh secret set STORE_PASSWORD --env release
        printf '%s' "$KEY_PASS" | gh secret set KEY_PASSWORD --env release
        printf '%s' "$ALIAS" | gh secret set KEY_ALIAS --env release
        printf '%s' "$SHA256" | gh secret set EXPECTED_CERT_SHA256 --env release
        echo "Uploaded 5 signing secrets to GitHub environment 'release'."
        echo "Next: set GOOGLE_PLAY_SERVICE_ACCOUNT_JSON with:"
        echo "  gh secret set GOOGLE_PLAY_SERVICE_ACCOUNT_JSON --env release < /path/to/play-service-account.json"
        exit 0
      fi
    fi

    echo "To configure GitHub Actions manually, set these secrets in Settings -> Environments -> release:"
    echo "  UPLOAD_KEYSTORE_B64   = output of: base64 -w0 \"$KS_PATH\""
    echo "  STORE_PASSWORD        = (your keystore password)"
    echo "  KEY_PASSWORD          = (your key password)"
    echo "  KEY_ALIAS             = $ALIAS"
    echo "  EXPECTED_CERT_SHA256  = $SHA256"
    echo "  GOOGLE_PLAY_SERVICE_ACCOUNT_JSON = contents of your Google Play Service Account JSON"
    ;;

  inspect)
    KS_PATH="${1:?Provide path to existing keystore}"
    ALIAS="${2:-$DEFAULT_ALIAS}"
    read -rsp "Enter keystore password: " STORE_PASS; echo
    SHA256="$(print_cert_sha256 "$KS_PATH" "$ALIAS" "$STORE_PASS")"
    echo "Keystore:            $KS_PATH"
    echo "Alias:               $ALIAS"
    echo "Certificate SHA-256: $SHA256"
    echo "Push to GitHub 'release' env:"
    echo "  base64 -w0 \"$KS_PATH\" | gh secret set UPLOAD_KEYSTORE_B64 --env release"
    echo "  gh secret set KEY_ALIAS --env release --body \"$ALIAS\""
    echo "  gh secret set EXPECTED_CERT_SHA256 --env release --body \"$SHA256\""
    ;;

  community-keystore)
    KS_PATH="${1:-$ROOT_DIR/community-release.jks}"
    ALIAS="${2:-community}"
    if [[ -e "$KS_PATH" ]]; then
      echo "Keystore already exists at $KS_PATH" >&2
      exit 1
    fi
    umask 077
    read -rsp "Enter personal keystore password (min 8 chars): " STORE_PASS; echo
    if [[ ${#STORE_PASS} -lt 8 ]]; then
      echo "Password must be at least 8 characters." >&2
      exit 1
    fi
    generate_keystore "$KS_PATH" "$ALIAS" "$STORE_PASS" "$STORE_PASS" \
      "CN=Rynpace Community,O=Community,C=US" "/CN=Rynpace Community/O=Community/C=US"

    cat > "$ROOT_DIR/keystore.properties" <<EOF
storeFile=$KS_PATH
keyAlias=$ALIAS
storePassword=$STORE_PASS
keyPassword=$STORE_PASS
EOF
    chmod 600 "$ROOT_DIR/keystore.properties"
    echo "Wrote gitignored $ROOT_DIR/keystore.properties."
    echo "Build your self-signed Rynpace Community APK with: ./gradlew :app:assembleCommunity"
    ;;

  help|*)
    usage
    ;;
esac
