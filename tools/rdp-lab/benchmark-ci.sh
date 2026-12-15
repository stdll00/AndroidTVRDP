#!/usr/bin/env bash
set -euo pipefail

package=com.stdll00.androidtvrdp.debug
variants=(baseline optimized)
log_tags=(RdpFrameTiming:I RdpInput:I RdpCodec:I)
motion=0
taps=30
warmup=5
if [[ "${GITHUB_REF_NAME:-}" == rdp-bench-unified-* ]]; then
    variants=(gfx input-first avc420 combined)
    motion=1
    taps=15
fi
activity="$package/com.stdll00.androidtvrdp.TvActivity"
container=tv-rdp-bench
adb shell input keyevent 224
if (( $(adb shell getprop ro.build.version.sdk | tr -d '\r') >= 26 )); then
    adb shell wm dismiss-keyguard
else
    adb shell input keyevent KEYCODE_MENU
fi
adb shell wm size 1280x720
for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
    adb shell settings put global "$setting" 0
done

geometry=1280x720
if [[ "${GITHUB_REF_NAME:-}" == rdp-bench-unified-ui-* ]]; then
    geometry=3840x2160
    motion=0
fi
docker run -d --name "$container" -e RDP_BENCH_MOTION="$motion" -e RDP_GEOMETRY="$geometry" \
    -p 127.0.0.1:3390:3389 androidtvrdp-lab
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
if [[ "$geometry" == 3840x2160 ]]; then
    exec bash tools/rdp-lab/tv-ui.sh "$pin"
fi

write_profile() {
    adb shell run-as "$package" mkdir -p shared_prefs
    python3 - "$pin" "$1" <<'PY' | adb shell "run-as $package sh -c 'cat > shared_prefs/profiles.xml'"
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
    "showLatency": sys.argv[2] == "gfx",
    "holdSelect": False,
    "tlsOnly": True,
}
if sys.argv[2] in ("input-first", "avc420", "combined"):
    profile["avc420"] = sys.argv[2] in ("avc420", "combined")
    profile["inputFirst"] = sys.argv[2] in ("input-first", "combined")
prefs = ET.Element("map")
ET.SubElement(prefs, "string", {"name": "profile-benchmark"}).text = json.dumps(profile)
ET.SubElement(prefs, "string", {"name": "startup-profile"}).text = "benchmark"
sys.stdout.buffer.write(ET.tostring(prefs, encoding="utf-8", xml_declaration=True))
PY
}

echo '### Android 9 TV loopback RDP, 720p, audio and capture devices off' >> "$GITHUB_STEP_SUMMARY"
expected=0
for variant in "${variants[@]}"; do
    adb shell am force-stop "$package"
    case "$variant" in
        gfx) adb install "$RUNNER_TEMP/unified.apk" ;;
        baseline|optimized) adb install -r "$RUNNER_TEMP/$variant.apk" ;;
    esac
    write_profile "$variant"
    log="$REPORT/$variant.log"
    adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER \
        -n "$activity" --ez rdp_benchmark_frames true
    # Android 9 can retain buffered entries from the previous process after logcat -c.
    pid="$(adb shell pidof "$package" | tr -d '\r')"
    [[ "$pid" =~ ^[0-9]+$ ]]
    adb logcat --pid="$pid" -v raw -s "${log_tags[@]}" > "$log" &
    draw_logger=$!
    trap 'kill "$draw_logger" 2>/dev/null || true' EXIT

    args=(--serial "$ANDROID_SERIAL" --taps "$taps" --warmup "$warmup" --ready-timeout 40)
    report_args=(--taps "$taps" --warmup "$warmup")
    expected=$((expected + taps + warmup))
    if (( motion )); then
        report_args+=(--draw-only)
    else
        python3 tools/rdp-lab/measure.py "${args[@]}" | tee "$REPORT/$variant-capture.txt"
        expected=$((expected + taps + warmup))
    fi
    python3 tools/rdp-lab/measure.py "${args[@]}" --draw-log "$log"
    if [[ "$variant" == gfx ]]; then
        hud_dump=/sdcard/rdp-hud.xml
        adb shell rm -f "$hud_dump"
        # Android 9 can terminate uiautomator after it writes the hierarchy.
        adb shell uiautomator dump "$hud_dump" || adb shell test -s "$hud_dump"
        adb shell cat "$hud_dump" > "$REPORT/latency-hud.xml"
        python3 - "$REPORT/latency-hud.xml" <<'PYTEST'
import re
import sys
import xml.etree.ElementTree as ET

texts = [node.get("text", "") for node in ET.parse(sys.argv[1]).iter("node")]
assert any(re.fullmatch(r"RDP RTT (—|\d+ ms(?: \(\d+ s ago\))?)\s+·\s+\d+ updates/s", text)
           for text in texts), texts
PYTEST
    fi
    kill "$draw_logger" || true
    wait "$draw_logger" || true
    trap - EXIT

    case "$variant" in
        input-first|combined) grep -m 1 -Fx 'input-first' "$log" ;;
        *) grep -m 1 -Fx 'standard' "$log" ;;
    esac
    case "$variant" in
        avc420|combined) grep -m 1 -Fx 'AVC420 decoded with MediaCodec' "$log" ;;
        *)
            if grep -q -F 'AVC420 decoded with ' "$log"; then
                echo 'The non-AVC mode unexpectedly decoded AVC420.'
                exit 1
            fi
            ;;
    esac

    docker logs "$container" > "$REPORT/server.log" 2>&1
    [[ "$(grep -c '^down Right ' "$REPORT/server.log")" == "$expected" ]]
    [[ "$(grep -c '^up Right$' "$REPORT/server.log")" == "$expected" ]]
    python3 tools/rdp-lab/report.py "$log" "${report_args[@]}" | tee -a "$GITHUB_STEP_SUMMARY" > "$REPORT/$variant-summary.txt"
    cat "$REPORT/$variant-summary.txt"
done
