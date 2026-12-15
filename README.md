# Lumina

<p align="center">
  <img src="app/src/main/res/drawable/lumina_brand.jpg" alt="Lumina logo" width="280" />
</p>

Lumina is a native Android gallery for browsing, organizing, and editing photos and videos stored on your device. It was built for the Motorola Edge 60 Pro and works offline. The project uses Kotlin, Jetpack Compose, Material 3, Coil, and AndroidX Media3.

| Project detail | Value |
| --- | --- |
| Current development version | `0.1.0` |
| App ID | `com.lumina.gallery` |
| Minimum Android version | Android 15, API 35 |
| Target and compile SDK | API 36, compile extension 19 |
| Physical test device | Motorola Edge 60 Pro, API 37 |
| Latest locally packaged APK | `output/Lumina-0.1.0-camera-album.apk` |

The app requires no account and requests no internet or network-state permission. The project follows the Personal Android Gallery PDI/SRS v1.0, supplied separately as `Moto_Edge_60_Pro_Gallery_PDI_SRS.pdf`. The [requirements map](docs/REQUIREMENTS.md) tracks implementation coverage and outstanding release checks.

## Install and open Lumina

Use the latest debug APK in `output/` if the local artifact is available. APKs are ignored by Git, so a source checkout may require a fresh build. Install directly on the phone or use ADB from the project root with a connected, authorized device.

```powershell
adb devices
adb install -r .\output\Lumina-0.1.0-camera-album.apk
```

SHA-256 for this packaged APK: `c1a2a50dd8150ee95bfd3352d438365f566efdd1a700cf16045d74a8647eadbb`. Earlier APKs in `output/` are development snapshots. See [private release signing](#private-release-signing) before changing keys or reinstalling a copy that contains vault data.

On first launch, choose full or selected photo and video access. With selected access, Lumina shows the items Android grants. Use **More → Media access** to review or change the permission, or use the folder icon in Photos to open a specific file through Android's document picker.

## Features and everyday use

| Area | How it works |
| --- | --- |
| Photos | Browse the MediaStore timeline by date. Use media and date filters, sort by date, name, or size, and pull to refresh. The grid adapts to the configured column count. |
| Fast scroll | On a date-sorted grid with enough items to scroll, drag the right-edge handle to move through the timeline. Tap its arrows to jump between months. A label such as **Apr 2026** appears during navigation. |
| Albums | Favorites and Camera appear on the first row of the phone layout. Screenshots and Videos appear on the second. Below them are virtual albums and folders on recognized storage volumes. |
| Camera and Screenshots | Camera groups media in folders named `Camera`, including `DCIM/Camera`. Screenshots combines recognized screenshot folders, including `DCIM/Screenshots` and `Pictures/Screenshots`, and recognized screenshot filenames. Both open newest first, independently of the Photos filters. |
| Search | Find media by filename, folder, album, tag, or date. Recent queries and suggestions appear in Search. |
| Viewing | Swipe between items, pinch or double-tap to zoom, pan, or run a photo slideshow. Supported videos display a frame in thumbnails and album covers. The player supports seeking, muting, and session playback position. |
| Organizing | Long-press a thumbnail to select items for bulk actions. Use virtual albums, favorites, tags, the Android Sharesheet, and file details including available EXIF. Virtual albums reference the existing shared files. |
| Editing | Photos support center crop, straightening or rotation, enhancement, before/after preview, undo/reset, and adjustable JPEG quality and size. Videos support range preview and MP4 trim with progress and cancellation. |
| File operations | Copy or move to a folder selected in Android. Use system trash to restore or permanently delete where Android allows it. |
| Privacy and preferences | **More** contains the private vault, optional app lock, hidden folders, theme, photo grid, slideshow settings, thumbnail cache, and reduced animations. |

[Onboarding preview](docs/screenshots/onboarding.png) · [Gallery preview](docs/screenshots/gallery.png) · [Earlier Albums preview](docs/screenshots/albums.png). These screenshots use generated media and predate the latest album layout.

### Exports, copies, and trash

- Photo edits create new JPEGs in `Pictures/Lumina`. Video trims create new MP4s in `Movies/Lumina`. The source remains available. JPEG exports omit original EXIF, including location metadata. Animated images export a still frame, and the displayed JPEG size is an estimate.
- Copies are streamed and verified by reading the destination back and comparing SHA-256 hashes. For a move, you confirm removal of the original after verification. Canceling keeps both copies. Conflicting destination names can be renamed or skipped.
- Android manages shared-media trash retention. Lumina shows expiry details when MediaStore supplies them. Permanent deletion is separately confirmed. Hiding a folder affects its visibility inside Lumina. Encryption is available through the private vault.
- Android confirms shared-file changes by default. To use Lumina's confirmation for trash, restore, and permanent deletion, enable **More → Media management** in the app and allow Lumina in Android settings. Android may still require confirmation with limited photo or video access.

## Privacy, permissions, and vault recovery

| Android permission | Purpose |
| --- | --- |
| `READ_MEDIA_IMAGES` | Read authorized shared photos and images. |
| `READ_MEDIA_VIDEO` | Read authorized shared videos. |
| `READ_MEDIA_VISUAL_USER_SELECTED` | Support Android's selected-media access and reselection. |
| `MANAGE_MEDIA` | Optional special access for Lumina to confirm changes to shared media. |
| `USE_BIOMETRIC` | Use Android's authentication prompt for vault and optional app lock. |

Lumina uses scoped storage, content URIs, and Android's document picker for user-selected files and destinations. The optional app lock and the vault use Android biometric or device-credential authentication. A secure device screen lock is required.

Vault records and their metadata are encrypted with AES-GCM using an Android Keystore key. Lumina verifies an import before offering to send the public original to Android trash. The app's private provider decrypts media into memory for viewing and seeking. Vault thumbnails bypass disk and memory caching, and sensitive screens use Android screenshot and recents protections. The vault locks after 60 seconds or when Lumina goes into the background.

Vault export requires fresh authentication and an explicit destination. The exported copy can be read outside the vault. **Android backup is disabled. Export important vault files before uninstalling Lumina, clearing its data, or changing device security. Losing or invalidating the Keystore key can make unexported files irrecoverable.** Keep Lumina open for vault operations so authorization remains active.

## Build from source

Use Android Studio with a Gradle-compatible JDK. The project uses a Java 17 compilation target and was built with Android Studio's bundled JDK. Install Android SDK platform **36, extension 19**, Build Tools **36.0.0**, and Android SDK Platform-Tools. Let Android Studio generate `local.properties` for your SDK location. Keep that machine-specific file out of source control.

On Windows, run the PowerShell helper from the project root. By default it builds the debug APK, runs the QA unit tests, and runs Android lint. Its PATH cleanup applies to the build process only.

```powershell
.\build.ps1
```

You can also call the included Gradle wrapper directly.

```powershell
.\gradlew.bat assembleDebug testQaUnitTest lintDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

On macOS or Linux, run `./gradlew assembleDebug testQaUnitTest lintDebug`. The first build may need network access to resolve development dependencies. The installed gallery works locally.

| Build variant | App ID | Output |
| --- | --- | --- |
| Debug | `com.lumina.gallery` | `app/build/outputs/apk/debug/app-debug.apk` |
| QA | `com.lumina.gallery.qa` | `app/build/outputs/apk/qa/app-qa.apk` |
| QA instrumentation | `com.lumina.gallery.qa.test` | `app/build/outputs/apk/androidTest/qa/app-qa-androidTest.apk` |
| Release | `com.lumina.gallery` | APK under `app/build/outputs/apk/release/` |

## Project structure and architecture

```text
.
├── app/
│   ├── build.gradle.kts            Android configuration and build variants
│   └── src/
│       ├── main/                   Kotlin source, manifest, and resources
│       ├── test/                   JVM integrity and file-operation tests
│       └── androidTest/            Device and Compose tests with test media
├── docs/                           Architecture, SRS coverage, and test records
├── gradle/                         Gradle wrapper and dependency version catalog
├── output/                         Locally packaged development APKs
├── build.ps1                       Windows build and verification helper
└── test-device.ps1                 Windows QA installation and test helper
```

Kotlin sources are under [`app/src/main/java/com/lumina/gallery/`](app/src/main/java/com/lumina/gallery/).

| Layer | Main components | Responsibility |
| --- | --- | --- |
| App and UI | `MainActivity`, `LuminaApp`, `Screens`, `Components`, `Theme` | Android entry points, authentication prompts, navigation, Compose screens, and appearance. |
| Library | `LibraryViewModel`, `MediaRepository`, `LibraryDatabase`, `Models` | Query MediaStore per volume, observe updates, expose state, and store user organization in local SQLite. |
| Rendering | `ViewerScreen`, `RegionDetail`, `TimelineScrollHandle` | Display photos and videos, decode visible image regions while zooming, and navigate date groups. Coil generates bounded thumbnail previews, including video frames. |
| File workflows | `MediaOperations`, `EditorScreen`, `DetailsDialog` | Verified copies, pending MediaStore exports, photo processing, video trimming, and metadata. |
| Vault | `VaultManager`, `VaultCodec`, `VaultProvider` | Authenticated encryption, verified imports and exports, and private seekable media access. |

MediaStore is the source of truth for shared files. Lumina uses volume-qualified media records, SQLite for favorites, virtual album membership, tags, hidden folders, and edit associations, and SharedPreferences for app settings. Kotlin coroutines move I/O off the main thread. Media3 ExoPlayer handles playback and Transformer creates trimmed video copies. Local edits stage exports before publishing them. More detail is available in the [architecture and permission notes](docs/ARCHITECTURE.md).

The [version catalog](gradle/libs.versions.toml) pins the main dependencies. The current toolchain includes Gradle **9.4.1**, Android Gradle Plugin **9.2.1**, Kotlin and Compose compiler plugin **2.2.10**, Compose BOM **2025.08.01**, Coil **2.7.0**, and Media3 **1.8.0**.

## Tests and current verification

```powershell
.\build.ps1 -Tasks assembleDebug,assembleQa,assembleQaAndroidTest,testQaUnitTest,lintDebug
.\test-device.ps1 -IncludeUi
```

The helper installs the isolated **Lumina QA** app and its instrumentation APK. For UI tests, unlock the device and use a fresh QA install without existing media grants. The suite uses generated media and removes its fixtures. The host helper revokes the temporary selected-media permission when the suite exits. Run `.\test-device.ps1` without `-IncludeUi` for the device engine suite alone.

The manual vault test requires the phone owner to complete the authentication prompt. Run it against the installed QA app and test APK.

```powershell
adb shell am instrument -w -e class com.lumina.gallery.VaultDeviceTest com.lumina.gallery.qa.test/androidx.test.runner.AndroidJUnitRunner
```

| Verification | Result |
| --- | --- |
| Latest Camera album development build | Debug, QA, and QA test APKs built successfully. Latest debug APK signature verified. |
| JVM suite | 12 passed, covering verified copying, cancellation, and vault record authentication and integrity. |
| Latest unattended phone suite | 10 passed on the Moto Edge 60 Pro. Coverage includes MediaStore exports, video trimming, a 50 MP photo, permissions, month scrolling, video thumbnails, live screenshot updates, and Camera navigation. |
| Earlier authenticated vault check | Passed on the physical phone, covering encrypted import, seek, decode, export, and access after lock. |
| Latest Android lint | 0 errors and 41 warnings. One bundled Compose detector is disabled due to a lint crash. |

The [baseline test report](docs/TEST_REPORT.md) records the earlier build's results and hash. The table above reflects the later Camera album update. See the [requirements map](docs/REQUIREMENTS.md) for coverage and limitations.

## Private release signing

Debug builds are signed with the local Android debug key. For a private release, provide the following environment variables in the build process and keep the keystore and credentials in secure storage outside the project.

| Variable | Value |
| --- | --- |
| `LUMINA_KEYSTORE_PATH` | Path to the private release keystore. |
| `LUMINA_KEYSTORE_PASSWORD` | Keystore password. |
| `LUMINA_KEY_ALIAS` | Alias of the release signing key. |
| `LUMINA_KEY_PASSWORD` | Password for the release key. |

```powershell
.\build.ps1 -Tasks assembleRelease
```

The release APK is unsigned when no keystore path is configured. Android updates under the same app ID require a compatible signing key. Switching from debug signing to a separate release key can require uninstalling the debug build. Export vault contents first, since uninstalling removes app-private data.

## Known limits and release status

- The current APK is a verified development build. Full SRS acceptance, private release signing and upgrade testing, and performance measurements against a 10,000-item test library remain pending.
- HEIC, DNG/RAW and video playback depend on Android device decoders and the source format. Files the device cannot decode can display a placeholder. SVG uses a local renderer.
- The editor applies a centered crop. Long exports run in the app process. Foreground-service continuation, broader low-storage and interruption testing, provider-specific trash and move checks, and vault recovery testing remain open.
- The device suite ran on API 37. Separate API 35/36 coverage, TalkBack, large fonts, landscape, and independent security review are pending.
- Cloud backup, shared galleries, and semantic ML features are optional SRS extensions outside this local build.
