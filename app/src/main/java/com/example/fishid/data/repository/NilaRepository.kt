package com.example.fishid.data.repository

import com.example.fishid.data.local.OfflineDatabase
import com.example.fishid.data.local.TokenManager
import com.example.fishid.data.model.*
import com.example.fishid.data.remote.ApiNetworkException
import com.example.fishid.data.remote.ApiService
import com.example.fishid.data.remote.safeApiCall
import com.example.fishid.data.sync.ConnectivityMonitor
import com.example.fishid.data.sync.SyncManager
import com.google.gson.reflect.TypeToken
import java.util.UUID
import kotlin.math.abs

data class QueryFilter(
    val locationId: Long? = null,
    val pondId: Long? = null,
    val cycleId: Long? = null,
    val category: String? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val search: String? = null
) {
    fun cleanSearch(): String? = search?.trim()?.takeIf { it.isNotEmpty() }
    fun cleanStart(): String? = startDate?.trim()?.takeIf { it.isNotEmpty() }
    fun cleanEnd(): String? = endDate?.trim()?.takeIf { it.isNotEmpty() }
    fun cleanCategory(): String? = category?.trim()?.takeIf { it.isNotEmpty() }
}

class NilaRepository(
    private val api: ApiService,
    private val offlineDb: OfflineDatabase,
    private val tokenManager: TokenManager,
    private val connectivityMonitor: ConnectivityMonitor,
    val syncManager: SyncManager
) {
    private val userId: Long get() = tokenManager.getUserId()

    private fun isNetworkError(t: Throwable): Boolean = t is ApiNetworkException

    private fun nextOfflineLocalId(): Long = -abs(System.nanoTime())

    private fun lookupCycleMeta(cycleId: Long): CycleDto? =
        offlineDb.loadListSnapshot<CycleDto>(userId, "cycles").find { it.id == cycleId }

    private fun lookupPondName(pondId: Long?): String? =
        pondId?.let { id -> offlineDb.loadListSnapshot<PondDto>(userId, "ponds").find { it.id == id }?.name }

    private fun <T> mergePendingAndRemote(
        pending: List<T>,
        remote: List<T>,
        deletedServerIds: Set<Long>,
        idOf: (T) -> Long
    ): List<T> {
        val visiblePending = pending.filter { idOf(it) !in deletedServerIds }
        val pendingIds = visiblePending.map(idOf).toHashSet()
        val visibleRemote = remote.filter { idOf(it) !in deletedServerIds && idOf(it) !in pendingIds }
        return visiblePending + visibleRemote
    }

    // --- Lokasi Budidaya ---
    suspend fun getLocations(search: String? = null): Result<List<LocationDto>> {
        val result = safeApiCall { api.getLocations(search?.trim()?.takeIf { it.isNotEmpty() }) }
        result.onSuccess { if (search.isNullOrBlank()) offlineDb.saveSnapshot(userId, "locations", it) }
        return result.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val cached = offlineDb.loadListSnapshot<LocationDto>(userId, "locations")
            val q = search?.trim()?.lowercase().orEmpty()
            if (q.isEmpty()) cached else cached.filter { it.name.lowercase().contains(q) }
        }
    }

    suspend fun createLocation(request: LocationRequest): Result<LocationDto> =
        safeApiCall { api.createLocation(request) }

    suspend fun updateLocation(id: Long, request: LocationRequest): Result<LocationDto> =
        safeApiCall { api.updateLocation(id, request) }

    suspend fun deleteLocation(id: Long): Result<Unit> =
        safeApiCall { api.deleteLocation(id) }

    // --- Kolam ---
    suspend fun getPonds(locationId: Long? = null, search: String? = null): Result<List<PondDto>> {
        val result = safeApiCall { api.getPonds(locationId, search?.trim()?.takeIf { it.isNotEmpty() }) }
        result.onSuccess { if (locationId == null && search.isNullOrBlank()) offlineDb.saveSnapshot(userId, "ponds", it) }
        return result.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val cached = offlineDb.loadListSnapshot<PondDto>(userId, "ponds")
            val q = search?.trim()?.lowercase().orEmpty()
            cached.filter { p ->
                (locationId == null || p.locationId == locationId) &&
                    (q.isEmpty() || p.name.lowercase().contains(q) || p.code.lowercase().contains(q))
            }
        }
    }

    suspend fun createPond(request: PondRequest): Result<PondDto> =
        safeApiCall { api.createPond(request) }

    suspend fun updatePond(id: Long, request: PondRequest): Result<PondDto> =
        safeApiCall { api.updatePond(id, request) }

    suspend fun deletePond(id: Long): Result<Unit> =
        safeApiCall { api.deletePond(id) }

    // --- Siklus Budidaya & Perbandingan ---
    suspend fun getCycles(filter: QueryFilter = QueryFilter(), status: String? = null): Result<List<CycleDto>> {
        val result = safeApiCall {
            api.getCycles(filter.locationId, filter.pondId, status, filter.cleanSearch())
        }
        result.onSuccess {
            if (filter == QueryFilter() && status == null) offlineDb.saveSnapshot(userId, "cycles", it)
        }
        return result.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val cached = offlineDb.loadListSnapshot<CycleDto>(userId, "cycles")
            val q = filter.cleanSearch()?.lowercase().orEmpty()
            cached.filter { c ->
                (filter.locationId == null || c.locationId == filter.locationId) &&
                    (filter.pondId == null || c.pondId == filter.pondId) &&
                    (status == null || c.status == status) &&
                    (q.isEmpty() || c.cycleCode.lowercase().contains(q) || c.name.lowercase().contains(q))
            }
        }
    }

    suspend fun compareCycles(
        cycleIds: List<Long> = emptyList(),
        locationId: Long? = null,
        pondId: Long? = null
    ): Result<List<CycleComparisonDto>> = safeApiCall {
        val idsParam = cycleIds.takeIf { it.isNotEmpty() }?.joinToString(",")
        api.compareCycles(idsParam, locationId, pondId)
    }

    suspend fun createCycle(request: CycleRequest): Result<CycleDto> =
        safeApiCall { api.createCycle(request) }

    suspend fun updateCycle(id: Long, request: CycleRequest): Result<CycleDto> =
        safeApiCall { api.updateCycle(id, request) }

    suspend fun updateCycleStatus(id: Long, status: String, endDate: String? = null): Result<CycleDto> =
        safeApiCall { api.updateCycleStatus(id, CycleStatusRequest(status, endDate)) }

    suspend fun deleteCycle(id: Long): Result<Unit> =
        safeApiCall { api.deleteCycle(id) }

    // --- Biaya Produksi (Mendukung Mode Offline) ---
    suspend fun getCosts(filter: QueryFilter = QueryFilter()): Result<List<ProductionCostDto>> {
        val pending = offlineDb.getPendingDisplayItems(userId, "biaya_produksi", ProductionCostDto::class.java)
            .map { it.copy(isPendingSync = true) }
        val deletedIds = offlineDb.getPendingDeletedServerIds(userId, "biaya_produksi")

        val result = safeApiCall {
            api.getCosts(
                filter.locationId, filter.pondId, filter.cycleId,
                filter.cleanCategory(), filter.cleanStart(), filter.cleanEnd(), filter.cleanSearch()
            )
        }
        result.onSuccess {
            if (filter == QueryFilter()) offlineDb.saveSnapshot(userId, "costs", it)
        }
        return result.map { serverList ->
            val filteredPending = filterCostsLocal(pending, filter)
            mergePendingAndRemote(filteredPending, serverList, deletedIds) { it.id }
        }.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val cached = offlineDb.loadListSnapshot<ProductionCostDto>(userId, "costs")
            val merged = mergePendingAndRemote(pending, cached, deletedIds) { it.id }
            filterCostsLocal(merged, filter)
        }
    }

    private fun filterCostsLocal(list: List<ProductionCostDto>, f: QueryFilter): List<ProductionCostDto> {
        val q = f.cleanSearch()?.lowercase().orEmpty()
        return list.filter { c ->
            (f.cycleId == null || c.cycleId == f.cycleId) &&
                (f.pondId == null || c.pondId == f.pondId) &&
                (f.locationId == null || c.locationId == f.locationId) &&
                (f.cleanCategory() == null || c.category == f.cleanCategory()) &&
                (f.cleanStart() == null || c.costDate >= f.cleanStart()!!) &&
                (f.cleanEnd() == null || c.costDate <= f.cleanEnd()!!) &&
                (q.isEmpty() || c.itemName.lowercase().contains(q) || (c.notes ?: "").lowercase().contains(q))
        }
    }

    suspend fun createCost(request: ProductionCostRequest): Result<ProductionCostDto> {
        val clientUuid = request.clientUuid ?: UUID.randomUUID().toString()
        val reqWithUuid = request.copy(clientUuid = clientUuid)
        val cyc = lookupCycleMeta(request.cycleId)
        val offlineDto = ProductionCostDto(
            id = nextOfflineLocalId(),
            cycleId = request.cycleId,
            cycleCode = cyc?.cycleCode,
            cycleName = cyc?.name,
            pondId = cyc?.pondId,
            pondName = cyc?.pondName,
            locationId = cyc?.locationId,
            locationName = cyc?.locationName,
            costDate = request.costDate,
            category = request.category,
            itemName = request.itemName,
            quantity = request.quantity,
            unit = request.unit,
            unitPrice = request.unitPrice,
            totalAmount = request.quantity * request.unitPrice,
            notes = request.notes,
            clientUuid = clientUuid,
            version = 1,
            isPendingSync = true
        )

        if (!connectivityMonitor.checkCurrentConnectivity()) {
            offlineDb.enqueueOperation(userId, clientUuid, "biaya_produksi", "buat", null, null, reqWithUuid, offlineDto)
            syncManager.refreshQueueCounts()
            return Result.success(offlineDto)
        }

        val remote = safeApiCall { api.createCost(reqWithUuid) }
        return remote.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            offlineDb.enqueueOperation(userId, clientUuid, "biaya_produksi", "buat", null, null, reqWithUuid, offlineDto)
            syncManager.refreshQueueCounts()
            offlineDto
        }
    }

    suspend fun updateCost(id: Long, request: ProductionCostRequest, baseVersion: Int = 1): Result<ProductionCostDto> {
        if (id < 0) {
            val existingUuid = offlineDb.findPendingClientUuidByLocalId(userId, "biaya_produksi", id)
                ?: request.clientUuid
                ?: UUID.randomUUID().toString()
            val reqWithUuid = request.copy(clientUuid = existingUuid)
            val cyc = lookupCycleMeta(request.cycleId)
            val dto = ProductionCostDto(
                id = id, cycleId = request.cycleId, cycleCode = cyc?.cycleCode, cycleName = cyc?.name,
                pondId = cyc?.pondId, pondName = cyc?.pondName, locationId = cyc?.locationId,
                locationName = cyc?.locationName, costDate = request.costDate, category = request.category,
                itemName = request.itemName, quantity = request.quantity, unit = request.unit,
                unitPrice = request.unitPrice, totalAmount = request.quantity * request.unitPrice,
                notes = request.notes, clientUuid = existingUuid, version = 1, isPendingSync = true
            )
            offlineDb.updatePendingCreateOperation(userId, existingUuid, "biaya_produksi", reqWithUuid, dto)
            syncManager.refreshQueueCounts()
            return Result.success(dto)
        }
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            val clientUuid = UUID.randomUUID().toString()
            val cyc = lookupCycleMeta(request.cycleId)
            val dto = ProductionCostDto(
                id = id, cycleId = request.cycleId, cycleCode = cyc?.cycleCode, cycleName = cyc?.name,
                pondId = cyc?.pondId, pondName = cyc?.pondName, locationId = cyc?.locationId,
                locationName = cyc?.locationName, costDate = request.costDate, category = request.category,
                itemName = request.itemName, quantity = request.quantity, unit = request.unit,
                unitPrice = request.unitPrice, totalAmount = request.quantity * request.unitPrice,
                notes = request.notes, clientUuid = clientUuid, version = baseVersion, isPendingSync = true
            )
            offlineDb.enqueueOperation(userId, clientUuid, "biaya_produksi", "ubah", id, baseVersion, request, dto)
            syncManager.refreshQueueCounts()
            return Result.success(dto)
        }
        val remote = safeApiCall { api.updateCost(id, request) }
        return remote.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val clientUuid = UUID.randomUUID().toString()
            val cyc = lookupCycleMeta(request.cycleId)
            val dto = ProductionCostDto(
                id = id, cycleId = request.cycleId, cycleCode = cyc?.cycleCode, cycleName = cyc?.name,
                pondId = cyc?.pondId, pondName = cyc?.pondName, locationId = cyc?.locationId,
                locationName = cyc?.locationName, costDate = request.costDate, category = request.category,
                itemName = request.itemName, quantity = request.quantity, unit = request.unit,
                unitPrice = request.unitPrice, totalAmount = request.quantity * request.unitPrice,
                notes = request.notes, clientUuid = clientUuid, version = baseVersion, isPendingSync = true
            )
            offlineDb.enqueueOperation(userId, clientUuid, "biaya_produksi", "ubah", id, baseVersion, request, dto)
            syncManager.refreshQueueCounts()
            dto
        }
    }

    suspend fun deleteCost(id: Long): Result<Unit> {
        if (id < 0) {
            val existingUuid = offlineDb.findPendingClientUuidByLocalId(userId, "biaya_produksi", id)
            if (existingUuid != null) {
                offlineDb.deletePendingOperation(userId, existingUuid)
                syncManager.refreshQueueCounts()
            }
            return Result.success(Unit)
        }
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            offlineDb.enqueueOperation(userId, UUID.randomUUID().toString(), "biaya_produksi", "hapus", id, null, emptyMap<String, Any>())
            syncManager.refreshQueueCounts()
            return Result.success(Unit)
        }
        val remote = safeApiCall { api.deleteCost(id) }
        return remote.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            offlineDb.enqueueOperation(userId, UUID.randomUUID().toString(), "biaya_produksi", "hapus", id, null, emptyMap<String, Any>())
            syncManager.refreshQueueCounts()
            Unit
        }
    }

    // --- Pemberian Pakan (Mendukung Mode Offline) ---
    suspend fun getFeedings(filter: QueryFilter = QueryFilter()): Result<List<FeedingDto>> {
        val pending = offlineDb.getPendingDisplayItems(userId, "pemberian_pakan", FeedingDto::class.java)
            .map { it.copy(isPendingSync = true) }
        val deletedIds = offlineDb.getPendingDeletedServerIds(userId, "pemberian_pakan")

        val result = safeApiCall {
            api.getFeedings(
                filter.locationId, filter.pondId, filter.cycleId,
                filter.cleanStart(), filter.cleanEnd(), filter.cleanSearch()
            )
        }
        result.onSuccess { if (filter == QueryFilter()) offlineDb.saveSnapshot(userId, "feedings", it) }
        return result.map { serverList ->
            val filteredPending = filterFeedingsLocal(pending, filter)
            mergePendingAndRemote(filteredPending, serverList, deletedIds) { it.id }
        }.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val cached = offlineDb.loadListSnapshot<FeedingDto>(userId, "feedings")
            val merged = mergePendingAndRemote(pending, cached, deletedIds) { it.id }
            filterFeedingsLocal(merged, filter)
        }
    }

    private fun filterFeedingsLocal(list: List<FeedingDto>, f: QueryFilter): List<FeedingDto> {
        val q = f.cleanSearch()?.lowercase().orEmpty()
        return list.filter { item ->
            (f.cycleId == null || item.cycleId == f.cycleId) &&
                (f.pondId == null || item.pondId == f.pondId) &&
                (f.locationId == null || item.locationId == f.locationId) &&
                (f.cleanStart() == null || item.feedDate >= f.cleanStart()!!) &&
                (f.cleanEnd() == null || item.feedDate <= f.cleanEnd()!!) &&
                (q.isEmpty() || item.feedType.lowercase().contains(q) || (item.notes ?: "").lowercase().contains(q))
        }
    }

    suspend fun createFeeding(request: FeedingRequest): Result<FeedingDto> {
        val clientUuid = request.clientUuid ?: UUID.randomUUID().toString()
        val reqWithUuid = request.copy(clientUuid = clientUuid)
        val cyc = lookupCycleMeta(request.cycleId)
        val offlineDto = FeedingDto(
            id = nextOfflineLocalId(),
            cycleId = request.cycleId,
            cycleCode = cyc?.cycleCode,
            pondId = cyc?.pondId,
            pondName = cyc?.pondName,
            locationId = cyc?.locationId,
            locationName = cyc?.locationName,
            feedDate = request.feedDate,
            feedTime = request.feedTime,
            feedType = request.feedType,
            feedKg = request.feedKg,
            feedCost = request.feedCost,
            notes = request.notes,
            clientUuid = clientUuid,
            version = 1,
            isPendingSync = true
        )
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            offlineDb.enqueueOperation(userId, clientUuid, "pemberian_pakan", "buat", null, null, reqWithUuid, offlineDto)
            syncManager.refreshQueueCounts()
            return Result.success(offlineDto)
        }
        return safeApiCall { api.createFeeding(reqWithUuid) }.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            offlineDb.enqueueOperation(userId, clientUuid, "pemberian_pakan", "buat", null, null, reqWithUuid, offlineDto)
            syncManager.refreshQueueCounts()
            offlineDto
        }
    }

    suspend fun updateFeeding(id: Long, request: FeedingRequest, baseVersion: Int = 1): Result<FeedingDto> {
        if (id < 0) {
            val existingUuid = offlineDb.findPendingClientUuidByLocalId(userId, "pemberian_pakan", id)
                ?: request.clientUuid
                ?: UUID.randomUUID().toString()
            val reqWithUuid = request.copy(clientUuid = existingUuid)
            val cyc = lookupCycleMeta(request.cycleId)
            val dto = FeedingDto(
                id = id, cycleId = request.cycleId, cycleCode = cyc?.cycleCode,
                pondId = cyc?.pondId, pondName = cyc?.pondName, locationId = cyc?.locationId,
                locationName = cyc?.locationName, feedDate = request.feedDate, feedTime = request.feedTime,
                feedType = request.feedType, feedKg = request.feedKg, feedCost = request.feedCost,
                notes = request.notes, clientUuid = existingUuid, version = 1, isPendingSync = true
            )
            offlineDb.updatePendingCreateOperation(userId, existingUuid, "pemberian_pakan", reqWithUuid, dto)
            syncManager.refreshQueueCounts()
            return Result.success(dto)
        }
        val cyc = lookupCycleMeta(request.cycleId)
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            val clientUuid = UUID.randomUUID().toString()
            val dto = FeedingDto(
                id = id, cycleId = request.cycleId, cycleCode = cyc?.cycleCode,
                pondId = cyc?.pondId, pondName = cyc?.pondName, locationId = cyc?.locationId,
                locationName = cyc?.locationName, feedDate = request.feedDate, feedTime = request.feedTime,
                feedType = request.feedType, feedKg = request.feedKg, feedCost = request.feedCost,
                notes = request.notes, clientUuid = clientUuid, version = baseVersion, isPendingSync = true
            )
            offlineDb.enqueueOperation(userId, clientUuid, "pemberian_pakan", "ubah", id, baseVersion, request, dto)
            syncManager.refreshQueueCounts()
            return Result.success(dto)
        }
        return safeApiCall { api.updateFeeding(id, request) }.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val clientUuid = UUID.randomUUID().toString()
            val dto = FeedingDto(
                id = id, cycleId = request.cycleId, cycleCode = cyc?.cycleCode,
                pondId = cyc?.pondId, pondName = cyc?.pondName, locationId = cyc?.locationId,
                locationName = cyc?.locationName, feedDate = request.feedDate, feedTime = request.feedTime,
                feedType = request.feedType, feedKg = request.feedKg, feedCost = request.feedCost,
                notes = request.notes, clientUuid = clientUuid, version = baseVersion, isPendingSync = true
            )
            offlineDb.enqueueOperation(userId, clientUuid, "pemberian_pakan", "ubah", id, baseVersion, request, dto)
            syncManager.refreshQueueCounts()
            dto
        }
    }

    suspend fun deleteFeeding(id: Long): Result<Unit> {
        if (id < 0) {
            val existingUuid = offlineDb.findPendingClientUuidByLocalId(userId, "pemberian_pakan", id)
            if (existingUuid != null) {
                offlineDb.deletePendingOperation(userId, existingUuid)
                syncManager.refreshQueueCounts()
            }
            return Result.success(Unit)
        }
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            offlineDb.enqueueOperation(userId, UUID.randomUUID().toString(), "pemberian_pakan", "hapus", id, null, emptyMap<String, Any>())
            syncManager.refreshQueueCounts()
            return Result.success(Unit)
        }
        return safeApiCall { api.deleteFeeding(id) }.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            offlineDb.enqueueOperation(userId, UUID.randomUUID().toString(), "pemberian_pakan", "hapus", id, null, emptyMap<String, Any>())
            syncManager.refreshQueueCounts()
            Unit
        }
    }

    // --- Catatan Pembudidaya (Mendukung Mode Offline) ---
    suspend fun getNotes(category: String? = null, pondId: Long? = null, search: String? = null): Result<List<UserNoteDto>> {
        val pending = offlineDb.getPendingDisplayItems(userId, "catatan", UserNoteDto::class.java)
            .map { it.copy(isPendingSync = true) }
        val deletedIds = offlineDb.getPendingDeletedServerIds(userId, "catatan")

        val cleanCat = category?.trim()?.takeIf { it.isNotEmpty() }
        val cleanSearch = search?.trim()?.takeIf { it.isNotEmpty() }

        val result = safeApiCall { api.getNotes(cleanCat, pondId, cleanSearch) }
        result.onSuccess {
            if (cleanCat == null && pondId == null && cleanSearch == null) {
                offlineDb.saveSnapshot(userId, "notes", it)
            }
        }
        return result.map { serverList ->
            val filteredPending = filterNotesLocal(pending, cleanCat, pondId, cleanSearch)
            mergePendingAndRemote(filteredPending, serverList, deletedIds) { it.id }
        }.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val cached = offlineDb.loadListSnapshot<UserNoteDto>(userId, "notes")
            val merged = mergePendingAndRemote(pending, cached, deletedIds) { it.id }
            filterNotesLocal(merged, cleanCat, pondId, cleanSearch)
        }
    }

    private fun filterNotesLocal(
        list: List<UserNoteDto>,
        category: String?,
        pondId: Long?,
        search: String?
    ): List<UserNoteDto> {
        val q = search?.lowercase().orEmpty()
        return list.filter { n ->
            (category == null || n.category == category) &&
                (pondId == null || n.pondId == pondId) &&
                (q.isEmpty() || n.title.lowercase().contains(q) || n.content.lowercase().contains(q))
        }
    }

    suspend fun createNote(request: UserNoteRequest): Result<UserNoteDto> {
        val clientUuid = request.clientUuid ?: UUID.randomUUID().toString()
        val reqWithUuid = request.copy(clientUuid = clientUuid)
        val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
            .format(java.util.Date())
        val offlineDto = UserNoteDto(
            id = nextOfflineLocalId(),
            userId = userId,
            pondId = request.pondId,
            pondName = lookupPondName(request.pondId),
            title = request.title,
            content = request.content,
            category = request.category,
            clientUuid = clientUuid,
            version = 1,
            createdAt = nowIso,
            updatedAt = nowIso,
            isPendingSync = true
        )
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            offlineDb.enqueueOperation(userId, clientUuid, "catatan", "buat", null, null, reqWithUuid, offlineDto)
            syncManager.refreshQueueCounts()
            return Result.success(offlineDto)
        }
        return safeApiCall { api.createNote(reqWithUuid) }.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            offlineDb.enqueueOperation(userId, clientUuid, "catatan", "buat", null, null, reqWithUuid, offlineDto)
            syncManager.refreshQueueCounts()
            offlineDto
        }
    }

    suspend fun updateNote(id: Long, request: UserNoteRequest, baseVersion: Int = 1): Result<UserNoteDto> {
        val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
            .format(java.util.Date())
        if (id < 0) {
            val existingUuid = offlineDb.findPendingClientUuidByLocalId(userId, "catatan", id)
                ?: request.clientUuid
                ?: UUID.randomUUID().toString()
            val reqWithUuid = request.copy(clientUuid = existingUuid)
            val dto = UserNoteDto(
                id = id, userId = userId, pondId = request.pondId, pondName = lookupPondName(request.pondId),
                title = request.title, content = request.content, category = request.category,
                clientUuid = existingUuid, version = 1, updatedAt = nowIso, isPendingSync = true
            )
            offlineDb.updatePendingCreateOperation(userId, existingUuid, "catatan", reqWithUuid, dto)
            syncManager.refreshQueueCounts()
            return Result.success(dto)
        }
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            val clientUuid = UUID.randomUUID().toString()
            val dto = UserNoteDto(
                id = id, userId = userId, pondId = request.pondId, pondName = lookupPondName(request.pondId),
                title = request.title, content = request.content, category = request.category,
                clientUuid = clientUuid, version = baseVersion, updatedAt = nowIso, isPendingSync = true
            )
            offlineDb.enqueueOperation(userId, clientUuid, "catatan", "ubah", id, baseVersion, request, dto)
            syncManager.refreshQueueCounts()
            return Result.success(dto)
        }
        return safeApiCall { api.updateNote(id, request) }.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val clientUuid = UUID.randomUUID().toString()
            val dto = UserNoteDto(
                id = id, userId = userId, pondId = request.pondId, pondName = lookupPondName(request.pondId),
                title = request.title, content = request.content, category = request.category,
                clientUuid = clientUuid, version = baseVersion, updatedAt = nowIso, isPendingSync = true
            )
            offlineDb.enqueueOperation(userId, clientUuid, "catatan", "ubah", id, baseVersion, request, dto)
            syncManager.refreshQueueCounts()
            dto
        }
    }

    suspend fun deleteNote(id: Long): Result<Unit> {
        if (id < 0) {
            val existingUuid = offlineDb.findPendingClientUuidByLocalId(userId, "catatan", id)
            if (existingUuid != null) {
                offlineDb.deletePendingOperation(userId, existingUuid)
                syncManager.refreshQueueCounts()
            }
            return Result.success(Unit)
        }
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            offlineDb.enqueueOperation(userId, UUID.randomUUID().toString(), "catatan", "hapus", id, null, emptyMap<String, Any>())
            syncManager.refreshQueueCounts()
            return Result.success(Unit)
        }
        return safeApiCall { api.deleteNote(id) }.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            offlineDb.enqueueOperation(userId, UUID.randomUUID().toString(), "catatan", "hapus", id, null, emptyMap<String, Any>())
            syncManager.refreshQueueCounts()
            Unit
        }
    }

    // --- Panen Total (Wajib Online, mendukung baca snapshot offline) ---
    suspend fun getHarvests(filter: QueryFilter = QueryFilter()): Result<List<HarvestDto>> {
        val result = safeApiCall {
            api.getHarvests(filter.locationId, filter.pondId, filter.cycleId, filter.cleanStart(), filter.cleanEnd())
        }
        result.onSuccess { if (filter == QueryFilter()) offlineDb.saveSnapshot(userId, "harvests", it) }
        return result.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val cached = offlineDb.loadListSnapshot<HarvestDto>(userId, "harvests")
            cached.filter { h ->
                (filter.cycleId == null || h.cycleId == filter.cycleId) &&
                    (filter.pondId == null || h.pondId == filter.pondId) &&
                    (filter.locationId == null || h.locationId == filter.locationId) &&
                    (filter.cleanStart() == null || h.harvestDate >= filter.cleanStart()!!) &&
                    (filter.cleanEnd() == null || h.harvestDate <= filter.cleanEnd()!!)
            }
        }
    }

    suspend fun createHarvest(request: HarvestRequest): Result<HarvestDto> =
        safeApiCall { api.createHarvest(request) }

    suspend fun updateHarvest(id: Long, request: HarvestRequest): Result<HarvestDto> =
        safeApiCall { api.updateHarvest(id, request) }

    suspend fun deleteHarvest(id: Long): Result<Unit> =
        safeApiCall { api.deleteHarvest(id) }

    // --- Dasbor & Laporan ---
    suspend fun getDashboardSummary(filter: QueryFilter = QueryFilter()): Result<DashboardSummaryDto> {
        val result = safeApiCall {
            api.getDashboardSummary(
                filter.locationId, filter.pondId, filter.cycleId,
                filter.cleanStart(), filter.cleanEnd()
            )
        }
        result.onSuccess { if (filter == QueryFilter()) offlineDb.saveSnapshot(userId, "dashboard", it) }
        return result.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val type = object : TypeToken<DashboardSummaryDto>() {}.type
            offlineDb.loadSnapshot<DashboardSummaryDto>(userId, "dashboard", type) ?: throw err
        }
    }

    suspend fun getReports(type: String, filter: QueryFilter = QueryFilter()): Result<ReportDataDto> =
        safeApiCall {
            api.getReports(
                type, filter.locationId, filter.pondId, filter.cycleId,
                filter.cleanCategory(), filter.cleanStart(), filter.cleanEnd()
            )
        }

    // --- Langganan ---
    suspend fun getSubscriptionOverview(): Result<SubscriptionOverviewDto> {
        val result = safeApiCall { api.getSubscription() }
        result.onSuccess { tokenManager.saveSubscription(it.subscription) }
        return result
    }

    suspend fun upgradeSubscription(planCode: String): Result<SubscriptionSummaryDto> {
        val result = safeApiCall { api.upgradeSubscription(UpgradeSubscriptionRequest(planCode)) }
        result.onSuccess { tokenManager.saveSubscription(it) }
        return result
    }

    suspend fun downgradeSubscription(): Result<SubscriptionSummaryDto> {
        val result = safeApiCall { api.downgradeSubscription() }
        result.onSuccess { tokenManager.saveSubscription(it) }
        return result
    }

    // --- Chatbot ---
    suspend fun getChatbotMessages(): Result<ChatbotMessagesResponseDto> =
        safeApiCall { api.getChatbotMessages() }

    suspend fun sendChatbotMessage(message: String, draftId: Long? = null): Result<ChatbotSendResponseDto> =
        safeApiCall { api.sendChatbotMessage(ChatbotSendRequest(message, draftId)) }

    suspend fun confirmChatbotDraft(draftId: Long): Result<ChatbotSendResponseDto> =
        safeApiCall { api.confirmChatbotDraft(draftId) }

    suspend fun cancelChatbotDraft(draftId: Long): Result<ChatbotSendResponseDto> =
        safeApiCall { api.cancelChatbotDraft(draftId) }
}
