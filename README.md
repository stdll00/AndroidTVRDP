# AndroidTVRDP

A proposed [FreeRDP](https://github.com/FreeRDP/FreeRDP/tree/master) client for playing Windows games with a TV remote. The priority devices are the Aladdin X2 Plus on Android 9 and the third-generation Fire TV Cube.

**Design stage.** There is no installable APK yet. Device compatibility, capture support and latency are unverified.

- [Product specification](SPEC.md) covers remote-only setup, saved credentials, gameplay, sound, camera and microphone acceptance tests.
- [Technical design](DESIGN.md) maps the TV UI to FreeRDP, explains the API 28 compatibility work and defines input, security and media behavior.
- [APK delivery plan](RELEASE.md) defines implementation milestones, signed builds, device qualification and GitHub Releases.

In the proposed default layout, the D-pad sends arrow keys, Select sends Enter, a short Back sends Escape and holding Back opens local session controls. Games must accept keyboard input and run inside a Windows RDP session.

The first engineering milestone is an API 28 connection test on both ARM ABIs. The reviewed upstream Android project defaults to API 29.
