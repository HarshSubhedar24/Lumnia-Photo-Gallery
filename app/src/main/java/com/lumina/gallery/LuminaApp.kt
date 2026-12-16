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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.Coil
import kotlinx.coroutines.*

private val mediaPermissions=arrayOf(Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VIDEO,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun LuminaApp(activity: MainActivity, vm: LibraryViewModel = viewModel()) {
    val app=activity.application as LuminaApplication
    val state by vm.state.collectAsStateWithLifecycle()
    val scope=rememberCoroutineScope()
    val snack=remember { SnackbarHostState() }
    var page by rememberSaveable { mutableStateOf("Photos") }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var albumId by rememberSaveable { mutableStateOf<Long?>(null) }
    var onlyFavorites by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf(Order.NEWEST) }
    var kind by rememberSaveable { mutableStateOf(Kind.ALL) }
    var startDate by rememberSaveable { mutableStateOf("") }
    var endDate by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var viewer by remember { mutableStateOf<Media?>(null) }
    var editor by remember { mutableStateOf<Media?>(null) }
    var details by remember { mutableStateOf<Media?>(null) }
    var showFilter by remember { mutableStateOf(false) }
    var showAlbumPicker by remember { mutableStateOf(false) }
    var createAlbum by remember { mutableStateOf(false) }
    var renameAlbum by remember { mutableStateOf<Album?>(null) }
    var tagItem by remember { mutableStateOf<Media?>(null) }
    var pendingAction by remember { mutableStateOf<Pair<String,List<Media>>?>(null) }
    var confirmedVaultImport by remember { mutableStateOf<List<Media>>(emptyList()) }
    var vaultItems by remember { mutableStateOf<List<Media>>(emptyList()) }
    var vaultError by remember { mutableStateOf<String?>(null) }
    var vaultUnlocked by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf("") }
    var operation by remember { mutableStateOf<Job?>(null) }
    var copySources by remember { mutableStateOf<List<Media>>(emptyList()) }
    var moveAfterCopy by remember { mutableStateOf(false) }
    var skipDuplicates by remember { mutableStateOf(false) }
    var vaultExport by remember { mutableStateOf<Media?>(null) }
    var permissionEpoch by remember { mutableIntStateOf(0) }
    var columns by remember { mutableIntStateOf(app.preferences.getInt("columns",3)) }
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
            try { block(); vm.refresh() }
            catch(e: CancellationException) { vm.notice("Operation canceled. Check the library for any completed items.") }
            catch(e: Exception) { vm.notice(e.message ?: "Operation failed. Check the library for completed items.") }
            finally { busy=null; progress="" }
        }
    }
    fun refreshVault() {
        vaultError=null
        scope.launch { try { vaultItems=app.vault.list() } catch(e: Exception) { vaultItems=emptyList(); vaultError=e.message ?: "Vault could not be opened" } }
    }
    fun unlockVault() { activity.authenticate("Open your encrypted private gallery",{
        app.vault.unlock(); vaultUnlocked=true; page="Vault"; selected=emptySet(); viewer=null; refreshVault()
    }, { vm.notice(it) }) }
    fun navigate(destination: String) {
        if(page=="Vault" && destination!="Vault") { app.vault.lock(); vaultUnlocked=false; vaultItems=emptyList(); viewer=null }
        page=destination; folder=null; albumId=null; onlyFavorites=false; selected=emptySet(); query=""
    }

    val permissionLauncher=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissionEpoch++; vm.refresh() }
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
        if (approved) { selected = emptySet(); viewer = null; vm.refresh() }
        callback?.invoke(approved)
    }
    fun systemRequest(action: String, items: List<Media>) {
        if (items.isEmpty() || systemResult != null) return
        // Consent requests are intentionally bounded; Android limits collection size.
        val batches=items.chunked(100).toMutableList()
        fun next() {
            if(batches.isEmpty()) { vm.notice("Media operation completed"); return }
            val batch=batches.removeAt(0)
            try {
                val uris=batch.map { it.uri }
                val pending=when(action) {
                    "trash" -> MediaStore.createTrashRequest(activity.contentResolver,uris,true)
                    "restore" -> MediaStore.createTrashRequest(activity.contentResolver,uris,false)
                    else -> MediaStore.createDeleteRequest(activity.contentResolver,uris)
                }
                systemResult={ success -> if(success) next() else vm.notice("Android consent was canceled; remaining files were kept.") }
                systemLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
            } catch(e: Exception) { systemResult=null; vm.notice(e.message ?: "Android could not perform this operation") }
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
    val vaultDestination=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val media=vaultExport
        if(uri!=null && media!=null) activity.authenticate("Export this private file to the selected destination",{
            app.vault.unlock()
            runOperation("Exporting private file") {
                try { app.vault.export(media.key,uri); vm.notice("Verified export saved. This copy is outside the vault.") }
                catch(e: Exception) { withContext(Dispatchers.IO) { runCatching { android.provider.DocumentsContract.deleteDocument(activity.contentResolver,uri) } }; throw e }
            }
        }, { vm.notice(it) })
        vaultExport=null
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
    val albumNames = prepareMedia(albums) {
        buildMap<String, String> {
            albums.forEach { album ->
                album.keys.forEach { key -> put(key, get(key).orEmpty() + " " + album.name) }
            }
        }
    }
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
    val searchQuery = query
    val mediaKind = kind
    val sortOrder = order
    val tags = state.tags
    val fromDate = startDate
    val toDate = endDate
    val filtered = if (isBuiltInAlbum) builtInAlbum else
        prepareMedia(base, searchQuery, mediaKind, sortOrder, tags, albumNames, fromDate, toDate) {
            if (base == null || albumNames == null) null
            else LibraryFilter.apply(base, searchQuery, mediaKind, sortOrder, tags, albumNames, fromDate, toDate)
        }
    val visible = filtered.orEmpty()
    val chosen = remember(base, selected) {
        if (selected.isEmpty()) emptyList() else base.orEmpty().filter { it.key in selected }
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
            "export" -> {
                val media=items.first(); vaultExport=media
                activity.authenticate("Choose where to export this private file", { app.vault.unlock(); vaultDestination.launch(media.name) }, { vm.notice(it) })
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
        permissionEpoch++; vm.refresh()
        if(backgroundEpoch>0) { vaultUnlocked=false; vaultItems=emptyList(); if(page=="Vault") { viewer=null; editor=null; details=null; selected=emptySet() } }
    }
    LaunchedEffect(vaultUnlocked) {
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
    BackHandler(viewer==null && editor==null && (selected.isNotEmpty() || folder!=null || albumId!=null || onlyFavorites || page !in listOf("Photos","Albums","Search","More"))) {
        if(selected.isNotEmpty()) selected=emptySet() else navigate(if(isBuiltInAlbum) "Albums" else "Photos")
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

    Scaffold(snackbarHost={ SnackbarHost(snack) },bottomBar={
        if(page in listOf("Photos","Albums","Search","More") && folder==null && albumId==null && !onlyFavorites) NavigationBar(containerColor=MaterialTheme.colorScheme.surface) {
            listOf("Photos" to Icons.Rounded.PhotoLibrary,"Albums" to Icons.Rounded.CollectionsBookmark,"Search" to Icons.Rounded.Search,"More" to Icons.Rounded.Tune).forEach { (name,icon) ->
                NavigationBarItem(selected=page==name,onClick={ navigate(name) },icon={ Icon(icon,name) },label={ Text(name) })
            }
        }
    },topBar={
        TopAppBar(title={ Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            if(selected.isEmpty() && page=="Photos" && folder==null && !onlyFavorites) BrandMark(Modifier.size(34.dp))
            Text(if(selected.isNotEmpty()) "${selected.size} selected" else if(title=="Photos") "Lumina" else title,fontWeight=FontWeight.Bold)
        } },navigationIcon={
            if(selected.isNotEmpty()) ActionIcon(Icons.Rounded.Close,"Clear selection") { selected=emptySet() }
            else if(folder!=null || albumId!=null || onlyFavorites || isBuiltInAlbum || page in listOf("Trash","Vault")) ActionIcon(Icons.Rounded.ArrowBack,"Back") { navigate(if(isBuiltInAlbum) "Albums" else "Photos") }
        },actions={
            if(selected.isNotEmpty()) {
                ActionIcon(Icons.Rounded.SelectAll,"Select all") { selected=visible.map { it.key }.toSet() }
                if (page != "Trash" && page != "Vault") {
                    ActionIcon(Icons.Rounded.DeleteOutline, "Move selected items to Trash", enabled = chosen.isNotEmpty()) {
                        action("trash", chosen)
                    }
                }
                SelectionMenu(page,activeAlbum!=null) { name -> if(name=="removeAlbum" && activeAlbum!=null) { vm.mutate { membership(activeAlbum.id,selected,false) }; selected=emptySet() } else action(name,chosen) }
            } else {
                if(page=="Albums" && folder==null && albumId==null) ActionIcon(Icons.Rounded.Add,"Create album") { createAlbum=true }
                if(activeAlbum!=null) {
                    var menu by remember { mutableStateOf(false) }
                    ActionIcon(Icons.Rounded.MoreVert,"Album options") { menu=true }
                    DropdownMenu(menu,{ menu=false }) {
                        DropdownMenuItem(text={ Text("Rename album") },onClick={ menu=false; renameAlbum=activeAlbum })
                        DropdownMenuItem(text={ Text("Delete virtual album") },onClick={ menu=false; pendingAction="deleteAlbum" to emptyList() })
                    }
                }
                if(page in listOf("Photos","Search","Trash") || folder!=null || albumId!=null || onlyFavorites) {
                    if(page=="Photos") ActionIcon(Icons.Rounded.FolderOpen,"Open a media file") { openFile.launch(arrayOf("image/*","video/*","image/svg+xml","image/x-adobe-dng")) }
                    ActionIcon(Icons.Rounded.Sort,"Sort and filter") { showFilter=true }
                    ActionIcon(Icons.Rounded.Refresh,"Refresh library") { vm.refresh() }
                }
                if(isBuiltInAlbum) ActionIcon(Icons.Rounded.Refresh,"Refresh library") { vm.refresh() }
                if(page=="Vault" && vaultUnlocked) ActionIcon(Icons.Rounded.Lock,"Lock vault") { app.vault.lock(); vaultUnlocked=false; vaultItems=emptyList(); viewer=null }
            }
        })
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                page=="More" -> SettingsScreen(state,hasAccess,fullAccess,onRequestAccess=requestAccess,
                    canManageMedia=canManageMedia, onMediaManagement=openManagementSettings,
                    onTrash={ navigate("Trash") },onVault=::unlockVault,onHidden={ path -> vm.mutate { hide(path,false) } },
                    columns=columns,onColumns={ columns=it; app.preferences.edit().putInt("columns",it).apply() },
                    onNotice=vm::notice,onAppLock={ enabled ->
                        if(enabled) activity.authenticate("Enable app lock",{ app.preferences.edit().putBoolean("app_lock",true).apply(); vm.notice("App lock enabled") },vm::notice)
                        else activity.authenticate("Disable app lock",{ app.preferences.edit().putBoolean("app_lock",false).apply(); vm.notice("App lock disabled") },vm::notice)
                    })
                page=="Vault" && !vaultUnlocked -> EmptyState(Icons.Rounded.Lock,"Private vault",vaultError ?: "Encrypted on this device. Unlock with your fingerprint or device screen lock.","Unlock vault",::unlockVault)
                !hasAccess && page!="Vault" -> OnboardingScreen(requestAccess)
                page=="Albums" && folder==null && albumId==null && !onlyFavorites -> AlbumsScreen(publicItems,camera.orEmpty(),screenshots.orEmpty(),state.albums,state.favorites,
                    onFolder={ folder=it },onAlbum={ albumId=it },onFavorites={ onlyFavorites=true },onCategory={ type -> page="Photos"; kind=type },onCamera={ navigate("Camera") },onScreenshots={ navigate("Screenshots") },onCreate={ createAlbum=true })
                else -> Column(Modifier.fillMaxSize()) {
                    if(page=="Search") {
                        OutlinedTextField(query,{ query=it },Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=8.dp),singleLine=true,shape=androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                            placeholder={ Text("Names, tags, albums, dates…") },leadingIcon={ Icon(Icons.Rounded.Search,null) },trailingIcon={ if(query.isNotEmpty()) ActionIcon(Icons.Rounded.Close,"Clear search") { query="" } })
                        if (query.isBlank()) {
                            val storage by vm.storage.collectAsStateWithLifecycle()
                            SearchStorageCard(storage, Modifier.padding(horizontal = 18.dp)) {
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
                        isHome=page=="Photos" && folder==null && albumId==null && !onlyFavorites,
                        onClick={ media -> if(selected.isNotEmpty()) selected=if(media.key in selected) selected-media.key else selected+media.key else if(page=="Trash") details=media else viewer=media },
                        onSelect={ media -> selected=if(media.key in selected) selected-media.key else selected+media.key }) }
                }
            }
        }
    }
    viewer?.let { media ->
        val items=if(visible.any { it.key==media.key }) visible else listOf(media)
        ViewerScreen(items,media,state.favorites,onClose={ viewer=null },onAction={ name,item -> action(name,listOf(item)) })
    }
    editor?.let { media -> EditorScreen(media,onClose={ editor=null },onSave={ edit,start,end ->
        editor=null; runOperation(if(media.video) "Trimming video" else "Saving edited copy") {
            if(media.video) MediaOperations.trim(activity,media,start,end) { percent -> progress="$percent%" } else MediaOperations.savePhoto(activity,media,edit)
            vm.notice("New copy saved to ${if(media.video) "Movies" else "Pictures"}/Lumina. Original preserved.")
        }
    }) }
    details?.let { media -> DetailsDialog(media,state.tags[media.key].orEmpty(),onDismiss={ details=null },onTag={ details=null; tagItem=media },onRestore=if(page=="Trash") {{ details=null; requestMediaChange("restore", listOf(media)) }} else null) }
    if(showFilter) FilterDialog(order,kind,startDate,endDate,onDismiss={ showFilter=false }) { newOrder,newKind,start,end -> order=newOrder; kind=newKind; startDate=start; endDate=end; showFilter=false }
    if(createAlbum) TextInputDialog("New virtual album","Album name","",onDismiss={ createAlbum=false }) { name -> val keys=selected; vm.mutate { val id=createAlbum(name); if(keys.isNotEmpty()) membership(id,keys,true) }; selected=emptySet(); createAlbum=false }
    renameAlbum?.let { album -> TextInputDialog("Rename album","Album name",album.name,onDismiss={ renameAlbum=null }) { name -> vm.mutate { renameAlbum(album.id,name) }; renameAlbum=null } }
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
            "vaultRemove" -> "Encrypted copies were verified. Move ${items.size} public originals to Android's trash? They remain recoverable there until Android's expiry."
            "vault" -> "Import ${items.size} encrypted copies? Uninstalling Lumina, resetting your device lock, or losing its Keystore key can make unexported vault files irrecoverable. There is no cloud backup. Originals stay until you approve removal separately."
            "copy","move" -> "Choose a destination folder. Copies are verified with SHA-256. Duplicate names are renamed automatically unless Skip is selected. ${if(name=="move") "You’ll confirm removal of the originals after copying." else ""}"
            "hide" -> "Hide this folder from Lumina? This is a display preference and does not encrypt files. Other apps can still see them."
            "deleteAlbum" -> "Delete this virtual album? Its photos and videos remain on your device."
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
                "vaultRemove" -> systemRequest("trash",items)
                "copy","move" -> treeLauncher.launch(null)
                "hide" -> { items.firstOrNull()?.let { vm.mutate { hide("${it.volume}:${it.folder}",true) } }; viewer=null }
                "deleteAlbum" -> { activeAlbum?.let { vm.mutate { deleteAlbum(it.id) } }; navigate("Albums") }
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
        }) { Text(if(name=="delete") "Delete permanently" else "Continue") } })
    }
    LaunchedEffect(busy,confirmedVaultImport) { if(busy==null && confirmedVaultImport.isNotEmpty()) { pendingAction="vaultRemove" to confirmedVaultImport; confirmedVaultImport=emptyList() } }
    if(busy!=null) AlertDialog(onDismissRequest={},title={ Text(busy!!) },text={ Column { LinearProgressIndicator(Modifier.fillMaxWidth()); Spacer(Modifier.height(16.dp)); Text(progress.ifEmpty { "Working locally. Keep Lumina open." }) } },confirmButton={ TextButton(onClick={ operation?.cancel() }) { Text("Cancel") } })
}

@Composable private fun SelectionMenu(page: String, inAlbum: Boolean, onAction: (String)->Unit) {
    var open by remember { mutableStateOf(false) }
    ActionIcon(Icons.Rounded.MoreVert,"Selected media actions") { open=true }
    DropdownMenu(open,{ open=false }) {
        val entries=when(page) {
            "Trash" -> listOf("restore" to "Restore","delete" to "Delete permanently")
            "Vault" -> listOf("export" to "Export private file","delete" to "Delete permanently")
            else -> listOf("favorite" to "Toggle favorites","share" to "Share","album" to "Add to album","tag" to "Edit tags", "copy" to "Copy to folder","move" to "Move to folder","vault" to "Add to vault","trash" to "Move to trash") + if(inAlbum) listOf("removeAlbum" to "Remove from album") else emptyList()
        }
        entries.forEach { (key,label) -> DropdownMenuItem(text={ Text(label) },onClick={ open=false; onAction(key) }) }
    }
}
