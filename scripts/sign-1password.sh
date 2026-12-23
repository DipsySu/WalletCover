#!/usr/bin/env bash
# Release build signed with a key kept in 1Password. See docs/SIGNING.md.
# References, not secrets, come from a file outside the repository:
#   KEYSTORE_REF=op://Private/WalletCover Android/release.p12
#   PASSWORD_REF=op://Private/WalletCover Android/password
#   KEY_ALIAS=walletcover
set -euo pipefail
HERE=$(cd "$(dirname "$0")/.." && pwd -P)
CONFIG=${SIGNING_CONFIG:-${XDG_CONFIG_HOME:-$HOME/.config}/walletcover/signing.env}
[ -f "$CONFIG" ] || { echo "Missing $CONFIG. See docs/SIGNING.md." >&2; exit 1; }
KEYSTORE_REF= PASSWORD_REF= KEY_ALIAS=
while IFS='=' read -r name value; do
    case $name in KEYSTORE_REF|PASSWORD_REF|KEY_ALIAS) printf -v "$name" '%s' "$value" ;; ''|'#'*) ;;
        *) echo "Unexpected field in the signing configuration: $name" >&2; exit 1 ;; esac
done < "$CONFIG"
[[ $KEYSTORE_REF == op://* && $PASSWORD_REF == op://* && $KEY_ALIAS =~ ^[A-Za-z0-9][A-Za-z0-9._-]*$ ]] ||
    { echo "The signing configuration needs two op:// references and KEY_ALIAS." >&2; exit 1; }
command -v op >/dev/null || { echo "1Password CLI (op) not found." >&2; exit 1; }

DIR=$(mktemp -d "${TMPDIR:-/tmp}/walletcover-sign-XXXXXXXX")   # mode 700
trap 'rm -rf "$DIR"' EXIT
# A CLI error can echo the vault and item names.
op read --out-file "$DIR/release.p12" "$KEYSTORE_REF" >/dev/null 2>&1 ||
    { echo "1Password did not supply the keystore. Check the desktop authorization and the reference." >&2; exit 1; }
# op resolves the reference only inside the build process it starts.
RELEASE_KEYSTORE_PASSWORD=$PASSWORD_REF KEYSTORE=$DIR/release.p12 KEY_ALIAS=$KEY_ALIAS \
    KEYSTORE_PASSWORD_ENV=RELEASE_KEYSTORE_PASSWORD op run --no-masking -- "$HERE/build.sh" "$@"
