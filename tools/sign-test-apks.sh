#!/usr/bin/env bash
set -euo pipefail
umask 077

if (( $# < 5 )); then
    echo "Usage: $0 BUILD_TOOLS KEYSTORE PASSWORD_FILE OUTPUT_DIRECTORY APK..." >&2
    exit 2
fi

build_tools=$1
keystore=$2
password_file=$3
output=$4
shift 4

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
expected_signer="$(cat "$script_dir/test-apk-signer.sha256")"
[[ "$expected_signer" =~ ^[a-f0-9]{64}$ && -s "$keystore" && -s "$password_file" ]]
[[ -x "$build_tools/apksigner" && -x "$build_tools/zipalign" && -x "$build_tools/aapt" ]]

# Verify the complete set before moving any APKs into the new output directory.
staging="$(mktemp -d)"
trap 'rm -rf -- "$staging"' EXIT
mkdir -- "$staging/signed"

for apk in "$@"; do
    name="${apk##*/}"
    [[ "$name" == *.apk && ! -e "$staging/signed/$name" ]]
    "$build_tools/aapt" dump badging "$apk" > "$staging/badging.txt"
    grep -Eq "^package: name='com\.stdll00\.androidtvrdp\.(debug|avc)'" "$staging/badging.txt"
    grep -Fxq "sdkVersion:'28'" "$staging/badging.txt"
    grep -Eq "^native-code:.*'arm64-v8a'" "$staging/badging.txt"
    grep -Eq "^native-code:.*'armeabi-v7a'" "$staging/badging.txt"

    "$build_tools/zipalign" -P 16 -f 4 "$apk" "$staging/aligned.apk"
    "$build_tools/apksigner" sign --ks "$keystore" --ks-key-alias test-distribution \
        --ks-pass "file:$password_file" --min-sdk-version 28 \
        --v1-signing-enabled false --v2-signing-enabled true \
        --v3-signing-enabled false --v4-signing-enabled false \
        --out "$staging/signed/$name" "$staging/aligned.apk"
    "$build_tools/zipalign" -c -P 16 4 "$staging/signed/$name"
    "$build_tools/apksigner" verify --verbose --print-certs --min-sdk-version 28 \
        "$staging/signed/$name" > "$staging/signature.txt"
    grep -Fxq 'Verified using v2 scheme (APK Signature Scheme v2): true' "$staging/signature.txt"
    grep -Fxq 'Number of signers: 1' "$staging/signature.txt"
    grep -Fxq "Signer #1 certificate SHA-256 digest: $expected_signer" "$staging/signature.txt"
    printf 'Verified %s with signer %s\n' "$name" "$expected_signer"
done

mkdir -- "$output"
cp "$staging/signed/"*.apk "$output/"
printf '%s\n' "$expected_signer" > "$output/SIGNING-CERT-SHA256.txt"
