package com.lumina.gallery

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.Coil
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

private val mediaPermissions=arrayOf(Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VIDEO,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
private val primaryTabs = listOf(
    "Photos" to Icons.Rounded.PhotoLibrary,
    "Albums" to Icons.Rounded.CollectionsBookmark,
    "Search" to Icons.Rounded.Search,
    "More" to Icons.Rounded.Tune,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun LuminaApp(activity: MainActivity, vm: LibraryViewModel = viewModel()) {
    val app=activity.application as LuminaApplication
    val state by vm.state.collectAsStateWithLifecycle()
    val scope=rememberCoroutineScope()
    val snack=remember { SnackbarHostState() }
    var destination by rememberSaveable { mutableStateOf("Photos") }
    var tabTravel by remember { mutableIntStateOf(0) }
    var showVault by rememberSaveable { mutableStateOf(false) }
    val page = if (showVault) "Vault" else destination
    val pageState = rememberSaveableStateHolder()
    val albumGridState = rememberMediaGridState()
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var albumId by rememberSaveable { mutableStateOf<Long?>(null) }
    var onlyFavorites by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val searchTrace = remember { GalleryTrace("Lumina:search results") }
    val trashTrace = remember { GalleryTrace("Lumina:trash to grid") }
    var tracedTrash by remember { mutableStateOf(emptySet<String>()) }
    DisposableEffect(Unit) { onDispose { searchTrace.finish(); trashTrace.finish() } }
    var order by rememberSaveable { mutableStateOf(Order.NEWEST) }
    var kind by rememberSaveable { mutableStateOf(Kind.ALL) }
    var startDate by rememberSaveable { mutableStateOf("") }
    var endDate by rememberSaveable { mutableStateOf("") }
    var searchFolder by rememberSaveable { mutableStateOf("") }
    var searchMinimum by rememberSaveable { mutableStateOf("") }
    var searchMaximum by rememberSaveable { mutableStateOf("") }
    var cleanupCategory by rememberSaveable { mutableStateOf<CleanupCategory?>(null) }
    val librarySelection = remember { mutableStateOf(emptySet<String>()) }
    val vaultSelection = remember { mutableStateOf(emptySet<String>()) }
    var selected by if (showVault) vaultSelection else librarySelection
    var viewer by remember { mutableStateOf<Media?>(null) }
    var editor by remember { mutableStateOf<Media?>(null) }
    var details by remember { mutableStateOf<Media?>(null) }
    var showFilter by remember { mutableStateOf(false) }
    var showTimeline by remember { mutableStateOf(false) }
    var timelineJump by remember { mutableStateOf<PhotoPeriod?>(null) }
    var duplicateResult by remember { mutableStateOf<DuplicateResult?>(null) }
    var showDuplicatePermission by remember { mutableStateOf(false) }
    var selectionBeforeRange by remember(page) { mutableStateOf<Set<String>?>(null) }
    var selectionVersion by remember(page) { mutableIntStateOf(0) }
    var showAlbumPicker by remember { mutableStateOf(false) }
    var createAlbum by remember { mutableStateOf(false) }
    var renameAlbum by remember { mutableStateOf<Album?>(null) }
    var coverAlbumId by remember { mutableStateOf<Long?>(null) }
    var deleteAlbumId by remember { mutableStateOf<Long?>(null) }
    var renameDeviceAlbum by remember { mutableStateOf<AlbumTarget.Folder?>(null) }
    var deleteDeviceAlbum by remember { mutableStateOf<AlbumTarget.Folder?>(null) }
    var folderRenameKey by rememberSaveable { mutableStateOf<String?>(null) }
    var folderRenameName by rememberSaveable { mutableStateOf<String?>(null) }
    var albumContext by remember { mutableStateOf<AlbumTarget?>(null) }
    var showAlbumContextMenu by remember { mutableStateOf(false) }
    var showGridDensity by remember { mutableStateOf(false) }
    var tagItem by remember { mutableStateOf<Media?>(null) }
    var pendingAction by remember { mutableStateOf<Pair<String,List<Media>>?>(null) }
    var confirmedVaultImport by remember { mutableStateOf<List<Media>>(emptyList()) }
    var vaultItems by remember { mutableStateOf<List<Media>>(emptyList()) }
    var vaultError by remember { mutableStateOf<String?>(null) }
    var vaultUnlocked by remember { mutableStateOf(false) }
    var vaultUnlockEpoch by remember { mutableIntStateOf(-1) }
    var vaultAuthSession by remember { mutableIntStateOf(0) }
    var vaultPromptPending by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf("") }
    var operation by remember { mutableStateOf<Job?>(null) }
    var copySources by remember { mutableStateOf<List<Media>>(emptyList()) }
    var moveAfterCopy by remember { mutableStateOf(false) }
    var skipDuplicates by remember { mutableStateOf(false) }
    var vaultExportId by rememberSaveable { mutableStateOf<String?>(null) }
    var permissionEpoch by remember { mutableIntStateOf(0) }
    var columns by remember { mutableIntStateOf(app.preferences.getInt("columns",3)) }
    fun setGridColumns(count: Int) {
        columns = count
        app.preferences.edit().putInt("columns", count).apply()
    }
    var recentSearches by remember { mutableStateOf(runCatching { val array=org.json.JSONArray(app.preferences.getString("recent_searches","[]")); List(array.length()) { array.getString(it) } }.getOrDefault(emptyList<String>())) }
    val themeChoice=LocalThemeChoice.current
    val backgroundEpoch=activity.backgroundEpoch
    val storageSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.refreshStorage()
    }
    LaunchedEffect(page) { if (page == "Search") vm.refreshStorage() }

    fun runOperation(title: String, block: suspend ()->Unit) {
        if(operation?.isActive==true) return
        busy=title; progress=""
        operation=scope.launch {
            try { block() }
            catch(e: CancellationException) { vm.notice("Operation canceled. Check the library for any completed items.") }
            catch(e: Exception) { vm.notice(e.message ?: "Operation failed. Check the library for completed items.") }
            finally { busy=null; progress="" }
        }
    }
    fun refreshVault() {
        vaultError=null
        scope.launch { try { vaultItems=app.vault.list() } catch(e: Exception) { vaultItems=emptyList(); vaultError=e.message ?: "Vault could not be opened" } }
    }
    fun markVaultAuthenticated() {
        activity.appUnlocked = true
        app.vault.unlock()
        vaultUnlockEpoch = activity.backgroundEpoch
        vaultAuthSession++
    }
    fun unlockVault() {
        if (vaultPromptPending || vaultUnlocked) return
        vaultPromptPending = true
        activity.authenticate("Open your encrypted private gallery", {
            vaultPromptPending = false
            markVaultAuthenticated()
            vaultUnlocked = true
            showVault = true
            vaultSelection.value = emptySet()
            viewer = null
            refreshVault()
        }, {
            vaultPromptPending = false
            vm.notice(it)
        })
    }
    fun leaveVault() {
        app.vault.lock()
        vaultUnlocked = false
        vaultItems = emptyList()
        vaultSelection.value = emptySet()
        viewer = null
        pageState.removeState("Vault")
        showVault = false
    }
    fun clearAlbumContext() {
        albumContext = null
        showAlbumContextMenu = false
    }

    fun navigate(target: String) {
        if (destination != target) pageState.removeState(destination)
        destination=target; folder=null; albumId=null; onlyFavorites=false; selected=emptySet(); query=""
        tabTravel = 0
        cleanupCategory=null; timelineJump=null; selectionBeforeRange=null
        clearAlbumContext()
    }

    fun selectTab(target: String) {
        val from = primaryTabs.indexOfFirst { it.first == destination }
        val to = primaryTabs.indexOfFirst { it.first == target }
        navigate(target)
        tabTravel = to.compareTo(from)
    }

    fun openAlbum(target: AlbumTarget) {
        clearAlbumContext()
        when (target) {
            is AlbumTarget.Virtual -> albumId = target.id
            is AlbumTarget.Folder -> folder = target.key
            AlbumTarget.BuiltIn.FAVORITES -> onlyFavorites = true
            AlbumTarget.BuiltIn.CAMERA -> navigate("Camera")
            AlbumTarget.BuiltIn.SCREENSHOTS -> navigate("Screenshots")
            AlbumTarget.BuiltIn.VIDEOS -> { navigate("Photos"); kind = Kind.VIDEO }
        }
    }

    fun virtualAlbumActions(album: Album): List<Pair<String, () -> Unit>> = listOf(
        "Rename album" to { renameAlbum = album },
        "Choose album cover" to { coverAlbumId = album.id },
        (if (album.pinned) "Unpin album" else "Pin album") to { vm.mutate { pinAlbum(album.id, !album.pinned) } },
        "Delete album" to { deleteAlbumId = album.id },
    )

    val permissionLauncher=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissionEpoch++; vm.checkPermissions(force = true) }
    val requestAccess={ permissionLauncher.launch(mediaPermissions) }
    val managementSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { permissionEpoch++ }
    val canManageMedia = remember(permissionEpoch) { MediaStore.canManageMedia(activity) }
    val openManagementSettings = {
        try {
            managementSettings.launch(Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, Uri.fromParts("package", activity.packageName, null)))
        } catch (_: android.content.ActivityNotFoundException) {
            vm.notice("This device doesn't expose media management settings. Android will confirm shared-file changes.")
        }
    }
    val openFile=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) scope.launch { try { viewer=MediaRepository(activity).external(uri) } catch(e: Exception) { vm.notice(e.message ?: "Unable to open file") } }
    }
    var systemResult by remember { mutableStateOf<((Boolean)->Unit)?>(null) }
    val systemLauncher=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val callback = systemResult
        systemResult = null
        val approved = result.resultCode == Activity.RESULT_OK
        if (approved) { selected = emptySet(); viewer = null }
        callback?.invoke(approved)
    }
    fun systemRequest(action: String, items: List<Media>, onCompleted: ((List<Media>) -> Unit)? = null) {
        if (items.isEmpty() || systemResult != null) return
        // Consent requests are intentionally bounded; Android limits collection size.
        val batches=items.chunked(100).toMutableList()
        val completed = mutableListOf<Media>()
        fun next() {
            if(batches.isEmpty()) {
                if (onCompleted != null) onCompleted(completed.toList()) else vm.notice("Media operation completed")
                return
            }
            val batch=batches.removeAt(0)
            try {
                val uris=batch.map { it.uri }
                val pending=when(action) {
                    "trash" -> MediaStore.createTrashRequest(activity.contentResolver,uris,true)
                    "restore" -> MediaStore.createTrashRequest(activity.contentResolver,uris,false)
                    else -> MediaStore.createDeleteRequest(activity.contentResolver,uris)
                }
                systemResult={ success ->
                    if (success) {
                        if (action == "trash" && tracedTrash.isEmpty()) {
                            tracedTrash = batch.mapTo(hashSetOf()) { it.key }
                            trashTrace.start()
                        }
                        vm.refreshItems(batch.map { it.uri })
                        completed += batch
                        next()
                    } else {
                        vm.notice("Android consent was canceled; remaining files were kept.")
                        onCompleted?.invoke(completed.toList())
                    }
                }
                systemLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
            } catch(e: Exception) {
                systemResult=null
                vm.notice(e.message ?: "Android could not perform this operation")
                onCompleted?.invoke(completed.toList())
            }
        }
        next()
    }
    fun requestMediaChange(action: String, items: List<Media>, confirmation: String = action) {
        if (items.any { it.vault } || MediaStore.canManageMedia(activity)) {
            pendingAction = confirmation to items
        } else {
            systemRequest(action, items)
        }
    }
    val treeLauncher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if(tree!=null) {
            val sources=copySources; val move=moveAfterCopy
            runOperation(if(move) "Copying before move" else "Copying media") {
                val copied=mutableListOf<Media>()
                sources.forEachIndexed { index,media ->
                    val result=MediaOperations.copyToTree(activity,media,tree,skipDuplicates) { bytes -> scope.launch { progress="${index+1}/${sources.size} · ${sizeLabel(bytes)}" } }
                    if(result!=null) copied+=media
                }
                if(move && copied.isNotEmpty()) requestMediaChange("delete", copied, "moveDelete")
                else vm.notice("${copied.size} verified copies saved")
            }
        }
    }
    val renameFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val key = folderRenameKey
        val name = folderRenameName
        folderRenameKey = null
        folderRenameName = null
        if (tree != null && key != null && name != null) runOperation("Renaming album") {
            val actualName = MediaOperations.renameAlbumFolder(activity, tree, key, name)
            clearAlbumContext()
            vm.refresh()
            vm.notice("Album renamed to $actualName")
        }
    }
    suspend fun removeIncompleteExport(uri: Uri) = withContext(NonCancellable + Dispatchers.IO) {
        runCatching { android.provider.DocumentsContract.deleteDocument(activity.contentResolver, uri) }
    }
    val vaultDestination = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = vaultExportId
        vaultExportId = null
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            if (id == null || operation?.isActive == true) {
                scope.launch { removeIncompleteExport(uri); vm.notice("Export could not start. Try again from the vault.") }
            } else activity.authenticate("Export this private file to the selected destination", {
                markVaultAuthenticated()
                runOperation("Exporting private file") {
                    try {
                        app.vault.export(id, uri)
                        vm.notice("Verified export saved. This copy is outside the vault.")
                    } catch (e: Exception) {
                        removeIncompleteExport(uri)
                        throw e
                    } finally {
                        if (!vaultUnlocked) app.vault.lock()
                    }
                }
            }, { error ->
                scope.launch { removeIncompleteExport(uri); vm.notice(error) }
            })
        }
    }
    fun share(items: List<Media>) {
        if(items.isEmpty() || items.any { it.vault }) return
        try {
            val intent=Intent(if(items.size==1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
                type=if(items.all { it.video }) "video/*" else if(items.none { it.video }) "image/*" else "*/*"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData=android.content.ClipData.newUri(activity.contentResolver,"Lumina media",items.first().uri).also { clip -> items.drop(1).forEach { clip.addItem(android.content.ClipData.Item(it.uri)) } }
                if(items.size==1) putExtra(Intent.EXTRA_STREAM,items.first().uri) else putParcelableArrayListExtra(Intent.EXTRA_STREAM,ArrayList(items.map { it.uri }))
            }
            activity.startActivity(Intent.createChooser(intent,"Share from Lumina"))
        } catch(e: Exception) { vm.notice(e.message ?: "No sharing application is available") }
    }

    val activeAlbum=state.albums.firstOrNull { it.id==albumId }
    val libraryItems = state.items
    val hidden = state.hidden
    val publicCatalog = prepareMedia(libraryItems, hidden) {
        libraryItems.filter { "${it.volume}:${it.folder}" !in hidden }
    }
    val publicItems = publicCatalog.orEmpty()
    val isBuiltInAlbum = page == "Camera" || page == "Screenshots"
    val camera = if (page == "Camera" || page == "Albums") prepareMedia(publicCatalog) {
        publicItems.filter { it.folder.trimEnd('/').substringAfterLast('/').equals("Camera", ignoreCase = true) }
    } else null
    val screenshots = if (page == "Screenshots" || page == "Albums") prepareMedia(publicCatalog) {
        publicItems.filter { it.screenshot }
    } else null
    val builtInAlbum = when (page) {
        "Camera" -> camera
        "Screenshots" -> screenshots
        else -> null
    }
    val albums = state.albums
    val albumNames = if (page == "Search") prepareMedia(albums) {
        buildMap<String, String> {
            albums.forEach { album ->
                album.keys.forEach { key -> put(key, get(key).orEmpty() + " " + album.name) }
            }
        }
    } else emptyMap()
    val folderFilter = folder
    val favoritesOnly = onlyFavorites
    val favorites = state.favorites
    val base=builtInAlbum ?: when(page) {
        "Camera", "Screenshots" -> null
        "Trash" -> state.trash
        "Vault" -> if(vaultUnlocked) vaultItems else emptyList()
        else -> if (folderFilter == null && activeAlbum == null && !favoritesOnly) publicCatalog else
            prepareMedia(publicCatalog, folderFilter, activeAlbum, favoritesOnly, favorites) {
                publicCatalog?.filter {
                    (folderFilter == null || "${it.volume}:${it.folder}" == folderFilter) &&
                        (activeAlbum == null || it.key in activeAlbum.keys) &&
                        (!favoritesOnly || it.key in favorites)
                }
            }
    }
    val searchQuery = query.takeIf { page == "Search" }.orEmpty()
    val mediaKind = kind
    val sortOrder = order
    val tags = state.tags
    val fromDate = startDate
    val toDate = endDate
    val folderQuery = searchFolder.takeIf { page == "Search" }
    val minBytes = searchMinimum.toLongOrNull()?.times(MB)?.takeIf { page == "Search" }
    val maxBytes = searchMaximum.toLongOrNull()?.times(MB)?.takeIf { page == "Search" }
    val cleanup = cleanupCategory.takeIf { page == "Search" }
    val hasSearchFilters = cleanup != null || kind != Kind.ALL || startDate.isNotBlank() || endDate.isNotBlank() ||
        searchFolder.isNotBlank() || searchMinimum.isNotBlank() || searchMaximum.isNotBlank()
    val searchIndex = if (page == "Search" && base != null && albumNames != null) {
        prepareMedia(base, tags, albumNames) {
            val coroutine = currentCoroutineContext()
            LibrarySearchIndex(base, tags, albumNames) { coroutine.ensureActive() }
        }
    } else null
    val filtered = if (isBuiltInAlbum) builtInAlbum else
        prepareMedia(base, searchQuery, mediaKind, sortOrder, tags, albumNames, fromDate, toDate, folderQuery, minBytes, maxBytes, cleanup, searchIndex) {
            if (base == null || albumNames == null) null
            else {
                val now = System.currentTimeMillis()
                val matching = searchIndex?.matchingKeys(searchQuery)
                val candidates = if (cleanup == null && matching == null) base else base.filter {
                    (matching == null || it.key in matching) && (cleanup == null || cleanup.matches(it, now))
                }
                LibraryFilter.apply(candidates, if (matching == null) searchQuery else "", mediaKind, sortOrder,
                    tags, albumNames, fromDate, toDate, folderQuery, minBytes, maxBytes)
            }
        }
    val visible = filtered.orEmpty()
    fun gridPresented() {
        if (page == "Photos") {
            vm.firstGridPresented()
            activity.photosStartup.finish()
        }
        if (page == "Search") searchTrace.finish()
        if (tracedTrash.isNotEmpty() && state.items.none { it.key in tracedTrash } &&
            visible.none { it.key in tracedTrash }) {
            trashTrace.finish()
            tracedTrash = emptySet()
        }
    }
    if (filtered != null && visible.isEmpty()) LaunchedEffect(page, filtered, state.libraryReady) {
        if (state.libraryReady) {
            withFrameNanos { }
            gridPresented()
        }
    }
    val chosen = remember(base, selected) {
        if (selected.isEmpty()) emptyList() else base.orEmpty().filter { it.key in selected }
    }
    val selectedBytes = remember(chosen) { chosen.sumOf { it.size.coerceAtLeast(0) } }
    LaunchedEffect(selected.isEmpty()) { if (selected.isEmpty()) selectionBeforeRange = null }
    val periods = if (showTimeline) prepareMedia(visible) {
        val zone = java.time.ZoneId.systemDefault()
        val counts = sortedMapOf<Int, java.util.SortedMap<Int, Int>>(reverseOrder())
        for (media in visible) {
            val date = java.time.Instant.ofEpochMilli(media.date).atZone(zone)
            val months = counts.getOrPut(date.year) { sortedMapOf(reverseOrder()) }
            months[date.monthValue] = (months[date.monthValue] ?: 0) + 1
        }
        counts
    } else null
    fun openCleanup(category: CleanupCategory) {
        query = ""
        kind = Kind.ALL
        startDate = ""; endDate = ""
        searchFolder = ""; searchMinimum = ""; searchMaximum = ""
        order = if (category == CleanupCategory.LARGE_VIDEOS) Order.SIZE else Order.NEWEST
        cleanupCategory = category
    }
    fun findDuplicates() {
        runOperation("Finding exact duplicates") {
            val current = vm.state.first { it.libraryReady }
            val candidates = withContext(Dispatchers.Default) {
                current.items.filter { "${it.volume}:${it.folder}" !in current.hidden }
            }
            duplicateResult = vm.duplicateFinder.scan(candidates) { checked, total ->
                if (checked == total || checked % 10 == 0) scope.launch { progress = "$checked of $total files checked" }
            }
        }
    }
    val duplicatePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { findDuplicates() }
    fun startDuplicateFinder() {
        if (activity.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            findDuplicates()
        } else showDuplicatePermission = true
    }
    LaunchedEffect(query,page) {
        if(page=="Search" && query.trim().length>1) {
            delay(1200)
            recentSearches=(listOf(query.trim())+recentSearches).distinct().take(6)
            app.preferences.edit().putString("recent_searches",org.json.JSONArray(recentSearches).toString()).apply()
        }
    }
    fun action(name: String, items: List<Media>) {
        if(items.isEmpty()) return
        when(name) {
            "favorite" -> vm.mutate { favorite(items.map { it.key }, !items.all { it.key in state.favorites }) }
            "share" -> share(items)
            "trash","delete","restore" -> requestMediaChange(name, items)
            "info" -> details=items.first()
            "edit" -> { editor=items.first(); viewer=null }
            "tag" -> tagItem=items.first()
            "album" -> { selected=items.map { it.key }.toSet(); showAlbumPicker=true }
            "copy","move" -> { copySources=items; moveAfterCopy=name=="move"; pendingAction=name to items }
            "vault" -> pendingAction="vault" to items
            "vaultRecover" -> pendingAction = "vaultRecover" to items
            "export" -> {
                if (vaultExportId != null) return
                val media = items.singleOrNull() ?: return
                vaultExportId = media.key
                try {
                    vaultDestination.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = media.mime.takeIf { '/' in it } ?: "application/octet-stream"
                        putExtra(Intent.EXTRA_TITLE, media.name)
                    })
                } catch (_: android.content.ActivityNotFoundException) {
                    vaultExportId = null
                    vm.notice("Android’s file picker is unavailable. Use Recover to Gallery instead.")
                }
            }
            "hide" -> pendingAction="hide" to items
        }
    }

    LaunchedEffect(state.notice) { state.notice?.let { snack.showSnackbar(it); vm.notice(null) } }
    LaunchedEffect(state.items,state.loading) {
        if(!state.loading) {
            val current=viewer
            if(current!=null && !current.vault && !current.key.startsWith("content:") && state.items.none { it.key==current.key }) { viewer=null; editor=null; details=null; selected=emptySet() }
        }
    }
    LaunchedEffect(backgroundEpoch) {
        if (backgroundEpoch > 0) {
            permissionEpoch++
            vm.checkPermissions()
        }
        if(backgroundEpoch>0 && backgroundEpoch>vaultUnlockEpoch) { vaultUnlocked=false; vaultItems=emptyList(); if(page=="Vault") { viewer=null; editor=null; details=null; selected=emptySet() } }
    }
    LaunchedEffect(page) { if (page == "More" || page == "Trash") vm.loadTrash() }
    LaunchedEffect(vaultUnlocked, vaultAuthSession) {
        if(vaultUnlocked) { delay(60_000); app.vault.lock(); vaultUnlocked=false; vaultItems=emptyList(); viewer=null; details=null; selected=emptySet() }
    }
    LaunchedEffect(page,activity.appUnlocked) { activity.protectScreen(page=="Vault" || app.preferences.getBoolean("app_lock",false)) }
    LaunchedEffect(activity.externalUri,activity.appUnlocked) {
        val uri=activity.externalUri
        if(uri!=null && activity.appUnlocked) {
            try { viewer=MediaRepository(activity).external(uri) } catch(e: Exception) { vm.notice(e.message ?: "Unable to open shared file") }
            activity.consumedExternal()
        }
    }
    val albumContextTarget = albumContext.takeIf { page == "Albums" && folder == null && albumId == null && !onlyFavorites }
    val inAlbum = isBuiltInAlbum || folder != null || albumId != null || onlyFavorites
    fun returnFromPage() {
        if (showVault) leaveVault() else navigate(if (inAlbum) "Albums" else "Photos")
    }
    BackHandler(viewer==null && editor==null && (albumContextTarget != null || selected.isNotEmpty() || inAlbum || page !in listOf("Photos","Albums","Search","More"))) {
        if (albumContextTarget != null) clearAlbumContext()
        else if(selected.isNotEmpty()) selected=emptySet() else returnFromPage()
    }
    if(!activity.appUnlocked) {
        Surface(Modifier.fillMaxSize()) { Box { EmptyState(Icons.Rounded.Lock,"Your memories, protected","Authenticate with your device screen lock to open Lumina.","Unlock Lumina") {
            activity.authenticate("Open your gallery",{ activity.appUnlocked=true },{ vm.notice(it) })
        }; SnackbarHost(snack,Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) } }
        return
    }
    val hasAccess=remember(permissionEpoch) { mediaPermissions.any { activity.checkSelfPermission(it)==PackageManager.PERMISSION_GRANTED } }
    val fullAccess=remember(permissionEpoch) { mediaPermissions.take(2).all { activity.checkSelfPermission(it)==PackageManager.PERMISSION_GRANTED } }
    val title=when { folder!=null -> folder!!.substringAfter(':').trimEnd('/').substringAfterLast('/'); activeAlbum!=null -> activeAlbum.name; onlyFavorites -> "Favorites"; else -> page }
    val tabProgress = remember(destination, tabTravel) { Animatable(if (tabTravel == 0) 1f else 0f) }
    LaunchedEffect(tabProgress) {
        if (tabProgress.value < 1f) tabProgress.animateTo(1f, tween(190, easing = FastOutSlowInEasing))
    }
    val tabMoving by remember(tabProgress) { derivedStateOf { tabProgress.value < 1f } }
    val layoutSign = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val tabMotion = if (tabMoving && page == destination) Modifier.graphicsLayer {
        val remaining = 1f - tabProgress.value
        alpha = 1f - 0.22f * remaining
        translationX = 12.dp.toPx() * tabTravel * layoutSign * remaining
    } else Modifier

    Scaffold(
        modifier = Modifier.luminaCornerTint(),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        snackbarHost={ SnackbarHost(snack) },bottomBar={
        if (selected.isNotEmpty()) SelectionBar(
            count = selected.size,
            size = if (chosen.any { it.size <= 0 } || chosen.size < selected.size) "${sizeLabel(selectedBytes)} known size" else sizeLabel(selectedBytes),
            page = page, enabled = chosen.isNotEmpty(),
            onUndo = selectionBeforeRange?.let { previous -> {
                selected = previous
                selectionBeforeRange = null
                selectionVersion++
            } },
            onAction = { action(it, chosen) }
        ) else if(page in listOf("Photos","Albums","Search","More") && folder==null && albumId==null && !onlyFavorites) NavigationBar(containerColor=MaterialTheme.colorScheme.surface) {
            primaryTabs.forEach { (name,icon) ->
                if (name == "Photos") {
                    PhotosNavigationItem(selected = page == name, onClick = { selectTab(name) }, onLongClick = ::unlockVault)
                } else {
                    NavigationBarItem(selected=page==name,onClick={ selectTab(name) },icon={ Icon(icon,name) },label={ Text(name) })
                }
            }
        }
    },topBar={
        if (albumContextTarget != null) {
            val virtualAlbum = (albumContextTarget as? AlbumTarget.Virtual)?.let { target -> state.albums.firstOrNull { it.id == target.id } }
            val contextTitle = when (albumContextTarget) {
                is AlbumTarget.Virtual -> virtualAlbum?.name ?: "Album"
                is AlbumTarget.Folder -> albumContextTarget.title
                is AlbumTarget.BuiltIn -> albumContextTarget.title
            }
            val hideFolder = (albumContextTarget as? AlbumTarget.Folder)?.let { target ->
                publicItems.firstOrNull { "${it.volume}:${it.folder}" == target.key }
            }
            val contextActions = buildList<Pair<String, () -> Unit>> {
                add("Open album" to { openAlbum(albumContextTarget) })
                if (virtualAlbum != null) addAll(virtualAlbumActions(virtualAlbum))
                else add("Refresh library" to { vm.refresh() })
                if (albumContextTarget is AlbumTarget.Folder) {
                    add("Rename album" to { renameDeviceAlbum = albumContextTarget })
                    add("Delete album" to { deleteDeviceAlbum = albumContextTarget })
                    if (hideFolder != null) add("Hide this folder" to { pendingAction = "hide" to listOf(hideFolder) })
                }
            }
            TopAppBar(
                title = { Text(contextTitle, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                navigationIcon = { ActionIcon(Icons.Rounded.Close, "Clear album selection", onClick = ::clearAlbumContext) },
                actions = { AlbumOptionsMenu(showAlbumContextMenu, { showAlbumContextMenu = it }, contextActions) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        } else TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            title={ Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            if(selected.isEmpty() && page=="Photos" && folder==null && !onlyFavorites) BrandMark(Modifier.size(34.dp))
            Text(if(title=="Photos") "Lumina" else title,
                fontWeight = FontWeight.Bold, maxLines = 1)
        } },navigationIcon={
            if(selected.isNotEmpty()) ActionIcon(Icons.Rounded.Close,"Clear selection") { selected=emptySet() }
            else if(inAlbum || page in listOf("Trash","Vault")) ActionIcon(Icons.Rounded.ArrowBack,"Back",onClick=::returnFromPage)
        },actions={
            if(selected.isNotEmpty()) {
                ActionIcon(Icons.Rounded.SelectAll,"Select all") { selected=visible.map { it.key }.toSet(); selectionBeforeRange=null; selectionVersion++ }
                SelectionMenu(page,activeAlbum!=null,chosen.size) { name -> if(name=="removeAlbum" && activeAlbum!=null) { vm.mutate { membership(activeAlbum.id,selected,false) }; selected=emptySet() } else action(name,chosen) }
            } else {
                if(page=="Albums" && folder==null && albumId==null) ActionIcon(Icons.Rounded.Add,"Create album") { createAlbum=true }
                if(activeAlbum!=null) {
                    var menu by remember { mutableStateOf(false) }
                    AlbumOptionsMenu(menu, { menu = it }, virtualAlbumActions(activeAlbum))
                }
                if(page in listOf("Photos","Search","Trash") || folder!=null || albumId!=null || onlyFavorites) {
                    if(page=="Photos") {
                        ActionIcon(Icons.Rounded.FolderOpen,"Open a media file") { openFile.launch(arrayOf("image/*","video/*","image/svg+xml","image/x-adobe-dng")) }
                        ActionIcon(Icons.Rounded.DateRange, "Months and years") { showTimeline = true }
                        Box {
                            ActionIcon(Icons.Rounded.GridView, "Grid density") { showGridDensity = true }
                            DropdownMenu(showGridDensity, { showGridDensity = false }) {
                                listOf("Compact" to 5, "Comfortable" to 3, "Large" to 2).forEach { (label, count) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        leadingIcon = { RadioButton(selected = columns == count, onClick = null) },
                                        onClick = { setGridColumns(count); showGridDensity = false }
                                    )
                                }
                            }
                        }
                    }
                    ActionIcon(Icons.Rounded.Sort,"Sort and filter") { showFilter=true }
                    ActionIcon(Icons.Rounded.Refresh,"Refresh library") { vm.refresh() }
                }
                if(isBuiltInAlbum) ActionIcon(Icons.Rounded.Refresh,"Refresh library") { vm.refresh() }
                if(page=="Vault" && vaultUnlocked) ActionIcon(Icons.Rounded.Lock,"Lock vault") { app.vault.lock(); vaultUnlocked=false; vaultItems=emptyList(); viewer=null }
            }
        })
    }) { padding ->
        pageState.SaveableStateProvider(page) { Box(Modifier.fillMaxSize().padding(padding).then(tabMotion)) {
            when {
                page=="More" -> SettingsScreen(state,hasAccess,fullAccess,onRequestAccess=requestAccess,
                    canManageMedia=canManageMedia, onMediaManagement=openManagementSettings,
                    onTrash={ navigate("Trash") },onHidden={ path -> vm.mutate { hide(path,false) } },
                    columns=columns,onColumns=::setGridColumns,
                    onNotice=vm::notice,onAppLock={ enabled ->
                        if(enabled) activity.authenticate("Enable app lock",{ app.preferences.edit().putBoolean("app_lock",true).apply(); vm.notice("App lock enabled") },vm::notice)
                        else activity.authenticate("Disable app lock",{ app.preferences.edit().putBoolean("app_lock",false).apply(); vm.notice("App lock disabled") },vm::notice)
                    })
                page=="Vault" && !vaultUnlocked -> EmptyState(Icons.Rounded.Lock,"Private vault",vaultError ?: "Encrypted on this device. Unlock with your fingerprint or device screen lock.","Unlock vault",::unlockVault)
                !hasAccess && page!="Vault" -> OnboardingScreen(requestAccess)
                page=="Albums" && folder==null && albumId==null && !onlyFavorites -> {
                    if (publicCatalog != null) AlbumsScreen(publicItems,camera.orEmpty(),screenshots.orEmpty(),state.albums,state.favorites,
                        onOpen = ::openAlbum,
                        onOptions = { albumContext = it; showAlbumContextMenu = true },
                        onCreate = { createAlbum = true },
                        gridState = albumGridState)
                }
                else -> Column(Modifier.fillMaxSize()) {
                    // A media refresh can temporarily remove the grid while the new list is prepared.
                    val (gridState, timelineCache) = key(folder, albumId, onlyFavorites, searchQuery, mediaKind, sortOrder,
                        fromDate, toDate, folderQuery, minBytes, maxBytes, cleanup) {
                        rememberMediaGridState() to remember { MediaTimelineCache() }
                    }
                    if(page=="Search") {
                        OutlinedTextField(query,{ searchTrace.start(); query=it },Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=8.dp),singleLine=true,shape=androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                            placeholder={ Text("Names, tags, albums, dates…") },leadingIcon={ Icon(Icons.Rounded.Search,null) },trailingIcon={ if(query.isNotEmpty()) ActionIcon(Icons.Rounded.Close,"Clear search") { query="" } })
                        if (query.isBlank() && cleanup == null) {
                            val storage by vm.storage.collectAsStateWithLifecycle()
                            SearchStorageCard(storage, Modifier.padding(horizontal = 18.dp),
                                onCleanup = ::openCleanup, onFindDuplicates = ::startDuplicateFinder) {
                                try {
                                    storageSettings.launch(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
                                    true
                                } catch (_: android.content.ActivityNotFoundException) {
                                    false
                                } catch (_: SecurityException) {
                                    false
                                }
                            }
                        }
                        if (hasSearchFilters) {
                            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (cleanup != null) InputChip(
                                    selected = true, onClick = { cleanupCategory = null },
                                    label = { Text(cleanup.label) },
                                    trailingIcon = { Icon(Icons.Rounded.Close, "Clear cleanup filter") }
                                )
                                if (kind != Kind.ALL) SearchFilterChip(kind.label) { kind = Kind.ALL }
                                if (startDate.isNotBlank()) SearchFilterChip("From $startDate") { startDate = "" }
                                if (endDate.isNotBlank()) SearchFilterChip("Until $endDate") { endDate = "" }
                                if (searchFolder.isNotBlank()) SearchFilterChip("Folder: $searchFolder") { searchFolder = "" }
                                if (searchMinimum.isNotBlank()) SearchFilterChip("Min $searchMinimum MB") { searchMinimum = "" }
                                if (searchMaximum.isNotBlank()) SearchFilterChip("Max $searchMaximum MB") { searchMaximum = "" }
                            }
                        }
                        Text("Try Camera, screenshots, 2026-12, or a tag",Modifier.padding(horizontal=22.dp,vertical=6.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        if(query.isBlank()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=18.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            (recentSearches+listOf("Camera","Screenshots","Download")).distinct().take(8).forEach { suggestion -> SuggestionChip(onClick={ query=suggestion },label={ Text(suggestion) }) }
                            if(recentSearches.isNotEmpty()) TextButton(onClick={ recentSearches=emptyList(); app.preferences.edit().remove("recent_searches").apply() }) { Text("Clear recent") }
                        }
                    } else if(page=="Photos" && folder==null && !onlyFavorites && albumId==null) {
                        Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=10.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.Bottom) {
                            Column { Text("Your moments.",style=MaterialTheme.typography.headlineLarge,fontWeight=FontWeight.SemiBold); Text("${publicItems.size} memories, always yours",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant) }
                            Text("ON DEVICE",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(bottom=4.dp))
                        }
                    }
                    if(!fullAccess && page!="Vault" && hasAccess) Surface(color=MaterialTheme.colorScheme.secondaryContainer,modifier=Modifier.fillMaxWidth().padding(12.dp),shape=androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) {
                        Row(Modifier.padding(start=14.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically) { Text("Limited media access",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall); TextButton(onClick=requestAccess) { Text("Manage") } }
                    }
                    if(page=="Trash") Text("Android controls retention. Expiry dates appear in item details.",Modifier.padding(18.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    if(page=="Vault" && vaultUnlocked) Text("Encrypted · auto-locks after 60 seconds or when backgrounded",Modifier.padding(18.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
                    if(state.loading && page!="Vault") LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(state.error!=null && page!="Vault") Text(state.error!!,Modifier.padding(18.dp),color=MaterialTheme.colorScheme.error)
                    if(page in listOf("Photos","Search")) Row(Modifier.padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Kind.entries.take(3).forEach { type -> FilterChip(selected=kind==type,onClick={ kind=type },label={ Text(type.label) }) }
                    }
                    if(visible.isEmpty()) EmptyState(if(page=="Trash") Icons.Rounded.DeleteOutline else Icons.Rounded.PhotoLibrary,
                        if(state.loading || filtered == null) "Finding your memories" else if(page=="Trash") "Trash is empty" else if(page=="Vault") "A space just for you" else if(page=="Screenshots") "No screenshots available" else if(page=="Camera") "No camera photos or videos available" else "No memories here yet",
                        if(page=="Vault") vaultError ?: "Select media in Photos, then choose Add to vault." else if(query.isNotBlank()) "Try another name, tag, album, or date." else "Photos and videos will appear here when available.")
                    else PullToRefreshBox(isRefreshing=state.loading && page!="Vault",onRefresh={ if(page=="Vault") refreshVault() else vm.refresh() },modifier=Modifier.fillMaxSize()) { MediaGrid(visible,selected,state.favorites,isBuiltInAlbum || order in listOf(Order.NEWEST,Order.OLDEST),columns,
                        gridState = gridState,
                        timelineCache = timelineCache,
                        onPresented = ::gridPresented,
                        selectionVersion = selectionVersion,
                        jumpTo = timelineJump.takeIf { page == "Photos" }, onJumpHandled = { timelineJump = null },
                        onZoomOut = if (page == "Photos" && selected.isEmpty()) {{ showTimeline = true }} else null,
                        onExtendSelection={ keys ->
                            if (selected.isNotEmpty() && keys.any { it !in selected }) {
                                if (selectionBeforeRange == null) selectionBeforeRange = selected
                                selected += keys
                            }
                        },
                        onClick={ media ->
                            selectionBeforeRange = null
                            if(selected.isNotEmpty()) selected=if(media.key in selected) selected-media.key else selected+media.key else if(page=="Trash") details=media else viewer=media
                        },
                        onSelect={ media ->
                            selectionBeforeRange = null
                            selected=if(media.key in selected) selected-media.key else selected+media.key
                        }) }
                }
            }
        } }
    }
    viewer?.let { media ->
        val items=if(visible.any { it.key==media.key }) visible else listOf(media)
        ViewerScreen(items,media,state.favorites,onClose={ viewer=null },onAction={ name,item -> action(name,listOf(item)) })
    }
    editor?.let { media -> EditorScreen(media,onClose={ editor=null },onSave={ edit,start,end ->
        editor=null; runOperation(if(media.video) "Trimming video" else "Saving edited copy") {
            val saved = if(media.video) MediaOperations.trim(activity,media,start,end) { percent -> progress="$percent%" } else MediaOperations.savePhoto(activity,media,edit)
            vm.refreshItems(listOf(saved))
            vm.notice("New copy saved to ${if(media.video) "Movies" else "Pictures"}/Lumina. Original preserved.")
        }
    }) }
    details?.let { media -> DetailsDialog(media,state.tags[media.key].orEmpty(),onDismiss={ details=null },onTag={ details=null; tagItem=media },onRestore=if(page=="Trash") {{ details=null; requestMediaChange("restore", listOf(media)) }} else null) }
    if(showFilter) FilterDialog(order,kind,startDate,endDate,onDismiss={ showFilter=false },
        search=page=="Search", folderFilter=searchFolder, minSize=searchMinimum, maxSize=searchMaximum
    ) { newOrder,newKind,start,end,searchPath,min,max ->
        order=newOrder; kind=newKind; startDate=start; endDate=end; showFilter=false
        if (page == "Search") { searchFolder=searchPath; searchMinimum=min; searchMaximum=max }
    }
    if (showTimeline) PhotoTimelineOverview(periods, onDismiss = { showTimeline = false }) { period ->
        if (order !in listOf(Order.NEWEST, Order.OLDEST)) order = Order.NEWEST
        timelineJump = period
        showTimeline = false
    }
    if (showDuplicatePermission) AlertDialog(
        onDismissRequest = { showDuplicatePermission = false },
        title = { Text("Compare original files") },
        text = { Text("Android may hide embedded location metadata unless you allow photo location access. Lumina needs the original bytes to find exact copies. The comparison stays on your phone.") },
        dismissButton = { TextButton(onClick = { showDuplicatePermission = false; findDuplicates() }) { Text("Scan available originals") } },
        confirmButton = { TextButton(onClick = {
            showDuplicatePermission = false
            duplicatePermission.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
        }) { Text("Allow access") } }
    )
    duplicateResult?.let { result ->
        DuplicateReview(result, onDismiss = { duplicateResult = null }) { plan ->
            duplicateResult = null
            runOperation("Rechecking selected duplicates") {
                val verified = vm.duplicateFinder.verifiedCopies(plan)
                if (verified.isEmpty()) vm.notice("The selected copies changed or could not be read.")
                else pendingAction = "duplicateTrash" to verified
            }
        }
    }
    if(createAlbum) TextInputDialog("New virtual album","Album name","",onDismiss={ createAlbum=false }) { name -> val keys=selected; vm.mutate { val id=createAlbum(name); if(keys.isNotEmpty()) membership(id,keys,true) }; selected=emptySet(); createAlbum=false }
    renameAlbum?.let { album -> TextInputDialog("Rename album","Album name",album.name,onDismiss={ renameAlbum=null }) { name -> vm.mutate { renameAlbum(album.id,name) }; renameAlbum=null } }
    renameDeviceAlbum?.let { album ->
        var name by rememberSaveable(album.key) { mutableStateOf(album.title) }
        val requestedName = name.trim()
        AlertDialog(
            onDismissRequest = { renameDeviceAlbum = null },
            title = { Text("Rename album") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("This renames the device folder. Select the original folder in Android’s picker to continue.")
                OutlinedTextField(name, { name = it }, label = { Text("Album name") }, singleLine = true)
            } },
            dismissButton = { TextButton(onClick = { renameDeviceAlbum = null }) { Text("Cancel") } },
            confirmButton = { TextButton(
                enabled = requestedName != album.title && MediaOperations.validAlbumFolderName(requestedName),
                onClick = {
                    folderRenameKey = album.key
                    folderRenameName = requestedName
                    try {
                        renameFolderLauncher.launch(MediaOperations.albumFolderDocument(album.key))
                        renameDeviceAlbum = null
                    } catch (_: android.content.ActivityNotFoundException) {
                        folderRenameKey = null
                        folderRenameName = null
                        renameDeviceAlbum = null
                        vm.notice("Android’s folder picker is unavailable.")
                    }
                },
            ) { Text("Choose folder") } },
        )
    }
    deleteDeviceAlbum?.let { album ->
        val items = remember(publicItems, album.key) { publicItems.filter { "${it.volume}:${it.folder}" == album.key } }
        AlertDialog(
            onDismissRequest = { deleteDeviceAlbum = null },
            title = { Text("Delete album") },
            text = { Text("Move ${items.size} photos and videos Lumina can access in ${album.title} to Trash? Other files in the device folder will remain.") },
            dismissButton = { TextButton(onClick = { deleteDeviceAlbum = null }) { Text("Cancel") } },
            confirmButton = { TextButton(enabled = items.isNotEmpty(), onClick = {
                deleteDeviceAlbum = null
                clearAlbumContext()
                systemRequest("trash", items)
            }) { Text("Move to Trash") } },
        )
    }
    state.albums.firstOrNull { it.id == coverAlbumId }?.let { album ->
        val members = remember(publicItems, album.keys) { publicItems.filter { it.key in album.keys } }
        AlbumCoverPicker(album, members, onDismiss = { coverAlbumId = null }) { key ->
            vm.mutate { setAlbumCover(album.id, key) }
            coverAlbumId = null
        }
    }
    state.albums.firstOrNull { it.id == deleteAlbumId }?.let { album ->
        AlertDialog(
            onDismissRequest = { deleteAlbumId = null },
            title = { Text("Delete virtual album") },
            text = { Text("Delete ${album.name}? Its photos and videos remain on your device.") },
            dismissButton = { TextButton(onClick = { deleteAlbumId = null }) { Text("Cancel") } },
            confirmButton = { TextButton(onClick = {
                deleteAlbumId = null
                vm.mutate { deleteAlbum(album.id) }
                if (albumId == album.id) navigate("Albums") else clearAlbumContext()
            }) { Text("Delete album") } },
        )
    }
    tagItem?.let { media -> TextInputDialog("Tags for ${media.name}","Comma-separated tags",state.tags[media.key].orEmpty(),allowEmpty=true,onDismiss={ tagItem=null }) { labels -> vm.mutate { tag(media.key,labels) }; tagItem=null } }
    if(showAlbumPicker) AlertDialog(onDismissRequest={ showAlbumPicker=false },title={ Text("Add to album") },text={ Column(Modifier.verticalScroll(rememberScrollState())) {
        Text("Virtual albums leave files in their original folders.",style=MaterialTheme.typography.bodySmall)
        state.albums.forEach { album -> TextButton(onClick={ vm.mutate { membership(album.id,selected,true) }; showAlbumPicker=false; selected=emptySet() }) { Text(album.name) } }
        TextButton(onClick={ showAlbumPicker=false; createAlbum=true }) { Text("Create an album") }
    } },confirmButton={ TextButton(onClick={ showAlbumPicker=false }) { Text("Done") } })
    pendingAction?.let { (name,items) ->
        val message=when(name) {
            "trash" -> "Move ${items.size} items to Android's recoverable trash?"
            "delete" -> "Permanently delete ${items.size} files? This cannot be undone."
            "restore" -> "Restore ${items.size} items from Android's trash?"
            "moveDelete" -> "Verified destination copies are saved. Permanently remove ${items.size} source files to finish the move? Cancel keeps both copies."
            "vaultRecover" -> "Copy ${items.size} files to ${RECOVERED_MEDIA_PATH.trimEnd('/')}? Other apps with media access can see the recovered files. The vault copies stay encrypted."
            "vaultRemove" -> "Encrypted copies were verified. Move ${items.size} public originals to Android's trash? They remain recoverable there until Android's expiry."
            "duplicateTrash" -> "Move ${items.size} verified duplicate files to Android’s Trash? The copies you chose to keep will stay in your library."
            "vault" -> "Import ${items.size} encrypted copies? Uninstalling Lumina, resetting your device lock, or losing its Keystore key can make unexported vault files irrecoverable. There is no cloud backup. Originals stay until you approve removal separately."
            "copy","move" -> "Choose a destination folder. Copies are verified with SHA-256. Duplicate names are renamed automatically unless Skip is selected. ${if(name=="move") "You’ll confirm removal of the originals after copying." else ""}"
            "hide" -> "Hide this folder from Lumina? This is a display preference and does not encrypt files. Other apps can still see them."
            else -> "Continue?"
        }
        AlertDialog(onDismissRequest={ pendingAction=null },icon={ Icon(if(name=="vault") Icons.Rounded.Lock else Icons.Rounded.Info,null) },title={ Text(when(name) { "vault" -> "Protect your memories"; "copy" -> "Copy to folder"; "move" -> "Move to folder"; "delete","moveDelete" -> "Confirm permanent removal"; else -> "Confirm action" }) },text={ Column {
            Text(message)
            if(name in listOf("copy","move")) Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(skipDuplicates,{ skipDuplicates=it }); Text("Skip duplicate names") }
        } },dismissButton={ TextButton(onClick={ pendingAction=null }) { Text("Cancel") } },confirmButton={ TextButton(onClick={
            pendingAction=null
            when(name) {
                "trash","delete","restore" -> if(items.firstOrNull()?.vault==true) {
                    activity.authenticate("Permanently remove private files",{ app.vault.unlock(); runOperation("Deleting private files") { items.forEach { app.vault.delete(it.key) }; refreshVault() } },vm::notice)
                } else systemRequest(name,items)
                "moveDelete" -> systemRequest("delete",items)
                "vaultRecover" -> activity.authenticate("Recover private files to your gallery", {
                    markVaultAuthenticated()
                    viewer = null
                    runOperation("Recovering to gallery") {
                        var recovered = 0
                        var failure: String? = null
                        for ((index, item) in items.withIndex()) {
                            if (!app.vault.unlocked) {
                                failure = "Vault locked. Authenticate and retry the remaining items."
                                break
                            }
                            progress = "File ${index + 1} of ${items.size}"
                            try {
                                val saved = app.vault.recoverToGallery(item.key)
                                vm.refreshItems(listOf(saved))
                                recovered++
                                vaultSelection.value -= item.key
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                if (failure == null) failure = e.message ?: "A file could not be recovered."
                            }
                        }
                        if (failure == null) vm.notice("$recovered recovered. Look in Albums → $RECOVERED_MEDIA_FOLDER.")
                        else vm.notice("$recovered of ${items.size} recovered. $failure")
                    }
                }, vm::notice)
                "vaultRemove" -> systemRequest("trash",items) { moved ->
                    if (moved.isNotEmpty()) scope.launch {
                        val result = snack.showSnackbar(
                            "${moved.size} public originals moved to Trash",
                            actionLabel = "Undo", withDismissAction = true, duration = SnackbarDuration.Long
                        )
                        if (result == SnackbarResult.ActionPerformed) systemRequest("restore", moved)
                    }
                }
                "duplicateTrash" -> systemRequest("trash",items)
                "copy","move" -> treeLauncher.launch(null)
                "hide" -> { items.firstOrNull()?.let { vm.mutate { hide("${it.volume}:${it.folder}",true) } }; viewer=null; clearAlbumContext() }
                "vault" -> activity.authenticate("Import encrypted copies into your vault",{
                    app.vault.unlock()
                    runOperation("Encrypting and verifying") {
                        val imported=mutableListOf<Media>()
                        try { items.forEachIndexed { index,media ->
                            app.vault.import(media) { bytes -> scope.launch { progress="${index+1}/${items.size} · ${sizeLabel(bytes)}" } }; imported+=media
                        } } finally { confirmedVaultImport=imported.toList() }
                        viewer=null; selected=emptySet()
                    }
                },vm::notice)
            }
        }) { Text(when (name) { "delete" -> "Delete permanently"; "vaultRecover" -> "Recover"; else -> "Continue" }) } })
    }
    LaunchedEffect(busy,confirmedVaultImport) { if(busy==null && confirmedVaultImport.isNotEmpty()) { pendingAction="vaultRemove" to confirmedVaultImport; confirmedVaultImport=emptyList() } }
    busy?.let { operationTitle ->
        AlertDialog(onDismissRequest={},title={ Text(operationTitle) },text={ Column { LinearProgressIndicator(Modifier.fillMaxWidth()); Spacer(Modifier.height(16.dp)); Text(progress.ifEmpty { "Working locally. Keep Lumina open." }) } },confirmButton={ TextButton(onClick={ operation?.cancel() }) { Text("Cancel") } })
    }
}

@Composable private fun SelectionMenu(page: String, inAlbum: Boolean, selectedCount: Int, onAction: (String)->Unit) {
    var open by remember { mutableStateOf(false) }
    ActionIcon(Icons.Rounded.MoreVert,"Selected media actions") { open=true }
    DropdownMenu(open,{ open=false }) {
        val entries=when(page) {
            "Trash" -> listOf("restore" to "Restore","delete" to "Delete permanently")
            "Vault" -> buildList {
                add("vaultRecover" to "Recover to Gallery")
                if (selectedCount == 1) add("export" to "Export private file")
                add("delete" to "Delete permanently")
            }
            else -> listOf("favorite" to "Toggle favorites","share" to "Share","album" to "Add to album","tag" to "Edit tags", "copy" to "Copy to folder","move" to "Move to folder","vault" to "Add to vault","trash" to "Move to trash") + if(inAlbum) listOf("removeAlbum" to "Remove from album") else emptyList()
        }
        entries.forEach { (key,label) -> DropdownMenuItem(text={ Text(label) },onClick={ open=false; onAction(key) }) }
    }
}
