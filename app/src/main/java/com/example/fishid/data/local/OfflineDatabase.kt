package com.example.fishid.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.lang.reflect.Type

data class OfflineQueueEntry(
    val id: Long,
    val userId: Long,
    val clientUuid: String,
    val entityType: String,
    val action: String,
    val serverId: Long?,
    val baseVersion: Int?,
    val payloadJson: String,
    val status: String,
    val conflictServerJson: String?,
    val errorMessage: String?,
    val createdAt: String
)

data class LocalPendingItem(
    val clientUuid: String,
    val userId: Long,
    val entityType: String,
    val dtoJson: String,
    val createdAt: String
)

/**
 * Penyimpanan SQLite lokal untuk snapshot offline, antrean mutasi biaya/pakan, dan status konflik.
 */
class OfflineDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    val gson = Gson()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cache_snapshots (
                cache_key TEXT PRIMARY KEY,
                json_data TEXT NOT NULL,
                updated_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS offline_queue (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id INTEGER NOT NULL,
                client_uuid TEXT NOT NULL UNIQUE,
                entity_type TEXT NOT NULL,
                action TEXT NOT NULL,
                server_id INTEGER,
                base_version INTEGER,
                payload_json TEXT NOT NULL,
                status TEXT NOT NULL DEFAULT 'PENDING',
                conflict_server_json TEXT,
                error_message TEXT,
                created_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS local_pending_items (
                client_uuid TEXT PRIMARY KEY,
                user_id INTEGER NOT NULL,
                entity_type TEXT NOT NULL,
                dto_json TEXT NOT NULL,
                created_at TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // Hapus hanya entri fitur yang dihapus tanpa menyentuh antrean biaya & pakan yang belum tersinkron
            db.execSQL("DELETE FROM offline_queue WHERE entity_type IN ('sampling', 'mortality', 'sale', 'panen', 'harvest')")
            db.execSQL("DELETE FROM local_pending_items WHERE entity_type IN ('sampling', 'mortality', 'sale', 'panen', 'harvest')")
            db.execSQL("DELETE FROM cache_snapshots WHERE cache_key LIKE '%_samplings' OR cache_key LIKE '%_mortalities%' OR cache_key LIKE '%_sales'")

            // Migrasikan nama entitas lama biaya & pakan agar tetap tersinkron ke backend Laravel
            db.execSQL("UPDATE offline_queue SET entity_type = 'biaya_produksi' WHERE entity_type = 'cost'")
            db.execSQL("UPDATE offline_queue SET entity_type = 'pemberian_pakan' WHERE entity_type = 'feeding'")
            db.execSQL("UPDATE offline_queue SET action = 'buat' WHERE action = 'create'")
            db.execSQL("UPDATE offline_queue SET action = 'ubah' WHERE action = 'update'")
            db.execSQL("UPDATE offline_queue SET action = 'hapus' WHERE action = 'delete'")

            db.execSQL("UPDATE local_pending_items SET entity_type = 'biaya_produksi' WHERE entity_type = 'cost'")
            db.execSQL("UPDATE local_pending_items SET entity_type = 'pemberian_pakan' WHERE entity_type = 'feeding'")
        }
    }

    fun saveSnapshot(userId: Long, key: String, data: Any) {
        val cv = ContentValues().apply {
            put("cache_key", "${userId}_$key")
            put("json_data", gson.toJson(data))
            put("updated_at", System.currentTimeMillis().toString())
        }
        writableDatabase.insertWithOnConflict("cache_snapshots", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun <T> loadSnapshot(userId: Long, key: String, type: Type): T? {
        readableDatabase.rawQuery(
            "SELECT json_data FROM cache_snapshots WHERE cache_key = ?",
            arrayOf("${userId}_$key")
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                val raw = cursor.getString(0)
                return runCatching { gson.fromJson<T>(raw, type) }.getOrNull()
            }
        }
        return null
    }

    inline fun <reified T> loadListSnapshot(userId: Long, key: String): List<T> {
        val type = object : TypeToken<List<T>>() {}.type
        return loadSnapshot<List<T>>(userId, key, type) ?: emptyList()
    }

    fun enqueueOperation(
        userId: Long,
        clientUuid: String,
        entityType: String,
        action: String,
        serverId: Long?,
        baseVersion: Int?,
        payloadObj: Any,
        displayDtoObj: Any? = null
    ) {
        if (entityType !in setOf("biaya_produksi", "pemberian_pakan", "catatan")) {
            return
        }
        val now = System.currentTimeMillis().toString()
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (serverId != null && action in setOf("ubah", "hapus")) {
                deleteQueuedByServerId(db, userId, entityType, serverId)
            }
            val cv = ContentValues().apply {
                put("user_id", userId)
                put("client_uuid", clientUuid)
                put("entity_type", entityType)
                put("action", action)
                if (serverId != null) put("server_id", serverId) else putNull("server_id")
                if (baseVersion != null) put("base_version", baseVersion) else putNull("base_version")
                put("payload_json", gson.toJson(payloadObj))
                put("status", "PENDING")
                putNull("conflict_server_json")
                putNull("error_message")
                put("created_at", now)
            }
            db.insertWithOnConflict("offline_queue", null, cv, SQLiteDatabase.CONFLICT_REPLACE)

            if (displayDtoObj != null && action != "hapus") {
                val itemCv = ContentValues().apply {
                    put("client_uuid", clientUuid)
                    put("user_id", userId)
                    put("entity_type", entityType)
                    put("dto_json", gson.toJson(displayDtoObj))
                    put("created_at", now)
                }
                db.insertWithOnConflict("local_pending_items", null, itemCv, SQLiteDatabase.CONFLICT_REPLACE)
            } else if (action == "hapus") {
                db.delete("local_pending_items", "client_uuid = ?", arrayOf(clientUuid))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getQueueForSync(userId: Long): List<OfflineQueueEntry> {
        val items = mutableListOf<OfflineQueueEntry>()
        readableDatabase.rawQuery(
            "SELECT id, user_id, client_uuid, entity_type, action, server_id, base_version, payload_json, status, conflict_server_json, error_message, created_at FROM offline_queue WHERE user_id = ? AND status IN ('PENDING', 'FAILED') ORDER BY id ASC",
            arrayOf(userId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                items.add(readQueueRow(c))
            }
        }
        return items
    }

    fun getConflicts(userId: Long): List<OfflineQueueEntry> {
        val items = mutableListOf<OfflineQueueEntry>()
        readableDatabase.rawQuery(
            "SELECT id, user_id, client_uuid, entity_type, action, server_id, base_version, payload_json, status, conflict_server_json, error_message, created_at FROM offline_queue WHERE user_id = ? AND status = 'CONFLICT' ORDER BY id ASC",
            arrayOf(userId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                items.add(readQueueRow(c))
            }
        }
        return items
    }

    fun getPendingCount(userId: Long): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM offline_queue WHERE user_id = ? AND status IN ('PENDING', 'FAILED')",
            arrayOf(userId.toString())
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun getConflictCount(userId: Long): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM offline_queue WHERE user_id = ? AND status = 'CONFLICT'",
            arrayOf(userId.toString())
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun markSyncedAndRemove(clientUuid: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("offline_queue", "client_uuid = ?", arrayOf(clientUuid))
            db.delete("local_pending_items", "client_uuid = ?", arrayOf(clientUuid))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun markConflict(clientUuid: String, serverRecordJson: String?, message: String?) {
        val cv = ContentValues().apply {
            put("status", "CONFLICT")
            put("conflict_server_json", serverRecordJson)
            put("error_message", message)
        }
        writableDatabase.update("offline_queue", cv, "client_uuid = ?", arrayOf(clientUuid))
    }

    fun markFailed(clientUuid: String, message: String?) {
        val cv = ContentValues().apply {
            put("status", "FAILED")
            put("error_message", message)
        }
        writableDatabase.update("offline_queue", cv, "client_uuid = ?", arrayOf(clientUuid))
    }

    fun <T> getPendingDisplayItems(userId: Long, entityType: String, clazz: Class<T>): List<T> {
        val list = mutableListOf<T>()
        readableDatabase.rawQuery(
            "SELECT dto_json FROM local_pending_items WHERE user_id = ? AND entity_type = ? ORDER BY created_at DESC",
            arrayOf(userId.toString(), entityType)
        ).use { c ->
            while (c.moveToNext()) {
                runCatching { gson.fromJson(c.getString(0), clazz) }.onSuccess { list.add(it) }
            }
        }
        return list
    }

    fun getPendingDeletedServerIds(userId: Long, entityType: String): Set<Long> {
        val ids = mutableSetOf<Long>()
        readableDatabase.rawQuery(
            "SELECT DISTINCT server_id FROM offline_queue WHERE user_id = ? AND entity_type = ? AND action = 'hapus' AND server_id IS NOT NULL",
            arrayOf(userId.toString(), entityType)
        ).use { c ->
            while (c.moveToNext()) {
                ids.add(c.getLong(0))
            }
        }
        return ids
    }

    private fun deleteQueuedByServerId(
        db: SQLiteDatabase,
        userId: Long,
        entityType: String,
        serverId: Long
    ) {
        val staleUuids = mutableListOf<String>()
        db.rawQuery(
            "SELECT client_uuid FROM offline_queue WHERE user_id = ? AND entity_type = ? AND server_id = ?",
            arrayOf(userId.toString(), entityType, serverId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                staleUuids.add(c.getString(0))
            }
        }
        staleUuids.forEach { uuid ->
            db.delete("local_pending_items", "user_id = ? AND client_uuid = ?", arrayOf(userId.toString(), uuid))
        }
        db.delete(
            "offline_queue",
            "user_id = ? AND entity_type = ? AND server_id = ?",
            arrayOf(userId.toString(), entityType, serverId.toString())
        )
    }

    fun findPendingClientUuidByLocalId(userId: Long, entityType: String, localId: Long): String? {
        readableDatabase.rawQuery(
            "SELECT client_uuid, dto_json FROM local_pending_items WHERE user_id = ? AND entity_type = ?",
            arrayOf(userId.toString(), entityType)
        ).use { c ->
            while (c.moveToNext()) {
                val uuid = c.getString(0)
                val dtoId = runCatching {
                    val obj = JsonParser.parseString(c.getString(1)).asJsonObject
                    obj.get("id_biaya")?.asLong
                        ?: obj.get("id_pemberian_pakan")?.asLong
                        ?: obj.get("id_catatan")?.asLong
                }.getOrNull()
                if (dtoId == localId) return uuid
            }
        }
        return null
    }

    fun updatePendingCreateOperation(
        userId: Long,
        clientUuid: String,
        entityType: String,
        payloadObj: Any,
        displayDtoObj: Any
    ) {
        enqueueOperation(
            userId = userId,
            clientUuid = clientUuid,
            entityType = entityType,
            action = "buat",
            serverId = null,
            baseVersion = null,
            payloadObj = payloadObj,
            displayDtoObj = displayDtoObj
        )
    }

    fun deletePendingOperation(userId: Long, clientUuid: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("offline_queue", "user_id = ? AND client_uuid = ?", arrayOf(userId.toString(), clientUuid))
            db.delete("local_pending_items", "user_id = ? AND client_uuid = ?", arrayOf(userId.toString(), clientUuid))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun readQueueRow(c: android.database.Cursor): OfflineQueueEntry = OfflineQueueEntry(
        id = c.getLong(0),
        userId = c.getLong(1),
        clientUuid = c.getString(2),
        entityType = c.getString(3),
        action = c.getString(4),
        serverId = if (c.isNull(5)) null else c.getLong(5),
        baseVersion = if (c.isNull(6)) null else c.getInt(6),
        payloadJson = c.getString(7),
        status = c.getString(8),
        conflictServerJson = if (c.isNull(9)) null else c.getString(9),
        errorMessage = if (c.isNull(10)) null else c.getString(10),
        createdAt = c.getString(11)
    )

    companion object {
        private const val DB_NAME = "fishyid_offline.db"
        private const val DB_VERSION = 2
    }
}
