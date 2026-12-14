#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
export MACOSX_DEPLOYMENT_TARGET=13.0
build="$PWD/build"
contents="$build/Shadow RDP.app/Contents"
mkdir -p "$contents/MacOS"

xcrun swiftc Connection.swift Tests.swift -o "$build/tests"
"$build/tests"
xcrun swiftc -O Connection.swift Shadow.swift -o "$contents/MacOS/ShadowRDP"
cp Info.plist "$contents/"

# Pin the SMB transport independently of the Android build.
smb="$build/libsmb2"
if [[ ! -d "$smb/.git" ]]; then
    git clone --depth 1 --branch libsmb2-7.0.0 https://github.com/sahlberg/libsmb2.git "$smb"
fi
[[ $(git -C "$smb" rev-parse HEAD) == 62a861a043fadb69ee375464efb17e94099f8f76 ]] || {
    echo "Unexpected libsmb2 revision in $smb" >&2
    exit 1
}
cmake -G Ninja -S "$smb" -B "$build/smb" -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_INSTALL_PREFIX="$build/deps" -DBUILD_SHARED_LIBS=OFF \
    -DENABLE_LIBKRB5=OFF -DENABLE_GSSAPI=OFF -DENABLE_LIBDCERPC=OFF \
    -DENABLE_UTILS=OFF -DENABLE_LIBQUIC=OFF -DENABLE_RDMA=OFF
cmake --build "$build/smb" --target install

# Patch an isolated export so the Android submodule stays untouched.
test -f ../third_party/FreeRDP/CMakeLists.txt || { echo "Initialize third_party/FreeRDP first" >&2; exit 1; }
source_dir="$build/freerdp-$(git -C ../third_party/FreeRDP rev-parse HEAD)"
mkdir -p "$source_dir"
git -C ../third_party/FreeRDP archive HEAD | tar -xf - -C "$source_dir"
patch -d "$source_dir" -p1 < dialog-paste.patch
cp DialogPaste.hpp "$source_dir/client/SDL/SDL3/dialogs/"
rdp="$build/rdp-sdl"
cmake -G Ninja -S "$source_dir" -B "$rdp" -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_PREFIX_PATH="$(brew --prefix)" -DOPENSSL_ROOT_DIR="$(brew --prefix openssl@3)" \
    -DCMAKE_INTERPROCEDURAL_OPTIMIZATION=OFF -DBUILD_SHARED_LIBS=OFF \
    -DWITH_CLIENT_SDL=ON -DWITH_CLIENT_SDL2=OFF -DWITH_CLIENT_SDL3=ON \
    -DWITH_LIBSMB2=ON -DLIBSMB2_ROOT="$build/deps" \
    -DWITH_SERVER=OFF -DWITH_X11=OFF -DWITH_WEBVIEW=OFF -DWITH_MANPAGES=OFF \
    -DWITH_FFMPEG=OFF -DWITH_SWSCALE=OFF -DCHANNEL_URBDRC=OFF \
    -DWITH_INTERNAL_MD4=ON -DWITH_INTERNAL_RC4=ON
grep -q '^#define WITH_LIBSMB2' "$rdp/include/freerdp/config.h" || {
    echo "FreeRDP was configured without Windows shadow support" >&2
    exit 1
}
cmake --build "$rdp" --target sdl3-freerdp
cp "$rdp/client/SDL/SDL3/sdl-freerdp" "$contents/MacOS/"
# The destination Mac may not have Homebrew or the same library versions.
dylibbundler -b -od -x "$contents/MacOS/sdl-freerdp" \
    -d "$contents/Frameworks" -p '@executable_path/../Frameworks/'
for lib in "$contents"/Frameworks/*.dylib; do
    codesign --force --sign - "$lib"
done
codesign --force --sign - "$contents/MacOS/sdl-freerdp"
codesign --force --sign - "$build/Shadow RDP.app"
codesign --verify --deep --strict "$build/Shadow RDP.app"
