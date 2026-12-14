"""Measure ADB injection to detection of a color change on an emulator."""
import argparse
import statistics
import struct
import subprocess
import time
from pathlib import Path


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
    parser.add_argument("--warmup", type=int, default=0)
    parser.add_argument("--ready-timeout", type=int, default=0)
    parser.add_argument("--draw-log", type=Path, help="Wait for app draw events instead of capturing each tap")
    args = parser.parse_args()
    if args.taps < 1:
        parser.error("--taps must be positive")
    if args.warmup < 0 or args.ready_timeout < 0:
        parser.error("--warmup and --ready-timeout must be nonnegative")
    adb = [args.adb, "-s", args.serial]
    deadline = time.monotonic() + args.ready_timeout
    current = screenshot_color(adb)
    while current is None and time.monotonic() < deadline:
        time.sleep(0.25)
        current = screenshot_color(adb)
    if current is None:
        raise SystemExit("Connect to the color scene and close the local overlay first.")
    samples = []
    capture_samples = []
    if args.draw_log:
        logged = args.draw_log.read_text().count("draw_ns=")
    for tap in range(args.warmup + args.taps):
        start = time.monotonic_ns()
        subprocess.run([*adb, "shell", "input", "keyevent", "22"], check=True, timeout=20)
        if args.draw_log:
            deadline = time.monotonic() + 10
            while args.draw_log.read_text().count("draw_ns=") < logged + tap + 1:
                if time.monotonic() >= deadline:
                    raise SystemExit(f"No matching app draw for tap {tap + 1}")
                time.sleep(0.025)
            time.sleep(0.15)
            continue
        # Capture speed varies by runner. Allow the same ten seconds as the
        # draw-log path and keep the entire wait in the latency sample.
        deadline = time.monotonic() + 10
        while time.monotonic() < deadline:
            capture_start = time.monotonic_ns()
            observed = screenshot_color(adb)
            capture_end = time.monotonic_ns()
            if observed == (current + 1) % 3:
                current = observed
                if tap >= args.warmup:
                    samples.append((capture_end - start) / 1e6)
                    capture_samples.append((capture_end - capture_start) / 1e6)
                    print(f"{len(samples)}\t{samples[-1]:.1f} ms", flush=True)
                break
        else:
            raise SystemExit("No expected color change. Check the remote input and desktop focus.")
        time.sleep(0.15)
    if args.draw_log:
        return
    p95_index = (95 * len(samples) + 99) // 100 - 1
    print(f"n={len(samples)} median={statistics.median(samples):.1f} ms "
          f"p95={sorted(samples)[p95_index]:.1f} ms")
    print(f"Capture and transport median={statistics.median(capture_samples):.1f} ms")


if __name__ == "__main__":
    main()
