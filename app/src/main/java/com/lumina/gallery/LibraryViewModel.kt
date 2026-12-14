package com.lumina.gallery

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LuminaApplication
    private val repo = MediaRepository(app)
    private val mutable = MutableStateFlow(LibraryState())
    val state = mutable.asStateFlow()
    private var scan: Job? = null
    private var observerJob: Job? = null
    private val observer = object: ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { observerJob?.cancel(); observerJob=viewModelScope.launch { delay(400); refresh() } }
    }
    init { app.contentResolver.registerContentObserver(MediaStore.AUTHORITY_URI, true, observer); refresh() }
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
