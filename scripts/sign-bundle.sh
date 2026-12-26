#!/usr/bin/env bash
# Signs a release bundle with the upload key, which comes from the environment and is written nowhere else:
#   UPLOAD_KEYSTORE (the keystore in base64), UPLOAD_KEYSTORE_PASSWORD, UPLOAD_KEY_ALIAS, UPLOAD_KEY_PASSWORD
#
#   scripts/sign-bundle.sh app/build/outputs/bundle/release/app-release.aab
set -euo pipefail

bundle="$1"
: "${UPLOAD_KEYSTORE:?}" "${UPLOAD_KEYSTORE_PASSWORD:?}" "${UPLOAD_KEY_ALIAS:?}" "${UPLOAD_KEY_PASSWORD:?}"

scratch="$(mktemp -d)"
trap 'rm -rf "$scratch"' EXIT
(umask 077 && printf '%s' "$UPLOAD_KEYSTORE" | base64 --decode >"$scratch/upload.keystore")

jarsigner -keystore "$scratch/upload.keystore" \
    -storepass:env UPLOAD_KEYSTORE_PASSWORD -keypass:env UPLOAD_KEY_PASSWORD \
    "$bundle" "$UPLOAD_KEY_ALIAS"
# jarsigner warns about a certificate that signed itself, as every upload key has, and still says that the file is signed.
[[ "$(jarsigner -verify "$bundle")" == *"jar verified"* ]]
echo "Signed $bundle"
