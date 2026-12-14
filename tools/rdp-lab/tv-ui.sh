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
    if name == "Studio":
        profile.update(tlsOnly=False, user="lab", port=3389)
    ET.SubElement(prefs, "string", name="profile-" + name).text = json.dumps(profile)
sys.stdout.buffer.write(ET.tostring(prefs, encoding="utf-8", xml_declaration=True))
PY
launch
shot desktops
key DPAD_RIGHT DPAD_RIGHT DPAD_CENTER
shot editor
key DPAD_RIGHT
shot editor-options
key BACK
key DPAD_RIGHT DPAD_CENTER
shot options
key DPAD_DOWN DPAD_CENTER
shot resolutions
key DPAD_DOWN DPAD_CENTER
shot uhd
# Enable input priority and save using only the D-pad.
key DPAD_DOWN DPAD_CENTER
key DPAD_LEFT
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
assert profile["inputFirst"] and profile["logLatency"] and not profile["showLatency"]
assert not profile["avc420"] and not profile["sound"]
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
# Disconnect from the session menu and check that recording works without the HUD.
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_CENTER
sleep 2
key DPAD_RIGHT DPAD_CENTER
shot history
adb shell run-as "$package" cat shared_prefs/profiles.xml | python3 -c '
import json
import sys
import xml.etree.ElementTree as ET
prefs = ET.parse(sys.stdin)
history = json.loads(prefs.find(".//string[@name=\"latency-Gaming PC\"]").text)
assert len(history) == 1
entry = history[0]
print(entry)
assert entry["desktopHeight"] == entry["height"] == 2160 and entry["width"] == 3840
assert entry["inputFirst"] and not entry["hudAtStart"]
assert entry["draws"] >= 2 and entry["drawMaxMs"] >= entry["drawAvgMs"] > 0
assert (entry["rttCount"] > 0) == ("rttAvgMs" in entry)
assert not {"host", "user", "pin", "password", "domain", "label"}.intersection(entry)
assert prefs.find(".//string[@name=\"latency-Studio\"]") is None
'
adb shell uiautomator dump /sdcard/history.xml || adb shell test -s /sdcard/history.xml
adb shell cat /sdcard/history.xml > "$REPORT/history.xml"
grep -q 'RDP RTT' "$REPORT/history.xml"
grep -q 'updates/s' "$REPORT/history.xml"

# A separate loopback profile exercises both Windows modes. The lab has no
# Windows session broker. A failed invitation must return home without a login.
# BACK rebuilds the profile list. Wait for it to settle before navigating
# so the first DOWN cannot be consumed by the old options screen.
expect_screen() {
    local path="/sdcard/$1.xml"
    adb shell uiautomator dump "$path" || adb shell test -s "$path"
    adb shell cat "$path" > "$REPORT/$1.xml"
    grep -Fq "$2" "$REPORT/$1.xml"
}

key BACK
expect_screen profiles 'Remote desktops'
key DPAD_DOWN DPAD_RIGHT DPAD_CENTER
expect_screen studio 'Options · Studio'
key DPAD_CENTER
shot connection-modes
key DPAD_DOWN DPAD_CENTER
shot shadow-session
adb shell input text 7
key DPAD_DOWN DPAD_CENTER
sleep 1
key DPAD_LEFT DPAD_CENTER
shot shadow-view

check_mode() {
    adb shell run-as "$package" cat shared_prefs/profiles.xml | python3 -c '
import json
import sys
import xml.etree.ElementTree as ET
prefs = ET.parse(sys.stdin)
def profile(name):
    return json.loads(prefs.find(f".//string[@name=\"profile-{name}\"]").text)
assert profile("Studio")["mode"] == sys.argv[1]
assert profile("Studio")["sessionId"] == 7
assert profile("Gaming PC")["mode"] == "RDP"
assert prefs.find(".//string[@name=\"latency-Studio\"]") is None
' "$1"
}

check_mode SHADOW_VIEW
key DPAD_RIGHT DPAD_CENTER
sleep 1
key DPAD_CENTER
sleep 1
key DPAD_DOWN DPAD_CENTER
sleep 1
key DPAD_DOWN DPAD_CENTER
sleep 1
key DPAD_LEFT DPAD_CENTER
shot shadow-control
check_mode SHADOW_CONTROL
key DPAD_CENTER
sleep 1
# Android 9 TV can show the IME after injected text. Dismiss it as a remote user would.
adb shell uiautomator dump /sdcard/signin.xml || adb shell test -s /sdcard/signin.xml
adb shell cat /sdcard/signin.xml | grep 'password="true"' >/dev/null
adb shell input text localdummy
sleep 1
if adb shell dumpsys input_method | grep 'mInputShown=true' >/dev/null; then
    key BACK
    sleep 1
fi
key DPAD_DOWN DPAD_DOWN DPAD_CENTER
sleep 4
shot shadow-denied
adb shell uiautomator dump /sdcard/denied.xml || adb shell test -s /sdcard/denied.xml
adb shell cat /sdcard/denied.xml > "$REPORT/denied.xml"
grep -q 'Could not share the Windows session' "$REPORT/denied.xml"
check_mode SHADOW_CONTROL
