package com.example.fishid.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.util.concurrent.Executors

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

interface OfflineStore {
    fun saveSnapshot(userId: Long, key: String, data: Any)
    fun saveSnapshotAsync(userId: Long, key: String, data: Any, elementClass: Class<*>? = null)
    fun <T> loadSnapshot(userId: Long, key: String, type: Type): T?
    fun <T> loadListSnapshot(userId: Long, key: String, clazz: Class<T>): List<T>
    fun <T> updateListSnapshotAsync(
        userId: Long,
        key: String,
        clazz: Class<T>,
        onlyIfPresent: Boolean = false,
        transform: (List<T>) -> List<T>
    )
    fun enqueueOperation(
        userId: Long,
        clientUuid: String,
        entityType: String,
        action: String,
        serverId: Long?,
        baseVersion: Int?,
        payloadObj: Any,
        displayDtoObj: Any? = null
    )
    fun updatePendingCreateOperation(
        userId: Long,
        clientUuid: String,
        entityType: String,
        payloadObj: Any,
        displayDtoObj: Any
    )
    fun deletePendingOperation(userId: Long, clientUuid: String)
    fun <T> getPendingDisplayItems(userId: Long, entityType: String, clazz: Class<T>): List<T>
    fun getPendingDeletedServerIds(userId: Long, entityType: String): Set<Long>
    fun findPendingClientUuidByLocalId(userId: Long, entityType: String, localId: Long): String?
    fun getSnapshotUpdatedAtMs(userId: Long, key: String): Long = 0L
    fun getQueueForSync(userId: Long): List<OfflineQueueEntry> = emptyList()
    fun getConflicts(userId: Long): List<OfflineQueueEntry> = emptyList()
    fun getPendingCount(userId: Long): Int = 0
    fun markSyncedAndRemove(clientUuid: String) {}
    fun markConflict(clientUuid: String, serverRecordJson: String?, message: String?) {}
    fun markFailed(clientUuid: String, message: String?) {}
}

inline fun <reified T> OfflineStore.loadListSnapshot(userId: Long, key: String): List<T> =
    loadListSnapshot(userId, key, T::class.java)

/**
 * Penyimpanan SQLite lokal untuk snapshot offline, antrean mutasi biaya/pakan, dan status konflik.
 */
class OfflineDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION), OfflineStore {

    val gson: Gson = sharedGson

    private data class CachedSnapshot(
        val elementClass: Class<*>?,
        val value: Any
    )

    private val snapshotLock = Any()
    private val snapshotMemoryCache = HashMap<String, CachedSnapshot>()
    private val snapshotGeneration = HashMap<String, Long>()
    private val snapshotUpdatedAtMs = HashMap<String, Long>()
    private val snapshotDiskExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "fishyid-snapshot-io").apply { isDaemon = true }
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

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
        createIndexes(db)
    }

    private fun createIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_offline_queue_user_status ON offline_queue(user_id, status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_offline_queue_lookup ON offline_queue(user_id, entity_type, server_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_local_pending_user_entity ON local_pending_items(user_id, entity_type, created_at)")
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
        if (oldVersion < 3) {
            createIndexes(db)
        }
    }

    override fun saveSnapshot(userId: Long, key: String, data: Any) {
        val cacheKey = "${userId}_$key"
        val elementClass = inferListElementClass(data)
        val gen = recordMemorySnapshot(cacheKey, data, elementClass)
        val json = gson.toJson(data)
        snapshotDiskExecutor.submit {
            if (isLatestGeneration(cacheKey, gen)) {
                writeSnapshotToDisk(cacheKey, json)
            }
        }.get()
    }

    override fun saveSnapshotAsync(userId: Long, key: String, data: Any, elementClass: Class<*>?) {
        val cacheKey = "${userId}_$key"
        val resolvedElementClass = elementClass ?: inferListElementClass(data)
        val gen = recordMemorySnapshot(cacheKey, data, resolvedElementClass)
        snapshotDiskExecutor.execute {
            if (isLatestGeneration(cacheKey, gen)) {
                runCatching { writeSnapshotToDisk(cacheKey, gson.toJson(data)) }
            }
        }
    }

    override fun <T> loadSnapshot(userId: Long, key: String, type: Type): T? {
        val cacheKey = "${userId}_$key"
        val cached = synchronized(snapshotLock) { snapshotMemoryCache[cacheKey] }
        if (cached != null) {
            matchCachedValue<T>(cached, type)?.let { return it }
        }
        val fromDisk = loadSnapshotFromDisk<T>(cacheKey, type)
        if (fromDisk != null) {
            val elementClass = (type as? ParameterizedType)
                ?.takeIf { it.rawType == List::class.java }
                ?.actualTypeArguments
                ?.firstOrNull() as? Class<*>
            synchronized(snapshotLock) {
                if (!snapshotMemoryCache.containsKey(cacheKey)) {
                    snapshotMemoryCache[cacheKey] = CachedSnapshot(elementClass ?: inferListElementClass(fromDisk), fromDisk)
                }
            }
        }
        return fromDisk
    }

    override fun <T> loadListSnapshot(userId: Long, key: String, clazz: Class<T>): List<T> {
        val cacheKey = "${userId}_$key"
        val cached = synchronized(snapshotLock) { snapshotMemoryCache[cacheKey] }
        if (cached != null && cached.value is List<*> && (cached.elementClass == clazz || cached.value.isEmpty())) {
            @Suppress("UNCHECKED_CAST")
            return cached.value as List<T>
        }
        val type = TypeToken.getParameterized(List::class.java, clazz).type
        return loadSnapshot<List<T>>(userId, key, type) ?: emptyList()
    }

    inline fun <reified T> loadListSnapshot(userId: Long, key: String): List<T> =
        loadListSnapshot(userId, key, T::class.java)

    override fun <T> updateListSnapshotAsync(
        userId: Long,
        key: String,
        clazz: Class<T>,
        onlyIfPresent: Boolean,
        transform: (List<T>) -> List<T>
    ) {
        val cacheKey = "${userId}_$key"
        var updatedInMemory: List<T>? = null
        var queuedGen = 0L
        var baseGen = 0L

        synchronized(snapshotLock) {
            val entry = snapshotMemoryCache[cacheKey]
            baseGen = snapshotGeneration[cacheKey] ?: 0L
            if (entry != null && entry.value is List<*> && (entry.elementClass == clazz || entry.value.isEmpty())) {
                @Suppress("UNCHECKED_CAST")
                val current = entry.value as List<T>
                if (onlyIfPresent && current.isEmpty()) return
                val updated = transform(current)
                val nextGen = baseGen + 1L
                snapshotGeneration[cacheKey] = nextGen
                snapshotUpdatedAtMs[cacheKey] = System.currentTimeMillis()
                snapshotMemoryCache[cacheKey] = CachedSnapshot(clazz, updated)
                updatedInMemory = updated
                queuedGen = nextGen
            }
        }

        val immediateList = updatedInMemory
        if (immediateList != null) {
            snapshotDiskExecutor.execute {
                if (isLatestGeneration(cacheKey, queuedGen)) {
                    runCatching { writeSnapshotToDisk(cacheKey, gson.toJson(immediateList)) }
                }
            }
            return
        }

        snapshotDiskExecutor.execute {
            runCatching {
                val type = TypeToken.getParameterized(List::class.java, clazz).type
                val diskList = loadSnapshotFromDisk<List<T>>(cacheKey, type) ?: emptyList()
                var targetGen = 0L
                val resultList = synchronized(snapshotLock) {
                    val currentGen = snapshotGeneration[cacheKey] ?: 0L
                    if (currentGen != baseGen) {
                        val existing = snapshotMemoryCache[cacheKey]
                        val currentList = if (existing != null && existing.value is List<*> && (existing.elementClass == clazz || existing.value.isEmpty())) {
                            @Suppress("UNCHECKED_CAST")
                            existing.value as List<T>
                        } else {
                            diskList
                        }
                        if (onlyIfPresent && currentList.isEmpty()) return@synchronized null
                        val updated = transform(currentList)
                        targetGen = currentGen + 1L
                        snapshotGeneration[cacheKey] = targetGen
                        snapshotUpdatedAtMs[cacheKey] = System.currentTimeMillis()
                        snapshotMemoryCache[cacheKey] = CachedSnapshot(clazz, updated)
                        updated
                    } else {
                        if (onlyIfPresent && diskList.isEmpty()) return@synchronized null
                        val updated = transform(diskList)
                        targetGen = baseGen + 1L
                        snapshotGeneration[cacheKey] = targetGen
                        snapshotUpdatedAtMs[cacheKey] = System.currentTimeMillis()
                        snapshotMemoryCache[cacheKey] = CachedSnapshot(clazz, updated)
                        updated
                    }
                } ?: return@runCatching

                if (isLatestGeneration(cacheKey, targetGen)) {
                    writeSnapshotToDisk(cacheKey, gson.toJson(resultList))
                }
            }
        }
    }

    private fun recordMemorySnapshot(cacheKey: String, data: Any, elementClass: Class<*>?): Long =
        synchronized(snapshotLock) {
            val nextGen = (snapshotGeneration[cacheKey] ?: 0L) + 1L
            snapshotGeneration[cacheKey] = nextGen
            snapshotUpdatedAtMs[cacheKey] = System.currentTimeMillis()
            snapshotMemoryCache[cacheKey] = CachedSnapshot(elementClass, data)
            nextGen
        }

    override fun getSnapshotUpdatedAtMs(userId: Long, key: String): Long {
        val cacheKey = "${userId}_$key"
        synchronized(snapshotLock) {
            snapshotUpdatedAtMs[cacheKey]?.let { return it }
        }
        val fromDisk = runCatching {
            readableDatabase.rawQuery(
                "SELECT updated_at FROM cache_snapshots WHERE cache_key = ?",
                arrayOf(cacheKey)
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.toLongOrNull() ?: 0L else 0L
            }
        }.getOrDefault(0L)
        if (fromDisk > 0L) {
            synchronized(snapshotLock) {
                snapshotUpdatedAtMs.putIfAbsent(cacheKey, fromDisk)
            }
        }
        return fromDisk
    }

    private fun isLatestGeneration(cacheKey: String, gen: Long): Boolean =
        synchronized(snapshotLock) { snapshotGeneration[cacheKey] == gen }

    private fun inferListElementClass(data: Any): Class<*>? =
        (data as? List<*>)?.firstOrNull()?.javaClass

    @Suppress("UNCHECKED_CAST")
    private fun <T> matchCachedValue(cached: CachedSnapshot, type: Type): T? {
        if (type is Class<*> && type.isInstance(cached.value)) {
            return cached.value as T
        }
        if (type is ParameterizedType && type.rawType == List::class.java && cached.value is List<*>) {
            val elemType = type.actualTypeArguments.firstOrNull() as? Class<*>
            if (cached.value.isEmpty() || (elemType != null && cached.elementClass == elemType)) {
                return cached.value as T
            }
        }
        return null
    }

    private fun writeSnapshotToDisk(cacheKey: String, jsonData: String) {
        val cv = ContentValues().apply {
            put("cache_key", cacheKey)
            put("json_data", jsonData)
            put("updated_at", System.currentTimeMillis().toString())
        }
        writableDatabase.insertWithOnConflict("cache_snapshots", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun <T> loadSnapshotFromDisk(cacheKey: String, type: Type): T? {
        readableDatabase.rawQuery(
            "SELECT json_data, updated_at FROM cache_snapshots WHERE cache_key = ?",
            arrayOf(cacheKey)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                val raw = cursor.getString(0)
                val updatedAt = cursor.getString(1)?.toLongOrNull() ?: 0L
                if (updatedAt > 0L) {
                    synchronized(snapshotLock) {
                        snapshotUpdatedAtMs.putIfAbsent(cacheKey, updatedAt)
                    }
                }
                return runCatching { gson.fromJson<T>(raw, type) }.getOrNull()
            }
        }
        return null
    }

    override fun enqueueOperation(
        userId: Long,
        clientUuid: String,
        entityType: String,
        action: String,
        serverId: Long?,
        baseVersion: Int?,
        payloadObj: Any,
        displayDtoObj: Any?
    ) {
        if (entityType !in setOf("biaya_produksi", "pemberian_pakan", "catatan")) {
            return
        }
        // Serialisasi JSON dilakukan di luar transaksi SQLite agar write-lock ditahan seminimal mungkin
        val now = System.currentTimeMillis().toString()
        val payloadJson = gson.toJson(payloadObj)
        val displayDtoJson = if (displayDtoObj != null && action != "hapus") gson.toJson(displayDtoObj) else null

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
                put("payload_json", payloadJson)
                put("status", "PENDING")
                putNull("conflict_server_json")
                putNull("error_message")
                put("created_at", now)
            }
            db.insertWithOnConflict("offline_queue", null, cv, SQLiteDatabase.CONFLICT_REPLACE)

            if (displayDtoJson != null) {
                val itemCv = ContentValues().apply {
                    put("client_uuid", clientUuid)
                    put("user_id", userId)
                    put("entity_type", entityType)
                    put("dto_json", displayDtoJson)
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

    override fun getQueueForSync(userId: Long): List<OfflineQueueEntry> {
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

    override fun getConflicts(userId: Long): List<OfflineQueueEntry> {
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

    override fun getPendingCount(userId: Long): Int {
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

    override fun markSyncedAndRemove(clientUuid: String) {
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

    override fun markConflict(clientUuid: String, serverRecordJson: String?, message: String?) {
        val cv = ContentValues().apply {
            put("status", "CONFLICT")
            put("conflict_server_json", serverRecordJson)
            put("error_message", message)
        }
        writableDatabase.update("offline_queue", cv, "client_uuid = ?", arrayOf(clientUuid))
    }

    override fun markFailed(clientUuid: String, message: String?) {
        val cv = ContentValues().apply {
            put("status", "FAILED")
            put("error_message", message)
        }
        writableDatabase.update("offline_queue", cv, "client_uuid = ?", arrayOf(clientUuid))
    }

    override fun <T> getPendingDisplayItems(userId: Long, entityType: String, clazz: Class<T>): List<T> {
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

    override fun getPendingDeletedServerIds(userId: Long, entityType: String): Set<Long> {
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

    override fun findPendingClientUuidByLocalId(userId: Long, entityType: String, localId: Long): String? {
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

    override fun updatePendingCreateOperation(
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

    override fun deletePendingOperation(userId: Long, clientUuid: String) {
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
        private const val DB_VERSION = 3
        val sharedGson: Gson = Gson()
    }
}
