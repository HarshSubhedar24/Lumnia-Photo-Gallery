package com.lumina.gallery

import android.app.Application
import android.content.ComponentCallbacks2
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.ImageDecoderDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.decode.SvgDecoder
import kotlin.concurrent.thread

class LuminaApplication : Application(), ImageLoaderFactory {
    lateinit var database: LibraryDatabase
    lateinit var vault: VaultManager
    val preferences by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    override fun onCreate() {
        super.onCreate(); instance = this
        database = LibraryDatabase(this); vault = VaultManager(this)
        // Remove incomplete exports from interrupted sessions; originals were never touched.
        cacheDir.resolve("exports").listFiles()?.forEach { it.delete() }
        filesDir.resolve("vault").listFiles()?.filter { it.extension == "pending" }?.forEach { it.delete() }
        val recoveryCutoff=System.currentTimeMillis()/1000-2
        thread(name="recover-exports") { recoverPendingExports(recoveryCutoff) }
    }
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components { add(ImageDecoderDecoder.Factory()); add(SvgDecoder.Factory()) }
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.18).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("thumbnails"))
            .maxSizeBytes(preferences.getInt("cache_mb", 256).toLong() * 1024 * 1024).build() }
        .crossfade(!preferences.getBoolean("reduce_motion", false)).build()
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if(level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) vault.lock() }
    private fun recoverPendingExports(before: Long) {
        // Only this package's unpublished Lumina exports qualify. Never remove shared originals.
        runCatching {
            val uri=android.provider.MediaStore.Files.getContentUri("external")
            val args=android.os.Bundle().apply {
                putInt(android.provider.MediaStore.QUERY_ARG_MATCH_PENDING,android.provider.MediaStore.MATCH_ONLY)
                putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION,"owner_package_name=? AND is_pending=1 AND date_added<? AND relative_path IN (?,?,?)")
                putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,arrayOf(packageName,before.toString(),"Pictures/Lumina/","Movies/Lumina/",RECOVERED_MEDIA_PATH))
            }
            contentResolver.query(uri,arrayOf("_id"),args,null)?.use { cursor -> while(cursor.moveToNext()) contentResolver.delete(android.content.ContentUris.withAppendedId(uri,cursor.getLong(0)),null,null) }
        }
    }
    companion object { lateinit var instance: LuminaApplication; private set }
}
