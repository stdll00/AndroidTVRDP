"""Measure ADB injection to detection of a color change on an emulator."""
import argparse
import statistics
import struct
import subprocess
import time


def screenshot_color(adb):
    # Android 9 raw screencap has a 12-byte header and RGBA_8888 pixels.
    frame = subprocess.check_output([*adb, "exec-out", "screencap"], timeout=20)
    width, height, pixel_format = struct.unpack_from("<III", frame)
    header = len(frame) - width * height * 4
    if pixel_format not in (1, 2) or header not in (12, 16):
        raise RuntimeError("Expected a raw RGBA or RGBX screencap")
    offset = header + 4 * ((height // 2) * width + width // 2)
    rgb = frame[offset:offset + 3]
    channels = sorted(rgb)
    if channels[-1] < 128 or channels[-1] - channels[-2] < 80:
        return None
    return rgb.index(max(rgb))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", default="emulator-5556")
    parser.add_argument("--taps", type=int, default=30)
    args = parser.parse_args()
    if args.taps < 1:
        parser.error("--taps must be positive")
    adb = [args.adb, "-s", args.serial]
    current = screenshot_color(adb)
    if current is None:
        raise SystemExit("Connect to the color scene and close the local overlay first.")
    samples = []
    for _ in range(args.taps):
        start = time.monotonic_ns()
        subprocess.run([*adb, "shell", "input", "keyevent", "22"], check=True, timeout=20)
        for _ in range(12):
            observed = screenshot_color(adb)
            if observed == (current + 1) % 3:
                current = observed
                samples.append((time.monotonic_ns() - start) / 1e6)
                print(f"{len(samples)}\t{samples[-1]:.1f} ms", flush=True)
                break
        else:
            raise SystemExit("No expected color change. Check the remote input and desktop focus.")
    p95_index = (95 * len(samples) + 99) // 100 - 1
    print(f"n={len(samples)} median={statistics.median(samples):.1f} ms "
          f"p95={sorted(samples)[p95_index]:.1f} ms")


if __name__ == "__main__":
    main()
