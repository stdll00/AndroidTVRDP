# Local lab results

## December 13, 2026

- FreeRDP Shadow 3.15.0 served a 1280×720 Xvfb desktop over loopback TLS. FreeRDP's Linux client displayed XGalaga over a separate RDP connection.
- The color scene logged 30 Right presses and 30 releases per run. Observations ran from X11 input injection to the expected center-pixel change in the Linux RDP client. The poll interval was approximately 5 ms and could grow under CPU load.
- The Android x86 client and its FreeRDP libraries built against API 28. The test APK passed signature verification. The build includes Camera2 NDK, RDPSND and AUDIN. Channel availability and working hardware capture require an end-to-end test.
- The selected Linux host and its Docker daemon lacked `/dev/kvm`. The Android 9 TV x86 image started under TCG software emulation. Even functional Android tests in this setup do not establish device-level latency.

| Linux control run | Input responses | Median | p95 |
| --- | --- | --- | --- |
| Emulator and native build running | 30/30 | 735.4 ms | 1699.1 ms |
| Emulator running after the native build | 30/30 | 315.9 ms | 904.6 ms |

Both runs shared a CPU-limited cloud host with the software emulator. The [gaming acceptance target](../../SPEC.md) requires measurements on the actual TV and Windows host.
