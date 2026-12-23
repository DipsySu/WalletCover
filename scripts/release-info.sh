# Public release identity, read from the manifest. Sourced by build.sh and the workflow.
# Changing the signer breaks in-place updates, so its certificate is pinned here.
RELEASE_ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)
RELEASE_MANIFEST=$RELEASE_ROOT/app/src/main/AndroidManifest.xml
RELEASE_PACKAGE=$(sed -n 's/^[[:space:]]*package="\([^"]*\)".*/\1/p' "$RELEASE_MANIFEST")
RELEASE_VERSION=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' "$RELEASE_MANIFEST")
RELEASE_CODE=$(sed -n 's/.*android:versionCode="\([^"]*\)".*/\1/p' "$RELEASE_MANIFEST")
RELEASE_TAG=$RELEASE_CODE-$RELEASE_VERSION
RELEASE_APK=WalletCover-$RELEASE_VERSION.apk
# SHA-256 of the release signing certificate, 64 lowercase hex digits.
RELEASE_CERT_SHA256=2d8963ac2db145fbc2a89dc968ee8f1e9b10a0586a9af42b4b85dd987608a3e5

if [ "$RELEASE_PACKAGE" != io.github.dipsysu.walletcover ] ||
        ! [[ $RELEASE_CODE =~ ^[1-9][0-9]*$ ]] ||
        ! [[ $RELEASE_VERSION =~ ^[0-9]+\.[0-9]+\.[0-9]+([.-][A-Za-z0-9.-]+)?$ ]]; then
    echo "Invalid release identity in the manifest." >&2
    exit 1
fi
