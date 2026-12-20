package com.example.fishid.data.sync

import com.example.fishid.data.local.OfflineQueueEntry
import com.example.fishid.data.local.OfflineStore
import com.example.fishid.data.local.SyncSessionProvider
import com.example.fishid.data.model.SyncOperationDto
import com.example.fishid.data.model.SyncPushRequestDto
import com.example.fishid.data.remote.ApiService
import com.example.fishid.data.remote.safeApiCall
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class SyncTrigger {
    STARTUP,
    NETWORK_RESTORED,
    FOREGROUND_RESUME,
    MANUAL,
    POST_MUTATION,
    BACKGROUND_WORKER
}

enum class SyncIndicatorState {
    SYNCING,
    SYNCED,
    WAITING_ONLINE,
    PENDING_LOCAL,
    FAILED
}

data class SyncStatusUi(
    val isOnline: Boolean = true,
    val isSyncing: Boolean = false,
    val pendingCount: Int = 0,
    val conflictCount: Int = 0,
    val conflicts: List<OfflineQueueEntry> = emptyList(),
    val lastSyncMessage: String? = null,
    val lastSyncError: String? = null,
    val lastSyncedAtMs: Long = 0L,
    val showSyncedIndicator: Boolean = false
) {
    fun indicatorState(): SyncIndicatorState = when {
        conflictCount > 0 || !lastSyncError.isNullOrBlank() -> SyncIndicatorState.FAILED
        isSyncing -> SyncIndicatorState.SYNCING
        !isOnline -> SyncIndicatorState.WAITING_ONLINE
        pendingCount > 0 -> SyncIndicatorState.PENDING_LOCAL
        else -> SyncIndicatorState.SYNCED
    }
}

interface SyncQueueNotifier {
    fun refreshQueueCounts()
}

/**
 * Mengoordinasikan sinkronisasi otomatis & manual untuk antrean offline dan snapshot data.
 */
class SyncManager(
    private val api: ApiService,
    private val offlineDb: OfflineStore,
    private val tokenManager: SyncSessionProvider,
    private val connectivityMonitor: ConnectivityObserver,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) : SyncQueueNotifier {
    companion object {
        internal const val FOREGROUND_SYNC_COOLDOWN_MS = 120_000L
        internal const val MIN_PULL_COOLDOWN_MS = 30_000L
        internal const val WORKER_MIN_PULL_INTERVAL_MS = 15 * 60_000L
        private const val SYNCED_BANNER_DURATION_MS = 2_800L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val _syncState = MutableStateFlow(SyncStatusUi(isOnline = connectivityMonitor.isOnline.value))
    val syncState: StateFlow<SyncStatusUi> = _syncState.asStateFlow()

    private val _syncCompletedSeq = MutableStateFlow(0L)
    val syncCompletedSeq: StateFlow<Long> = _syncCompletedSeq.asStateFlow()

    var onSyncCompletedCallback: (() -> Unit)? = null
    var onPendingQueueDetected: (() -> Unit)? = null

    private val appStartedAtMs: Long = clockMs()

    @Volatile
    private var lastPullAtMs: Long = 0L

    @Volatile
    private var lastSnapshotUserId: Long = -1L

    @Volatile
    private var lastSnapshotFingerprint: Int? = null

    @Volatile
    private var syncInFlight: Boolean = false

    private var syncedBadgeJob: Job? = null

    private fun nowMs(): Long = clockMs()

    init {
        refreshQueueCounts()
        scope.launch {
            var initialized = false
            var wasOffline = !connectivityMonitor.isOnline.value
            connectivityMonitor.isOnline.collectLatest { online ->
                _syncState.value = _syncState.value.copy(isOnline = online)
                if (!initialized) {
                    initialized = true
                    wasOffline = !online
                    val userId = tokenManager.getUserId()
                    if (online && tokenManager.isLoggedIn() && userId > 0L && offlineDb.getPendingCount(userId) > 0) {
                        syncNow(notifyWhenEmpty = false, trigger = SyncTrigger.STARTUP)
                    }
                    return@collectLatest
                }
                val previouslyOffline = wasOffline
                wasOffline = !online
                val userId = tokenManager.getUserId()
                if (online && tokenManager.isLoggedIn() && userId > 0L) {
                    val pending = offlineDb.getPendingCount(userId)
                    val hasPriorError = !_syncState.value.lastSyncError.isNullOrBlank()
                    if (previouslyOffline && (pending > 0 || hasPriorError || (nowMs() - lastPullAtMs) >= MIN_PULL_COOLDOWN_MS)) {
                        syncNow(
                            notifyWhenEmpty = pending > 0 || hasPriorError,
                            trigger = SyncTrigger.NETWORK_RESTORED,
                            forcePull = true,
                            showProgressForEmptyQueue = pending > 0 || hasPriorError
                        )
                    } else if (pending > 0) {
                        syncNow(notifyWhenEmpty = false, trigger = SyncTrigger.POST_MUTATION)
                    }
                }
            }
        }
    }

    override fun refreshQueueCounts() {
        scope.launch { refreshQueueCountsNow() }
    }

    private fun refreshQueueCountsNow() {
        val userId = tokenManager.getUserId()
        if (userId <= 0L) return
        val pending = offlineDb.getPendingCount(userId)
        val conflicts = offlineDb.getConflicts(userId)
        val isOnline = connectivityMonitor.checkCurrentConnectivity()
        _syncState.value = _syncState.value.copy(
            isOnline = isOnline,
            pendingCount = pending,
            conflictCount = conflicts.size,
            conflicts = conflicts
        )
        if (pending > 0) {
            onPendingQueueDetected?.invoke()
        }
    }

    private fun showTransientSyncedIndicator(message: String) {
        syncedBadgeJob?.cancel()
        val now = nowMs()
        _syncState.value = _syncState.value.copy(
            isSyncing = false,
            lastSyncError = null,
            lastSyncMessage = message,
            lastSyncedAtMs = now,
            showSyncedIndicator = true
        )
        syncedBadgeJob = scope.launch {
            delay(SYNCED_BANNER_DURATION_MS)
            _syncState.value = _syncState.value.copy(showSyncedIndicator = false)
        }
    }

    fun triggerStartupSyncIfNeeded() {
        scope.launch {
            val userId = tokenManager.getUserId()
            if (userId <= 0L || !tokenManager.isLoggedIn() || syncInFlight) return@launch
            connectivityMonitor.refreshState()
            if (!connectivityMonitor.checkCurrentConnectivity()) {
                refreshQueueCountsNow()
                return@launch
            }
            val hasPendingOrError = offlineDb.getPendingCount(userId) > 0 ||
                !_syncState.value.lastSyncError.isNullOrBlank()
            if (hasPendingOrError) {
                syncNow(notifyWhenEmpty = true, trigger = SyncTrigger.STARTUP)
            }
        }
    }

    fun triggerSyncAsync(notifyWhenEmpty: Boolean = true) {
        scope.launch {
            syncNow(
                notifyWhenEmpty = notifyWhenEmpty,
                trigger = SyncTrigger.MANUAL,
                forcePull = true,
                showProgressForEmptyQueue = true
            )
        }
    }

    fun retryIfPendingOrErrored() {
        onAppForegrounded()
    }

    fun onAppForegrounded() {
        scope.launch {
            val userId = tokenManager.getUserId()
            if (userId <= 0L || !tokenManager.isLoggedIn() || syncInFlight) return@launch
            connectivityMonitor.refreshState()
            refreshQueueCountsNow()
            if (!connectivityMonitor.checkCurrentConnectivity()) return@launch
            val hasPending = offlineDb.getPendingCount(userId) > 0
            val hasError = !_syncState.value.lastSyncError.isNullOrBlank()
            // Hanya sinkron penuh saat kembali ke foreground jika ada antrean tertunda atau error sebelumnya.
            if (hasPending || hasError) {
                syncNow(
                    notifyWhenEmpty = true,
                    trigger = SyncTrigger.FOREGROUND_RESUME,
                    forcePull = true,
                    showProgressForEmptyQueue = true
                )
            }
        }
    }

    suspend fun syncFromBackgroundWorker(): Boolean {
        val userId = tokenManager.getUserId()
        if (userId <= 0L || !tokenManager.isLoggedIn()) return true
        if (syncInFlight) return true
        connectivityMonitor.refreshState()
        if (!connectivityMonitor.checkCurrentConnectivity()) return false
        val hasPending = offlineDb.getPendingCount(userId) > 0
        val hasError = !_syncState.value.lastSyncError.isNullOrBlank()
        val now = nowMs()
        val referenceMs = if (lastPullAtMs > 0L) lastPullAtMs else appStartedAtMs
        val tooSoonForPull = (now - referenceMs) < WORKER_MIN_PULL_INTERVAL_MS
        if (!hasPending && !hasError && tooSoonForPull) {
            return true
        }
        return syncNow(
            notifyWhenEmpty = hasPending || hasError,
            trigger = SyncTrigger.BACKGROUND_WORKER,
            forcePull = hasPending || hasError,
            showProgressForEmptyQueue = false
        )
    }

    suspend fun syncNow(
        notifyWhenEmpty: Boolean = false,
        trigger: SyncTrigger = SyncTrigger.MANUAL,
        forcePull: Boolean = false,
        showProgressForEmptyQueue: Boolean = (trigger == SyncTrigger.MANUAL)
    ): Boolean = withContext(Dispatchers.IO) {
        if (syncInFlight && trigger != SyncTrigger.MANUAL) {
            return@withContext true
        }
        mutex.withLock {
            syncInFlight = true
            try {
                val userId = tokenManager.getUserId()
                if (userId <= 0L || !tokenManager.isLoggedIn()) return@withLock false
                connectivityMonitor.refreshState()
                if (!connectivityMonitor.checkCurrentConnectivity()) {
                    refreshQueueCountsNow()
                    _syncState.value = _syncState.value.copy(
                        isOnline = false,
                        isSyncing = false,
                        showSyncedIndicator = false
                    )
                    return@withLock false
                }

                val queue = offlineDb.getQueueForSync(userId)
                if (queue.isEmpty()) {
                    if (!forcePull && trigger != SyncTrigger.MANUAL &&
                        lastPullAtMs > 0L && (nowMs() - lastPullAtMs) < MIN_PULL_COOLDOWN_MS
                    ) {
                        refreshQueueCountsNow()
                        return@withLock true
                    }
                    if (showProgressForEmptyQueue) {
                        _syncState.value = _syncState.value.copy(
                            isOnline = true,
                            isSyncing = true,
                            lastSyncError = null,
                            showSyncedIndicator = false,
                            lastSyncMessage = "Menyinkronkan data terbaru..."
                        )
                    }
                    val pullResult = pullLatestSnapshotWithChangeCheck(userId)
                    refreshQueueCountsNow()
                    pullResult.onSuccess { snapshotChanged ->
                        lastPullAtMs = nowMs()
                        if (showProgressForEmptyQueue) {
                            showTransientSyncedIndicator("Tersinkronisasi • Data terbaru dari server")
                        } else {
                            _syncState.value = _syncState.value.copy(
                                isSyncing = false,
                                lastSyncError = null
                            )
                        }
                        if (snapshotChanged || trigger == SyncTrigger.MANUAL) {
                            _syncCompletedSeq.value += 1L
                            onSyncCompletedCallback?.invoke()
                        }
                    }.onFailure { err ->
                        _syncState.value = _syncState.value.copy(
                            isSyncing = false,
                            showSyncedIndicator = false,
                            lastSyncError = err.message ?: "Tidak dapat terhubung ke server Laravel"
                        )
                    }
                    return@withLock pullResult.isSuccess
                }

                _syncState.value = _syncState.value.copy(
                    isOnline = true,
                    isSyncing = true,
                    showSyncedIndicator = false,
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
                    val pullChanged = pullLatestSnapshotWithChangeCheck(userId).getOrDefault(false)
                    refreshQueueCountsNow()
                    lastPullAtMs = nowMs()
                    if (conflictFound > 0) {
                        _syncState.value = _syncState.value.copy(
                            isSyncing = false,
                            showSyncedIndicator = false,
                            lastSyncMessage = "$syncedCount tersinkron, $conflictFound konflik perlu konfirmasi",
                            lastSyncError = null
                        )
                    } else {
                        val msg = if (syncedCount > 0) {
                            "Tersinkronisasi ($syncedCount perubahan lokal)"
                        } else {
                            "Tersinkronisasi"
                        }
                        showTransientSyncedIndicator(msg)
                    }
                    if (syncedCount > 0 || pullChanged) {
                        _syncCompletedSeq.value += 1L
                        onSyncCompletedCallback?.invoke()
                    }
                    return@withLock true
                }.onFailure { err ->
                    refreshQueueCountsNow()
                    _syncState.value = _syncState.value.copy(
                        isSyncing = false,
                        showSyncedIndicator = false,
                        lastSyncError = err.message ?: "Sinkronisasi gagal, data tetap tersimpan lokal"
                    )
                    return@withLock false
                }
                false
            } finally {
                syncInFlight = false
            }
        }
    }

    suspend fun resolveConflict(entry: OfflineQueueEntry, useLocalVersion: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val userId = tokenManager.getUserId()
            if (userId <= 0L) return@withLock

            if (!useLocalVersion) {
                offlineDb.markSyncedAndRemove(entry.clientUuid)
                pullLatestSnapshot(userId)
                refreshQueueCountsNow()
                lastPullAtMs = nowMs()
                showTransientSyncedIndicator("Konflik diselesaikan dengan data server")
                _syncCompletedSeq.value += 1L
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
                        refreshQueueCountsNow()
                        _syncState.value = _syncState.value.copy(lastSyncError = errMsg)
                    } else {
                        offlineDb.markSyncedAndRemove(entry.clientUuid)
                        pullLatestSnapshot(userId)
                        refreshQueueCountsNow()
                        _syncState.value = _syncState.value.copy(
                            lastSyncMessage = "Konflik diselesaikan dengan data perangkat",
                            lastSyncError = null
                        )
                        _syncCompletedSeq.value += 1L
                        onSyncCompletedCallback?.invoke()
                    }
                }
                .onFailure { err ->
                    _syncState.value = _syncState.value.copy(lastSyncError = err.message)
                }
        }
    }

    suspend fun pullLatestSnapshot(userId: Long): Result<Unit> =
        pullLatestSnapshotWithChangeCheck(userId).map { }

    private suspend fun pullLatestSnapshotWithChangeCheck(userId: Long): Result<Boolean> {
        return safeApiCall { api.syncPull() }.map { snap ->
            offlineDb.saveSnapshot(userId, "locations", snap.locations)
            val validPonds = snap.ponds.filter { it.id > 0L }
            if (validPonds.isNotEmpty() || snap.ponds.isEmpty()) {
                offlineDb.saveSnapshot(userId, "ponds", validPonds)
            }
            offlineDb.saveSnapshot(userId, "cycles", snap.cycles)
            offlineDb.saveSnapshot(userId, "costs", snap.costs)
            offlineDb.saveSnapshot(userId, "feedings", snap.feedings)
            offlineDb.saveSnapshot(userId, "harvests", snap.harvests)
            offlineDb.saveSnapshot(userId, "notes", snap.notes)
            var dashboardDigest = 0
            safeApiCall { api.getDashboardSummary() }.onSuccess { dash ->
                offlineDb.saveSnapshot(userId, "dashboard", dash)
                dashboardDigest = dash.hashCode()
            }
            val newFingerprint = 31 * snap.copy(serverTime = "").hashCode() + dashboardDigest
            val changed = lastSnapshotUserId != userId || lastSnapshotFingerprint != newFingerprint
            lastSnapshotUserId = userId
            lastSnapshotFingerprint = newFingerprint
            changed
        }
    }
}
