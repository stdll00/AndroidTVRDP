# AndroidTVRDP

A standalone Remote Desktop (RDP) client for Android TV and Fire TV. The APK includes [FreeRDP](https://github.com/FreeRDP/FreeRDP/tree/master) and connects directly to an RDP server. Install the APK on the TV, enable Remote Desktop on a supported PC and add the PC in the app. No companion app, relay, Docker container or separate FreeRDP installation is required.

The client opens the remote desktop. Gaming with a TV remote is a primary use case. The current in-session controls cover arrows, Enter and Escape. Applications requiring mouse input or full keyboard typing need additional controls. The priority devices are the Aladdin X2 Plus on Android 9 and the third-generation Fire TV Cube.

**[Download a test APK](https://github.com/stdll00/AndroidTVRDP/releases)** · Each published master build includes one universal APK for 32-bit and 64-bit ARM.

**Development build.** The app targets Android 9 (API 28) and includes a TV profile editor, certificate verification, password storage and remote input. The signed release requires qualification on both target devices.

- [Product specification](SPEC.md) covers remote-only setup, saved credentials, gameplay, sound, camera and microphone acceptance tests.
- [Technical design](DESIGN.md) maps the TV UI to FreeRDP, explains the API 28 compatibility work and defines input, security and media behavior.
- [APK delivery](RELEASE.md) documents GitHub Actions, signing, device qualification and publishing through GitHub Releases.

In the default layout, the D-pad sends arrow keys, Select sends Enter, a short Back sends Escape and holding Back opens local session controls. Games must accept keyboard input and run inside a Windows RDP session.

To open a particular PC when launching the app from the TV home screen, edit its profile, select **Connect to this PC when the app starts**, and save. Only one PC can be selected at a time. A new app launch connects immediately when the server is trusted and the login is saved. Otherwise, the app opens that PC's connection screen. Cancel returns to the connection list. To turn startup connection off, clear the same checkbox and save.

Use the D-pad to choose a PC, press Select to connect, or move right to edit it. The interface follows the TV language for English and Japanese. In the editor, **Resolution** selects 720p, 1080p or 4K (3840 × 2160). New connections default to 4K when the TV is currently outputting 4K and to 720p otherwise. Existing connections retain their saved resolution. A 4K connection requests a dedicated 2160p surface even when Android renders its menus at 1080p. The RDP host, TV and HDMI output determine the actual resolution and refresh rate. For lower latency, try 720p.

To try the gaming options, edit a connection profile. **Prioritize remote input (experimental)** sends queued key events ahead of new graphics work when both are ready. **H.264 AVC420 (experimental)** requests H.264 desktop updates and decodes them through Android MediaCodec when the server sends AVC420. Both switches default to off. You can use either one or both. Save and reconnect to apply the settings. The session menu shows whether AVC420 has been decoded.

During a session, hold Back (or Select if configured) and choose **Show latency display**. The app saves the setting per connection. **RDP RTT** shows the latest server-reported round-trip time and displays a dash until the server sends one. **Updates/s** counts desktop updates drawn by the app. Button-to-screen delay requires a separate measurement.

## Build and test

Use JDK 17 and install Android SDK Platform 35, Build Tools 35.0.0, NDK 29.0.13113456 and CMake 4.1.2. The native build also uses Git, GNU patch, Perl, Make and pkg-config.

```sh
git submodule update --init --recursive
./gradlew :app:assembleDebug
```

The default debug APK contains both ARM ABIs. Debug builds use RelWithDebInfo for FreeRDP and its CMake dependencies. Pass `-PoptimizeDebugFreeRdp=false` to disable those optimizations when debugging native code. For an Android 9 TV x86 emulator, build with `-PandroidTvRdpDebugAbis=x86`. See the [local RDP lab](tools/rdp-lab/README.md) for a repeatable connection test and a latency measurement.

The Android build uses the FreeRDP graphics pipeline and bitmap rendering. Camera and microphone requests require consent and available Android devices. Actual redirection, graphics performance, system IME behavior and remote events need testing on the target TVs.
