#!/usr/bin/env bash
# Builds, signs, verifies, and audits the standalone Duolio release APK.
# Requires DUOLIO_RELEASE_STORE_FILE, DUOLIO_RELEASE_STORE_PASSWORD,
# DUOLIO_RELEASE_KEY_ALIAS, and DUOLIO_RELEASE_KEY_PASSWORD in the environment.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$REPO_ROOT"

# Load local Android SDK / JDK toolchain paths cleanly.
set +u
source "$REPO_ROOT/tools/dev-env.sh"
set -u

missing=()
for var in \
    DUOLIO_RELEASE_STORE_FILE \
    DUOLIO_RELEASE_STORE_PASSWORD \
    DUOLIO_RELEASE_KEY_ALIAS \
    DUOLIO_RELEASE_KEY_PASSWORD; do
    if [ -z "${!var:-}" ]; then
        missing+=("$var")
    fi
done

if [ "${#missing[@]}" -ne 0 ]; then
    echo "ERROR: Missing required release signing environment variables: ${missing[*]}" >&2
    echo "Set DUOLIO_RELEASE_STORE_FILE, DUOLIO_RELEASE_STORE_PASSWORD, DUOLIO_RELEASE_KEY_ALIAS, and DUOLIO_RELEASE_KEY_PASSWORD outside the repository before running tools/build-release.sh." >&2
    exit 1
fi

KEYSTORE_PATH="$(readlink -f "$DUOLIO_RELEASE_STORE_FILE")"
REPO_REAL="$(readlink -f "$REPO_ROOT")"
if [[ "$KEYSTORE_PATH" == "$REPO_REAL"/* ]]; then
    echo "ERROR: DUOLIO_RELEASE_STORE_FILE must reside strictly outside the repository ($REPO_REAL)." >&2
    exit 1
fi
if [ ! -f "$KEYSTORE_PATH" ] || [ ! -r "$KEYSTORE_PATH" ]; then
    echo "ERROR: DUOLIO_RELEASE_STORE_FILE does not point to a readable file: $KEYSTORE_PATH" >&2
    exit 1
fi

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -n "$SDK_ROOT" ] && [ -d "$SDK_ROOT/build-tools" ]; then
    BUILD_TOOLS_DIR="$(find "$SDK_ROOT/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n 1)"
else
    BUILD_TOOLS_DIR=""
fi

AAPT2="${BUILD_TOOLS_DIR:+$BUILD_TOOLS_DIR/aapt2}"
APKSIGNER="${BUILD_TOOLS_DIR:+$BUILD_TOOLS_DIR/apksigner}"
[ -n "$AAPT2" ] && [ -x "$AAPT2" ] || AAPT2="$(command -v aapt2 || true)"
[ -n "$APKSIGNER" ] && [ -x "$APKSIGNER" ] || APKSIGNER="$(command -v apksigner || true)"

if [ -z "$AAPT2" ] || [ ! -x "$AAPT2" ]; then
    echo "ERROR: aapt2 not found in Android SDK build-tools or PATH." >&2
    exit 1
fi
if [ -z "$APKSIGNER" ] || [ ! -x "$APKSIGNER" ]; then
    echo "ERROR: apksigner not found in Android SDK build-tools or PATH." >&2
    exit 1
fi

./gradlew :app:assembleRelease

RAW_APK="$REPO_ROOT/app/build/outputs/apk/release/app-release.apk"
if [ ! -f "$RAW_APK" ]; then
    echo "ERROR: Expected release APK not found at $RAW_APK" >&2
    exit 1
fi

BADGING="$("$AAPT2" dump badging "$RAW_APK")"
PKG_LINE="$(echo "$BADGING" | grep -m 1 '^package:' || true)"
VERSION_NAME="$(echo "$PKG_LINE" | sed -n "s/.* versionName='\([^']*\)'.*/\1/p")"
VERSION_CODE="$(echo "$PKG_LINE" | sed -n "s/.* versionCode='\([^']*\)'.*/\1/p")"
APP_ID="$(echo "$PKG_LINE" | sed -n "s/.* name='\([^']*\)'.*/\1/p")"
APP_LABEL="$(echo "$BADGING" | sed -n "s/^application-label:'\([^']*\)'.*/\1/p" | head -n 1)"

if [ -z "$VERSION_NAME" ]; then
    echo "ERROR: Failed to extract versionName from $RAW_APK" >&2
    exit 1
fi

OUT_NAME="Duolio-v${VERSION_NAME}-release.apk"
if echo "$OUT_NAME" | grep -qiE 'debug|dev|unsigned'; then
    echo "ERROR: Output APK filename must not contain debug, dev, or unsigned: $OUT_NAME" >&2
    exit 1
fi

OUT_APK="$REPO_ROOT/app/build/outputs/apk/release/$OUT_NAME"
cp -f "$RAW_APK" "$OUT_APK"

echo "=== Forensic Check 1: Cryptographic Signature Verification ==="
SIG_OUTPUT="$("$APKSIGNER" verify --verbose --print-certs "$OUT_APK")"
echo "$SIG_OUTPUT"
if ! echo "$SIG_OUTPUT" | grep -qE "Verified using v[23] scheme \(APK Signature Scheme v[23]\): true"; then
    echo "ERROR: APK Signature Scheme v2/v3 not verified." >&2
    exit 1
fi
if ! echo "$SIG_OUTPUT" | grep -q "CN=Duolio"; then
    echo "ERROR: APK certificate DN does not belong to Duolio." >&2
    exit 1
fi
CERT_SHA256="$(echo "$SIG_OUTPUT" | grep -m 1 "Signer #1 certificate SHA-256 digest:" | awk '{print $NF}')"

echo "=== Forensic Check 2: Package Identity ==="
if [ "$APP_ID" != "com.duolio.launcher" ] || [ "$APP_LABEL" != "Duolio" ]; then
    echo "ERROR: Unexpected identity: applicationId='$APP_ID', appLabel='$APP_LABEL'" >&2
    exit 1
fi
echo "OK: applicationId=$APP_ID, appLabel=$APP_LABEL, versionName=$VERSION_NAME, versionCode=$VERSION_CODE"

echo "=== Forensic Check 3: Non-Debuggable Production Flag ==="
if echo "$BADGING" | grep -q "application-debuggable"; then
    echo "ERROR: Production APK must NOT have application-debuggable flag!" >&2
    exit 1
fi
echo "OK: application-debuggable is absent."

echo "=== Forensic Check 4: Zero Dev Assets ==="
if python3 -m zipfile -l "$OUT_APK" | grep -q "assets/dev-build.json"; then
    echo "ERROR: Production APK must NOT ship assets/dev-build.json!" >&2
    exit 1
fi
echo "OK: assets/dev-build.json is absent."

echo "=== Forensic Check 5: Zero Colliding Folio Providers / Affinities ==="
XML_MANIFEST="$("$AAPT2" dump xmltree "$OUT_APK" --file AndroidManifest.xml)"
if ! echo "$XML_MANIFEST" | grep -q "com.duolio.launcher.buttons" || ! echo "$XML_MANIFEST" | grep -q "com.duolio.launcher.reports"; then
    echo "ERROR: Missing expected com.duolio.launcher.* ContentProvider authorities." >&2
    exit 1
fi
if echo "$XML_MANIFEST" | grep -E "authorities|taskAffinity" | grep -q "com\.mccal\.folio"; then
    echo "ERROR: Found colliding com.mccal.folio.* authority or taskAffinity in AndroidManifest.xml!" >&2
    exit 1
fi
echo "OK: Provider authorities and taskAffinities cleanly isolated to com.duolio.launcher."

SIZE_MB="$(awk "BEGIN { printf \"%.2f\", $(wc -c < "$OUT_APK") / 1048576 }")"
echo "=== Production Release APK Ready ==="
echo "Path:         $OUT_APK"
echo "Size:         ${SIZE_MB} MB"
echo "Package ID:   $APP_ID"
echo "App Label:    $APP_LABEL"
echo "Version:      $VERSION_NAME ($VERSION_CODE)"
echo "Cert SHA-256: $CERT_SHA256"
