"""Check the standalone ARM APK against Android 7.1 NDK stubs on Linux."""
import argparse
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile

TARGETS = {
    "armeabi-v7a": ("arm-linux-androideabi", "ARM"),
    "arm64-v8a": ("aarch64-linux-android", "AArch64"),
}
REQUIRED = {"libfreerdp-android.so", "libfreerdp3.so", "libfreerdp-client3.so", "libwinpr3.so", "libsmb2.so"}


def inspect(readelf, files, machine):
    needed, exports, imports = set(), set(), set()
    for path in files:
        data = subprocess.check_output(
            [readelf, "-h", "-d", "--dyn-syms", "-W", path], text=True)
        if not re.search(rf"^\s*Machine:\s+{machine}\s*$", data, re.MULTILINE):
            raise ValueError(f"Expected {machine} in {path}")
        needed.update(re.findall(r"Shared library: \[([^\]]+)\]", data))
        for line in data.splitlines():
            fields = line.split()
            if len(fields) < 8 or fields[4] not in ("GLOBAL", "WEAK"):
                continue
            name = fields[7].split("@")[0]
            if fields[6] != "UND":
                exports.add(name)
            elif fields[4] == "GLOBAL":
                imports.add(name)
    return needed, exports, imports


def check(apk, ndk):
    toolchain = ndk / "toolchains/llvm/prebuilt/linux-x86_64"
    readelf = toolchain / "bin/llvm-readelf"
    for abi, (arch, machine) in TARGETS.items():
        with tempfile.TemporaryDirectory() as output:
            libs = {Path(name).name: Path(apk.extract(name, output)) for name in apk.namelist()
                    if re.fullmatch(rf"lib/{abi}/[^/]+\.so", name)}
            missing = REQUIRED - libs.keys()
            if missing:
                raise ValueError(f"{abi} missing FreeRDP libraries: {sorted(missing)}")
            needed, exports, imports = inspect(readelf, libs.values(), machine)
            if "libsmb2.so" not in needed:
                raise ValueError(f"{abi} missing FreeRDP shadow transport link")
            if "libOpenSLES.so" not in needed:
                raise ValueError(f"{abi} missing OpenSL ES audio backend")
            system = toolchain / "sysroot/usr/lib" / arch / "25"
            stubs = {p.name: p for p in system.glob("*.so")}
            missing = needed - libs.keys() - stubs.keys()
            if missing:
                raise ValueError(f"{abi} missing dependencies: {sorted(missing)}")
            _, android, _ = inspect(readelf, [stubs[n] for n in needed - libs.keys()], machine)
            unresolved = imports - exports - android
            if unresolved:
                raise ValueError(f"{abi} missing API 25 symbols: {sorted(unresolved)}")
            print(f"{abi} passed with {len(libs)} packaged libraries")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("ndk", type=Path)
    args = parser.parse_args()
    with zipfile.ZipFile(args.apk) as archive:
        check(archive, args.ndk)
