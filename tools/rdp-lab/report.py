"""Split a pair of benchmark passes into key-to-draw intervals."""
import re
import statistics
import sys
from pathlib import Path


def read_pass(log, expected):
    pattern = r"^draw_ns=(\d+) damage_ns=(\d+) copy_ns=(\d+) render_ns=(\d+)$"
    samples = [tuple(map(int, row)) for row in re.findall(pattern, log.read_text(), re.M)]
    if len(samples) != expected:
        raise ValueError(f"Expected {expected} key-to-draw samples, got {len(samples)}")
    if any(total != damage + copy + render for total, damage, copy, render in samples):
        raise ValueError("Inconsistent frame timings")
    return samples


def report(log, repeat=None):
    print(f"\n#### {log.stem.split('-', 1)[-1]} · milliseconds\n")
    print("| Pass | Interval | Median | p95 |")
    print("| --- | --- | ---: | ---: |")
    if repeat:
        first, second = (read_pass(path, 35)[5:] for path in (log, repeat))
        groups = [(log.stem, first), (repeat.stem, second), ("Combined motion", first + second)]
    else:
        rows = read_pass(log, 70)
        groups = [("Screenshots", rows[5:35]), ("No screenshots", rows[40:])]
    for name, rows in groups:
        labels = ("Key to draw", "Key to decoded update", "Bitmap lock and copy", "Copy to draw")
        for label, values in zip(labels, zip(*rows)):
            median = statistics.median(values) / 1e6
            p95 = sorted(values)[(95 * len(values) + 99) // 100 - 1] / 1e6
            print(f"| {name} | {label} | {median:.1f} | {p95:.1f} |")


if __name__ == "__main__":
    report(*map(Path, sys.argv[1:]))
