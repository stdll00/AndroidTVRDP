#!/bin/bash
# Run against the mounted, read-only distribution, not the build directory.
set -euo pipefail
app="$1"
client="$app/Contents/MacOS/sdl-freerdp"
codesign --verify --deep --strict "$app"
for file in "$client" "$app"/Contents/Frameworks/*.dylib; do
    links=$(otool -L "$file")
    if grep -E '^[[:space:]]+(/opt/|/usr/local/|/Users/|/private/)' <<<"$links"; then
        echo "External dependency in $file" >&2
        exit 1
    fi
done
# Exercise the same helper lookup and Process.run as the Connect button.
"$(dirname "$0")/build/tests" "$app"
