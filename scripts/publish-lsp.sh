#!/usr/bin/env bash
# Publishes listing/ and the released APK to the LSPosed module repository.
#   ./scripts/publish-lsp.sh             check everything, change nothing
#   ./scripts/publish-lsp.sh --publish   push the listing and create the release
# The APK is the one the workflow already published in this repository's own
# release, so both places serve the same file. Needs git, gh and the Android SDK.
set -euo pipefail
HERE=$(cd "$(dirname "$0")/.." && pwd -P)
. "$HERE/scripts/release-info.sh"
SOURCE=DipsySu/WalletCover
TARGET=Xposed-Modules-Repo/$RELEASE_PACKAGE
MODULE_NAME=钱包卡面
SDK=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}}
TOOLS=${BUILD_TOOLS:-$(ls -d "$SDK"/build-tools/* | sort -V | tail -n 1)}
LISTING=$HERE/listing
NOTES=$HERE/distribution/notes/$RELEASE_TAG.md
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

fail() { echo "$1" >&2; exit 1; }
sha256() { if command -v sha256sum >/dev/null; then sha256sum "$1"; else shasum -a 256 "$1"; fi | cut -d ' ' -f 1; }

case ${1:-} in
    '') publish=false ;;
    --publish) publish=true ;;
    *) fail "Usage: $0 [--publish]" ;;
esac

for file in README.md SUMMARY PRIVACY.md icon.png; do
    [ -s "$LISTING/$file" ] || fail "Missing listing/$file."
done
[ -s "$NOTES" ] || fail "Missing ${NOTES#"$HERE"/}."
# The module repository is public. Nothing but the listing may reach it.
if grep -rIlE '/Users/|(^|[^[:alnum:]_./-])/home/|op://|BEGIN [A-Z ]*PRIVATE KEY' "$LISTING" >/dev/null; then
    fail "The listing contains a local path or a secret reference."
fi

gh release download "$RELEASE_TAG" --repo "$SOURCE" --dir "$WORK/release" \
    --pattern "$RELEASE_APK" --pattern "$RELEASE_APK.sha256"
apk=$WORK/release/$RELEASE_APK
[ "$(sha256 "$apk")" = "$(tr -d '\r' < "$apk.sha256" | cut -d ' ' -f 1)" ] || fail "The APK does not match its checksum."
certs=$("$TOOLS/apksigner" verify --print-certs "$apk")
[ "$(grep -c 'certificate SHA-256 digest:' <<< "$certs")" = 1 ] &&
    grep -q "^Signer #1 certificate SHA-256 digest: $RELEASE_CERT_SHA256\$" <<< "$certs" ||
    fail "The APK is not signed by the pinned release certificate."
# No pipe to head: under pipefail a closed pipe would fail a good APK.
badging=$("$TOOLS/aapt2" dump badging "$apk")
badging=${badging%%$'\n'*}
[[ $badging == *"name='$RELEASE_PACKAGE'"*"versionCode='$RELEASE_CODE'"*"versionName='$RELEASE_VERSION'"* ]] ||
    fail "The APK is not $RELEASE_PACKAGE $RELEASE_TAG."

echo "Module   $MODULE_NAME ($RELEASE_PACKAGE)"
echo "Release  $RELEASE_TAG, $RELEASE_APK, $(sha256 "$apk")"
echo "Target   https://github.com/$TARGET"
echo "Listing  $(cd "$LISTING" && find . -type f ! -name .DS_Store | sed 's|^\./||' | sort | tr '\n' ' ')"
if ! $publish; then
    echo "Checked only. Run with --publish to push the listing and create the release."
    exit 0
fi

description=$(gh repo view "$TARGET" --json description --jq .description) ||
    fail "Cannot open $TARGET. Submit the module and accept the invitation first."
description_prefix="$MODULE_NAME · ${SOURCE##*/}｜"
[[ $description == "$MODULE_NAME" || $description == "$description_prefix"*[![:space:]]* ]] ||
    fail "Expected $TARGET description to be '$MODULE_NAME' or '$description_prefix' followed by a summary."
if gh release view "$RELEASE_TAG" --repo "$TARGET" >/dev/null 2>&1; then
    fail "$TARGET already has a release $RELEASE_TAG."
fi

gh repo clone "$TARGET" "$WORK/repo" -- --quiet
cd "$WORK/repo"
[[ $(git remote get-url origin) == *"$TARGET"* ]] || fail "Unexpected clone origin."
# The listing replaces whatever the module repository tracked before.
git rm -r --quiet --ignore-unmatch .
cp -R "$LISTING"/. .
find . -name .DS_Store -delete
git add --all
if ! git diff --cached --quiet; then
    # The noreply address keeps a private email out of the public repository.
    login=$(gh api user --jq .login)
    email=$(gh api user --jq '"\(.id)+\(.login)@users.noreply.github.com"')
    git -c "user.name=$login" -c "user.email=$email" commit --quiet -m "docs: Update the listing for $RELEASE_VERSION"
    git push --quiet origin HEAD
fi
gh release create "$RELEASE_TAG" --repo "$TARGET" --title "$RELEASE_VERSION" --notes-file "$NOTES" \
    "$apk" "$apk.sha256"
echo "Published https://github.com/$TARGET/releases/tag/$RELEASE_TAG"
