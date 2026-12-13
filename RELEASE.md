# APK delivery plan

Design only. There is no runnable workflow, signing key, APK or release tag yet. The intended destination is [GitHub Releases](https://github.com/stdll00/AndroidTVRDP/releases). Assets published there will be public.

## Implementation milestones

| Order | Scope | Exit evidence |
| --- | --- | --- |
| 1 | Pin FreeRDP and toolchains, build a minimal TV shell and native bridge | Pass the [API 28 compatibility gate](DESIGN.md) and inventory both devices |
| 2 | Profiles, authentication, host verification and encrypted storage | TV1–TV2 and SEC1–SEC2 including invalidation and certificate change tests |
| 3 | Direct play, local overlay, lifecycle and game audio | KEY1–KEY2, GAME1, SND1 and NET1 on both remotes |
| 4 | Camera and microphone redirection | MIC1, CAM1 and PRIV1 with positive and fallback evidence |
| 5 | Signed candidate, install and upgrade rehearsal | REL1 and reviewed qualification report for the exact APK digest |

Commit and push each reviewed increment with its tests and update the evidence table for each candidate. Keep untested device claims out of release notes.

## Proposed artifact contract

- Stable application ID candidate `com.stdll00.androidtvrdp`. Confirm ownership and reserve it before the first signed build. A separate debug suffix allows side-by-side installation.
- Minimum API 28. Pin the compile and target SDKs, JDK, Gradle wrapper and checksum, Android Gradle plugin, NDK, CMake, build tools, FreeRDP SHA, patches and dependency checksums in source control. Review updates through pull requests.
- One universal ARM APK with armeabi-v7a and arm64-v8a, including every required native library per ABI. Debug emulator packages stay separate. Disable Java and JNI debugging in release builds. Inspect the final manifest, permissions, native library alignment and dependencies.
- Use protected tags such as `v0.1.0-rc.1` and `v0.1.0`. Set versionName from the tag without v. Allocate a strictly increasing versionCode in a reviewed version file, including prereleases. Reject reuse or downgrade. Never replace published binaries.
- Publish `AndroidTVRDP-v0.1.0-universal.apk`, SHA256SUMS, signing certificate SHA-256 fingerprint, third-party notices and build provenance. Include source revision, upstream pin, enabled codecs, device results, known limits and upgrade instructions. Audit Apache-2.0 attribution and all linked libraries and codec redistribution terms before distribution.

## Future GitHub Actions jobs

| Trigger | Work | Access |
| --- | --- | --- |
| Pull request or push to `master` | Clean checkout with pinned submodules, dependency verification, lint, unit tests, debug assembly, API 28 smoke tests and short-lived debug artifact | Read-only contents. No release environment or signing credentials |
| Protected version tag | Verify tag points to reviewed `master` history and successful checks. Repeat checks from clean source. Assemble unsigned release and produce a manifest of hashes and versions | Read-only contents. No signing credentials |
| Approved signing environment | Fetch the exact unsigned artifact by run and digest, verify provenance, align, sign, verify and retain the signed candidate for device testing | Restricted signing secrets. No repository write or project build scripts |
| Approved publication after qualification | Match signed digest to the test report, verify signature and checksums, create a draft release, validate downloaded assets and publish. Mark release candidates as prereleases | Only this job gets contents write. No signing secrets |

Pin actions to full commit SHAs. Use isolated ephemeral runners, environment reviewers and tag restrictions. Serialize release jobs. Never execute untrusted pull request code with secrets. Fail closed on missing evidence, mismatched digest, existing release, failed checks or unavailable protections. Keep failed drafts unpublished.

### Signing operations

Generate the production key offline once. Store an encrypted recovery copy separately and test recovery. Use a protected signing service or scoped environment secrets for the keystore, alias and passwords. Never commit key material, fall back to a debug key or print secrets. Use temporary restricted files, pass passwords through secret references and remove files even on failure.

Run zipalign before apksigner. Verify alignment and run `apksigner verify --verbose --print-certs --min-sdk-version 28` on the final bytes. Require a valid v2 or later signature compatible with API 28 and compare the certificate digest to the approved fingerprint. Hash after signing. Publish the exact tested bytes without rebuilding.

### Device report and recovery

Record model, firmware, API, ABI list, remote model, host build and policy, display mode, network, APK digest and each [specification](SPEC.md) test result. Exercise clean sideload and upgrade from the last signed version. For the first release, rehearse an upgrade from a lower-code internal build signed by the same key. Verify preserved encrypted profiles, capture consent reset and credential deletion. Use synthetic accounts and redact identifiers.

Block stable release on failed required tests. Mark unsupported capture combinations explicitly and require a positive end-to-end test for each advertised capture path. If hardware is unavailable, keep the affected claim unverified and limit distribution to clearly labeled test builds.

For a regression, flag the affected release, halt rollout and ship the last good source with a higher versionCode and the same signing key. Check data migration compatibility before rollback. Avoid uninstalling as a routine recovery step because it destroys local credentials.
