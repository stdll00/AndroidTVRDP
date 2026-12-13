#!/usr/bin/env bash
set -euo pipefail

package=com.stdll00.androidtvrdp.debug
variants=(baseline optimized)
log_tags=(RdpFrameTiming:I)
if [[ "${GITHUB_REF_NAME:-}" == rdp-bench-avc-* ]]; then
    package=com.stdll00.androidtvrdp.avc
    variants=(gfx avc420)
    log_tags+=(com.freerdp.channels.rdpgfx.client:D com.freerdp.codec:D)
fi
activity="$package/com.stdll00.androidtvrdp.TvActivity"
container=tv-rdp-bench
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
    "avc420": sys.argv[2] == "avc420",
    "sound": False,
    "holdSelect": False,
    "tlsOnly": True,
}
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
        gfx) adb install "$RUNNER_TEMP/avc.apk" ;;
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

    # Confirm startup connection. Only the first pass captures screenshots during taps.
    args=(--serial "$ANDROID_SERIAL" --taps 30 --warmup 5 --ready-timeout 40)
    python3 tools/rdp-lab/measure.py "${args[@]}" | tee "$REPORT/$variant-capture.txt"
    python3 tools/rdp-lab/measure.py "${args[@]}" --draw-log "$log"
    kill "$draw_logger" || true
    wait "$draw_logger" || true
    trap - EXIT

    if [[ "$variant" == gfx || "$variant" == avc420 ]]; then
        if [[ "$variant" == avc420 ]]; then
            if ! grep -m 1 -F 'Got GFX RDPGFX_CODECID_AVC420' "$log"; then
                echo 'Shadow did not send AVC420. This run cannot measure AVC420 latency.'
                exit 1
            fi
            grep -m 1 -F 'MediaCodec using video/avc codec' "$log"
        elif grep -q -F 'Got GFX RDPGFX_CODECID_AVC420' "$log"; then
            echo 'The graphics baseline unexpectedly received AVC420.'
            exit 1
        fi
    fi

    expected=$((expected + 70))
    docker logs "$container" > "$REPORT/server.log" 2>&1
    [[ "$(grep -c '^down Right ' "$REPORT/server.log")" == "$expected" ]]
    [[ "$(grep -c '^up Right$' "$REPORT/server.log")" == "$expected" ]]
    python3 tools/rdp-lab/report.py "$log" | tee -a "$GITHUB_STEP_SUMMARY" > "$REPORT/$variant-summary.txt"
    cat "$REPORT/$variant-summary.txt"
done
