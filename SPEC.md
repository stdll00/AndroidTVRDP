# AndroidTVRDP product specification

Development specification · No device has passed qualification yet.

The TV APK must work as a standalone RDP client. It includes the RDP engine and connects directly to a reachable RDP server without a relay or companion app.

A player on a sofa can open a saved Windows desktop, play a keyboard-controlled game and disconnect using only the supplied TV remote. The PC runs the game inside the RDP session. The first supported network is a trusted home LAN.

## Target matrix

| Target | Required evidence before claiming support |
| --- | --- |
| Aladdin X2 Plus running Android 9.0 | API 28 installation, launcher visibility, cold start, native load, proprietary remote events and actual projector output |
| Fire TV Cube, 3rd generation | Record Fire OS build, Android API, supported app ABIs and remote model. Verify installation, launch, focus, Back delivery and HDMI audio on stock firmware |
| Generic Android TV | Android 7.1 (API 25) installation, native load, 4K session, D-pad navigation and input, API 28 regression and a current TV image for newer permission and Back behavior |

Support both armeabi-v7a and arm64-v8a user spaces. Determine ABI from the OS, even on a 64-bit CPU. No dependence on touch, a phone, a physical keyboard, Google Play services, root or accessibility privileges. Installation is by sideload. The remote-only requirement starts at first launch.

The reference host is Windows 11 Pro with RDP and Network Level Authentication enabled, a permitted account and a game known to run in that session. Host setup is separate. RDP can lock the local console. Exclusive fullscreen, anti-cheat, raw input, controller-only games and console mirroring have no compatibility guarantee.

## Required behaviors and tests

Each row is a release test on both named devices. Record pass, fail or blocked with the reason and firmware. A simulated device can supplement these tests.

| ID | What the player must be able to do | Acceptance check |
| --- | --- | --- |
| TV1 | Open the app from the device app list. Navigate profiles, editor, trust dialogs, permissions, errors and session controls with a visible focus ring. | Complete first connection and return to the launcher using only directions, Select and Back. No focus trap or clipped control at 720p and 1080p. |
| TV2 | Create, edit, connect, cancel and delete profiles. Enter a name, host, port (default 3389), optional domain, username and masked password. | Enter mixed case, digits and punctuation with the remote. Provide a focusable on-screen keyboard if the system IME is insufficient. Preserve focus on return. Reject invalid ports before connecting. |
| TV3 | Select one profile to open when starting the app from the TV launcher. | A fresh launch connects to the selected PC when its certificate and credentials are already saved. Otherwise, it opens the selected profile's connection screen. Cancel returns to the profile list. Selecting a different PC replaces the previous choice. Clearing the setting or deleting the selected profile restores the profile list on launch. |
| TV4 | Open **Options** beside a saved PC, choose a resolution, toggle session features and review recent measurements using the remote. | Save applies to the next session of that PC. Back discards edits. Changing display options preserves credentials and trust. |
| SHADOW1 | Choose Standard RDP, view only or control independently per PC. Enter a positive Windows session ID and require confirmation on the TV and consent on Windows. | Existing profiles remain standard. Reject invalid IDs and TLS-only profiles. A denied invitation never triggers a separate login. Record the mode and observed resolution without logging credentials or session IDs. |
| SHADOW2 | Keep local controls available while viewing. Suppress keyboard forwarding in view only. | Verify no keys reach Windows in view only. With control approved verify arrows, Enter and Escape. Check that disconnect leaves the original session active. Test PC-side game input separately. |
| GAMELOG | Save up to 20 session summaries per PC on the TV independently of the live display. | Record the requested resolution, last drawn size, enabled features, observed AVC420 decoder, average and peak server RTT and local draw time with counts, and update rate. Missing samples remain distinct from zero. Exclude account data, addresses and input events. Verify disabling and clearing history. |
| SEC1 | Choose **Remember password on this device** per profile, off initially. Warn that anyone with access to the TV profile can reconnect. Forget a secret independently. | After reboot only opted-in profiles reconnect without retyping. Forget, delete, identity change or key loss requires fresh entry. Inspect storage, logs, backup and crash output for a test secret. |
| SEC2 | Verify the host before releasing credentials. Review an unknown certificate and compare its SHA-256 fingerprint with the PC. | Cancel by default. A changed pin blocks automatic login and requires explicit trust reset and re-verification. No ignore-all option. |
| KEY1 | Enter gameplay automatically on connection. Send Up, Down, Left, Right, Select and Back to the host. | A host event viewer sees arrows, Enter and Escape respectively. Test taps, a two-second direction hold, rapid alternation and releases. No duplicated presses or stuck keys. |
| KEY2 | Open local session controls without a Menu button. Resume, send Escape, change input mode, reconnect or disconnect. | Hold Back for 650 ms. The overlay consumes this gesture completely. A short Back in play sends one Escape. Back in local UI navigates locally. Test the alternate gesture described in the design when Back delivery is limited. |
| GAME1 | Choose low latency (default 1280×720 on HD displays), quality (1920×1080) or 4K (3840×2160, default for new profiles in a 4K output mode), fit the entire desktop and retain the choice per profile. | Verify aspect ratio, readable text and stable play during a 30-minute moving scene. Show active resolution and measured frame rate in optional diagnostics. |
| SND1 | Hear game sound on the TV by default, mute locally and adjust volume with OS controls. | Test left/right playback, audio focus loss, resume and reconnect. Muting must leave video and input usable. |
| MIC1 | Independently opt into sending a microphone to the host. | Confirm input in a Windows recording app with a supported device. Deny permission and unplug during capture. Playback and gameplay continue. |
| CAM1 | Independently opt into forwarding an Android-visible camera to a host app. | Select a source and verify live motion in a compatible Windows camera consumer. Test no device, policy refusal, permission revocation and unplug. Keep the desktop usable. |
| PRIV1 | Know when each sensor is active and stop it from the overlay. | Neither sensor starts without per-session consent. Show persistent capture indicators. Stop on background, disconnect and loss of authorization. Reconnect requires new consent. |
| NET1 | Recover from timeout, invalid credentials, host rejection, Wi-Fi loss and sleep. | Show actionable, sanitized errors and remote-accessible Retry and Edit. Never loop on a bad password. After reconnect no queued input or capture resumes. |
| REL1 | Install a signed APK and upgrade in place. | On both devices verify signature, package, version increase, preserved profiles and working Forget after update. |

Camera and microphone forwarding are required capabilities on compatible hardware and hosts. A remote's voice button, a projector sensor or an attached USB camera may be unavailable to Android apps. Report unsupported sources explicitly. Record a blocked positive test separately from a passing fallback test. Qualify each capture path with a real accessible source before advertising it.

## Gaming measurements

Provisional engineering targets on a quiet LAN with measured median RTT at or below 10 ms, at 720p with sound on and capture off. Aim for 60 fps where negotiated, at least 30 displayed updates/s during continuous motion and p95 input-to-photon at or below 120 ms. These are targets pending measurements.

Use a host test scene that changes color on arrow down. Film the remote actuation and screen together at 240 fps for 100 taps. Report median and p95 in milliseconds, including display processing. Measure Back separately because it resolves on release. Log presented updates, stalls, audio gaps, thermal behavior, host GPU, codec, link and display mode. Repeat with camera and microphone enabled to quantify cost. Publish misses and adjust defaults before making performance claims.

## Boundaries

First release excludes gamepad emulation, arbitrary USB tunneling, unattended sensor capture, cloud credential sync, WAN traversal and store distribution. The release channel is GitHub Releases. A design commit must never trigger signing or publication.
