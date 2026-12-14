# Architecture and permissions

## Ownership

`MainActivity` owns platform authentication, screen protection and incoming granted content intents. `LibraryViewModel` exposes immutable StateFlow snapshots, debounces MediaStore changes and cancels superseded indexing work. `MediaRepository` queries authorized images/videos by mounted volume. URI grants for external VIEW/document inputs are respected; only `content:` inputs are accepted.

MediaStore is the source of truth for shared files. Stable identities include volume, media type and provider ID. `LibraryDatabase` uses platform SQLite transactions and foreign keys for albums, membership, favorites, tags, hidden folders and edit/export associations. Rows are not treated as proof that a file still exists. Orphan metadata is retained rather than destructively guessing that a new provider ID is the old file.

This first implementation uses SQLiteOpenHelper and SharedPreferences instead of the SRS's recommended Room/DataStore. The schema is versioned; no destructive migration fallback is enabled. Coroutines confine I/O to background dispatchers. Shared media is not copied into an app-owned library. Grids compose thumbnails lazily; indexing currently reads authorized records into memory rather than using a PagingSource. Performance targets require measurement.

## File operations

Copies stream in bounded buffers, then independently re-read and hash the destination with SHA-256. Failure/cancellation removes the app-created partial destination where its provider allows it; the source is never removed by the copy path. Move source removal is a separate system consent request. Consent batches contain at most 100 URIs, and cancellation stops subsequent batches.

Image/video exports are created with `IS_PENDING=1`. Encode/transform, cancellation checks and independent output validation complete before publishing. Failed outputs are removed. On process restart, only this package's unpublished Lumina exports from earlier sessions qualify for cleanup. App-owned cache exports and incomplete encrypted vault files are also cleaned. Shared originals are never cleanup targets.

Android manages shared-media trash and retention; restore/delete requests go through system consent contracts. Expiry is shown when the provider supplies it. No app-managed recoverable trash or background exact-expiry promise is used.

Long-running exports run while the activity process is alive, with progress and cancellation. There is currently no foreground-service notification or WorkManager continuation. Process death leaves originals intact; incomplete exports are cleaned next launch. This is a known gap against full-release hardening requirements.

## Rendering

Coil decodes downsampled thumbnails with bounded memory/disk caches. ImageDecoder handles supported raster/animated formats and orientation. Large unrotated JPEG/PNG/WebP/BMP regions are decoded into viewport-sized tiles after zoom gestures settle; other formats use a bounded preview. Media3 ExoPlayer is released when its page is inactive or the activity stops. Trimming uses Media3 Transformer, H.264/AAC output and a separate pending MediaStore file. SVG is interpreted by AndroidSVG without a network resource resolver or executable scripting engine.

## Vault format v2

Files live in app-private `files/vault/` with UUID names; no plaintext name index exists. The Keystore AES-256 key requires strong biometric or device credential authentication within 300 seconds. The UI/provider additionally enforce an in-memory 60-second session, cleared on backgrounding.

An authenticated metadata record is followed by independent 256 KiB AES-GCM data records and an authenticated size/SHA-256 footer. Each encryption generates a fresh 96-bit IV. Associated data binds protocol version, blob UUID and record number, preventing record substitution/reordering. Import stages only ciphertext, fsyncs the assembled blob, reads and verifies all records and digest, then atomically renames it. Public originals remain untouched until a separate explicit consent flow.

`VaultProvider` is non-exported and does not grant URI permissions. Proxy file descriptors support seeking, decrypting one bounded record at a time in memory and checking session authorization for reads. Coil disk and memory caches are disabled for vault requests. Sensitive screens suppress screenshots/recent-task previews. The provider rejects writes; vault data never enters the public MediaStore index or normal Sharesheet.

This format has automated integrity tests and a passing real authenticated device import/seek/decode/export/lock check, but has not received an independent security audit. Keystore/device-credential recovery, interrupted writes under real power loss and authentication re-entry still require manual device acceptance.

## Permissions

- `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`: only requested on user action; either type can be denied independently.
- `READ_MEDIA_VISUAL_USER_SELECTED`: supports selected-only access and reselection.
- `USE_BIOMETRIC`: platform authentication with device-credential fallback.
- No Internet, broad filesystem access, location, camera, microphone or media-management bypass permission.
- Shares use content URIs with temporary read grants. SAF destinations are selected explicitly; no blanket storage permission is requested.

Android backup is disabled for the entire app. Signing credentials are supplied only by environment for private release builds; they are never bundled with the application.
