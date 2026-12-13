#!/usr/bin/env bash
# Run on the disposable Android TV AVD with an isolated 4K Shadow desktop.
set -euo pipefail
package=com.stdll00.androidtvrdp.debug
activity="$package/com.stdll00.androidtvrdp.TvActivity"
pin=$1
adb shell wm density 213
adb install "$RUNNER_TEMP/unified.apk"

launch() {
    adb shell am start -W -n "$activity"
    sleep 1
}

shot() {
    sleep 0.5
    adb exec-out screencap -p > "$REPORT/$1.png"
}

key() {
    adb shell input keyevent "$@"
}

launch
shot welcome
key DPAD_CENTER
shot new-profile
key BACK
adb shell am force-stop "$package"
# Migrate a legacy 1080p profile with no desktopHeight and a separate 720p profile.
adb shell run-as "$package" mkdir -p shared_prefs
python3 - "$pin" <<'PY' | adb shell "run-as $package sh -c 'cat > shared_prefs/profiles.xml'"
import json
import sys
import xml.etree.ElementTree as ET

prefs = ET.Element("map")
for name, quality in (("Gaming PC", True), ("Studio", False)):
    profile = dict(label=name, host="127.0.0.1", port=3390, domain="", user="",
                   tlsOnly=True, quality=quality, sound=False, pin=sys.argv[1])
    ET.SubElement(prefs, "string", name="profile-" + name).text = json.dumps(profile)
sys.stdout.buffer.write(ET.tostring(prefs, encoding="utf-8", xml_declaration=True))
PY
launch
shot desktops
key DPAD_RIGHT DPAD_CENTER
shot editor
key MOVE_END DPAD_RIGHT
shot options
key DPAD_CENTER
shot resolutions
key DPAD_DOWN DPAD_CENTER
shot uhd
# Return to the first field and navigate to the fixed Save action.
key DPAD_LEFT
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN
shot save
key DPAD_CENTER
shot saved
adb shell run-as "$package" cat shared_prefs/profiles.xml | python3 -c '
import json
import sys
import xml.etree.ElementTree as ET
prefs = ET.parse(sys.stdin)
profile = json.loads(prefs.find(".//string[@name=\"profile-Gaming PC\"]").text)
assert profile["desktopHeight"] == 2160
'
key DPAD_CENTER
sleep 1
key DPAD_CENTER
sleep 4
python3 tools/rdp-lab/measure.py --serial "$ANDROID_SERIAL" --ready-timeout 40 --taps 2
adb emu event send EV_KEY:158:1 EV_SYN:0:0
sleep 1
adb emu event send EV_KEY:158:0 EV_SYN:0:0
sleep 1
shot controls
adb shell rm -f /sdcard/controls.xml
adb shell uiautomator dump /sdcard/controls.xml || adb shell test -s /sdcard/controls.xml
adb shell cat /sdcard/controls.xml > "$REPORT/controls.xml"
grep -q '3840 × 2160' "$REPORT/controls.xml"
