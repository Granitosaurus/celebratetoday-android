#!/usr/bin/env bash
# Sign the unsigned release APK so that F-Droid can verify it against its own build.
#
#   scripts/sign-apk.sh KEYSTORE ALIAS UNSIGNED.apk SIGNED.apk   (KS_PASS and KEY_PASS in the environment)
#
# F-Droid copies our signature onto the APK it built itself (apksigcopier), so the signed APK
# has to be the unsigned one plus a signing block, byte for byte, and nothing else:
#   - no v1 (JAR) signature: it adds META-INF/*.SF, *.RSA and MANIFEST.MF entries (minSdk is 26,
#     but apksigner still adds them unless told not to);
#   - keep the zip alignment: apksigner re-aligns the entries unless told not to.
# Afterwards `apksigcopier compare` does what F-Droid will do, and fails if it cannot.
set -euo pipefail

ks=$1 alias=$2 unsigned=$3 signed=$4
apksigner=$(ls "${ANDROID_HOME:?}"/build-tools/*/apksigner | sort -V | tail -1)

"$apksigner" sign --ks "$ks" --ks-key-alias "$alias" \
  --ks-pass env:KS_PASS --key-pass env:KEY_PASS \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --alignment-preserved \
  --out "$signed" "$unsigned"
"$apksigner" verify --print-certs "$signed"

export PATH="$(dirname "$apksigner"):$PATH" # apksigcopier calls apksigner
pip install --quiet --user apksigcopier==1.1.1
"$(python3 -c 'import site; print(site.USER_BASE)')/bin/apksigcopier" compare "$signed" --unsigned "$unsigned"
echo "F-Droid signature check: ok"
