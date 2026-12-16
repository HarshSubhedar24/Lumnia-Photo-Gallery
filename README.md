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
| Latest locally packaged APK | `output/Lumina-0.1.0-recovered-media.apk` |

The app requires no account and requests no internet or network-state permission. The project follows the Personal Android Gallery PDI/SRS v1.0, supplied separately as `Moto_Edge_60_Pro_Gallery_PDI_SRS.pdf`. The [requirements map](docs/REQUIREMENTS.md) tracks implementation coverage and outstanding release checks.

## Install and open Lumina

Use the latest locally signed release APK in `output/` if the artifact is available. Git ignores APKs, so a source checkout may require a fresh build. Install directly on the phone or use ADB from the project root with a connected, authorized device.

```powershell
adb devices
adb install -r .\output\Lumina-0.1.0-recovered-media.apk
```

The packaged APK has SHA-256 `af18d1ea15fe69a5de4071df79661890e5b7a1dd9aafcba19d1460899da449cf`. This build uses the local Android debug key to update the development installation. See [private release signing](#private-release-signing) before changing keys or reinstalling a copy that contains vault data.

On first launch, choose full or selected photo and video access. With selected access, Lumina shows the items Android grants. Use **More → Media access** to review or change the permission, or use the folder icon in Photos to open a specific file through Android's document picker.

## Features and everyday use

| Area | How it works |
| --- | --- |
| Photos | Browse the MediaStore timeline by date. Use media and date filters, sort by date, name, or size, and pull to refresh. The grid adapts to the configured column count. |
| Fast scroll | On a date-sorted grid with enough items to scroll, drag the right-edge handle to move through the timeline. Tap its arrows to jump between months. A label such as **Apr 2026** appears during navigation. |
| Months and years | Pinch inward on the Photos grid or tap the calendar icon to view months and years with item counts. Expand a year or jump straight to it. Selecting a period from a name- or size-sorted grid switches Photos to newest-first. |
| Albums | Favorites and Camera appear on the first row of the phone layout. Screenshots and Videos appear on the second. Below them are virtual albums and folders on recognized storage volumes. |
| Camera and Screenshots | Camera groups media in folders named `Camera`, including `DCIM/Camera`. Screenshots combines recognized screenshot folders, including `DCIM/Screenshots` and `Pictures/Screenshots`, and recognized screenshot filenames. Both open newest first, independently of the Photos filters. |
| Search | Find media by filename, folder, album, tag, or date. Use **Sort & filter** to combine a date range, media type, folder name or path, and minimum or maximum file size in MB. Recent queries and suggestions appear in Search. |
| Device storage | When Search is empty, the storage card displays internal storage usage. **Manage storage** shows total, used, and available space and opens Android storage settings. The numbers refresh after you return. |
| Storage cleanup | From **Manage storage**, open **Large videos** for files of at least 100 MB, **Old screenshots** for screenshots at least 30 days old, or **Downloads** for media in Download folders. Clear the cleanup chip to return to regular Search. |
| Duplicate finder | Choose **Find exact duplicates** under **Manage storage**. Review groups by filename, folder, and size. Pick one copy to keep per group and mark the groups to clean up. Lumina rechecks the marked copies before offering to move them to Android Trash. |
| Viewing | Swipe between items, pinch or double-tap to zoom, and pan. Use the photo viewer’s three-dot menu to start a slideshow. Videos play when opened or swiped into view. The volume button sits beside the player settings gear, and mute carries across videos in the viewer. The video menu holds actions such as Trim, Share, and Trash, leaving room for the playback timeline. |
| Organizing | Long-press a photo or video, then scroll down to select a range across date headers. The selection shows item count and total size. **Undo last range** keeps the starting item and any earlier selections. Tap a tile to adjust the selection manually. Virtual albums reference the existing shared files and can be used alongside favorites and tags. |
| Editing | Drag the crop frame or its corners to move or resize the crop. Photos also support rotation, straightening, exposure and color controls, filters, markup, before/after preview, undo and redo, and adjustable JPEG quality and size. Videos support range preview and MP4 trim with progress and cancellation. |
| File operations | Copy or move to a folder selected in Android. Use system trash to restore or permanently delete where Android allows it. |
| Privacy and preferences | Long-press **Photos** in the bottom navigation from any tab to authenticate and open the private vault. Tap Photos to open the normal library. Back from the vault restores the originating tab. **More** contains the optional app lock, hidden folders, theme, photo grid, slideshow settings, thumbnail cache, and reduced animations. |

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
| `ACCESS_MEDIA_LOCATION` | Optional original-file access for the exact duplicate finder. Android may redact embedded photo location metadata without this permission. Lumina compares original bytes locally and skips files it cannot read in their original form. |
| `MANAGE_MEDIA` | Optional special access for Lumina to confirm changes to shared media. |
| `USE_BIOMETRIC` | Use Android's authentication prompt for vault and optional app lock. |

Lumina uses scoped storage, content URIs, and Android's document picker for user-selected files and destinations. The optional app lock and the vault use Android biometric or device-credential authentication. A secure device screen lock is required.

Vault records and their metadata are encrypted with AES-GCM using an Android Keystore key. Lumina verifies an import before offering to move the public original to Android Trash. After that move, **Undo** requests that Android restore the public file while the verified encrypted copy stays in the vault. After the Undo message expires, you can still restore the public file from **More → Trash** until Android removes it. The private provider decrypts media into memory for viewing and seeking. Vault thumbnails bypass disk and memory caching, and sensitive screens use Android screenshot and recents protections. The vault locks after 60 seconds or when Lumina goes into the background.

### Recover files to Revovered Media

1. Open Private Vault by long-pressing **Photos** in the bottom navigation.
2. Open an item’s three-dot menu, or long-press items in the vault grid to select several.
3. Choose **Recover to Gallery** and authenticate.
4. Open **Albums → On this device → Revovered Media** to find the recovered files.

Lumina verifies the original bytes and saves both photos and videos in `DCIM/Revovered Media/`. Encrypted copies stay in the vault. Files recovered with earlier versions stay in their existing folders.

For a different destination, choose **Export private file** for a single item. Android opens the destination picker before Lumina authenticates the export.

Recovered and exported copies can be read outside the vault. **Android backup is disabled. Export important vault files before uninstalling Lumina, clearing its data, or changing device security. Losing or invalidating the Keystore key can make unexported files irrecoverable.** Keep Lumina open for vault operations so authorization remains active.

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
├── tools/                          Photos scroll benchmark
├── output/                         Locally packaged development APKs
├── build.ps1                       Windows build and verification helper
└── test-device.ps1                 Windows QA installation and test helper
```

Kotlin sources are under [`app/src/main/java/com/lumina/gallery/`](app/src/main/java/com/lumina/gallery/).

| Layer | Main components | Responsibility |
| --- | --- | --- |
| App and UI | `MainActivity`, `LuminaApp`, `PhotosNavigationItem`, `Screens`, `Components`, `Theme` | Android entry points, authenticated vault navigation, Compose screens, and appearance. |
| Library | `LibraryViewModel`, `MediaRepository`, `LibraryDatabase`, `Models`, `DuplicateFinder` | Query MediaStore per volume, read internal storage statistics, filter metadata, compare original file hashes, and store user organization in SQLite. |
| Rendering | `ViewerScreen`, `RegionDetail`, `TimelineScrollHandle`, `LibraryTools` | Display media, decode visible image regions while zooming, navigate the month and year timeline, and review duplicates. Coil generates tile-sized previews with bounded decoding concurrency, including video frames. |
| Search storage | `SearchStorageCard`, `LibraryViewModel` | Show device storage and cleanup shortcuts. Total and available space come from the same internal Android storage volume, with used space calculated from those values. |
| File workflows | `MediaOperations`, `EditorScreen`, `DetailsDialog` | Verified copies, pending MediaStore exports, photo processing, video trimming, and metadata. |
| Vault | `VaultManager`, `VaultCodec`, `VaultProvider` | Authenticated encryption, verified imports and exports, and private seekable media access. |

MediaStore is the source of truth for shared files. Lumina uses volume-qualified media records, SQLite for favorites, virtual album membership, tags, hidden folders, and edit associations, and SharedPreferences for app settings. Kotlin coroutines move I/O off the main thread. Media3 ExoPlayer handles playback and Transformer creates trimmed video copies. Local edits stage exports before publishing them. More detail is available in the [architecture and permission notes](docs/ARCHITECTURE.md).

The Photos grid prepares filtering, sorting, and date groups off the UI thread. Tiles have stable keys and use a different lazy-grid content type from date headers. The fast-scroll handle updates its position without requiring the grid to recompose on each scroll step. During active Photos scrolling, Lumina prefers 120 Hz or 90 Hz when those modes are available. Android chooses the actual display rate.

The [version catalog](gradle/libs.versions.toml) pins the main dependencies. The current toolchain includes Gradle **9.4.1**, Android Gradle Plugin **9.2.1**, Kotlin and Compose compiler plugin **2.2.10**, Compose BOM **2025.08.01**, Coil **2.7.0**, and Media3 **1.8.0**.

## Tests and current verification

```powershell
.\build.ps1 -Tasks assembleDebug,assembleQa,assembleQaAndroidTest,testQaUnitTest,lintDebug
.\test-device.ps1 -IncludeUi
```

The helper installs the isolated **Lumina QA** app and its instrumentation APK. For UI tests, unlock the device and use a fresh QA install without existing media grants. The suite uses generated media and removes its fixtures. The host helper revokes the temporary selected-media permission when the suite exits. Run `.\test-device.ps1` without `-IncludeUi` for the device engine suite alone.

The manual vault tests require the phone owner to complete the Android authentication prompts. Run them against the installed QA app and test APK. The Undo test uses a generated photo, moves it to Trash, restores it, and verifies that the encrypted copy stayed intact. After the runner exits, revoke the selected-media permission granted temporarily to the QA app.

```powershell
adb shell am instrument -w -e class com.lumina.gallery.VaultDeviceTest com.lumina.gallery.qa.test/androidx.test.runner.AndroidJUnitRunner
adb shell pm revoke com.lumina.gallery.qa android.permission.READ_MEDIA_VISUAL_USER_SELECTED
```

| Verification | Result |
| --- | --- |
| Latest recovery-folder build | Release, QA, and QA instrumentation APKs built successfully. The release was installed on the Moto Edge 60 Pro. |
| JVM suite | 12 passed, covering verified copying, cancellation, and vault record authentication and integrity. |
| Latest automated phone suite | 19 passed on the Moto Edge 60 Pro. Coverage includes exact duplicate matching, combined library filters, timeline jumps, scroll selection, Search storage and cleanup, video autoplay and mute, vault entry and cancellation, and publishing recovered photos and videos to one folder. |
| Authenticated vault checks | The vault shortcut check verified encrypted access and export, then returned to the originating tab and locked the vault. The Undo check restored a generated public photo without changing the encrypted copy. The recovery check verified that a photo and video were published in the Lumina gallery folders with their original bytes and the vault copies retained. |
| Latest Android lint | 0 errors and 40 warnings. One bundled Compose detector is disabled due to a lint crash. |

The [baseline test report](docs/TEST_REPORT.md) records the earlier build results and hash. The table above reflects the latest vault recovery update. See the [requirements map](docs/REQUIREMENTS.md) for coverage and limitations.

### Photos scrolling benchmark

The earlier before-and-after Perfetto comparison used the same 13,451-item library on the Moto Edge 60 Pro. All sampled scroll and fling frames met their app deadlines in both builds. Android selected 90 Hz during the sampled swipes, and scrolling cadence varied across runs. The measurements apply to the scrolling update at the time of capture.

Use a release or release-like build, open Photos with the same device and display settings for each run, and keep the phone unlocked. The [benchmark script](tools/benchmark_photos.py) records physical display mode, median scheduled frame interval, p95 frame overrun, and app deadline misses.

```powershell
python -m pip install perfetto
python tools/benchmark_photos.py tmp/photos-run
python tools/benchmark_photos.py tmp/photos-run --summarize
```

If ADB is outside PATH, pass `--adb` with the path to `adb.exe`. The summarizer can use a local Perfetto executable through `--trace-processor`.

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

- The current APK is a verified development build. Full SRS acceptance and private release signing and upgrade testing remain pending.
- HEIC, DNG/RAW and video playback depend on Android device decoders and the source format. Files the device cannot decode can display a placeholder. SVG uses a local renderer.
- Long exports run in the app process. Broader low-storage, interruption, provider-specific trash and move, and vault recovery testing remain open.
- The device suite ran on API 37. The storage card was checked in light mode and in dark mode at 200% font size. Separate API 35/36 coverage, spoken TalkBack testing, landscape, and independent security review remain pending.
- Cloud backup, shared galleries, and semantic ML features are optional SRS extensions outside this local build.
