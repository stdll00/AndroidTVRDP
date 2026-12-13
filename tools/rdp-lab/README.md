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

The [latency workflow](../../.github/workflows/rdp-benchmark.yml) uses a standard Ubuntu runner with KVM and an Android 9 TV x86 image. It starts the color scene on runner loopback, installs the x86 debug APK, and launches it with the test PC selected for startup connection. It waits for the remote desktop, then checks 35 Right key presses and releases against the server log.

Push a fresh `rdp-bench-*` tag at the revision to test, or rerun an existing GitHub Actions job for the same revision. The report discards five warm-up taps and retains 30 samples.

- **Host input to capture** measures from the start of the ADB command to detection of the new color in the Android screenshot. It includes ADB command startup and screen capture.
- **App key dispatch to draw** measures from the Right key handler to the draw call for the matching decoded frame. The workflow enables these timestamps in the debug APK. Display composition and panel response remain outside this interval.
