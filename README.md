# AndroidTVRDP

A standalone Remote Desktop (RDP) client for Android TV and Fire TV. The APK includes [FreeRDP](https://github.com/FreeRDP/FreeRDP/tree/master) and connects directly to an RDP server. Install the APK on the TV, enable Remote Desktop on a supported PC and add the PC in the app. No companion app, relay, Docker container or separate FreeRDP installation is required.

The client opens the remote desktop. Gaming with a TV remote is a primary use case. The current in-session controls cover arrows, Enter and Escape. Applications requiring mouse input or full keyboard typing need additional controls. The priority devices are the Aladdin X2 Plus on Android 9 and the third-generation Fire TV Cube.

**[Download the latest release APK](https://github.com/stdll00/AndroidTVRDP/releases/latest)** · Each published master build includes one universal APK for 32-bit and 64-bit ARM.

The app supports Android 7.1 (API 25) and later and includes a TV profile editor, certificate verification, password storage and remote input. Install over the previous unified APK to keep saved connections. Hardware testing on the Aladdin X2 Plus and Fire TV Cube is still pending.

- [Product specification](SPEC.md) covers remote-only setup, saved credentials, gameplay, sound, camera and microphone acceptance tests.
- [Technical design](DESIGN.md) maps the TV UI to FreeRDP, explains the API 25 compatibility work and defines input, security and media behavior.
- [APK delivery](RELEASE.md) documents GitHub Actions, signing, device qualification and publishing through GitHub Releases.

In the default layout, the D-pad sends arrow keys, Select sends Enter, a short Back sends Escape and holding Back opens local session controls. Games must accept keyboard input and run inside a Windows RDP session.

## Share an existing Windows session (experimental)

On the Windows PC run `query session` and note the numeric ID of the active session you are authorized to share. Open **Options** next to the PC on the TV. Select **Standard RDP** to open the mode picker, choose **Shadow · View only** or **Shadow · Control**, enter the ID and choose **Use this session**. Press Left, save and connect. Check the PC and ID on the TV and approve sharing on Windows. IDs can change after sign-out. Choose **Standard RDP** again to resume ordinary logins.

Shadow requires a Windows account with session sharing rights, NLA, a host policy that permits the requested access and a trusted network that allows SMB and the Windows shadow listener. The usual RDP port alone is insufficient. Keep these services private. Windows can deny the request. The app always requests consent and never falls back to a separate login. Startup opens a confirmation screen even with a saved password because SMB authentication precedes the RDP listener certificate check.

The PC determines resolution. Audio, microphone and camera forwarding are disabled during sharing. View only suppresses remote keys. Hold Back (or Select if configured) for local controls. History records the mode and actual desktop size. Windows sharing, PC-side controllers and latency still need real-device validation.

## Connection settings

To open a particular PC when launching the app from the TV home screen, edit its profile, select **Connect to this PC when the app starts**, and save. Only one PC can be selected at a time. A new app launch connects immediately when the server is trusted and the login is saved. Otherwise, the app opens that PC's connection screen. Cancel returns to the connection list. To turn startup connection off, clear the same checkbox and save.

Use the D-pad to choose a PC, press Select to connect, or move right to open **Options** for that PC. Press Left on any setting to jump to **Save connection**, then Select to save. Move right again to the pencil to edit the account. The interface follows the TV language for English and Japanese. In either screen, **Resolution** selects 720p, 1080p or 4K (3840 × 2160). New connections default to 4K when the TV is currently outputting 4K and to 720p otherwise. Existing connections retain their saved resolution. A 4K connection requests a dedicated 2160p surface even when Android renders its menus at 1080p. The RDP host, TV and HDMI output determine the actual resolution and refresh rate. For lower latency, try 720p.

To try the gaming settings, open **Options**. **Prioritize remote input (experimental)** sends queued key events ahead of new graphics work when both are ready. **H.264 AVC420 (experimental)** requests H.264 desktop updates and decodes them through Android MediaCodec when the server sends AVC420. Both switches default to off. You can use either one or both. Save and reconnect to apply the settings. The session menu shows whether AVC420 has been decoded.

Enable **Show latency during play** before connecting or, during a session, hold Back (or Select if configured) and choose **Show latency display**. The app saves the setting per connection. **RDP RTT** shows the latest server-reported round-trip time and displays a dash until the server sends one. **Updates/s** counts desktop updates drawn by the app. Button-to-screen delay requires a separate measurement.

**Options** also shows the last 20 completed sessions for the selected PC, newest first. **Save latency history on this TV** defaults to on and works independently of the live display. Each row lists the requested resolution, the last drawn size if different, the enabled settings at connection time and the decoder if AVC420 was observed. A request alone does not confirm that the server used AVC420.

Compare the average, peak and sample count for two independent measurements. **RDP RTT** uses server reports, including any from negotiation. Missing reports show **No samples**. **Draw** starts at the first decoded update pending for a frame and ends after the app draws the bitmap to its canvas. This excludes video decoding, display composition and TV processing. Updates per second include idle time. Use the same scene and session length when comparing configurations.

History stays in app storage and contains no credentials, addresses or key presses. Turning recording off keeps existing results. **Clear history** removes results for this PC, as does deleting the profile or changing its account or endpoint.

## Build and test

Use JDK 17 and install Android SDK Platform 35, Build Tools 35.0.0, NDK 29.0.13113456 and CMake 4.1.2. The native build also uses Git, GNU patch, Perl, Make and pkg-config.

```sh
git submodule update --init --recursive
./gradlew :app:assembleDebug
```

The default debug APK contains both ARM ABIs. Debug builds use RelWithDebInfo for FreeRDP and its CMake dependencies. Pass `-PoptimizeDebugFreeRdp=false` to disable those optimizations when debugging native code. For an Android TV 7.1 or 9 x86 emulator, build with `-PandroidTvRdpDebugAbis=x86`. See the [local RDP lab](tools/rdp-lab/README.md) for a repeatable connection test and a latency measurement.

The Android build uses the FreeRDP graphics pipeline and bitmap rendering. The universal APK uses OpenSL ES for audio playback and recording on all Android versions. Camera and microphone requests require consent and available Android devices. Actual redirection, graphics performance, system IME behavior and remote events need testing on the target TVs.
