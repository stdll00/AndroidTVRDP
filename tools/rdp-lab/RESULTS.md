# Local lab results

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
