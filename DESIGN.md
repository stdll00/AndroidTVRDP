# Android TV client design

The [product specification](SPEC.md) targets a standalone Android APK. The app connects directly to the host through FreeRDP and its bundled native dependencies. The Docker server and Android emulator are test fixtures. Device qualification is pending.

Both debug CI and the release build check the APK for 32-bit and 64-bit ARM libraries, their ELF architectures, linked library names and required symbol names against the API 28 NDK stubs. This static check cannot verify runtime loading, negotiated channels, hardware or authentication. See the [lab results](tools/rdp-lab/RESULTS.md) for test coverage.

## Upstream boundary and first decision

Use FreeRDP master as the source, pinned for this review to [b0347955](https://github.com/FreeRDP/FreeRDP/tree/b0347955f4a32dd17f0622cfb2021db4b4bb73c3). In implementation, record the full revision as a submodule and keep compatibility patches versioned here. Review upstream updates separately. Never build a release against floating master.

| Evidence at the reviewed revision | Consequence |
| --- | --- |
| [Android build defaults](https://github.com/FreeRDP/FreeRDP/blob/b0347955f4a32dd17f0622cfb2021db4b4bb73c3/client/Android/Studio/build.gradle) set MIN_API to 29 by default. [Modules](https://github.com/FreeRDP/FreeRDP/blob/b0347955f4a32dd17f0622cfb2021db4b4bb73c3/client/Android/Studio/settings.gradle) separate the app and core. | Use a Java TV activity with a narrow adapter over the freeRDPCore JNI bridge. Start with MIN_API=28 and check the complete dependency graph. |
| [LibFreeRDP.java](https://github.com/FreeRDP/FreeRDP/blob/b0347955f4a32dd17f0622cfb2021db4b4bb73c3/client/Android/Studio/freeRDPCore/src/main/java/com/freerdp/freerdpcore/services/LibFreeRDP.java) exposes session, bitmap, input, authentication and certificate hooks. Its argument builder handles passwords and an accept-all setting. | Keep upstream JNI package names. Isolate mobile settings and replace argument construction with a typed allowlist and a private authentication callback. |
| [Android JNI](https://github.com/FreeRDP/FreeRDP/blob/b0347955f4a32dd17f0622cfb2021db4b4bb73c3/client/Android/Studio/freeRDPCore/src/main/cpp/android_freerdp.c) converts virtual keys to scan codes and queues events. | Supply Windows virtual keys. Verify extended arrows on the host before optimizing input. |
| [Camera backend](https://github.com/FreeRDP/FreeRDP/blob/b0347955f4a32dd17f0622cfb2021db4b4bb73c3/channels/rdpecam/client/android/CMakeLists.txt) uses Camera2 NDK. [Playback](https://github.com/FreeRDP/FreeRDP/blob/b0347955f4a32dd17f0622cfb2021db4b4bb73c3/channels/rdpsnd/client/CMakeLists.txt) and [recording](https://github.com/FreeRDP/FreeRDP/blob/b0347955f4a32dd17f0622cfb2021db4b4bb73c3/channels/audin/client/CMakeLists.txt) offer conditional AAudio and OpenSL ES builds. | Test compiled features, enumerated devices, server negotiation and actual media independently. |

**Compatibility gate.** Build all native dependencies with the API 28 NDK platform for both ARM ABIs. Inspect merged manifests, transitive minimum SDKs, lint findings, dynamic dependencies and imported symbols. Exercise class loading, native initialization, TLS/NLA, first frame, six key events and sound on API 28. Guard newer APIs and provide older paths. Never force a manifest override to mask an incompatible library. If the UI or persistence dependencies block API 28, extract the JNI bridge into a minimal library with matching callbacks and patch native dependencies separately. If still blocked, document the specific dependency and evaluate a maintained earlier revision with security fixes before changing the baseline.

The [Android input patch](app/src/main/cpp/android-input-first.patch) adds a per-session input scheduling flag. When the profile opts in, the worker checks for disconnect, drains queued Android input and then services transport events. A graphics update already being decoded still runs to completion. The default session keeps the upstream transport-first order. CMake applies the patch to a build directory copy of the pinned JNI source. Review the patch when changing the submodule.

The profile independently controls H.264 AVC420. With AVC420 enabled, the client advertises Graphics Pipeline 8.1 for AVC420 and 8.0 for compatibility. The server can send ordinary graphics updates. The session menu confirms AVC420 only after the decoder has processed a picture. With AVC420 disabled, the client requests the standard graphics pipeline with H.264 disabled. MediaCodec is compiled into all builds and can select a software decoder. Both experiments default to off for new and existing profiles.

## Ownership and data flow

- **TV shell** — one landscape activity, Android Views with deterministic D-pad focus, high contrast, overscan-safe margins and focus restoration by stable ID. Declare MAIN with LEANBACK_LAUNCHER and a regular launcher entry, banner and icon. Mark touchscreen, leanback, camera, autofocus and microphone hardware optional. Audit the merged manifest for inherited mobile services, permissions and exported components.
- **Profile store** — app-private profile metadata plus a separate encrypted secret record. No shared external storage. UI receives a saved flag only.
- **Session controller** — one active connection and one serialized lifecycle owner. The UI sends intents and receives immutable states. A worker handles blocking native calls. Native callbacks post results tagged with a session generation. Discard stale results. A trust or authentication prompt waits on a cancellable response off the UI thread, with timeout and a separate cancellation path.
- **FreeRDP adapter** — owns the native instance, validated options, authentication, certificate decisions and channel registration. Deliver ordered key transitions through the native event queue independently of frame scheduling. Stop producers, drain callbacks and join the worker before freeing the handle.
- **Presentation** — FreeRDP copies changed regions into a persistent bitmap. The Android view schedules a redraw for the next display frame. Bitmap updates and drawing share a lock. The debug benchmark records the time spent waiting for that lock and copying, plus time to the matching draw call. A 4K profile uses a dedicated 3840 × 2160 SurfaceView with hardware canvas drawing. The TV can composite this surface at UHD while rendering its menus at a lower resolution. The app requests a supported UHD output mode during the session and releases that preference on return to the profile list.

### Connection flow

Profiles → Editor or Connect → optional media consent → Connecting → Trust/Auth as requested → Playing ↔ Overlay → Closing → Profiles. Failed attempts go through Closing to an error view with Retry, Edit and Cancel. Keep a local cancel target reachable during negotiation. Never silently downgrade security.

On activity focus loss, release held keys and pause input. On background or screen off, stop capture, mute and close the session. On network loss clear local state, close and offer a manual reconnect. Reconnect starts a new generation with no inherited keys or sensor grants. Only offer Resume for a live connection.

## Input contract

Route each physical event to one owner before normal view dispatch. Editor, IME, permission dialogs, trust prompts and overlay own local navigation. A game receives events only when its surface is focused in Playing.

| Remote input | Host virtual key in default play mode |
| --- | --- |
| DPAD_UP / DOWN / LEFT / RIGHT | VK_UP / VK_DOWN / VK_LEFT / VK_RIGHT |
| DPAD_CENTER or ENTER | VK_RETURN |
| BACK short press | VK_ESCAPE down then up |
| BACK hold ≥ 650 ms | Local overlay only |
| Home, power, volume, voice | Leave to OS |

Track physical keys by device and key code and reference-count matching virtual keys. Send down once on the first down and up on final release. Ignore OS repeats by default. On cancellation, mode switch, focus loss or orderly close, synthesize releases while connected and suppress trailing ups. If transport fails, discard the old queue. Test real remotes for missing releases and intercepted keys.

Back is reserved until release or the monotonic hold deadline. Cancel the timer on focus loss. Consume the release after opening the menu. Handle Android Back callbacks and raw events through a single path to avoid double Escape. For callback-only Back, enable **Hold Select for menu** in the pre-connect remote test. Short Select then sends Enter on release, long Select opens the overlay and Back callbacks send Escape. Expose Send Enter and Send Escape in the overlay. If the OS consumes Back entirely, report direct Back as unavailable. If neither hold works, provide a preselected local toolbar mode with focusable Send controls and Disconnect. Such a device fails direct-play qualification.

## Credentials and host trust

Store profile UUID, canonical host, port, domain, username, resolution, input mode and sound preference. Bind the password to the UUID and endpoint/account tuple using versioned, length-delimited AES-GCM associated data. Generate a non-exportable Android Keystore AES key per saved profile, use a fresh provider-generated IV for each write and persist only IV, ciphertext, authentication tag and schema version. Do not require a biometric or lock screen. Hardware backing varies. Disable backup and exclude records from device transfer.

Verify TLS chain and hostname or a specifically confirmed endpoint pin before supplying a saved password. Persist explicit exceptions by endpoint and SHA-256 certificate fingerprint. A pin mismatch takes precedence over normal trust. Fail closed if the adapter cannot enforce ordering. Test callback order during NLA with an instrumented test host. Use ephemeral credential buffers, clear mutable copies promptly and audit unavoidable JNI copies. Never serialize secrets into command arguments, URIs, saved UI state, screenshots or diagnostics. Disable keyboard learning where supported and use a secure window for entry.

Save only after successful authentication and explicit opt-in. On Forget, identity change or deletion remove the key and ciphertext. Invalidation, corrupt records or decryption failure clear saved status and prompt again. An authentication rejection suppresses automatic reuse until corrected. Disable clipboard, drive and unrelated redirection by default.

## Media and latency

1. Request the selected desktop size at connection. Probe graphics capabilities and try negotiated H.264 when available and performant. Keep a tested bitmap fallback. Measure decode, render and queue time independently. Lower resolution on user-approved reconnect if sustained stalls occur. Disable wallpaper and desktop animations by default.
2. Route RDPSND to local output with audio focus. Try AAudio first and verify OpenSL ES fallback. Bound buffering and count underruns. Preserve system volume handling. Degrade to silent play with an explanation if unavailable.
3. Gate AUDIN and MS-RDPECAM independently before connection. Explain destination and request RECORD_AUDIO or CAMERA only on opt-in. Enumerate actual audio inputs and Camera2 IDs. Check the FreeRDP camera capability and experimental-feature prompt. Confirm the Android backend honors the selected ID, extending the adapter if necessary. Never substitute another source silently.
4. Start camera negotiation at a modest supported format near 640×480 at 15 fps. Bound capture queues and drop stale frames. Show separate pending, active and unavailable states based on channel and device callbacks. Handle server policy denial without aborting play.
5. Stop capture locally before changing channels. If live reconfiguration is unavailable, disable the source immediately and offer a reconnect with updated options. If capture cannot be stopped independently, close the session. Test teardown from every state and confirm device release.
