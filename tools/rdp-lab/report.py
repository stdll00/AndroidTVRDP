"""Split a pair of benchmark passes into key-to-draw intervals."""
import re
import statistics
import sys
from pathlib import Path


def report(log):
    pattern = r"^draw_ns=(\d+) damage_ns=(\d+) copy_ns=(\d+) render_ns=(\d+)$"
    samples = [tuple(map(int, row)) for row in re.findall(pattern, log.read_text(), re.M)]
    if len(samples) != 70:
        raise ValueError(f"Expected 70 key-to-draw samples, got {len(samples)}")
    if any(total != damage + copy + render for total, damage, copy, render in samples):
        raise ValueError("Inconsistent frame timings")
    print(f"\n#### {log.stem} · 30 measured taps per pass · milliseconds\n")
    print("| Concurrent screenshot | Interval | Median | p95 |")
    print("| --- | --- | ---: | ---: |")
    for capture, rows in (("yes", samples[5:35]), ("no", samples[40:])):
        labels = ("Key to draw", "Key to decoded update", "Bitmap lock and copy", "Copy to draw")
        for label, values in zip(labels, zip(*rows)):
            median = statistics.median(values) / 1e6
            p95 = sorted(values)[28] / 1e6
            print(f"| {capture} | {label} | {median:.1f} | {p95:.1f} |")


if __name__ == "__main__":
    report(Path(sys.argv[1]))
