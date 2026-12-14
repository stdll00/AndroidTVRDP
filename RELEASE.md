# APK delivery

The repository has [CI](.github/workflows/ci.yml), an Android Gradle project, and an [APK release workflow](.github/workflows/release.yml). The master workflow signs and publishes regular releases. The separate protected version-tag workflow and hardware qualification are documented below. Publishing a release makes its assets publicly downloadable from [GitHub Releases](https://github.com/stdll00/AndroidTVRDP/releases).

## Implementation milestones

| Order | Scope | Exit evidence |
| --- | --- | --- |
| 1 | Pin FreeRDP and toolchains, build a minimal TV shell and native bridge | Pass the [API 28 compatibility gate](DESIGN.md) and inventory both devices |
| 2 | Profiles, authentication, host verification and encrypted storage | TV1–TV2 and SEC1–SEC2 including invalidation and certificate change tests |
| 3 | Direct play, local overlay, lifecycle and game audio | KEY1–KEY2, GAME1, SND1 and NET1 on both remotes |
| 4 | Camera and microphone redirection | MIC1, CAM1 and PRIV1 with positive and fallback evidence |
| 5 | Signed candidate, install and upgrade rehearsal | REL1 and reviewed qualification report for the exact APK digest |

Commit and push each reviewed increment with its tests and update the evidence table for each candidate. Keep untested device claims out of release notes.

## Protected version-tag artifact contract

- Stable application ID candidate `com.stdll00.androidtvrdp`. Confirm ownership and reserve it before the first signed build. A separate debug suffix allows side-by-side installation.
- Minimum API 28. Pin the compile and target SDKs, JDK, Gradle wrapper and checksum, Android Gradle plugin, NDK, CMake, build tools, FreeRDP SHA, patches and dependency checksums in source control. Review updates through pull requests.
- One universal ARM APK with armeabi-v7a and arm64-v8a, including every required native library per ABI. Debug emulator packages stay separate. Disable Java and JNI debugging in release builds. Inspect the final manifest, permissions, native library alignment and dependencies.
- Use protected tags such as `v0.1.0-rc.1` and `v0.1.0`. Set versionName from the tag without v. Allocate a strictly increasing versionCode in a reviewed version file, including prereleases. Reject reuse or downgrade. Never replace published binaries.
- Publish `AndroidTVRDP-v0.1.0-universal.apk`, SHA256SUMS, signing certificate SHA-256 fingerprint, third-party notices and build provenance. Include source revision, upstream pin, enabled codecs, device results, known limits and upgrade instructions. Audit Apache-2.0 attribution and all linked libraries and codec redistribution terms before distribution.

## GitHub Actions

| Trigger | Work | Access |
| --- | --- | --- |
| Pull request or push to `master` or `integration/**` | Check whitespace, local Markdown links and workflow syntax. When a Gradle project is present, run Android lint and unit tests, then retain the debug APK for seven days | Read-only contents. No signing credentials |
| Protected version tag | Check tag format and ancestry on `master`, run release lint and unit tests, and assemble and hash the unsigned APK | Read-only contents. No signing credentials |
| `apk-signing` environment | Download the unsigned artifact from the same run, check its hash, align and sign it, verify the APK and retain it with its SHA-256 checksum and signer fingerprint | Signing secrets only. No repository write or project build scripts |
| `apk-release` environment | Recheck hashes and upload the signed APK, checksums and fingerprint to a draft release. Mark RC tags as prereleases | Contents write. No signing secrets |

### Automatic master releases

Each push to `master` (including a merged pull request) has a separate run of [CI](.github/workflows/ci.yml). CI runs the Android release tasks with `-PandroidTvRdpMasterRelease=true`. After checks pass, the workflow signs one universal ARM APK, checks the asset hashes and publishes a regular [GitHub Release](https://github.com/stdll00/AndroidTVRDP/releases/latest) tagged `master-<CI run number>-<short SHA>`. For upgrades, master releases retain the original `com.stdll00.androidtvrdp.debug` package ID and distribution certificate. The release build disables debugging and the signing job rejects debuggable APKs. The version code is 1000 plus the CI run number. Reruns keep their original number. Preserve this sequence if replacing the workflow. A delayed build checks for newer published master releases before claiming Latest. Protected version tags use the separate release workflow.

Configure the repository Actions secret `TEST_APK_SIGNING` once with a GitHub CLI account that can write Actions secrets for `stdll00/AndroidTVRDP`. From the repository root, run the following command with the directory containing the existing `test-distribution.p12` and `keystore.pass` files.

```sh
tools/configure-test-signing.sh /path/to/private-signing-directory
```

The helper sends a single line containing the base64-encoded keystore, a colon and the password to `gh secret set` through standard input. Keep the signing directory private and outside the repository. The signing job checks the package, version code, API 28, both ARM ABIs and [pinned signing certificate](tools/test-apk-signer.sha256). Only the publish job receives write access. It checks the GitHub asset digests before publishing. Update [third-party notices](tools/THIRD-PARTY-NOTICES.txt) when changing dependency versions or their licenses.

A missing secret fails the signing job. After configuration, rerun failed jobs for the affected push. If an upload fails, rerun the failed job to finish the draft. Published files are immutable. When several pushes build concurrently, use the highest successful CI run number for upgrades.

Update an older Master or Input first test APK signed with the shared key in place to preserve settings. The old AVC420 preview used `com.stdll00.androidtvrdp.avc`. Recreate any profiles stored there in the unified app before removing the preview. An APK from before the signer was unified requires a one-time uninstall because its signer differs. Uninstalling removes the app's saved profiles.

### Protected version tags

The root Gradle wrapper and `:app` module pin the SDK, NDK and CMake. The workflows use JDK 17. The `androidTvRdpVersionName` Gradle property sets the release version name. Review each version code increase in source. The expected unsigned APK is `app/build/outputs/apk/release/app-release-unsigned.apk`. Run the [API 28 local smoke test](tools/rdp-lab/README.md) and qualify the actual release APK on both devices.

### Set up the first candidate

1. Restrict creation, updates and deletion of `v*` tags with a GitHub ruleset. Add required reviewers and deployment tag restrictions to the `apk-signing` and `apk-release` environments before adding secrets. Verify the protections in repository settings. The workflow checks that GitHub reports the tag as protected.
2. Add `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEY_ALIAS`, `ANDROID_STORE_PASSWORD` and `ANDROID_KEY_PASSWORD` to the `apk-signing` environment secrets. Set its `ANDROID_SIGNER_SHA256` variable to the expected 64-digit certificate fingerprint with no separators.
3. After CI passes on the reviewed `master` commit, push a protected tag such as `v0.1.0-rc.1`. Approve signing after checking the source revision and tag. Download the `signed-apk` artifact and qualify those bytes on the devices. Approve the draft job to stage the assets.
4. Download the assets from the draft and verify their checksums. Match the APK digest against the device report and check the new version code against the previous release. Add the test results, source and dependency revisions, third-party notices and build provenance. Publish from the GitHub Releases page after reviewing the draft. When checks fail, leave the draft unpublished.

### Signing operations

Generate the production key offline once. Store an encrypted recovery copy separately and test recovery. Use a protected signing service or scoped environment secrets for the keystore, alias and passwords. Never commit key material, fall back to a debug key or print secrets. Use temporary restricted files, pass passwords through secret references and remove files even on failure.

Run zipalign before apksigner. Verify alignment and run `apksigner verify --verbose --print-certs --min-sdk-version 28` on the final bytes. Check the v2 signature with a separate verification starting at API 24, since the API 28 check prefers v3. Compare the certificate digest to the approved fingerprint. Hash after signing. Publish the exact tested bytes without rebuilding.

### Device report and recovery

Record model, firmware, API, ABI list, remote model, host build and policy, display mode, network, APK digest and each [specification](SPEC.md) test result. Exercise clean sideload and upgrade from the last signed version. For the first release, rehearse an upgrade from a lower-code internal build signed by the same key. Verify preserved encrypted profiles, capture consent reset and credential deletion. Use synthetic accounts and redact identifiers.

Block stable release on failed required tests. Mark unsupported capture combinations explicitly and require a positive end-to-end test for each advertised capture path. If hardware is unavailable, document pending qualification and avoid claims of device verification.

For a regression, flag the affected release, halt rollout and ship the last good source with a higher versionCode and the same signing key. Check data migration compatibility before rollback. Avoid uninstalling as a routine recovery step because it destroys local credentials.
