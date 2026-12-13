"""Split a pair of benchmark passes into key-to-draw intervals."""
import argparse
import re
import statistics
from pathlib import Path


def read_pass(log, expected):
    pattern = r"^draw_ns=(\d+) damage_ns=(\d+) copy_ns=(\d+) render_ns=(\d+)$"
    samples = [tuple(map(int, row)) for row in re.findall(pattern, log.read_text(), re.M)]
    if len(samples) != expected:
        raise ValueError(f"Expected {expected} key-to-draw samples, got {len(samples)}")
    if any(total != damage + copy + render for total, damage, copy, render in samples):
        raise ValueError("Inconsistent frame timings")
    return samples


def report(log, taps, warmup, draw_only):
    print(f"\n#### {log.stem} · milliseconds\n")
    print("| Pass | Interval | Median | p95 |")
    print("| --- | --- | ---: | ---: |")
    per_pass = taps + warmup
    if draw_only:
        groups = [("No screenshots", read_pass(log, per_pass)[warmup:])]
    else:
        rows = read_pass(log, 2 * per_pass)
        groups = [("Screenshots", rows[warmup:per_pass]),
                  ("No screenshots", rows[per_pass + warmup:])]
    for name, rows in groups:
        labels = ("Key to draw", "Key to decoded update", "Bitmap lock and copy", "Copy to draw")
        for label, values in zip(labels, zip(*rows)):
            median = statistics.median(values) / 1e6
            p95 = sorted(values)[(95 * len(values) + 99) // 100 - 1] / 1e6
            print(f"| {name} | {label} | {median:.1f} | {p95:.1f} |")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path)
    parser.add_argument("--taps", type=int, default=30)
    parser.add_argument("--warmup", type=int, default=5)
    parser.add_argument("--draw-only", action="store_true")
    args = parser.parse_args()
    report(args.log, args.taps, args.warmup, args.draw_only)
