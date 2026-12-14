# Lumina development build verification

Date: 14 December 2026 (India). Version: 0.1.0. This is an installable development build, not a signed-off SRS v1.0 release.

## Results

| Check | Result |
| --- | --- |
| Final debug/QA/test APK assembly | Passed |
| JVM integrity/cancellation tests | 12 passed, 0 failed |
| Native media engine tests on Moto Edge 60 Pro, API 37 | 6 passed, 0 failed |
| Compose UI tests on the same phone | 2 passed, 0 failed |
| User-authenticated Keystore/vault integration test | 1 passed, 0 failed |
| Android lint | 0 errors, 39 warnings |
| APK signature verification | Passed; local Android debug signing key |
| APK permission inspection | No Internet, network-state, location or broad-storage permission |

Total: **21 passing tests**. The final unattended phone regression (6 engine + 2 UI tests) completed in 8.303 seconds. These are test-run durations, not app startup or media performance benchmarks.

## Tested behavior

- AES-GCM multi-record round trips, empty-file authentication, random access, ciphertext tampering, truncated files, blob substitution, record reordering and fresh nonces.
- Independently verified file copies, duplicate naming, corrupted destination rejection and cancellation without modifying source bytes.
- Real MediaStore JPEG export: rotated center crop dimensions and source hash preservation; canceled publication removes its partial pending output.
- Real Media3 MP4 trim: playable independent output and source hash preservation.
- A generated 8192 x 6144 (50.3 MP) JPEG: downsampled viewing, free rotation within the 4096px export budget, successful export and unchanged source hash.
- Native SQLite album membership, tags and favorites without changing media files; locked vault rejection.
- Denied-access onboarding and settings/theme controls; selected-only synthetic timeline, albums, fullscreen viewer and details dialog.
- With the user's real platform authentication: Keystore key creation/use, encrypted import, metadata listing, full hash-equivalent decryption, seekable proxy descriptor across an encrypted-record boundary, image decoding, verified destination export, preservation of the public source and rejection after lock.

The final QA app used `com.lumina.gallery.qa`, with separate private data, keys and provider authority. Tests generated their own photos/videos, did not grant broad image/video access, and removed their fixtures. The host revoked only QA's selected-media grant after the runner exited. The normal Lumina app's user-granted permissions were preserved. Captured screenshots contain generated test scenes, not the owner's personal photographs.

## Toolchain and artifacts

AGP 9.2.1, Gradle 9.4.1, Kotlin/Compose compiler 2.2.10, Android Studio's bundled JDK, compile API 36 extension 19, minimum API 35, target API 36. The installed API35 emulator image was incomplete, so device tests ran on the physical phone reporting API37.

Build command: `./build.ps1 -Tasks assembleDebug,assembleQa,assembleQaAndroidTest,testQaUnitTest,lintDebug`.

Unattended device command: `./test-device.ps1 -IncludeUi`.

Manual vault command, after installing both QA APKs: `adb shell am instrument -w -e class com.lumina.gallery.VaultDeviceTest com.lumina.gallery.qa.test/androidx.test.runner.AndroidJUnitRunner`. A human must complete the phone's authentication prompt; the test is deliberately excluded from the unattended suite.

Raw results are local build records in `docs/test-results/`. Example screens are available in `docs/screenshots/`.

The Compose `ConfigurationScreenWidthHeight` lint detector is disabled because its bundled FIR analysis crashed. All other lint checks ran. Remaining warnings are recorded in the raw lint report; they are not silently converted into a claim of warning-free validation.

Deliverable: `output/Lumina-0.1.0-debug.apk`.

SHA-256: `69cea1b96d3110dc6736444e9b2956592b9ff2c25dc47d5144667664d6c5cd4d`.

## Remaining release acceptance

- Performance budgets on a representative 10,000-item library, frame timing, p95 launch/viewer latency, memory profiling and battery behavior.
- API35/API36 device coverage, TalkBack, large fonts, landscape, rotation and reduced-animation acceptance.
- Full native trash/restore/expiry and denied/canceled OS-consent flows; provider-specific move conflicts and read-only/removable destinations.
- HEIC, DNG/proprietary RAW, animated and SVG edge cases, unsupported codecs and malformed external inputs on representative samples.
- Process death, low storage, forced interruption, schema upgrades, power loss, key invalidation, authentication re-entry and independent security review.
- Foreground-service continuation for long background exports and production/private release-key setup, backup and signed upgrade continuity.

The implemented vault integration passed; this does not replace a security audit or recovery testing. Optional cloud, shared-gallery and semantic ML capabilities are excluded by design. See REQUIREMENTS.md for implementation limits.
