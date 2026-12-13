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
sys.stdout.buffer.write(ET.tostring(prefs, encoding="utf-8", xml_declaration=True))
PY

adb shell am start -W -n "$activity"
adb shell input keyevent 23
sleep 1
adb shell input keyevent 23
python3 tools/rdp-lab/measure.py --serial "$ANDROID_SERIAL" --taps 30 --warmup 5 \
    --ready-timeout 40 | tee "$REPORT/timings.txt"

# Verify each key down and up reached the server once.
docker logs "$container" > "$REPORT/server.log" 2>&1
[[ "$(grep -c '^down Right ' "$REPORT/server.log")" == 35 ]]
[[ "$(grep -c '^up Right$' "$REPORT/server.log")" == 35 ]]

{
    echo '### Android 9 TV loopback RDP, 720p'
    echo
    echo 'Five warm-up taps and 30 measured taps. Audio and capture were disabled.'
    echo 'Time includes ADB injection, screen capture and host-side detection.'
    echo
    tail -3 "$REPORT/timings.txt"
} >> "$GITHUB_STEP_SUMMARY"
