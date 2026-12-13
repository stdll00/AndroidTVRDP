#!/usr/bin/env bash
set -euo pipefail

package=com.stdll00.androidtvrdp.debug
activity="$package/com.stdll00.androidtvrdp.TvActivity"
container=tv-rdp-bench
adb install app/build/outputs/apk/debug/app-debug.apk
adb shell input keyevent 224
adb shell wm dismiss-keyguard
adb shell wm size 1280x720
for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
    adb shell settings put global "$setting" 0
done

docker run -d --name "$container" -p 127.0.0.1:3390:3389 androidtvrdp-lab
for attempt in {1..40}; do
    if fingerprint="$(docker exec "$container" openssl x509 \
        -in /home/lab/.config/freerdp/shadow/shadow.crt -noout -fingerprint -sha256 2>/dev/null)"; then
        break
    fi
    sleep 1
done
pin="$(printf '%s' "${fingerprint#*=}" | tr -d ':' | tr '[:upper:]' '[:lower:]')"
[[ "$pin" =~ ^[0-9a-f]{64}$ ]]

adb reverse tcp:3390 tcp:3390
adb shell run-as "$package" mkdir -p shared_prefs
python3 - "$pin" <<'PY' | adb shell "run-as $package sh -c 'cat > shared_prefs/profiles.xml'"
import json
import sys
import xml.etree.ElementTree as ET

profile = {
    "label": "Latency scene",
    "host": "127.0.0.1",
    "port": 3390,
    "user": "",
    "domain": "",
    "pin": sys.argv[1],
    "quality": False,
    "sound": False,
    "holdSelect": False,
    "tlsOnly": True,
}
prefs = ET.Element("map")
ET.SubElement(prefs, "string", {"name": "profile-benchmark"}).text = json.dumps(profile)
ET.SubElement(prefs, "string", {"name": "startup-profile"}).text = "benchmark"
sys.stdout.buffer.write(ET.tostring(prefs, encoding="utf-8", xml_declaration=True))
PY

adb logcat -v raw -s RdpFrameTiming:I > "$REPORT/app-draw.log" &
draw_logger=$!
trap 'kill "$draw_logger" 2>/dev/null || true' EXIT
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER \
    -n "$activity" --ez rdp_benchmark_frames true
# Wait for the remote desktop without sending a Connect key.
python3 tools/rdp-lab/measure.py --serial "$ANDROID_SERIAL" --taps 30 --warmup 5 \
    --ready-timeout 40 | tee "$REPORT/timings.txt"

# Verify each key down and up reached the server once.
docker logs "$container" > "$REPORT/server.log" 2>&1
[[ "$(grep -c '^down Right ' "$REPORT/server.log")" == 35 ]]
[[ "$(grep -c '^up Right$' "$REPORT/server.log")" == 35 ]]
for attempt in {1..20}; do
    if [[ "$(grep -c '^draw_ns=' "$REPORT/app-draw.log")" == 35 ]]; then
        break
    fi
    sleep 0.25
done
python3 - "$REPORT/app-draw.log" <<'PY' | tee "$REPORT/app-timings.txt"
import re
import statistics
import sys
from pathlib import Path

samples = [int(ns) / 1e6 for ns in re.findall(r"^draw_ns=(\d+)$", Path(sys.argv[1]).read_text(), re.M)]
if len(samples) != 35:
    raise SystemExit(f"Expected 35 key-to-draw samples, got {len(samples)}")
samples = samples[5:]
for index, ms in enumerate(samples, 1):
    print(f"{index}\t{ms:.1f} ms")
print(f"Key dispatch to draw, n={len(samples)} median={statistics.median(samples):.1f} ms "
      f"p95={sorted(samples)[28]:.1f} ms")
PY

{
    echo '### Android 9 TV loopback RDP, 720p'
    echo
    echo 'Five warm-up taps and 30 measured taps. Audio and capture were disabled.'
    echo 'Time includes ADB injection, screen capture and host-side detection.'
    echo
    tail -2 "$REPORT/timings.txt"
    echo
    tail -1 "$REPORT/app-timings.txt"
} >> "$GITHUB_STEP_SUMMARY"
