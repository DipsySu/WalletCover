#!/usr/bin/env bash
# Builds the LSPosed module APK with a JDK 17+ and the Android SDK tools. No Gradle.
#   ./build.sh            development-signed APK, dist/WalletCover.apk
#   ./build.sh --test     also run tests/sql_test.py first (needs Python 3)
# Release signing, dist/release/WalletCover-<version>.apk and its .sha256:
#   KEYSTORE=/path/release.p12 KEY_ALIAS=name ./build.sh
# apksigner asks for the password, unless KEYSTORE_PASSWORD_ENV names an
# environment variable that holds it. The password itself is never an argument.
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd -P)
. "$HERE/scripts/release-info.sh"
SDK=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}}
TOOLS=${BUILD_TOOLS:-$(ls -d "$SDK"/build-tools/* | sort -V | tail -n 1)}
ANDROID_JAR=${ANDROID_JAR:-$(ls -d "$SDK"/platforms/android-*/android.jar | sort -V | tail -n 1)}
APP=$HERE/app/src/main
CACHE=$HERE/.build
API=$CACHE/deps/api-82.jar
API_SHA256=f48c635f1c7469fdec0e00ad2ea0b7a6b2f5b55065784a35b7ca3a84615e8e25
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

sha256() { if command -v sha256sum >/dev/null; then sha256sum "$1"; else shasum -a 256 "$1"; fi | cut -d ' ' -f 1; }
fail() { echo "$1" >&2; exit 1; }

if [ -n "${KEYSTORE:-}" ]; then
    [ -n "${KEY_ALIAS:-}" ] || fail "KEY_ALIAS is required with KEYSTORE."
    [ -f "$KEYSTORE" ] || fail "KEYSTORE is not a file."
    KEYSTORE=$(cd "$(dirname "$KEYSTORE")" && pwd -P)/$(basename "$KEYSTORE")
    case $KEYSTORE in "$HERE"/*) fail "Use a release keystore outside this repository." ;; esac
    SIGNER=(--ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS")
    if [ -n "${KEYSTORE_PASSWORD_ENV:-}" ]; then
        [[ $KEYSTORE_PASSWORD_ENV =~ ^[A-Za-z_][A-Za-z0-9_]*$ ]] && [ -n "${!KEYSTORE_PASSWORD_ENV:-}" ] ||
            fail "KEYSTORE_PASSWORD_ENV must name a non-empty environment variable."
        SIGNER+=(--ks-pass "env:$KEYSTORE_PASSWORD_ENV")
    fi
    OUT=$HERE/dist/release/$RELEASE_APK
else
    [ -z "${KEY_ALIAS:-}${KEYSTORE_PASSWORD_ENV:-}" ] || fail "Set KEYSTORE to use a release key."
    OUT=$HERE/dist/WalletCover.apk
fi

if [ "${1:-}" = "--test" ]; then python3 -B "$HERE/tests/sql_test.py"; fi

grep -q "VERSION = \"$RELEASE_VERSION\"" "$APP/java/io/github/dipsysu/walletcover/Contract.java" ||
    fail "Contract.VERSION does not match the manifest versionName $RELEASE_VERSION."
mkdir -p "$CACHE/deps" "$WORK/classes" "$WORK/dex" "$WORK/gen" "$(dirname "$OUT")"

# This JAR is only on the compiler classpath. LSPosed provides its implementation.
if [ ! -f "$API" ]; then
    curl -fsSL --max-time 60 -o "$WORK/api.jar" https://api.xposed.info/de/robv/android/xposed/api/82/api-82.jar
    [ "$(sha256 "$WORK/api.jar")" = "$API_SHA256" ] || fail "Xposed 82 JAR hash mismatch."
    cp "$WORK/api.jar" "$API"
fi
[ "$(sha256 "$API")" = "$API_SHA256" ] || fail "Unexpected Xposed 82 JAR at $API"

"$TOOLS/aapt2" compile --dir "$APP/res" -o "$WORK/res.zip"
"$TOOLS/aapt2" link -o "$WORK/module.apk" -I "$ANDROID_JAR" --manifest "$APP/AndroidManifest.xml" \
    -A "$APP/assets" --java "$WORK/gen" "$WORK/res.zip"
find "$APP/java" "$WORK/gen" -name '*.java' > "$WORK/sources.txt"
javac --release 17 -proc:none -encoding UTF-8 -Xlint:-options -classpath "$ANDROID_JAR:$API" \
    -d "$WORK/classes" @"$WORK/sources.txt"
jar --create --file "$WORK/module.jar" --no-manifest -C "$WORK/classes" .
"$TOOLS/d8" --release --min-api 33 --lib "$ANDROID_JAR" --classpath "$API" --output "$WORK/dex" "$WORK/module.jar"

ENTRY=$(tr -d '[:space:]' < "$APP/assets/xposed_init" | tr . /)
TYPES=$("$TOOLS/dexdump" "$WORK/dex/classes.dex" | grep 'Class descriptor')
grep -q "L$ENTRY;" <<< "$TYPES" || fail "Missing Xposed entry in DEX."
if grep -q 'Lde/robv/android/xposed/' <<< "$TYPES"; then fail "Xposed API bundled by mistake."; fi

jar --update --file "$WORK/module.apk" --no-compress -C "$WORK/dex" classes.dex
"$TOOLS/zipalign" -f 4 "$WORK/module.apk" "$WORK/aligned.apk"

if [ -z "${KEYSTORE:-}" ]; then
    # Local debug key only, kept outside the repository. Updates must be signed with the same key.
    # The directory name predates this repository. Moving the key would break updates of installed builds.
    KEY=${XDG_DATA_HOME:-$HOME/.local/share}/x9p-ksu-modules/signing/development.p12
    if [ ! -f "$KEY" ]; then
        mkdir -p "$(dirname "$KEY")"
        keytool -genkeypair -storetype PKCS12 -keystore "$KEY" -storepass android -keypass android \
            -alias x9p-dev -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=x9p-ksu-modules Local Development'
    fi
    SIGNER=(--ks "$KEY" --ks-key-alias x9p-dev --ks-pass pass:android)
fi
"$TOOLS/apksigner" sign "${SIGNER[@]}" --v4-signing-enabled false --out "$WORK/signed.apk" "$WORK/aligned.apk"
"$TOOLS/apksigner" verify "$WORK/signed.apk"
"$TOOLS/zipalign" -c 4 "$WORK/signed.apk"
# No pipe into head: under pipefail a closed pipe would fail the build.
BADGING=$("$TOOLS/aapt2" dump badging "$WORK/signed.apk")
case ${BADGING%%$'\n'*} in "package: name='$RELEASE_PACKAGE' "*) ;; *) fail "Signed APK application ID mismatch." ;; esac

CERT=$(JAVA_TOOL_OPTIONS=-Duser.language=en "$TOOLS/apksigner" verify --print-certs "$WORK/signed.apk" 2>/dev/null |
    sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
if [ -n "${KEYSTORE:-}" ]; then
    # A release must come from the pinned key, once one is recorded in scripts/release-info.sh.
    if [ -n "$RELEASE_CERT_SHA256" ] && [ "$CERT" != "$RELEASE_CERT_SHA256" ]; then
        fail "Signed by a different key than the pinned release certificate."
    fi
    cp "$WORK/signed.apk" "$OUT"
    echo "$(sha256 "$OUT")  $RELEASE_APK" > "$OUT.sha256"
else
    cp "$WORK/signed.apk" "$OUT"
    echo "Local development signature. For a release build set KEYSTORE and KEY_ALIAS."
fi
echo "Version: $RELEASE_VERSION ($RELEASE_CODE)"
echo "APK: $OUT"
echo "SHA256: $(sha256 "$OUT")"
echo "Certificate SHA-256: $CERT"
