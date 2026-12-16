package com.lumina.gallery

import android.app.Application
import android.app.usage.StorageStatsManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LibraryState(
    val items: List<Media> = emptyList(), val trash: List<Media> = emptyList(),
    val favorites: Set<String> = emptySet(), val albums: List<Album> = emptyList(),
    val tags: Map<String,String> = emptyMap(), val hidden: Set<String> = emptySet(),
    val loading: Boolean = false, val error: String? = null, val notice: String? = null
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
    private val mutable = MutableStateFlow(LibraryState())
    val state = mutable.asStateFlow()
    private val deviceStorage = MutableStateFlow<DeviceStorageState>(DeviceStorageState.Loading)
    internal val storage = deviceStorage.asStateFlow()
    private var scan: Job? = null
    private var observerJob: Job? = null
    private var storageRefresh: Job? = null
    private val observer = object: ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { observerJob?.cancel(); observerJob=viewModelScope.launch { delay(400); refresh() } }
    }
    init { app.contentResolver.registerContentObserver(MediaStore.AUTHORITY_URI, true, observer); refresh() }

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

    fun refresh() {
        scan?.cancel()
        scan=viewModelScope.launch {
            mutable.update { it.copy(loading=true, error=null) }
            try {
                val items=repo.load(); val trash=repo.load(true)
                val meta=withContext(Dispatchers.IO) { LibraryState(items,trash,app.database.favorites(),app.database.albums(),app.database.tags(),app.database.hidden()) }
                mutable.value=meta.copy(notice=mutable.value.notice)
            } catch(e: kotlinx.coroutines.CancellationException) { throw e }
            catch(e: Exception) { mutable.update { it.copy(items=emptyList(),trash=emptyList(),loading=false,error=e.message ?: "Media access is unavailable") } }
        }
    }
    fun mutate(block: LibraryDatabase.() -> Unit) { viewModelScope.launch {
        try { withContext(Dispatchers.IO) { app.database.block() }; refresh() }
        catch(e: Exception) { notice(e.message ?: "Change could not be saved") }
    } }
    fun notice(message: String?) { mutable.update { it.copy(notice=message) } }
    override fun onCleared() { app.contentResolver.unregisterContentObserver(observer) }
}
