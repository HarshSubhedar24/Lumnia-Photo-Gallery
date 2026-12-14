# SRS implementation map

Baseline: the supplied Personal Android Gallery PDI/SRS v1.0, renamed Lumina. This is implementation coverage, not a claim that all release acceptance or performance budgets have passed.

| Requirement | Implementation | Remaining acceptance / limitation |
| --- | --- | --- |
| FR-01 | Authorized volume-qualified MediaStore timeline, date groups, change observer | 10k-media latency and permission changes need broad sample testing |
| FR-02 | Swipe, pinch/double-tap, pan, immersive controls, region detail decoding | Tiled detail limited to supported unrotated raster files; rotation/state UX needs manual checks |
| FR-03 | Media3 playback, seek, mute, session position, visible errors, lifecycle release | Actual codec/RAW/HEIC sample matrix pending |
| FR-04 | Configurable photo slideshow on current filtered folder/album, loop and pause | Videos skipped; unreadable photos advance on next interval |
| FR-05 | Platform/Coil formats, animated decoder, AndroidSVG, document opener, fallback | Proprietary RAW/codec support not guaranteed; not every format exposes an indexed thumbnail |
| FR-06 | Mounted physical folders and persistent virtual albums | SAF used for explicit file opening/destinations, not a recursive document-tree gallery |
| FR-07 | Bulk favorites, sort in both directions, type/date filtering | Favorites are local app metadata, not system favorites |
| FR-08 | Name/album/tag/date search, recent terms, folder/category/date organization | Search history can be cleared; hidden/vault/trash absent from normal search |
| FR-09 | Excluded optional ML extension | No inferred tags or uploads |
| FR-10 | Center crop, rotation, preview, undo/reset/cancel, save-copy | Movable crop framing is not implemented |
| FR-11 | Local exposure/contrast/saturation enhancement, before/after | Fixed enhancement parameters |
| FR-12 | Selected-range playback preview, H.264/AAC MP4 trim, progress/cancel | No foreground-service continuation; codec/device validation required |
| FR-13 | Single/multi Sharesheet with URI grants | Vault exported separately after fresh auth; photo exports omit EXIF |
| FR-14 | File/MIME/dimensions/size/duration/dates and available EXIF | Location access is not requested; unavailable fields labeled |
| FR-15 | SAF verified copy, rename/skip conflicts, separately confirmed move removal | Provider-denied cleanup may leave a partial destination; source stays safe |
| FR-16 | Android system trash, restore, actual expiry details | Conflict handling and expiry behavior depend on Android's media provider |
| FR-17 | Explicit trash/permanent-delete confirmation and OS consent | Manual denial/restore/conflict sample matrix pending |
| FR-18 | JPEG quality/max-edge controls, approximate preview size, new export | Source EXIF is omitted; estimate is approximate |
| FR-19 | Onboarding, full/selected/denied handling, permission settings | Revocation/process-death/device versions need continued testing |
| FR-20 | Optional app lock using platform biometrics/device credentials | Device credentials provide rate limiting/recovery; no app PIN |
| FR-21 | Keystore AES-GCM vault, verified imports and separate original removal | Real authenticated import/read/seek/export/lock test passed; recovery and power-loss acceptance pending |
| FR-22 | Hidden/vault distinction, 60-second/background lock, secure screens and in-memory reads | Independent security review pending |
| FR-23 | Fresh authenticated explicit-destination export, key-loss/uninstall warnings | No automated key recovery or vault backup |
| FR-24/25 | Excluded optional cloud and shared galleries | Local APK has no Internet permission |
| NFR-01/02/03/04 | Lazy thumbnails, downsampling/regions, player release, bounded crypto buffers | Performance budgets are unmeasured, not certified |
| NFR-05 | Adjustable 64/128/256/512 MB thumbnail disk cache and clear | Eviction behavior is delegated to Coil |
| NFR-06 | Local operations have no network dependency | Full airplane-mode user acceptance pending |
| NFR-07 | Separate exports, verified copies, safe cancellation and pending-output recovery | Process-kill, low-storage, provider failure and power-loss matrix pending |
| NFR-08 | No network permission; non-exported encrypted private storage/provider | Security audit and native biometric workflow acceptance pending |
| NFR-09 | Min API35, target API36; API37 development device | API35/36 emulator images unavailable locally; TalkBack/large-font/rotation matrix pending |

Full local v1.0 remains gated on the outstanding manual tests, measured performance budgets, release-key setup and long-export lifecycle hardening. This development build should not be described as a fully accepted SRS v1.0 release.
