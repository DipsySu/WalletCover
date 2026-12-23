#!/usr/bin/env bash
# Builds the LSPosed module APK with a JDK 17+ and the Android SDK tools. No Gradle.
#   ./build.sh            development-signed APK in dist/
#   ./build.sh --test     also run tests/sql_test.py first (needs Python 3)
# Release signing: KEYSTORE=/path/release.p12 KEY_ALIAS=name ./build.sh  (apksigner asks for the password)
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd -P)
SDK=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}}
TOOLS=${BUILD_TOOLS:-$(ls -d "$SDK"/build-tools/* | sort -V | tail -n 1)}
ANDROID_JAR=${ANDROID_JAR:-$(ls -d "$SDK"/platforms/android-*/android.jar | sort -V | tail -n 1)}
APP=$HERE/app/src/main
CACHE=$HERE/.build
API=$CACHE/deps/api-82.jar
API_SHA256=f48c635f1c7469fdec0e00ad2ea0b7a6b2f5b55065784a35b7ca3a84615e8e25
OUT=$HERE/dist/WalletCover.apk
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

if [ "${1:-}" = "--test" ]; then python3 -B "$HERE/tests/sql_test.py"; fi

VERSION=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' "$APP/AndroidManifest.xml")
grep -q "VERSION = \"$VERSION\"" "$APP/java/io/github/dipsysu/walletcover/Contract.java" ||
    { echo "Contract.VERSION does not match the manifest versionName $VERSION." >&2; exit 1; }

sha256() { shasum -a 256 "$1" | cut -d ' ' -f 1; }
mkdir -p "$CACHE/deps" "$WORK/classes" "$WORK/dex" "$WORK/gen" "$(dirname "$OUT")"

# This JAR is only on the compiler classpath. LSPosed provides its implementation.
if [ ! -f "$API" ]; then
    curl -fsSL --max-time 60 -o "$WORK/api.jar" https://api.xposed.info/de/robv/android/xposed/api/82/api-82.jar
    [ "$(sha256 "$WORK/api.jar")" = "$API_SHA256" ] || { echo "Xposed 82 JAR hash mismatch." >&2; exit 1; }
    cp "$WORK/api.jar" "$API"
fi
[ "$(sha256 "$API")" = "$API_SHA256" ] || { echo "Unexpected Xposed 82 JAR at $API" >&2; exit 1; }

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
grep -q "L$ENTRY;" <<< "$TYPES" || { echo "Missing Xposed entry in DEX." >&2; exit 1; }
if grep -q 'Lde/robv/android/xposed/' <<< "$TYPES"; then echo "Xposed API bundled by mistake." >&2; exit 1; fi

jar --update --file "$WORK/module.apk" --no-compress -C "$WORK/dex" classes.dex
"$TOOLS/zipalign" -f 4 "$WORK/module.apk" "$WORK/aligned.apk"

if [ -n "${KEYSTORE:-}" ]; then
    SIGNER=(--ks "$KEYSTORE" --ks-key-alias "${KEY_ALIAS:?KEY_ALIAS is required with KEYSTORE}")
else
    # Local debug key only, kept outside the repository. Updates must be signed with the same key.
    # The directory name predates this repository. Moving the key would break updates of installed builds.
    KEY=${XDG_DATA_HOME:-$HOME/.local/share}/x9p-ksu-modules/signing/development.p12
    if [ ! -f "$KEY" ]; then
        mkdir -p "$(dirname "$KEY")"
        keytool -genkeypair -storetype PKCS12 -keystore "$KEY" -storepass android -keypass android \
            -alias x9p-dev -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=x9p-ksu-modules Local Development'
    fi
    SIGNER=(--ks "$KEY" --ks-key-alias x9p-dev --ks-pass pass:android)
    echo "Local development signature."
fi
"$TOOLS/apksigner" sign "${SIGNER[@]}" --v4-signing-enabled false --out "$WORK/signed.apk" "$WORK/aligned.apk"
"$TOOLS/apksigner" verify "$WORK/signed.apk"
"$TOOLS/zipalign" -c 4 "$WORK/signed.apk"
"$TOOLS/aapt2" dump badging "$WORK/signed.apk" | head -n 1
cp "$WORK/signed.apk" "$OUT"
echo "APK: $OUT"
echo "SHA256: $(sha256 "$OUT")"
