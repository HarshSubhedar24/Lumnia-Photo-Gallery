package com.lumina.gallery

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Only user organization lives here. Shared media is always queried from MediaStore. */
class LibraryDatabase(context: Context) : SQLiteOpenHelper(context, "lumina.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE favorites (media_key TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE tags (media_key TEXT PRIMARY KEY, labels TEXT NOT NULL)")
        db.execSQL("CREATE TABLE albums (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE album_items (album_id INTEGER NOT NULL REFERENCES albums(id) ON DELETE CASCADE, media_key TEXT NOT NULL, PRIMARY KEY(album_id,media_key))")
        db.execSQL("CREATE TABLE hidden (folder TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE edits (source_key TEXT NOT NULL, output_uri TEXT NOT NULL, operation TEXT NOT NULL)")
    }
    override fun onConfigure(db: SQLiteDatabase) { db.setForeignKeyConstraintsEnabled(true) }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { error("Explicit migration required") }
    fun favorites(): Set<String> = buildSet {
        readableDatabase.rawQuery("SELECT media_key FROM favorites", null).use { while(it.moveToNext()) add(it.getString(0)) }
    }
    fun favorite(keys: Collection<String>, enabled: Boolean) = transaction {
        keys.forEach { key ->
            if (enabled) insertWithOnConflict("favorites", null, ContentValues().apply { put("media_key", key) }, SQLiteDatabase.CONFLICT_IGNORE)
            else delete("favorites", "media_key=?", arrayOf(key))
        }
    }
    fun tags(): Map<String, String> = buildMap {
        readableDatabase.rawQuery("SELECT media_key,labels FROM tags", null).use { while(it.moveToNext()) put(it.getString(0), it.getString(1)) }
    }
    fun tag(key: String, labels: String) { writableDatabase.insertWithOnConflict("tags", null, ContentValues().apply { put("media_key", key); put("labels", labels) }, SQLiteDatabase.CONFLICT_REPLACE) }
    fun albums(): List<Album> = buildList {
        readableDatabase.rawQuery("SELECT id,name FROM albums ORDER BY name COLLATE NOCASE", null).use { rows ->
            while(rows.moveToNext()) {
                val id = rows.getLong(0)
                val keys = buildSet { readableDatabase.rawQuery("SELECT media_key FROM album_items WHERE album_id=?", arrayOf(id.toString())).use { while(it.moveToNext()) add(it.getString(0)) } }
                add(Album(id, rows.getString(1), keys))
            }
        }
    }
    fun createAlbum(name: String): Long { require(name.isNotBlank()); return writableDatabase.insertOrThrow("albums", null, ContentValues().apply { put("name", name.trim()) }) }
    fun renameAlbum(id: Long, name: String) { require(name.isNotBlank()); writableDatabase.update("albums", ContentValues().apply { put("name", name.trim()) }, "id=?", arrayOf(id.toString())) }
    fun deleteAlbum(id: Long) { writableDatabase.delete("albums", "id=?", arrayOf(id.toString())) }
    fun membership(id: Long, keys: Collection<String>, add: Boolean) = transaction {
        keys.forEach { key ->
            if (add) insertWithOnConflict("album_items", null, ContentValues().apply { put("album_id", id); put("media_key", key) }, SQLiteDatabase.CONFLICT_IGNORE)
            else delete("album_items", "album_id=? AND media_key=?", arrayOf(id.toString(), key))
        }
    }
    fun hidden(): Set<String> = buildSet { readableDatabase.rawQuery("SELECT folder FROM hidden", null).use { while(it.moveToNext()) add(it.getString(0)) } }
    fun hide(folder: String, hidden: Boolean) {
        if(hidden) writableDatabase.insertWithOnConflict("hidden", null, ContentValues().apply { put("folder", folder) }, SQLiteDatabase.CONFLICT_IGNORE)
        else writableDatabase.delete("hidden", "folder=?", arrayOf(folder))
    }
    fun edit(source: String, output: String, operation: String) { writableDatabase.insertOrThrow("edits", null, ContentValues().apply { put("source_key", source); put("output_uri", output); put("operation", operation) }) }
    private fun transaction(block: SQLiteDatabase.() -> Unit) {
        writableDatabase.run { beginTransaction(); try { block(); setTransactionSuccessful() } finally { endTransaction() } }
    }
}
