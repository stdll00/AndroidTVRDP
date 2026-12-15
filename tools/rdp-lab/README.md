# Local RDP lab

The image runs FreeRDP Shadow on an isolated Xvfb desktop. It includes a stationary test scene and the freely available game XGalaga. Bind the port to loopback because this disposable test server uses TLS without account authentication.

```sh
docker build -t androidtvrdp-lab tools/rdp-lab
docker run --rm --name tv-rdp-scene -p 127.0.0.1:3390:3389 androidtvrdp-lab
```

For an Android TV 7.1 or 9 x86 AVD, build `:app:assembleDebug` with `-PandroidTvRdpDebugAbis=x86` and install `app/build/outputs/apk/debug/app-debug.apk` using ADB. Forward the host port to the emulator.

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

The [latency workflow](../../.github/workflows/rdp-benchmark.yml) uses a standard Ubuntu runner with KVM and an Android 9 TV x86 image. It starts the color scene on runner loopback, installs the x86 debug APK, and launches it with the test PC selected for startup connection. It waits for the remote desktop and checks Right key presses and releases against the server log.

Push a fresh `rdp-bench-*` tag at the revision to test, or rerun an existing GitHub Actions job for the same revision. The same emulator runs a debug APK with unoptimized native libraries, then another with optimized native dependencies (`-PoptimizeDebugFreeRdp=true`, CMake RelWithDebInfo). Each build runs once with screenshot polling and once with only the app log observed during input. Each pass excludes five warm-up taps and retains 30 samples. The second pass still uses one initial screen check before tapping.

- **Host input to capture** measures from the start of the ADB command to detection of the new color in the Android screenshot. It includes ADB command startup and screen capture.
- **App key dispatch to draw** measures from the Right key handler to the draw call for the matching decoded frame. The workflow enables these timestamps in the debug APK. The first interval ends at the FreeRDP graphics callback containing the new center color. It includes server processing, transport and decoding. The next covers locking and copying that update into the bitmap. The final interval includes scheduling and drawing. Display composition and panel response remain outside these timings. Compare the complete interval directly because percentiles of individual stages do not add up to the percentile of the total.

## Connection options

Edit a connection and enable **H.264 AVC420 (experimental)**, **Prioritize remote input (experimental)**, or both. Save and reconnect after changing the switches. For AVC420 use a host that supports Graphics Pipeline 8.1. Hold Back to check the session controls for AVC420 confirmation. MediaCodec can select a software decoder on some devices. For the decoder name, inspect `adb logcat -d -s com.freerdp.codec:D` for `MediaCodec using video/avc codec`.

An `rdp-bench-unified-*` tag checks all four switch combinations with one APK and a FreeRDP Shadow scene that includes a moving marker and periodic full-desktop updates. The benchmark checks the native input mode and AVC420 decoder for each combination. It retains 15 app-to-draw samples after five warm-up taps per combination. Test the decoder and display latency on each TV with a Windows host.

### In-session latency display

Hold Back, or hold Select if configured, and choose **Show latency display**. The choice is saved per connection. Use **Hide latency display** to turn it off. **RDP RTT** is the latest round-trip time reported by the server. A dash means the server has sent no reading. An older reading shows its age. **Updates/s** counts desktop updates drawn by the Android app, so it can reach zero on a static screen. These values do not measure button-to-screen delay.

The unified benchmark also enables the display on the profile with both experiments off and checks its text in the connected Android 9 emulator.

## TV interface and UHD

Push an `rdp-bench-unified-ui-*` tag to run the TV interface check on API 25 and 28. Each job checks the running Android TV SDK level, captures the first launch, loads two legacy profiles, navigates the editor with remote keys and saves the 4K choice. The test opens a 3840 × 2160 Shadow desktop, checks on-screen responses to input and reads the desktop size in the session controls. The emulator output is 720p. Verify the physical panel resolution, refresh rate and input delay separately on the TV.
