#!/usr/bin/env bash
# Run once from the private signing directory with an authenticated GitHub CLI.
set -euo pipefail
: "${1:?Usage: configure-test-signing.sh PRIVATE_SIGNING_DIRECTORY}"
cd "$1"
test -s test-distribution.p12
test -s keystore.pass
# Register the encrypted keystore and its password together in a single update.
{
    base64 < test-distribution.p12 | tr -d '\n'
    printf ':'
    tr -d '\r\n' < keystore.pass
} | gh secret set TEST_APK_SIGNING --repo stdll00/AndroidTVRDP
