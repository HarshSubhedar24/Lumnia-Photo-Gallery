package com.lumina.gallery

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.LinearGradient
import android.graphics.Shader
import android.net.Uri
import android.provider.MediaStore.MediaColumns
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LuminaUiTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context=instrumentation.targetContext
    private val created=mutableListOf<Uri>()
    @Before fun keepAwake() { ui.activityRule.scenario.onActivity { it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
    @After fun cleanup() {
        created.forEach { context.contentResolver.delete(it,null,null) }
        // The host revokes the selected-media test grant after the runner exits.
        // Revocation kills the app process, so doing it here would kill the test runner too.
        (context.applicationContext as LuminaApplication).preferences.edit().putString("theme","System").apply()
    }
    @Test fun deniedAccessHasOnboardingAndUsableSettings() {
        assertEquals(PackageManager.PERMISSION_DENIED,context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES))
        ui.onNodeWithText("Choose media access").assertExists()
        screenshot("onboarding")
        ui.onNodeWithText("More").performClick()
        ui.onNodeWithText("Private vault").assertDoesNotExist()
        val settings = ui.onNode(hasScrollToIndexAction())
        settings.performScrollToNode(hasText("Media management"))
        ui.onNodeWithText("Media management").assertIsDisplayed()
        settings.performScrollToNode(hasText("Appearance"))
        ui.onNodeWithText("Appearance").performClick()
        ui.onNodeWithText("Dark").performClick()
        ui.onNodeWithText("Appearance").assertExists()
    }
    @Test fun photoLoaderStaysSmallInAFullSizeViewer() {
        ui.mainClock.autoAdvance = false
        try {
            ui.activityRule.scenario.onActivity { activity ->
                activity.setContent {
                    Box(Modifier.fillMaxSize(), propagateMinConstraints = true) { PhotoLoadingIndicator() }
                }
            }
            val loader = ui.onNodeWithContentDescription("Loading photo")
            ui.mainClock.advanceTimeBy(64L)
            loader.assertDoesNotExist()
            ui.mainClock.advanceTimeBy(160L)
            loader.assertIsDisplayed().assertWidthIsEqualTo(28.dp).assertHeightIsEqualTo(28.dp)
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }
    @Test fun photosLongPressAuthenticatesFromEveryTabWithoutNavigatingOnCancel() {
        val keyguard = context.getSystemService(android.app.KeyguardManager::class.java)
        org.junit.Assume.assumeTrue(keyguard.isDeviceSecure)
        val tabRole = SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)
        val photos = ui.onNode(hasText("Photos") and tabRole)
        listOf("Photos", "Albums", "Search", "More").forEach { tab ->
            val origin = ui.onNode(hasText(tab) and tabRole and isSelected())
            ui.onNode(hasText(tab) and tabRole).performClick()
            origin.assertExists()
            if (tab == "More") {
                val action = photos.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnLongClick]
                    .action ?: error("Photos must expose an accessible long-click action")
                ui.runOnIdle {
                    assertTrue(action())
                    assertTrue(action())
                }
            } else {
                photos.performTouchInput { longClick(position = Offset(center.x, height * .75f)) }
            }
            cancelVaultPrompt()
            origin.assertExists()
            ui.onNodeWithContentDescription("Lock vault").assertDoesNotExist()
        }
        photos.performClick()
        photos.assertIsSelected()
    }

    private fun cancelVaultPrompt() {
        val automation = instrumentation.uiAutomation
        ui.waitUntil(10_000) {
            automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("Open your encrypted private gallery")
                ?.isNotEmpty() == true
        }
        assertTrue(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
        ui.waitUntil(10_000) { automation.rootInActiveWindow?.packageName?.toString() == context.packageName }
    }

    @Test fun selectedOnlyShowsDisposableMediaAndOpensTheViewer() {
        // Never grant broad access on the owner's phone. The app can see its own synthetic fixtures.
        assertEquals(PackageManager.PERMISSION_DENIED,context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES))
        assertEquals(PackageManager.PERMISSION_DENIED,context.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO))
        runBlocking {
            val colors=listOf(Color.rgb(88,66,143),Color.rgb(224,148,119),Color.rgb(50,110,110),Color.rgb(99,130,180),Color.rgb(142,107,147),Color.rgb(180,140,77))
            colors.forEachIndexed { index,color ->
                val bitmap=Bitmap.createBitmap(600,600,Bitmap.Config.ARGB_8888)
                Canvas(bitmap).apply {
                    drawPaint(Paint().apply { shader=LinearGradient(0f,0f,600f,600f,color,Color.rgb(26,31,45),Shader.TileMode.CLAMP) })
                    drawCircle(400f,170f,85f,Paint().apply { this.color=Color.argb(170,255,216,169) })
                    drawPath(android.graphics.Path().apply { moveTo(0f,500f); lineTo(210f,220f); lineTo(420f,520f); lineTo(600f,320f); lineTo(600f,600f); lineTo(0f,600f); close() },Paint().apply { this.color=Color.argb(170,30,39,57) })
                }
                created+=MediaOperations.publish(context,false,"Lumina_scene_${index}_${UUID.randomUUID()}.jpg","image/jpeg") { bitmap.compress(Bitmap.CompressFormat.JPEG,92,it) }; bitmap.recycle()
            }
        }
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        ui.activityRule.scenario.recreate()
        ui.waitUntil(20_000) { ui.onAllNodesWithText("Your moments.").fetchSemanticsNodes().isNotEmpty() }
        ui.waitUntil(20_000) { ui.onAllNodes(hasContentDescription("Lumina_scene_",substring=true)).fetchSemanticsNodes().size==6 }
        ui.waitForIdle(); screenshot("gallery")
        checkSearchStorage()
        ui.onNodeWithText("Albums").performClick(); ui.onNodeWithText("Favorites").assertExists(); screenshot("albums")
        ui.onNodeWithText("Photos").performClick()
        ui.onNodeWithContentDescription("Sort and filter").assertDoesNotExist()
        ui.onNodeWithContentDescription("Refresh library").assertDoesNotExist()
        ui.waitUntil(15_000) { ui.onAllNodes(hasContentDescription("Lumina_scene_",substring=true)).fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodes(hasContentDescription("Lumina_scene_",substring=true)).onFirst().performClick()
        ui.onNodeWithContentDescription("Start slideshow").assertDoesNotExist()
        ui.onNodeWithContentDescription("Media options").performClick()
        ui.onNodeWithText("Start slideshow").performClick()
        ui.onNodeWithText("Pause slideshow").performClick()
        ui.onNodeWithContentDescription("Details").performClick(); ui.onNodeWithText("Media details").assertExists()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithContentDescription("Close viewer").performClick()

        val older = "Lumina_older_${UUID.randomUUID()}.jpg"
        val newer = "Lumina_newer_${UUID.randomUUID()}.jpg"
        publishDatedPhoto(older, "Pictures/Screenshots", System.currentTimeMillis() - 86_400_000)
        ui.onNodeWithText("Videos").performClick()
        ui.onNodeWithText("Albums").performClick()
        ui.onNodeWithText("Screenshots").performScrollTo().performClick()
        ui.waitUntil(15_000) { ui.onAllNodesWithContentDescription(older).fetchSemanticsNodes().isNotEmpty() }

        // Publishing while the album is open must refresh it through MediaStore notifications.
        publishDatedPhoto(newer, "DCIM/Screenshots", System.currentTimeMillis())
        ui.waitUntil(15_000) { ui.onAllNodesWithContentDescription(newer).fetchSemanticsNodes().isNotEmpty() }
        val newestPosition = ui.onNodeWithContentDescription(newer).fetchSemanticsNode().boundsInRoot
        val olderPosition = ui.onNodeWithContentDescription(older).fetchSemanticsNode().boundsInRoot
        assertTrue("Newest screenshot should come first", newestPosition.top < olderPosition.top ||
            (newestPosition.top == olderPosition.top && newestPosition.left < olderPosition.left))
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNode(hasText("Albums") and isSelected()).assertExists()

        val cameraPhoto = "Lumina_camera_${UUID.randomUUID()}.jpg"
        val cameraUri = publishDatedPhoto(cameraPhoto, "DCIM/Camera", System.currentTimeMillis())
        val cameraCard = ui.onNodeWithText("Camera")
        val videosCard = ui.onNodeWithText("Videos")
        assertTrue(cameraCard.fetchSemanticsNode().boundsInRoot.top < videosCard.fetchSemanticsNode().boundsInRoot.top)
        ui.waitUntil(15_000) { ui.onAllNodesWithContentDescription(cameraPhoto).fetchSemanticsNodes().isNotEmpty() }
        cameraCard.performTouchInput { longClick(position = Offset(center.x, height * .25f)) }
        ui.onNodeWithText("Open album").assertIsDisplayed()
        ui.onNodeWithText("Made for your memories").assertExists()
        ui.onNodeWithContentDescription("Back").assertDoesNotExist()
        assertTrue(instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Open album").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithContentDescription("Clear album selection").performClick()
        cameraCard.performClick()
        ui.waitUntil(15_000) { ui.onAllNodesWithContentDescription(cameraPhoto).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription(cameraPhoto).assertIsDisplayed()
        ui.onNodeWithContentDescription(newer).assertDoesNotExist()

        val original = context.contentResolver.openInputStream(cameraUri)!!.use { it.readBytes() }
        val sourceKey = runBlocking { MediaRepository(context).load().single { it.name == cameraPhoto }.key }
        ui.onNodeWithContentDescription(cameraPhoto).performClick()
        ui.onNodeWithContentDescription("Edit").performClick()
        val preview = ui.onNodeWithContentDescription("Edit preview")
        ui.waitUntil(15_000) { ui.onAllNodesWithContentDescription("Edit preview").fetchSemanticsNodes().isNotEmpty() }
        preview.assertIsDisplayed()
        ui.onNodeWithContentDescription("Exposure").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(18f) }
        ui.onNodeWithText("+18").assertIsDisplayed()
        ui.onNodeWithText("Crop").performClick()
        val cropWindow = ui.onNodeWithContentDescription("Crop window")
        fun cropDescription() = cropWindow.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription]
        val originalFrame = cropDescription()
        cropWindow.performTouchInput {
            swipe(Offset(width * .95f, height * .95f), Offset(width * .65f, height * .65f), durationMillis = 550)
        }
        val resizedFrame = cropDescription()
        assertNotEquals("Dragging a corner should resize the crop", originalFrame, resizedFrame)
        cropWindow.performTouchInput {
            swipe(Offset(width * .4f, height * .45f), Offset(width * .55f, height * .55f), durationMillis = 450)
        }
        assertNotEquals("Dragging inside the crop should move it", resizedFrame, cropDescription())
        ui.onNodeWithContentDescription("Undo").performClick()
        assertEquals(resizedFrame, cropDescription())
        ui.onNodeWithContentDescription("Undo").performClick()
        assertEquals(originalFrame, cropDescription())
        ui.onNodeWithText("90°").performClick()
        ui.onNodeWithContentDescription("Undo").performClick()
        ui.onNodeWithContentDescription("Redo").performClick()
        ui.onNodeWithText("Filters").performClick()
        ui.onNodeWithText("Warm").performClick()
        ui.onNode(hasText("More") and hasAnyAncestor(isDialog())).performClick()
        ui.onNodeWithText("Enhance").performClick()
        ui.onNodeWithText("Before").performClick()
        ui.onNodeWithText("Before").performClick()
        preview.assertIsDisplayed()
        ui.onNodeWithText("Markup").performClick()
        preview.performTouchInput { swipe(Offset(width * .2f, height * .5f), Offset(width * .8f, height * .5f)) }
        ui.onNodeWithContentDescription("Save a copy").performClick()

        val db = (context.applicationContext as LuminaApplication).database.readableDatabase
        var exported: Uri? = null
        ui.waitUntil(15_000) {
            db.rawQuery("SELECT output_uri FROM edits WHERE source_key = ?", arrayOf(sourceKey)).use { rows ->
                if (rows.moveToFirst()) exported = Uri.parse(rows.getString(0))
            }
            exported != null
        }
        val output = checkNotNull(exported)
        created += output
        val edited = runBlocking { MediaOperations.decode(context, output, 1600) }
        try {
            assertEquals(24, edited.width)
            assertEquals(32, edited.height)
            assertTrue("White markup should be present in the saved JPEG", (0 until edited.width).any { x ->
                Color.green(edited.getPixel(x, edited.height / 2)) > 100
            })
        } finally {
            edited.recycle()
        }
        assertArrayEquals(original, context.contentResolver.openInputStream(cameraUri)!!.use { it.readBytes() })

        // Exercise the real MediaStore dialog with a test-owned photo and selected-only access.
        assertFalse(android.provider.MediaStore.canManageMedia(context))
        ui.onNodeWithContentDescription(cameraPhoto).performTouchInput { longClick() }
        val trashShortcut = ui.onNodeWithContentDescription("Move selected items to Trash")
        val selectionMenu = ui.onNodeWithContentDescription("Selected media actions")
        assertTrue(trashShortcut.fetchSemanticsNode().boundsInRoot.top > selectionMenu.fetchSemanticsNode().boundsInRoot.bottom)
        trashShortcut.performClick()
        clickSystemConfirmation("Deny")
        ui.onNodeWithText("1 selected").assertExists()
        assertTrue(runBlocking { MediaRepository(context).load().any { it.name == cameraPhoto } })
        trashShortcut.performClick()
        clickSystemConfirmation("Allow")
        ui.waitUntil(15_000) { runBlocking { MediaRepository(context).load(true).any { it.name == cameraPhoto } } }
        runBlocking {
            val repository = MediaRepository(context)
            val changed = repository.expandAliases(setOf(checkNotNull(StoreItem.from(cameraUri))))
            val (active, trashed) = repository.loadChanges(changed)
            assertTrue(active.none { it.name == cameraPhoto })
            assertTrue(trashed.any { it.name == cameraPhoto })
        }
        ui.waitUntil(15_000) { ui.onAllNodesWithContentDescription(cameraPhoto).fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithContentDescription("Back").performClick()

        val folderName = "Back test ${UUID.randomUUID().toString().take(8)}"
        val folderPhoto = "Lumina_folder_back_${UUID.randomUUID()}.jpg"
        val originalFolderUri = publishDatedPhoto(folderPhoto, "Pictures/$folderName", System.currentTimeMillis())
        val albumsGrid = ui.onNode(hasScrollToIndexAction())
        val folderCard = ui.onNode(hasText(folderName) and hasClickAction())
        ui.waitUntil(15_000) {
            runCatching { albumsGrid.performScrollToNode(hasText(folderName)) }.isSuccess
        }
        val folderPosition = folderCard.fetchSemanticsNode().boundsInRoot.top
        val selectedAlbums = hasText("Albums") and isSelected()
        repeat(2) { attempt ->
            folderCard.performClick()
            ui.onNodeWithContentDescription("Back").assertIsDisplayed()
            ui.onNodeWithContentDescription("Album options").assertDoesNotExist()
            if (attempt == 0) ui.onNodeWithContentDescription("Back").performClick()
            else assertTrue(instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            ui.waitUntil(5_000) { ui.onAllNodes(selectedAlbums).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(folderPosition, folderCard.fetchSemanticsNode().boundsInRoot.top, 1f)
        }

        val renamedFolder = "$folderName renamed"
        folderCard.performTouchInput { longClick() }
        ui.onNodeWithText("Rename album").performClick()
        ui.onNodeWithText("Album name").performTextReplacement(renamedFolder)
        ui.onNodeWithText("Choose folder").performClick()
        try {
            clickSystemConfirmation("Use this folder")
            clickSystemConfirmation("Allow")
            ui.waitUntil(20_000) {
                runBlocking { MediaRepository(context).load().any { it.name == folderPhoto && it.folder == "Pictures/$renamedFolder/" } }
            }
            val renamedCard = ui.onNode(hasText(renamedFolder) and hasClickAction())
            ui.waitUntil(15_000) {
                runCatching { albumsGrid.performScrollToNode(hasText(renamedFolder)) }.isSuccess
            }
            renamedCard.performTouchInput { longClick() }
            ui.onNodeWithText("Delete album").performClick()
            ui.onNodeWithText("Move to Trash").performClick()
            clickSystemConfirmation("Allow")
            ui.waitUntil(15_000) { runBlocking { MediaRepository(context).load(true).any { it.name == folderPhoto } } }
            ui.waitUntil(5_000) { ui.onAllNodes(selectedAlbums).fetchSemanticsNodes().isNotEmpty() }
        } finally {
            runBlocking {
                val repository = MediaRepository(context)
                val fixture = (repository.load() + repository.load(true)).firstOrNull { it.name == folderPhoto }
                if (fixture != null && fixture.uri != originalFolderUri) {
                    // Android can reindex the file under a different MediaStore URI after a folder rename.
                    created.remove(originalFolderUri)
                    created += fixture.uri
                }
            }
        }
    }

    private fun clickSystemConfirmation(label: String) {
        val automation = instrumentation.uiAutomation
        ui.waitUntil(10_000) {
            automation.rootInActiveWindow?.findAccessibilityNodeInfosByText(label)?.any {
                it.text?.toString()?.equals(label, ignoreCase = true) == true && it.isClickable
            } == true
        }
        val button = automation.rootInActiveWindow!!.findAccessibilityNodeInfosByText(label).first {
            it.text?.toString()?.equals(label, ignoreCase = true) == true && it.isClickable
        }
        assertTrue(button.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
    }

    private fun publishDatedPhoto(name: String, folder: String, capturedAt: Long): Uri {
        val resolver = context.contentResolver
        val values = android.content.ContentValues().apply {
            put(MediaColumns.DISPLAY_NAME, name)
            put(MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaColumns.RELATIVE_PATH, folder)
            put(MediaColumns.DATE_TAKEN, capturedAt)
            put(MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
        created += uri
        val bitmap = Bitmap.createBitmap(32, 24, Bitmap.Config.ARGB_8888)
        try {
            resolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            // MediaStore may recalculate DATE_TAKEN when publishing a pending JPEG.
            resolver.openFileDescriptor(uri, "rw")!!.use { descriptor ->
                val format = java.text.SimpleDateFormat("yyyy:MM:dd HH:mm:ss", java.util.Locale.ROOT)
                format.timeZone = java.util.TimeZone.getTimeZone("UTC")
                val exif = androidx.exifinterface.media.ExifInterface(descriptor.fileDescriptor)
                exif.setAttribute(androidx.exifinterface.media.ExifInterface.TAG_DATETIME_ORIGINAL, format.format(java.util.Date(capturedAt)))
                exif.setAttribute(androidx.exifinterface.media.ExifInterface.TAG_OFFSET_TIME_ORIGINAL, "+00:00")
                exif.saveAttributes()
            }
            resolver.update(uri, android.content.ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }, null, null)
        } finally {
            bitmap.recycle()
        }
        return uri
    }
    @Test fun timelineArrowsAndDragNavigateAcrossMonths() {
        val dates = listOf("2026-04-12T12:00:00Z", "2026-03-12T12:00:00Z", "2026-02-12T12:00:00Z")
        val media = dates.flatMapIndexed { month, date ->
            List(30) { index ->
                Media("$month-$index", Uri.EMPTY, "Item $month-$index", "image/jpeg", java.time.Instant.parse(date).toEpochMilli())
            }
        }
        val jump = androidx.compose.runtime.mutableStateOf<PhotoPeriod?>(null)
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent { LuminaTheme {
                MediaGrid(media, emptySet(), emptySet(), dated = true, jumpTo = jump.value,
                    onJumpHandled = { jump.value = null }, onClick = {}, onSelect = {})
            } }
        }
        val down = ui.onNodeWithContentDescription("Scroll down")
        val up = ui.onNodeWithContentDescription("Scroll up")
        down.assertIsEnabled().performClick()
        ui.onNodeWithText(media[30].day).assertIsDisplayed()
        up.performClick()
        ui.onNodeWithText(media.first().day).assertIsDisplayed()
        val rootHeight = ui.onRoot().fetchSemanticsNode().size.height
        down.performTouchInput { swipe(center, Offset(center.x, center.y + rootHeight * .8f)) }
        val lastMonth = timelineMonths(media.groupBy { it.day }.values).last().label
        ui.onNode(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, lastMonth))
            .assertExists()
        ui.runOnIdle { jump.value = PhotoPeriod(2026, 3) }
        ui.waitUntil(10_000) { ui.onAllNodesWithText(media[30].day).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(media[30].day).assertIsDisplayed()
    }
    @Test fun galleryKeepsItsPositionWhenMediaIsRemovedAndTheGridReloads() {
        val media = List(90) { index ->
            val date = java.time.Instant.parse("2026-04-12T12:00:00Z").minusSeconds(86400L * (index / 30))
            Media("reload-$index", Uri.EMPTY, "Reload item $index", "image/jpeg", date.toEpochMilli())
        }
        val results = androidx.compose.runtime.mutableStateOf<List<Media>?>(media)
        lateinit var grid: androidx.compose.foundation.lazy.grid.LazyGridState
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent { LuminaTheme {
                val state = rememberMediaGridState()
                androidx.compose.runtime.SideEffect { grid = state }
                results.value?.let {
                    MediaGrid(it, emptySet(), emptySet(), dated = true, gridState = state, onClick = {}, onSelect = {})
                }
            } }
        }
        ui.waitUntil(10_000) { ui.runOnIdle { grid.layoutInfo.visibleItemsInfo.isNotEmpty() } }
        ui.onRoot().performTouchInput {
            swipe(Offset(width * .4f, height * .85f), Offset(width * .4f, height * .25f), durationMillis = 650)
        }
        val anchor = ui.runOnIdle {
            assertTrue(grid.firstVisibleItemIndex > 3)
            grid.layoutInfo.visibleItemsInfo.first { it.index == grid.firstVisibleItemIndex }.key
        }
        ui.runOnIdle { results.value = null }
        ui.waitForIdle()
        ui.runOnIdle { results.value = media.drop(3) }
        ui.waitUntil(10_000) { ui.runOnIdle { grid.layoutInfo.totalItemsCount == media.size } }
        ui.runOnIdle {
            assertEquals(anchor, grid.layoutInfo.visibleItemsInfo.first { it.index == grid.firstVisibleItemIndex }.key)
        }
    }

    @Test fun longPressThenScrollSelectsPhotosAndVideosAcrossDateHeaders() {
        val media = List(90) { index ->
            val mime = if (index % 2 == 0) "image/jpeg" else "video/mp4"
            val day = if (index < 18) "2026-04-12T12:00:00Z" else "2026-03-12T12:00:00Z"
            Media("range-$index", Uri.EMPTY, "Range item $index", mime, java.time.Instant.parse(day).toEpochMilli())
        }
        val selection = androidx.compose.runtime.mutableStateOf(emptySet<String>())
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                LuminaTheme {
                    MediaGrid(media, selection.value, emptySet(), dated = true,
                        onExtendSelection = { selection.value += it },
                        onClick = { selection.value -= it.key },
                        onSelect = { selection.value += it.key })
                }
            }
        }
        fun scrollDown() = ui.onRoot().performTouchInput {
            swipe(Offset(width * .4f, height * .85f), Offset(width * .4f, height * .2f), durationMillis = 600)
        }

        val anchor = media[2]
        ui.waitUntil(10_000) { ui.onAllNodesWithText(anchor.name).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(anchor.name).performTouchInput { longClick() }
        ui.runOnIdle { assertEquals(setOf(anchor.key), selection.value) }
        scrollDown()
        ui.runOnIdle {
            assertTrue(media[19].key in selection.value)
            val last = media.indexOfLast { it.key in selection.value }
            assertEquals(media.subList(2, last + 1).map { it.key }.toSet(), selection.value)
            selection.value = emptySet()
        }
        scrollDown()
        ui.runOnIdle { assertTrue(selection.value.isEmpty()) }
    }

    @Test fun vaultViewerOffersGalleryRecoveryAlongsideFileExport() {
        val photo = Media("private-photo", Uri.EMPTY, "Private test photo", "image/jpeg", 0, vault = true)
        val video = photo.copy(key = "private-video", name = "Private test video", mime = "video/mp4")
        var request: Pair<String, Media>? = null
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent { LuminaTheme {
                ViewerScreen(listOf(photo, video), photo, emptySet(), onClose = {}) { action, media ->
                    request = action to media
                }
            } }
        }
        val menu = ui.onNodeWithContentDescription("Media options")
        menu.performClick()
        ui.onNodeWithText("Export private file").assertIsDisplayed()
        ui.onNodeWithText("Recover to Gallery").performClick()
        ui.runOnIdle { assertEquals("vaultRecover" to photo, request) }
        ui.onNodeWithContentDescription("Next item").performClick()
        menu.performClick()
        ui.onNodeWithText("Recover to Gallery").performClick()
        ui.runOnIdle { assertEquals("vaultRecover" to video, request) }
    }

    @Test fun videoPreviewKeepsMediaActionsInTheOverflowMenu() {
        val name = "Lumina_thumbnail_test_${UUID.randomUUID()}.mp4"
        val video = runBlocking {
            val uri = MediaOperations.publish(context, true, name, "video/mp4") { output ->
                instrumentation.context.assets.open("test-video.mp4").use { it.copyTo(output) }
            }
            created += uri
            MediaRepository(context).external(uri).copy(duration = 2000)
        }
        val opened = androidx.compose.runtime.mutableStateOf(false)
        var chosenAction: String? = null
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                LuminaTheme {
                    MediaGrid(listOf(video), emptySet(), emptySet(), dated = true, onClick = { opened.value = true }, onSelect = {})
                    if (opened.value) ViewerScreen(listOf(video), video, emptySet(), onClose = { opened.value = false }) { action, _ ->
                        chosenAction = action
                    }
                }
            }
        }
        ui.waitUntil(15_000) { ui.onAllNodesWithContentDescription(name, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription(name, useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithContentDescription("Preview unavailable", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithContentDescription(name).performClick()
        listOf("Favorite", "Edit", "Share", "Details", "Trash").forEach { label ->
            ui.onNodeWithContentDescription(label).assertDoesNotExist()
        }
        val menuButton = ui.onNodeWithContentDescription("Media options")
        val anchor = menuButton.fetchSemanticsNode()
        val anchorPosition = anchor.layoutInfo.coordinates.localToScreen(Offset.Zero)
        val anchorBottom = anchorPosition.y + anchor.size.height
        menuButton.performClick()
        val firstOption = ui.onNodeWithText("Favorite").fetchSemanticsNode()
        val optionPosition = firstOption.layoutInfo.coordinates.localToScreen(Offset.Zero)
        assertTrue("The menu should open below its button", optionPosition.y >= anchorBottom - 1f)
        assertTrue("The menu should open on the button side of the screen", optionPosition.x > anchorPosition.x / 2f)
        listOf("Favorite", "Trim video", "Share", "Details", "Move to Trash").forEach { label ->
            ui.onNodeWithText(label).assertIsDisplayed()
        }
        listOf("Add to album", "Edit tags", "Hide this folder").forEach { label ->
            ui.onNodeWithText(label).assertDoesNotExist()
        }
        ui.onNodeWithText("Trim video").performClick()
        ui.runOnIdle { assertEquals("edit", chosenAction) }
    }

    @Test fun swipingUpInPhotoViewerShowsMediaDetails() {
        val photo = Media("details-photo", Uri.EMPTY, "Details test photo", "image/jpeg",
            1_700_000_000_000, size = 4096, width = 640, height = 480, folder = "Pictures/Test/")
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent { LuminaTheme {
                ViewerScreen(listOf(photo), photo, emptySet(), onClose = {}) { _, _ -> }
            } }
        }
        ui.onNode(isRoot() and hasAnyDescendant(hasContentDescription("Close viewer"))).performTouchInput {
            swipe(Offset(width * .45f, height * .72f), Offset(width * .45f, height * .31f), durationMillis = 450)
        }
        ui.onNodeWithText("Media details").assertIsDisplayed()
        ui.onNodeWithText("640 × 480").assertIsDisplayed()
        ui.onNodeWithText("Pictures/Test/").assertIsDisplayed()
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test fun viewerAutoplaysAfterOpeningAndSwipingAndKeepsMuteBesideSettings() {
        val videos = runBlocking {
            List(2) { index ->
                val name = "Lumina_autoplay_${index}_${UUID.randomUUID()}.mp4"
                val uri = MediaOperations.publish(context, true, name, "video/mp4") { output ->
                    instrumentation.context.assets.open("test-video.mp4").use { it.copyTo(output) }
                }
                created += uri
                MediaRepository(context).external(uri)
            }
        }
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                LuminaTheme {
                    ViewerScreen(videos, videos.first(), emptySet(), onClose = {}) { _, _ -> }
                }
            }
        }

        fun settingsButton(): android.view.View? =
            android.view.inspector.WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull {
                it.findViewById<android.view.View>(androidx.media3.ui.R.id.exo_settings)
            }

        fun activePlayer(): androidx.media3.common.Player? =
            generateSequence(settingsButton()) { it.parent as? android.view.View }
                .filterIsInstance<androidx.media3.ui.PlayerView>().firstOrNull()?.player

        fun awaitPlayback(video: Media) {
            ui.waitUntil(10_000) {
                ui.runOnIdle {
                    val player = activePlayer()
                    player != null && player.currentMediaItem?.localConfiguration?.uri == video.uri && player.isPlaying
                }
            }
        }

        awaitPlayback(videos[0])
        ui.runOnIdle {
            val settings = checkNotNull(settingsButton())
            val controls = settings.parent as android.widget.LinearLayout
            val volume = controls.getChildAt(controls.indexOfChild(settings) - 1)
            assertEquals("Mute", volume.contentDescription.toString())
            assertTrue(volume.performClick())
        }
        ui.runOnIdle { assertEquals(0f, checkNotNull(activePlayer()).volume, 0f) }

        ui.onNode(isRoot() and hasAnyDescendant(hasContentDescription("Close viewer"))).performTouchInput {
            val y = height * .35f
            swipe(Offset(width * .84f, y), Offset(width * .16f, y), durationMillis = 300)
        }
        awaitPlayback(videos[1])
        ui.runOnIdle { assertEquals(0f, checkNotNull(activePlayer()).volume, 0f) }
        val bar = ui.runOnIdle {
            val view = generateSequence(settingsButton()) { it.parent as? android.view.View }
                .filterIsInstance<androidx.media3.ui.PlayerView>().first()
            view.player?.pause()
            view.showController()
            view.findViewById<android.view.View>(androidx.media3.ui.R.id.exo_progress)
        }
        val downTime = android.os.SystemClock.uptimeMillis()
        fun touch(action: Int, fraction: Float) {
            ui.runOnIdle {
                val event = android.view.MotionEvent.obtain(downTime, android.os.SystemClock.uptimeMillis(),
                    action, bar.width * fraction, bar.height / 2f, 0)
                try { bar.dispatchTouchEvent(event) } finally { event.recycle() }
            }
        }
        touch(android.view.MotionEvent.ACTION_DOWN, .35f)
        touch(android.view.MotionEvent.ACTION_MOVE, .62f)
        try {
            ui.onNodeWithContentDescription("Seek preview").assertIsDisplayed()
        } finally {
            touch(android.view.MotionEvent.ACTION_CANCEL, .62f)
        }
    }

    private fun checkSearchStorage() {
        ui.onNodeWithText("Search").performClick()
        ui.onNodeWithContentDescription("Sort and filter").assertIsDisplayed()
        ui.onNodeWithContentDescription("Refresh library").assertIsDisplayed().performClick()
        val usage = ui.onNode(hasText(" used", substring = true) and hasText(" of ", substring = true))
        ui.waitUntil(10_000) { ui.onAllNodes(hasText(" used", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        usage.assertIsDisplayed()
        ui.onNode(hasSetTextAction()).performTextReplacement("Lumina_scene")
        ui.onNodeWithText("Device storage").assertDoesNotExist()
        ui.onNodeWithText("Manage storage").assertDoesNotExist()
        if (context.getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure) {
            ui.onNode(hasText("Photos") and isNotSelected() and hasClickAction()
                and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.OnLongClick))
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick)
            cancelVaultPrompt()
            ui.onNode(hasSetTextAction() and hasText("Lumina_scene")).assertExists()
        }
        ui.onNodeWithContentDescription("Clear search").performClick()
        ui.onNodeWithText("Manage storage").performClick()
        listOf("Total", "Used", "Available").forEach { ui.onNodeWithText(it).assertIsDisplayed() }
        ui.onNodeWithText("Open Android storage settings").performClick()
        ui.waitUntil(10_000) {
            instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString() == "com.android.settings"
        }
        instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        ui.waitUntil(10_000) {
            instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString() == context.packageName
        }
        ui.onNodeWithText("Available").assertIsDisplayed()
        instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        ui.onNodeWithText("Manage storage").assertIsDisplayed()
        usage.assertIsDisplayed()
        ui.onNodeWithText("Manage storage").performClick()
        ui.onNodeWithText("Downloads").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Clear cleanup filter").assertIsDisplayed().performClick()
        ui.onNodeWithText("Manage storage").assertIsDisplayed()
    }

    @Test fun storageCardStaysReadableAcrossThemesAndFontSizes() {
        val largeDarkLayout = androidx.compose.runtime.mutableStateOf(false)
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                LuminaTheme {
                    val choice = LocalThemeChoice.current
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val large = largeDarkLayout.value
                    androidx.compose.runtime.SideEffect { choice.value = if (large) "Dark" else "Light" }
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, if (large) 2f else 1f)
                    ) {
                        androidx.compose.material3.Surface {
                            SearchStorageCard(
                                DeviceStorageState.Available(256_000_000_000, 173_600_000_000),
                                onOpenSettings = { false }
                            )
                        }
                    }
                }
            }
        }
        val title = ui.onNodeWithText("Device storage")
        val usage = ui.onNodeWithText(" used", substring = true)
        val button = ui.onNodeWithText("Manage storage")
        title.assertIsDisplayed()
        usage.assertIsDisplayed()
        button.assertIsDisplayed()
        assertTrue(button.fetchSemanticsNode().boundsInRoot.left > usage.fetchSemanticsNode().boundsInRoot.right)
        screenshot("storage-light")

        ui.runOnIdle { largeDarkLayout.value = true }
        title.assertIsDisplayed()
        usage.assertIsDisplayed()
        button.assertIsDisplayed()
        assertTrue(button.fetchSemanticsNode().boundsInRoot.top >= usage.fetchSemanticsNode().boundsInRoot.bottom)
        screenshot("storage-dark-large-text")
        button.performClick()
        ui.onNodeWithText("Open Android storage settings").assertIsDisplayed().performClick()
        ui.onNodeWithText("Android storage settings couldn’t be opened on this device.").assertIsDisplayed()
    }

    private fun screenshot(name: String) {
        val directory=context.getExternalFilesDir("test-evidence")!!.apply { mkdirs() }
        ui.onRoot().captureToImage().asAndroidBitmap().let { bitmap -> directory.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } }
    }
}
