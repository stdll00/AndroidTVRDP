# Local lab results

## Linux graphics comparison · December 13, 2026

FreeRDP Shadow and xfreerdp3 3.15.0 ran on two 1280×720 Xvfb displays on the same cloud machine with the emulator stopped. The client used loopback TLS, a pinned certificate and `/network:lan`. Each row is a separate connection with five warm-up taps followed by 30 Right taps. The scene received all 175 presses and releases. Sampling ran from X11 key injection to the expected center color on the client display, with a 5 ms sleep between polls.

| Requested client settings | Median | p95 |
| --- | ---: | ---: |
| `/gfx:AVC420:off,AVC444:off,RFX:off,progressive:off` | 139.7 ms | 524.3 ms |
| `/gfx:RFX` | 238.3 ms | 777.4 ms |
| `/bpp:16` | 412.6 ms | 929.9 ms |
| `/bpp:32` | 207.5 ms | 565.3 ms |
| `/gfx:AVC420` | 179.6 ms | 501.5 ms |

These are requested settings. The test did not trace the codec used for each frame. The Linux client, shared CPU and flat color changes limit transfer to Android games. This single sweep gives little reason to force a 16-bit mode. Keep the 720p GFX default pending a moving-scene test on the target TVs.

The current Android build disables FFmpeg, OpenH264 and the experimental MediaCodec backend. The upstream H.264 and AAC MediaCodec objects compiled separately for x86 API 28. Before enabling this backend, test a negotiated AVC session, frame delay under motion, audio and fallback on both ARM devices.

## GitHub Actions · December 13, 2026

The [completed benchmark](https://github.com/stdll00/AndroidTVRDP/actions/runs/49060460427) used commit `6aedc55`. A standard Ubuntu 24.04 runner ran an Android 9 TV x86 emulator with KVM and SwiftShader. FreeRDP Shadow ran on the same host over loopback via ADB reverse. The RDP desktop was 1280×720. Audio, microphone and camera forwarding were disabled.

| Interval | Samples | Minimum | Median | p95 | Maximum |
| --- | ---: | ---: | ---: | ---: | ---: |
| App Right key dispatch to draw call for the matching RDP frame | 30 | 332.7 ms | 418.3 ms | 590.3 ms | 659.9 ms |
| Host ADB command start to color detection in the Android screenshot | 30 | 813.4 ms | 1061.1 ms | 2339.6 ms | 3507.7 ms |

Five warm-up taps were excluded. The server log contained all 35 Right presses and all 35 releases. The successful screencap calls took 330.4 ms at the median, including transport to the host. The app interval includes the RDP server response, decoding and the Android draw call. It ends before physical display presentation.

The run exceeded the 120 ms p95 target in this setup. Physical remote input, the Windows host and TV display response require the [device acceptance test](../../SPEC.md). The run artifact contains both sample lists and the server log.

An earlier run reached the desktop but delivered no Right events. The app now sets WinPR's extended-key flag for all four arrow keys, matching FreeRDP's Android keyboard mapping.

## December 13, 2026

- FreeRDP Shadow 3.15.0 served a 1280×720 Xvfb desktop over loopback TLS. FreeRDP's Linux client displayed XGalaga over a separate RDP connection.
- The color scene logged 30 Right presses and 30 releases per run. Observations ran from X11 input injection to the expected center-pixel change in the Linux RDP client. Polls requested a 5 ms delay and could take longer under CPU load.
- The Android x86 client and its FreeRDP libraries built against API 28. The test APK passed signature verification. The build includes Camera2 NDK, RDPSND and AUDIN. Channel availability and working hardware capture require an end-to-end test.
- The Linux host and its Docker daemon lacked `/dev/kvm`. The Android 9 TV x86 image answered ADB under TCG software emulation. Android PackageInstaller failed while resolving and writing to internal storage because `StorageManager` was null. The app session and Android latency test could not run. A separate attempt to start the JNI bridge through the guest Java runtime also aborted before connecting.
- GitHub Actions built the Android debug APK at `46b1471`. Inspection of that artifact confirmed minimum API 28, the TV launcher activity, FreeRDP libraries for arm64-v8a and armeabi-v7a, and a valid v2 debug signature. [Build and artifact](https://github.com/stdll00/AndroidTVRDP/actions/runs/49057198253)

| Linux control run | Input responses | Median | p95 |
| --- | --- | --- | --- |
| Emulator and native build running | 30/30 | 735.4 ms | 1699.1 ms |
| Emulator running after the native build | 30/30 | 315.9 ms | 904.6 ms |
| Emulator paused after the native build | 30/30 | 129.2 ms | 1599.3 ms |

The measurements varied substantially on the shared cloud host. The Linux control missed the 120 ms p95 target in every run. The [gaming acceptance target](../../SPEC.md) requires measurements on the actual TV and Windows host.
