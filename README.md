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
| Latest locally packaged APK | `output/Lumina-0.1.0-interface-enhancements.apk` |

The app requires no account and requests no internet or network-state permission. The project follows the Personal Android Gallery PDI/SRS v1.0, supplied separately as `Moto_Edge_60_Pro_Gallery_PDI_SRS.pdf`. The [requirements map](docs/REQUIREMENTS.md) tracks implementation coverage and outstanding release checks.

## Install and open Lumina

Use the latest locally signed release APK in `output/` if the artifact is available. Git ignores APKs, so a source checkout may require a fresh build. Install directly on the phone or use ADB from the project root with a connected, authorized device.

```powershell
adb devices
adb install -r .\output\Lumina-0.1.0-interface-enhancements.apk
```

The packaged APK has SHA-256 `cb0dc59d934297784249545478619cf57120217503070e32fec98327817e3aab`. This build uses the local Android debug key to update the development installation. See [private release signing](#private-release-signing) before changing keys or reinstalling a copy that contains vault data.

On first launch, choose full or selected photo and video access. With selected access, Lumina shows the items Android grants. Use **More → Media access** to review or change the permission, or use the folder icon in Photos to open a specific file through Android's document picker.

## Features and everyday use

| Area | How it works |
| --- | --- |
| Photos | Browse the timeline by date. Use media and date filters, sort by date, name, or size, and pull to refresh. **Grid density** switches among Compact, Comfortable, and Large thumbnails. |
| Fast scroll | On a date-sorted grid with enough items to scroll, drag the right-edge handle to move through the timeline. Tap its arrows to jump between months. A label such as **Apr 2026** appears during navigation. |
| Months and years | Pinch inward on the Photos grid or tap the calendar icon to view months and years with item counts. Expand a year or jump straight to it. Selecting a period from a name- or size-sorted grid switches Photos to newest-first. |
| Albums | Favorites and Camera appear above the device folders. Open a virtual album’s options to choose a cover or pin the album in **Pinned albums**. |
| Camera and Screenshots | Camera groups media in folders named `Camera`, including `DCIM/Camera`. Screenshots combines recognized screenshot folders, including `DCIM/Screenshots` and `Pictures/Screenshots`, and recognized screenshot filenames. Both open newest first, independently of the Photos filters. |
| Search | Find media by filename, folder, album, tag, or date. Use **Sort & filter** to combine a date range, media type, folder name or path, and file-size limits. Tap an active filter chip to clear it individually. |
| Device storage | When Search is empty, the storage card displays internal storage usage. **Manage storage** shows total, used, and available space and opens Android storage settings. The numbers refresh after you return. |
| Storage cleanup | From **Manage storage**, open **Large videos** for files of at least 100 MB, **Old screenshots** for screenshots at least 30 days old, or **Downloads** for media in Download folders. Clear the cleanup chip to return to regular Search. |
| Duplicate finder | Choose **Find exact duplicates** under **Manage storage**. Review groups by filename, folder, and size. Pick one copy to keep per group and mark the groups to clean up. Lumina rechecks the marked copies before offering to move them to Android Trash. |
| Viewing | Swipe between items, pinch or double-tap to zoom, and pan. Swipe up on a photo to see its date, dimensions, size, and folder. Wide windows show details beside the viewer. Drag the video seek bar to see a frame preview. Use the photo viewer’s three-dot menu to start a slideshow. |
| Organizing | Long-press a photo or video, then scroll down to select a range across date headers. The bottom selection bar shows the count, size, Share, Add to album, Trash, and **Undo last range** when available. Tap a tile to adjust the selection manually. |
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
| Benchmark | `com.lumina.gallery` | Profileable, release-derived APK under `app/build/outputs/apk/benchmark/` |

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

The helper starts with a fresh install of **Lumina QA** and its test runner. Unlock the device for UI tests. The suite uses generated media and removes its fixtures. After testing, the helper uninstalls both QA packages from all Android profiles, including personal and work, even if a test fails. Run `.\test-device.ps1` without `-IncludeUi` for the device engine suite alone, or with `-CleanupOnly` to remove existing QA packages.

The manual vault tests require the phone owner to complete the Android authentication prompts. The Undo test uses a generated photo, moves it to Trash, restores it, and verifies that the encrypted copy stayed intact. Run the tests through the same helper so cleanup also runs after manual testing.

```powershell
.\test-device.ps1 -TestClass com.lumina.gallery.VaultDeviceTest
```

| Verification | Result |
| --- | --- |
| Latest performance build | Release, benchmark, QA, and QA instrumentation APKs built successfully. The release was installed on the Moto Edge 60 Pro. |
| JVM suite | 12 passed, covering verified copying, cancellation, and vault record authentication and integrity. |
| Latest automated phone suite | 22 passed on the Moto Edge 60 Pro. Coverage includes indexed search, Trash, duplicate verification, scroll selection, custom album covers, pinning, swipe-up details, video seek previews, and vault recovery. The helper removed QA from both profiles. |
| Authenticated vault checks | The vault shortcut check verified encrypted access and export, then returned to the originating tab and locked the vault. The Undo check restored a generated public photo without changing the encrypted copy. The recovery check verified that a photo and video were published in the Lumina gallery folders with their original bytes and the vault copies retained. |
| Latest Android lint | 0 errors and 40 warnings. One bundled Compose detector is disabled due to a lint crash. |

The [baseline test report](docs/TEST_REPORT.md) records earlier build results and hashes. See the [requirements map](docs/REQUIREMENTS.md) for coverage and limitations.

### Performance benchmarks

Lumina queries known MediaStore changes by item and reuses unchanged date groups. It falls back to a full refresh when a notification cannot identify the affected files or when permissions or storage change. Cold startup presents recent media first. Trash loads when opened, and the substring index is prepared on entry to Search. Repeat duplicate scans reuse a bounded in-memory hash cache, while the final check before Trash reads the originals again. The Photos grid prioritizes visible tiles and defers new video thumbnails during flings. The viewer preloads a small preview of the next public photo and releases full image and video resources as pages are left.

In individual Moto Edge 60 Pro captures, the first Photos grid appeared in 480 ms and Search showed results 98 ms after the final text change. In the isolated QA fixture, Android’s Trash approval reached the updated grid in 150 ms. At 90 Hz, 208 sampled video-fling frames had zero app deadline misses and a p95 app frame overrun of −10.68 ms. These captures were taken on the performance update and do not provide a matched before-and-after comparison.

The earlier before-and-after Perfetto comparison used the same 13,451-item library on the Moto Edge 60 Pro. All sampled scroll and fling frames met their app deadlines in both builds. Android selected 90 Hz during the sampled swipes, and scrolling cadence varied across runs. The measurements apply to the scrolling update at the time of capture.

Build the profileable variant with `.\build.ps1 -Tasks assembleBenchmark` using the same signing key as the installed app. The benchmark variant shares Lumina’s application ID so it can use the same library and settings. Install the ordinary release again after measuring. Keep the phone unlocked and use the same library and display settings for repeated runs.

```powershell
python -m pip install perfetto
python tools/benchmark_photos.py tmp/photos-run --scenario photos
python tools/benchmark_photos.py tmp/video-run --scenario videos
python tools/benchmark_photos.py tmp/startup-run --scenario startup
python tools/benchmark_photos.py tmp/search-run --scenario search --query Camera
python tools/benchmark_photos.py tmp/trash-run --scenario trash
python tools/benchmark_photos.py tmp/video-run --summarize
```

Photos and Videos report scheduler cadence, frame overrun, and app deadline misses. Startup reports the first Photos grid presentation and Android activity launch time. Search reports the interval from the last text change to the presented results. For Trash, use a disposable media item and confirm the move during recording. The timer starts when Android approves the request and ends when the updated grid is presented.

Summarize each capture using its prefix and `--summarize`. If ADB is outside PATH, pass `--adb` with the path to `adb.exe`. The summarizer can use a local Perfetto executable through `--trace-processor`. On Windows, the QA suite can run the Trash scenario with generated media and remove QA afterward:

```powershell
python tools/benchmark_photos.py tmp/qa-trash --scenario trash --package com.lumina.gallery.qa --fixture
```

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
