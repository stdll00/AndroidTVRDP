# Local RDP lab

The image runs FreeRDP Shadow on an isolated Xvfb desktop. It includes a stationary test scene and the freely available game XGalaga. Bind the port to loopback because this disposable test server uses TLS without account authentication.

```sh
docker build -t androidtvrdp-lab tools/rdp-lab
docker run --rm --name tv-rdp-scene -p 127.0.0.1:3390:3389 androidtvrdp-lab
```

For an Android 9 TV x86 AVD, build `:app:assembleDebug` with `-PandroidTvRdpDebugAbis=x86` and install `app/build/outputs/apk/debug/app-debug.apk` using ADB. Forward the host port to the emulator.

```sh
adb -s emulator-5556 reverse tcp:3390 tcp:3390
docker exec tv-rdp-scene openssl x509 -in /home/lab/.config/freerdp/shadow/shadow.crt \
  -noout -fingerprint -sha256
```

Create a profile for `127.0.0.1` port `3390` with **TLS-only server** selected. Compare the SHA-256 fingerprint before trusting the server. Use directions, Select and short Back. The scene names each key and changes color on key-down. Check the container logs for matched down and up events. Hold Back to open the session controls and verify the scene stays unchanged.

```sh
python3 tools/rdp-lab/measure.py --serial emulator-5556 --taps 30
```

Record the emulator image, resolution, host, graphics acceleration and individual measurements. This measures from host-side ADB injection to color detection in an emulator screenshot. ADB processing and screenshot capture are included. Use the physical input-to-photon method in the [specification](../../SPEC.md) for the TV gaming target.

To play XGalaga, run a second container with the `game` argument and port mapping `127.0.0.1:3391:3389`. Forward the second port with ADB and create a separate profile. Verify its fingerprint independently.

See the [local lab results](RESULTS.md) for measured data and the test environment.

## GitHub Actions benchmark

The [latency workflow](../../.github/workflows/rdp-benchmark.yml) uses a standard Ubuntu runner with KVM and an Android 9 TV x86 image. It starts the color scene on runner loopback, installs the x86 debug APK, and launches it with the test PC selected for startup connection. It waits for the remote desktop and checks all 140 Right key presses and releases against the server log.

Push a fresh `rdp-bench-*` tag at the revision to test, or rerun an existing GitHub Actions job for the same revision. The same emulator runs a debug APK with unoptimized native libraries, then another with optimized native dependencies (`-PoptimizeDebugFreeRdp=true`, CMake RelWithDebInfo). Each build runs once with screenshot polling and once with only the app log observed during input. Each pass excludes five warm-up taps and retains 30 samples. The second pass still uses one initial screen check before tapping.

- **Host input to capture** measures from the start of the ADB command to detection of the new color in the Android screenshot. It includes ADB command startup and screen capture.
- **App key dispatch to draw** measures from the Right key handler to the draw call for the matching decoded frame. The workflow enables these timestamps in the debug APK. The first interval ends at the FreeRDP graphics callback containing the new center color. It includes server processing, transport and decoding. The next covers locking and copying that update into the bitmap. The final interval includes scheduling and drawing. Display composition and panel response remain outside these timings. Compare the complete interval directly because percentiles of individual stages do not add up to the percentile of the total.

## AVC420 / MediaCodec preview

The debug preview has its own launcher entry, **Android TV RDP (AVC Preview)**, and its own profiles. Add a connection, enable **H.264 AVC420 (experimental)** in its editor, save, and connect. To try the existing graphics mode, clear the checkbox and reconnect. The preview advertises Graphics Pipeline 8.1 for AVC420 and 8.0 for compatibility. Use a host that supports AVC420 with Graphics Pipeline 8.1. The graphics mode the server sends can be different from the mode requested by the client. Hold Back to check the session controls for AVC420 confirmation. MediaCodec can select a software decoder on some devices. For the decoder name, inspect `adb logcat -d -s com.freerdp.codec:D` for `MediaCodec using video/avc codec`.

Build locally with `./gradlew -PandroidTvRdpAvcPreview=true :app:assembleDebug` or download the ARM preview from the PR's CI run. The same APK supports armeabi-v7a and arm64-v8a and requires Android 9 or later.

An `rdp-bench-avc-*` tag runs both profile settings on the same Android 9 x86 emulator with a moving marker and periodic full-desktop updates that preserve the measured hue. The loopback server is FreeRDP Shadow. FreeRDP decoder statistics verify that the AVC pass decoded an AVC420 picture through MediaCodec. The baseline pass checks that no AVC420 picture was decoded. Each setting runs 30 measured taps with concurrent screenshots and 30 with only draw logging. Treat these numbers as emulator results. Test the decoder and display latency on each TV with a Windows host.


### In-session latency display

Hold Back, or hold Select if configured, and choose **Show latency display**. The choice is saved per connection. Use **Hide latency display** to turn it off. **RDP RTT** is the latest round-trip time reported by the server. A dash means the server has sent no reading. An older reading shows its age. **Updates/s** counts desktop updates drawn by the Android app, so it can reach zero on a static screen. These values do not measure button-to-screen delay.

An `rdp-bench-avc-hud-*` tag enables the display on the GFX test profile and checks the HUD text in the connected Android 9 emulator.
