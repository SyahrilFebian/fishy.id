package com.example.fishid.data.sync

import com.example.fishid.data.local.OfflineDatabase
import com.example.fishid.data.local.OfflineQueueEntry
import com.example.fishid.data.local.TokenManager
import com.example.fishid.data.model.SyncOperationDto
import com.example.fishid.data.model.SyncPushRequestDto
import com.example.fishid.data.remote.ApiService
import com.example.fishid.data.remote.safeApiCall
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SyncStatusUi(
    val isOnline: Boolean = true,
    val isSyncing: Boolean = false,
    val pendingCount: Int = 0,
    val conflictCount: Int = 0,
    val conflicts: List<OfflineQueueEntry> = emptyList(),
    val lastSyncMessage: String? = null,
    val lastSyncError: String? = null
)

/**
 * Mengoordinasikan sinkronisasi otomatis & manual untuk antrean offline biaya dan pakan.
 */
class SyncManager(
    private val api: ApiService,
    private val offlineDb: OfflineDatabase,
    private val tokenManager: TokenManager,
    private val connectivityMonitor: ConnectivityMonitor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val _syncState = MutableStateFlow(SyncStatusUi(isOnline = connectivityMonitor.isOnline.value))
    val syncState: StateFlow<SyncStatusUi> = _syncState.asStateFlow()

    var onSyncCompletedCallback: (() -> Unit)? = null

    init {
        refreshQueueCounts()
        scope.launch {
            var wasOffline = !connectivityMonitor.isOnline.value
            connectivityMonitor.isOnline.collectLatest { online ->
                _syncState.value = _syncState.value.copy(isOnline = online)
                if (online && tokenManager.isLoggedIn() && (wasOffline || offlineDb.getPendingCount(tokenManager.getUserId()) > 0)) {
                    syncNow()
                }
                wasOffline = !online
            }
        }
    }

    fun refreshQueueCounts() {
        val userId = tokenManager.getUserId()
        if (userId <= 0L) return
        val pending = offlineDb.getPendingCount(userId)
        val conflicts = offlineDb.getConflicts(userId)
        _syncState.value = _syncState.value.copy(
            isOnline = connectivityMonitor.checkCurrentConnectivity(),
            pendingCount = pending,
            conflictCount = conflicts.size,
            conflicts = conflicts
        )
    }

    fun triggerSyncAsync(notifyWhenEmpty: Boolean = false) {
        scope.launch { syncNow(notifyWhenEmpty = notifyWhenEmpty) }
    }

    fun retryIfPendingOrErrored() {
        val userId = tokenManager.getUserId()
        if (userId <= 0L || !tokenManager.isLoggedIn()) return
        connectivityMonitor.refreshState()
        val shouldRetry = offlineDb.getPendingCount(userId) > 0 || !_syncState.value.lastSyncError.isNullOrBlank()
        if (shouldRetry && connectivityMonitor.checkCurrentConnectivity()) {
            scope.launch { syncNow() }
        }
    }

    suspend fun syncNow(notifyWhenEmpty: Boolean = false): Boolean = mutex.withLock {
        val userId = tokenManager.getUserId()
        if (userId <= 0L || !tokenManager.isLoggedIn()) return false
        connectivityMonitor.refreshState()
        val queue = offlineDb.getQueueForSync(userId)
        if (queue.isEmpty()) {
            val pullResult = pullLatestSnapshot(userId)
            refreshQueueCounts()
            pullResult.onSuccess {
                _syncState.value = _syncState.value.copy(
                    isSyncing = false,
                    lastSyncError = null
                )
                if (notifyWhenEmpty) {
                    onSyncCompletedCallback?.invoke()
                }
                return true
            }.onFailure { err ->
                _syncState.value = _syncState.value.copy(
                    isSyncing = false,
                    lastSyncError = err.message ?: "Tidak dapat terhubung ke server Laravel"
                )
                return false
            }
            return false
        }

        _syncState.value = _syncState.value.copy(
            isSyncing = true,
            lastSyncError = null,
            lastSyncMessage = "Menyinkronkan ${queue.size} data..."
        )

        val operations = queue.mapNotNull { entry ->
            runCatching {
                SyncOperationDto(
                    clientUuid = entry.clientUuid,
                    entityType = entry.entityType,
                    action = entry.action,
                    serverId = entry.serverId,
                    baseVersion = entry.baseVersion,
                    payload = JsonParser.parseString(entry.payloadJson).asJsonObject
                )
            }.getOrNull()
        }

        val pushResult = safeApiCall { api.syncPush(SyncPushRequestDto(operations)) }
        var syncedCount = 0
        var conflictFound = 0

        pushResult.onSuccess { resp ->
            resp.results.forEach { res ->
                when (res.status) {
                    "tersinkron", "diduplikasi", "selesai_server", "tidak_ditemukan" -> {
                        offlineDb.markSyncedAndRemove(res.clientUuid)
                        syncedCount++
                    }
                    "konflik" -> {
                        offlineDb.markConflict(res.clientUuid, res.serverRecord?.toString(), res.message)
                        conflictFound++
                    }
                    else -> {
                        offlineDb.markFailed(res.clientUuid, res.message ?: "Gagal sinkron")
                    }
                }
            }
            pullLatestSnapshot(userId)
            refreshQueueCounts()
            _syncState.value = _syncState.value.copy(
                isSyncing = false,
                lastSyncMessage = when {
                    conflictFound > 0 -> "$syncedCount tersinkron, $conflictFound konflik perlu konfirmasi"
                    syncedCount > 0 -> "Sinkronisasi berhasil ($syncedCount data)"
                    else -> "Sinkronisasi selesai"
                },
                lastSyncError = null
            )
            onSyncCompletedCallback?.invoke()
            return true
        }.onFailure { err ->
            refreshQueueCounts()
            _syncState.value = _syncState.value.copy(
                isSyncing = false,
                lastSyncError = err.message ?: "Sinkronisasi gagal, data tetap tersimpan lokal"
            )
            return false
        }
        return false
    }

    suspend fun resolveConflict(entry: OfflineQueueEntry, useLocalVersion: Boolean) = mutex.withLock {
        val userId = tokenManager.getUserId()
        if (userId <= 0L) return@withLock

        if (!useLocalVersion) {
            offlineDb.markSyncedAndRemove(entry.clientUuid)
            pullLatestSnapshot(userId)
            refreshQueueCounts()
            _syncState.value = _syncState.value.copy(lastSyncMessage = "Konflik diselesaikan dengan data server")
            onSyncCompletedCallback?.invoke()
            return@withLock
        }

        val payloadObj = JsonParser.parseString(entry.payloadJson).asJsonObject
        val op = SyncOperationDto(
            clientUuid = entry.clientUuid,
            entityType = entry.entityType,
            action = entry.action,
            serverId = entry.serverId,
            baseVersion = entry.baseVersion,
            resolution = "menang_perangkat",
            payload = payloadObj
        )
        safeApiCall { api.syncPush(SyncPushRequestDto(listOf(op))) }
            .onSuccess { resp ->
                val result = resp.results.firstOrNull()
                if (result != null && result.status !in setOf("tersinkron", "diduplikasi", "selesai_server", "tidak_ditemukan")) {
                    val errMsg = result.message ?: "Gagal menyelesaikan konflik (${result.status})"
                    if (result.status == "konflik") {
                        offlineDb.markConflict(entry.clientUuid, result.serverRecord?.toString(), errMsg)
                    } else {
                        offlineDb.markFailed(entry.clientUuid, errMsg)
                    }
                    refreshQueueCounts()
                    _syncState.value = _syncState.value.copy(lastSyncError = errMsg)
                } else {
                    offlineDb.markSyncedAndRemove(entry.clientUuid)
                    pullLatestSnapshot(userId)
                    refreshQueueCounts()
                    _syncState.value = _syncState.value.copy(
                        lastSyncMessage = "Konflik diselesaikan dengan data perangkat",
                        lastSyncError = null
                    )
                    onSyncCompletedCallback?.invoke()
                }
            }
            .onFailure { err ->
                _syncState.value = _syncState.value.copy(lastSyncError = err.message)
            }
    }

    suspend fun pullLatestSnapshot(userId: Long): Result<Unit> {
        return safeApiCall { api.syncPull() }.map { snap ->
            offlineDb.saveSnapshot(userId, "locations", snap.locations)
            offlineDb.saveSnapshot(userId, "ponds", snap.ponds)
            offlineDb.saveSnapshot(userId, "cycles", snap.cycles)
            offlineDb.saveSnapshot(userId, "costs", snap.costs)
            offlineDb.saveSnapshot(userId, "feedings", snap.feedings)
            offlineDb.saveSnapshot(userId, "harvests", snap.harvests)
            offlineDb.saveSnapshot(userId, "notes", snap.notes)
            safeApiCall { api.getDashboardSummary() }.onSuccess { dash ->
                offlineDb.saveSnapshot(userId, "dashboard", dash)
            }
        }
    }
}
