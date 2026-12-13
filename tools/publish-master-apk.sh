#!/usr/bin/env bash
# Publish only after every asset on GitHub matches its verified local copy.
set -euo pipefail

: "${GH_REPO:?}" "${GITHUB_SHA:?}" "${GITHUB_RUN_NUMBER:?}" "${GH_TOKEN:?}"
[[ "$GITHUB_SHA" =~ ^[0-9a-f]{40}$ && "$GITHUB_RUN_NUMBER" =~ ^[1-9][0-9]*$ ]]
tag="master-$GITHUB_RUN_NUMBER-${GITHUB_SHA:0:8}"
apk="AndroidTVRDP-$tag-universal.apk"
assets=("$apk" SIGNING-CERT-SHA256.txt THIRD-PARTY-NOTICES.txt SHA256SUMS)
cd "$1"
sha256sum --strict --check SHA256SUMS
for file in "${assets[@]}"; do
    test -s "$file"
done

# The tag endpoint omits drafts. Retry an interrupted upload in its original draft.
lookup_release() {
    gh api --paginate "repos/$GH_REPO/releases?per_page=100" \
        --jq ".[] | select(.tag_name == \"$tag\") | [.id,.draft,.target_commitish,.prerelease] | @tsv"
}
release="$(lookup_release)"
if [[ -z "$release" ]]; then
    gh release create "$tag" --target "$GITHUB_SHA" --draft --prerelease --latest=false \
        --title "Android TV RDP · master #$GITHUB_RUN_NUMBER" \
        --notes "Android 9+ · 32-bit and 64-bit ARM. Install the universal APK over the previous unified test build to keep saved connections. [Source](https://github.com/$GH_REPO/commit/$GITHUB_SHA) · [CI](https://github.com/$GH_REPO/actions/runs/$GITHUB_RUN_ID)"
    # GitHub may briefly omit a newly created draft from the releases list.
    for delay in 1 2 4 8 16; do
        sleep "$delay"
        release="$(lookup_release)"
        if [[ -n "$release" ]]; then
            break
        fi
    done
fi
IFS=$'\t' read -r id draft target prerelease <<< "$release"
if [[ ! "$id" =~ ^[0-9]+$ || "$target" != "$GITHUB_SHA" || "$prerelease" != true ]]; then
    echo "No matching prerelease for $tag at $GITHUB_SHA. Refusing to publish." >&2
    exit 1
fi
if [[ "$draft" == true ]]; then
    gh release upload "$tag" --clobber "${assets[@]}"
fi

# On a rerun, a published release is immutable. Check the existing assets.
metadata="$(mktemp)"
trap 'rm -f -- "$metadata"' EXIT
gh api "repos/$GH_REPO/releases/$id/assets" > "$metadata"
jq -e 'length == 4' "$metadata" >/dev/null
for file in "${assets[@]}"; do
    digest="$(sha256sum "$file" | cut -d' ' -f1)"
    jq -e --arg file "$file" --arg digest "sha256:$digest" \
        'any(.[]; .name == $file and .state == "uploaded" and .digest == $digest)' "$metadata" >/dev/null
done
if [[ "$draft" == true ]]; then
    gh release edit "$tag" --draft=false --prerelease --latest=false
fi
echo "[Download the APK](https://github.com/$GH_REPO/releases/download/$tag/$apk)" >> "$GITHUB_STEP_SUMMARY"
