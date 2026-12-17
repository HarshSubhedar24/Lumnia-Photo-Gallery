package com.lumina.gallery

import android.app.Application
import android.app.usage.StorageStatsManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class LibraryState(
    val items: List<Media> = emptyList(), val trash: List<Media> = emptyList(),
    val favorites: Set<String> = emptySet(), val albums: List<Album> = emptyList(),
    val tags: Map<String,String> = emptyMap(), val hidden: Set<String> = emptySet(),
    val loading: Boolean = false, val error: String? = null, val notice: String? = null,
    val libraryReady: Boolean = false
)

internal sealed interface DeviceStorageState {
    data object Loading : DeviceStorageState
    data object Unavailable : DeviceStorageState
    data class Available(val totalBytes: Long, val availableBytes: Long) : DeviceStorageState {
        val usedBytes: Long get() = totalBytes - availableBytes
        val usedFraction: Float get() = (usedBytes.toDouble() / totalBytes).toFloat()
    }
}

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LuminaApplication
    private val repo = MediaRepository(app)
    internal val duplicateFinder = DuplicateFinder(app.contentResolver, { MediaStore.getVersion(app, it) }) {
        app.checkSelfPermission(android.Manifest.permission.ACCESS_MEDIA_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    private val mutable = MutableStateFlow(LibraryState())
    val state = mutable.asStateFlow()
    private val deviceStorage = MutableStateFlow<DeviceStorageState>(DeviceStorageState.Loading)
    internal val storage = deviceStorage.asStateFlow()
    private var scan: Job? = null
    private var observerJob: Job? = null
    private var storageRefresh: Job? = null
    private var fullRefreshPending = false
    private var storageCheckPending = false
    private var storeVersions: Map<String, String>? = null
    private val changedItems = mutableSetOf<StoreItem>()
    private var trashRequested = false
    private var trashLoaded = false
    private val metadataLock = Mutex()
    private var metadataReady = false
    private var permissions = mediaPermissions()
    private var permissionRevision = 0
    private val firstGrid = CompletableDeferred<Unit>()
    private val observer = object: ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = enqueue(emptyList())
        override fun onChange(selfChange: Boolean, uri: Uri?) = enqueue(listOf(uri))
        override fun onChange(selfChange: Boolean, uris: Collection<Uri>, flags: Int) = enqueue(uris)
    }
    init {
        app.contentResolver.registerContentObserver(MediaStore.AUTHORITY_URI, true, observer)
        fullRefreshPending = true
        startScan(initial = true)
    }

    internal fun refreshStorage() {
        storageRefresh?.cancel()
        storageRefresh = viewModelScope.launch {
            deviceStorage.value = withContext(Dispatchers.IO) {
                val service = app.getSystemService(StorageStatsManager::class.java)
                    ?: return@withContext DeviceStorageState.Unavailable
                try {
                    val volume = StorageManager.UUID_DEFAULT
                    val total = service.getTotalBytes(volume)
                    val available = service.getFreeBytes(volume)
                    if (total > 0 && available in 0L..total) DeviceStorageState.Available(total, available)
                    else DeviceStorageState.Unavailable
                } catch (_: IOException) {
                    DeviceStorageState.Unavailable
                } catch (_: SecurityException) {
                    DeviceStorageState.Unavailable
                }
            }
        }
    }

    private fun mediaPermissions() = listOf(
        android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_VIDEO,
        android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
    ).map { app.checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }

    internal fun checkPermissions(force: Boolean = false) {
        val current = mediaPermissions()
        if (force || current != permissions || (!current.take(2).all { it } && current[2])) {
            permissions = current
            permissionRevision++
            trashLoaded = false
            duplicateFinder.clearCache()
            // Discard data obtained under the old grant before issuing new queries.
            mutable.update { it.copy(items = emptyList(), trash = emptyList(), libraryReady = false) }
            refresh()
        } else {
            storageCheckPending = true
            startScan()
        }
    }

    private fun enqueue(uris: Collection<Uri?>, immediate: Boolean = false) {
        val keys = uris.mapNotNull(StoreItem::from)
        if (uris.isEmpty() || keys.size != uris.size) fullRefreshPending = true
        changedItems += keys
        observerJob?.cancel()
        if (immediate) startScan()
        else observerJob = viewModelScope.launch { delay(180); startScan() }
    }

    internal fun refreshItems(uris: List<Uri>) = enqueue(uris, immediate = true)
    internal fun firstGridPresented() { firstGrid.complete(Unit) }

    fun refresh() = enqueue(emptyList(), immediate = true)

    private fun startScan(initial: Boolean = false) {
        if (scan?.isActive == true) return
        scan = viewModelScope.launch {
            val initialPermissions = permissionRevision
            if (initial) {
                mutable.update { it.copy(loading = true) }
                try { refreshMetadata() } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { notice("Unable to read library preferences") }
                val first = try { if (metadataReady) repo.load(limit = 100) else emptyList() } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) { emptyList() }
                if (permissionRevision == initialPermissions && first.isNotEmpty()) {
                    mutable.update { it.copy(items = first) }
                    withTimeoutOrNull(350) { firstGrid.await() }
                }
            }
            while (fullRefreshPending || storageCheckPending || changedItems.isNotEmpty() || (trashRequested && !trashLoaded)) {
                var full = fullRefreshPending || !mutable.value.libraryReady
                val requested = changedItems.toSet()
                fullRefreshPending = false
                storageCheckPending = false
                changedItems.clear()
                val grant = permissionRevision
                mutable.update { it.copy(loading = full, error = null) }
                try {
                    if (!metadataReady) refreshMetadata()
                    val versions = repo.storeVersions()
                    if (versions != storeVersions) {
                        full = true
                        duplicateFinder.clearCache()
                        storeVersions = versions
                    }
                    val previous = mutable.value
                    val readFullTrash = trashRequested && (full || !trashLoaded)
                    val keys = withContext(Dispatchers.IO) { repo.expandAliases(requested) }
                    val (items, trash) = if (full) {
                        repo.load() to if (readFullTrash) repo.load(true) else emptyList()
                    } else {
                        val (added, trashed) = if (keys.isEmpty()) emptyList<Media>() to emptyList() else repo.loadChanges(keys)
                        val newTrash = if (readFullTrash) repo.load(true) else null
                        withContext(Dispatchers.Default) {
                            val byVolume = keys.groupBy { it.volume }.mapValues { (_, group) -> group.map { it.id.toString() }.toHashSet() }
                            fun merge(old: List<Media>, changed: List<Media>) =
                                if (keys.isEmpty()) old else (old.filterNot { it.uri.lastPathSegment in byVolume[it.volume].orEmpty() } + changed).sortedByDescending { it.date }
                            merge(previous.items, added) to (newTrash ?: if (trashRequested) merge(previous.trash, trashed) else emptyList())
                        }
                    }
                    if (grant == permissionRevision) {
                        if (readFullTrash) trashLoaded = true
                        mutable.update { it.copy(items = items, trash = trash, loading = false, libraryReady = true) }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!full && e !is SecurityException) fullRefreshPending = true
                    else if (grant == permissionRevision) {
                        trashRequested = false
                        trashLoaded = false
                        mutable.update {
                            it.copy(items = emptyList(), trash = emptyList(), loading = false, libraryReady = true,
                                error = e.message ?: "Media access is unavailable")
                        }
                    }
                }
            }
        }
    }

    internal fun loadTrash() {
        trashRequested = true
        if (!trashLoaded) startScan()
    }

    private suspend fun refreshMetadata() = metadataLock.withLock {
        val metadata = withContext(Dispatchers.IO) {
            LibraryState(favorites = app.database.favorites(), albums = app.database.albums(), tags = app.database.tags(), hidden = app.database.hidden())
        }
        mutable.update { it.copy(favorites = metadata.favorites, albums = metadata.albums, tags = metadata.tags, hidden = metadata.hidden) }
        metadataReady = true
    }
    fun mutate(block: LibraryDatabase.() -> Unit) { viewModelScope.launch {
        try { withContext(Dispatchers.IO) { app.database.block() }; refreshMetadata() }
        catch(e: Exception) { notice(e.message ?: "Change could not be saved") }
    } }
    fun notice(message: String?) { mutable.update { it.copy(notice=message) } }
    override fun onCleared() { app.contentResolver.unregisterContentObserver(observer) }
}
