#!/usr/bin/env bash
set -euo pipefail
umask 077
: "${TEST_APK_SIGNING:?Configure the TEST_APK_SIGNING Actions secret as described in RELEASE.md}"
: "${GITHUB_SHA:?}" "${GITHUB_RUN_NUMBER:?}" "${ANDROID_HOME:?}"
[[ "$GITHUB_SHA" =~ ^[0-9a-f]{40}$ && "$GITHUB_RUN_NUMBER" =~ ^[1-9][0-9]*$ ]]
[[ "$TEST_APK_SIGNING" == *:* ]]

temporary="$(mktemp -d)"
trap 'rm -rf -- "$temporary"' EXIT
printf '%s' "${TEST_APK_SIGNING%%:*}" | base64 --decode > "$temporary/test.p12"
printf '%s\n' "${TEST_APK_SIGNING#*:}" > "$temporary/password"
unset TEST_APK_SIGNING

build_tools="$ANDROID_HOME/build-tools/35.0.0"
apk="AndroidTVRDP-master-$GITHUB_RUN_NUMBER-${GITHUB_SHA:0:8}-universal.apk"
cp "$1" "$temporary/$apk"
"$build_tools/aapt" dump badging "$temporary/$apk" > "$temporary/manifest"
grep -Fq "package: name='com.stdll00.androidtvrdp.debug' versionCode='$((1000 + GITHUB_RUN_NUMBER))'" "$temporary/manifest"
"$build_tools/aapt" dump xmltree "$temporary/$apk" AndroidManifest.xml > "$temporary/tree"
if grep -Eq 'android:(debuggable|testOnly)\(.*\)=\(type 0x12\)0x0*[1-9a-fA-F]' "$temporary/tree"; then
    echo "Refusing to sign a debuggable or test-only APK." >&2
    exit 1
fi
tools/sign-test-apks.sh "$build_tools" "$temporary/test.p12" "$temporary/password" signed "$temporary/$apk"
sed "s/@COMMIT@/$GITHUB_SHA/g" tools/THIRD-PARTY-NOTICES.txt > signed/THIRD-PARTY-NOTICES.txt
cd signed
sha256sum "$apk" SIGNING-CERT-SHA256.txt THIRD-PARTY-NOTICES.txt > SHA256SUMS
