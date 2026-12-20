package com.example.fishid

import com.example.fishid.data.model.AuthData
import com.example.fishid.data.model.CycleRequest
import com.example.fishid.data.model.UserDto
import com.example.fishid.data.remote.ApiService
import com.example.fishid.data.remote.RetrofitClient
import com.example.fishid.data.repository.AuthRepository
import com.example.fishid.data.repository.AuthSessionStore
import com.example.fishid.data.sync.ConnectivityChecker
import com.example.fishid.ui.screens.profile.ProfileViewModel
import com.example.fishid.ui.state.UiState
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class ProfileConnectionTest {

    private class FakeSessionStore(
        initialUser: UserDto = UserDto(
            id = 200L,
            name = "Cache User",
            email = "cache@fishy.id",
            phone = "08111111111",
            address = "Alamat Cache",
            photoUrl = "autentikasi/profil/foto?v=1",
            role = "pembudidaya"
        ),
        initialAvatar: ByteArray? = byteArrayOf(1, 2, 3)
    ) : AuthSessionStore {
        var storedUser: UserDto = initialUser
        var cachedAvatar: ByteArray? = initialAvatar
        var cachedAvatarUrl: String? = initialUser.photoUrl
        var clearedSession = false

        override fun getCachedUser(): UserDto = storedUser

        override fun saveSession(auth: AuthData) {
            storedUser = auth.user
        }

        override fun saveUserProfile(user: UserDto) {
            storedUser = user
        }

        override fun loadCachedAvatar(photoUrl: String?): ByteArray? {
            if (photoUrl.isNullOrBlank()) return null
            return if (cachedAvatarUrl == photoUrl) cachedAvatar else null
        }

        override fun saveCachedAvatar(bytes: ByteArray, photoUrl: String?) {
            cachedAvatar = bytes
            cachedAvatarUrl = photoUrl
        }

        override fun clearCachedAvatar() {
            cachedAvatar = null
            cachedAvatarUrl = null
        }

        override fun clearSession() {
            clearedSession = true
        }
    }

    private fun startProfileTestServer(
        expectedToken: String = "jwt-test-token-123",
        initialName: String = "Syahril Febian",
        initialPhone: String = "08123456789",
        initialAddress: String = "Teluk-Latak"
    ): Triple<HttpServer, AtomicReference<Triple<String, String?, String>>, AtomicInteger> {
        val state = AtomicReference(Triple(initialName, initialPhone as String?, initialAddress))
        val requestCount = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/autentikasi/profil") { exchange ->
            requestCount.incrementAndGet()
            val authHeader = exchange.requestHeaders.getFirst("Authorization")
            if (authHeader != "Bearer $expectedToken") {
                val errBody = """{"berhasil":false,"pesan":"Token autentikasi tidak valid atau tidak ditemukan"}"""
                val bytes = errBody.toByteArray(StandardCharsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(401, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
                return@createContext
            }

            if (exchange.requestMethod.equals("PUT", ignoreCase = true)) {
                val reqBody = exchange.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
                val nameMatch = Regex(""""nama"\s*:\s*"([^"]*)"""").find(reqBody)?.groupValues?.get(1)
                val phoneMatch = Regex(""""nomor_telepon"\s*:\s*"([^"]*)"""").find(reqBody)?.groupValues?.get(1)
                val addressMatch = Regex(""""alamat"\s*:\s*"([^"]*)"""").find(reqBody)?.groupValues?.get(1)
                state.set(Triple(nameMatch ?: state.get().first, phoneMatch, addressMatch ?: ""))
            }

            val (name, phone, address) = state.get()
            val phoneJson = if (phone == null) "null" else "\"$phone\""
            val responseJson = """
                {
                  "berhasil": true,
                  "pesan": "Profil pengguna dimuat",
                  "data": {
                    "id_pengguna": 200,
                    "nama": "$name",
                    "email": "sukick001@gmail.com",
                    "nomor_telepon": $phoneJson,
                    "alamat": "$address",
                    "foto_profil_url": null,
                    "lokasi_utama": "kolam ikan nila",
                    "peran": "pembudidaya",
                    "dibuat_pada": "2026-12-14T23:19:24+07:00",
                    "diperbarui_pada": "2026-12-19T00:10:00+07:00",
                    "langganan": {
                      "paket": "gratis",
                      "tingkat_efektif": "uji_coba",
                      "status": "aktif",
                      "dalam_uji_coba": true,
                      "sisa_hari_uji_coba": 56,
                      "jumlah_kolam_terpakai": 1,
                      "batas_maksimal_kolam": 2
                    }
                  }
                }
            """.trimIndent()
            val bytes = responseJson.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        return Triple(server, state, requestCount)
    }

    @Test
    fun selectPreferredCandidateFailurePreservesPrimaryTimeoutOverFallbackLoopbackConnectError() {
        val lanTimeout = SocketTimeoutException("failed to connect to /192.168.1.9 (port 8000) after 10000ms")
        val usbConnect = ConnectException("Failed to connect to /127.0.0.1:8000")

        val step0 = RetrofitClient.selectPreferredCandidateFailure(
            existingError = null,
            existingUrl = null,
            incomingError = lanTimeout,
            incomingUrl = "http://192.168.1.9:8000/api/"
        )
        val step1 = RetrofitClient.selectPreferredCandidateFailure(
            existingError = step0.first,
            existingUrl = step0.second,
            incomingError = usbConnect,
            incomingUrl = "http://127.0.0.1:8000/api/"
        )

        assertTrue(step1.first is SocketTimeoutException)
        assertEquals("http://192.168.1.9:8000/api/", step1.second)
    }

    @Test
    fun selectPreferredCandidateFailureReplacesLoopbackConnectAndUnknownHostWithMoreSpecificError() {
        val usbConnect = ConnectException("Failed to connect to /127.0.0.1:8000")
        val lanTimeout = SocketTimeoutException("failed to connect to /192.168.1.9 (port 8000) after 10000ms")

        val replaced = RetrofitClient.selectPreferredCandidateFailure(
            existingError = usbConnect,
            existingUrl = "http://127.0.0.1:8000/api/",
            incomingError = lanTimeout,
            incomingUrl = "http://192.168.1.9:8000/api/"
        )
        assertTrue(replaced.first is SocketTimeoutException)

        val unknownHost = UnknownHostException("api.invalid")
        val afterUnknown = RetrofitClient.selectPreferredCandidateFailure(
            existingError = unknownHost,
            existingUrl = "http://api.invalid/api/",
            incomingError = usbConnect,
            incomingUrl = "http://192.168.1.9:8000/api/"
        )
        assertTrue(afterUnknown.first is ConnectException)
    }

    @Test
    fun fetchAndEditProfileSucceedWithBearerTokenAndFallbackUrl() = runBlocking {
        val (server, _, requestCount) = startProfileTestServer()
        val deadPort = ServerSocket(0).use { it.localPort }
        val discoveredUrls = mutableListOf<String>()
        val liveBaseUrl = "http://127.0.0.1:${server.address.port}/api/"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

        try {
            val api: ApiService = RetrofitClient.create(
                tokenProvider = { "jwt-test-token-123" },
                baseUrlProvider = { liveBaseUrl },
                candidateBaseUrlsProvider = {
                    listOf("http://127.0.0.1:$deadPort/api/", liveBaseUrl)
                },
                onWorkingBaseUrlFound = { discoveredUrls.add(it) }
            )
            val sessionStore = FakeSessionStore()
            val repo = AuthRepository(
                api = api,
                sessionStore = sessionStore,
                imageFetcher = null,
                ioDispatcher = Dispatchers.Unconfined,
                connectivityChecker = object : ConnectivityChecker {
                    override fun checkCurrentConnectivity(): Boolean = true
                }
            )
            var currentClockMs = 1_000L
            val vm = ProfileViewModel(
                authRepository = repo,
                sessionStore = sessionStore,
                autoLoad = false,
                externalScope = scope,
                ioDispatcher = Dispatchers.Unconfined,
                clockMs = { currentClockMs }
            )

            suspend fun awaitIdle() {
                repeat(200) {
                    if (!vm.isLoadingProfile && vm.saveState !is UiState.Loading) return
                    delay(10)
                }
            }

            // 1 & 2. Uji ambil profil dari Laravel dengan token autentikasi + fallback candidate URL
            vm.loadProfile()
            awaitIdle()
            assertNull(vm.profileError)
            assertEquals("Syahril Febian", vm.user.name)
            assertEquals("sukick001@gmail.com", vm.user.email)
            assertEquals("08123456789", vm.user.phone)
            assertEquals(listOf(liveBaseUrl), discoveredUrls)
            assertEquals(1, requestCount.get())

            // 3. Uji edit profil & pastikan perubahan tersimpan ke server + cache lokal
            currentClockMs = 5_000L
            vm.saveProfile("Syahril Updated", "089999888877", "Bengkalis")
            awaitIdle()
            assertTrue(vm.saveState is UiState.Success)
            assertNull(vm.profileError)
            assertEquals("Syahril Updated", vm.user.name)
            assertEquals("089999888877", vm.user.phone)
            assertEquals("Bengkalis", vm.user.address)
            assertEquals("Syahril Updated", sessionStore.storedUser.name)
        } finally {
            scope.cancel()
            server.stop(0)
        }
    }

    @Test
    fun offlineModeKeepsCachedProfileAndAutoRecoversWhenBackOnline() = runBlocking {
        val (server, _, _) = startProfileTestServer(initialName = "Syahril Online")
        val liveBaseUrl = "http://127.0.0.1:${server.address.port}/api/"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var isOnline = false

        try {
            val api = RetrofitClient.create(
                tokenProvider = { "jwt-test-token-123" },
                baseUrlProvider = { liveBaseUrl },
                candidateBaseUrlsProvider = { listOf(liveBaseUrl) }
            )
            val avatar = byteArrayOf(7, 8, 9)
            val sessionStore = FakeSessionStore(initialAvatar = avatar)
            val repo = AuthRepository(
                api = api,
                sessionStore = sessionStore,
                imageFetcher = null,
                ioDispatcher = Dispatchers.Unconfined,
                connectivityChecker = object : ConnectivityChecker {
                    override fun checkCurrentConnectivity(): Boolean = isOnline
                }
            )
            var now = 1_000L
            val vm = ProfileViewModel(
                authRepository = repo,
                sessionStore = sessionStore,
                autoLoad = false,
                externalScope = scope,
                ioDispatcher = Dispatchers.Unconfined,
                clockMs = { now }
            )
            vm.refreshFromCache()
            assertArrayEquals(avatar, vm.avatarBytes)

            suspend fun awaitIdle() {
                repeat(200) {
                    if (!vm.isLoadingProfile) return
                    delay(10)
                }
            }

            // 4. Kondisi offline: peringatan kuning muncul dengan alasan offline dan cache tetap tampil
            vm.loadProfile()
            awaitIdle()
            assertEquals("Cache User", vm.user.name)
            assertNotNull(vm.profileError)
            assertTrue(vm.profileError!!.contains("offline", ignoreCase = true))

            // 5. Kembali online: refreshIfStale segera retry & hilangkan peringatan kuning saat berhasil
            isOnline = true
            now = 2_000L
            vm.refreshIfStale()
            awaitIdle()
            assertNull(vm.profileError)
            assertEquals("Syahril Online", vm.user.name)
        } finally {
            scope.cancel()
            server.stop(0)
        }
    }

    @Test
    fun invalidTokenReturnsHttp401FailureAndShowsWarningBannerOnlyOnError() = runBlocking {
        val (server, _, _) = startProfileTestServer(expectedToken = "valid-server-token")
        val liveBaseUrl = "http://127.0.0.1:${server.address.port}/api/"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var token = "wrong-token"

        try {
            val api = RetrofitClient.create(
                tokenProvider = { token },
                baseUrlProvider = { liveBaseUrl },
                candidateBaseUrlsProvider = { listOf(liveBaseUrl) }
            )
            val sessionStore = FakeSessionStore()
            val repo = AuthRepository(
                api = api,
                sessionStore = sessionStore,
                imageFetcher = null,
                ioDispatcher = Dispatchers.Unconfined,
                connectivityChecker = object : ConnectivityChecker {
                    override fun checkCurrentConnectivity(): Boolean = true
                }
            )
            val vm = ProfileViewModel(
                authRepository = repo,
                sessionStore = sessionStore,
                autoLoad = false,
                externalScope = scope,
                ioDispatcher = Dispatchers.Unconfined
            )

            suspend fun awaitIdle() {
                repeat(200) {
                    if (!vm.isLoadingProfile) return
                    delay(10)
                }
            }

            vm.loadProfile()
            awaitIdle()
            assertNotNull(vm.profileError)
            assertTrue(vm.profileError!!.contains("Token autentikasi", ignoreCase = true))

            // Saat konfigurasi/token diperbarui & pemicu server reload dijalankan, peringatan kuning hilang
            token = "valid-server-token"
            vm.onServerConfigChanged()
            awaitIdle()
            assertNull(vm.profileError)
            assertEquals("Syahril Febian", vm.user.name)
        } finally {
            scope.cancel()
            server.stop(0)
        }
    }

    @Test
    fun postCycleFallsBackOnTcpConnectTimeoutOnlyAndNeverRetriesAfterReadTimeout() = runBlocking {
        // 1. Default LAN IP sekarang sesuai IP laptop aktif
        assertEquals("http://10.67.153.122:8000/api/", BuildConfig.API_LAN_URL)

        // 2. Kebijakan fallback POST: aman fallback saat belum connect TCP, dilarang saat read timeout
        assertTrue(
            RetrofitClient.shouldFallbackToNextCandidate(
                method = "POST",
                error = SocketTimeoutException("failed to connect to /192.168.1.9 (port 8000) after 4000ms")
            )
        )
        assertTrue(
            RetrofitClient.shouldFallbackToNextCandidate(
                method = "POST",
                error = ConnectException("Failed to connect to /127.0.0.1:8000")
            )
        )
        assertFalse(
            RetrofitClient.shouldFallbackToNextCandidate(
                method = "POST",
                error = SocketTimeoutException("Read timed out")
            )
        )
        assertFalse(
            RetrofitClient.shouldFallbackToNextCandidate(
                method = "POST",
                error = SocketTimeoutException("timeout")
            )
        )

        // 3. Simulasi HTTP nyata POST /api/siklus-budidaya: kandidat mati -> fallback ke server aktif
        val postBodies = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/siklus-budidaya") { exchange ->
            val body = exchange.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            postBodies.add(body)
            val responseJson = """
                {
                  "berhasil": true,
                  "pesan": "Siklus budidaya berhasil dibuat",
                  "data": {
                    "id_siklus": 88,
                    "id_kolam": 5,
                    "kode_kolam": "K-05",
                    "nama_kolam": "Kolam 05",
                    "id_lokasi": 1,
                    "nama_lokasi": "Lokasi Utama",
                    "kode_siklus": "SIK-88",
                    "nama_siklus": "Siklus Nila 88",
                    "jenis_ikan": "Ikan Nila",
                    "tanggal_mulai": "2026-12-20",
                    "jumlah_tebar_awal": 1500,
                    "berat_benih_awal_kg": 10.0,
                    "target_umur_panen_bulan": 4,
                    "kondisi_kolam": "Baik",
                    "status": "aktif"
                  }
                }
            """.trimIndent()
            val bytes = responseJson.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(201, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()

        val deadPort = ServerSocket(0).use { it.localPort }
        val liveBaseUrl = "http://127.0.0.1:${server.address.port}/api/"
        val discovered = mutableListOf<String>()
        try {
            val api = RetrofitClient.create(
                tokenProvider = { "jwt-token-siklus" },
                baseUrlProvider = { liveBaseUrl },
                candidateBaseUrlsProvider = {
                    listOf("http://127.0.0.1:$deadPort/api/", liveBaseUrl)
                },
                onWorkingBaseUrlFound = { discovered.add(it) }
            )
            val res = api.createCycle(
                CycleRequest(
                    pondId = 5L,
                    cycleCode = "SIK-88",
                    name = "Siklus Nila 88",
                    fishType = "Ikan Nila",
                    startDate = "2026-12-20",
                    initialStockCount = 1500,
                    initialSeedWeightKg = 10.0,
                    targetHarvestAgeMonths = 4,
                    pondCondition = "Baik",
                    status = "aktif"
                )
            )
            assertTrue(res.isSuccessful)
            assertEquals(88L, res.body()?.data?.id)
            assertEquals(1, postBodies.size)
            assertTrue(postBodies.first().contains("\"id_kolam\":5"))
            assertTrue(postBodies.first().contains("\"kode_siklus\":\"SIK-88\""))
            assertTrue(postBodies.first().contains("\"target_umur_panen_bulan\":4"))
            assertEquals(listOf(liveBaseUrl), discovered)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun changePasswordHandlesValidationWrongOldPass401DisconnectAndSuccessWithoutClearingSession() = runBlocking {
        var online = true
        var activeToken = "jwt-session-valid"
        var currentServerPass = "SandiLama123!"
        val receivedMethods = mutableListOf<String>()
        val receivedBodies = mutableListOf<String>()

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/autentikasi/kata-sandi") { exchange ->
            receivedMethods.add(exchange.requestMethod)
            val authHeader = exchange.requestHeaders.getFirst("Authorization")
            val bodyText = exchange.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            receivedBodies.add(bodyText)

            val (status, json) = when {
                authHeader != "Bearer jwt-session-valid" -> 401 to """
                    {"berhasil":false,"pesan":"Token autentikasi tidak valid"}
                """.trimIndent()
                !bodyText.contains("\"kata_sandi_lama\":\"$currentServerPass\"") -> 422 to """
                    {"berhasil":false,"pesan":"Validasi data gagal","kesalahan":{"kata_sandi_lama":["Kata sandi lama tidak sesuai"]}}
                """.trimIndent()
                else -> {
                    currentServerPass = "SandiBaru456!"
                    200 to """{"berhasil":true,"pesan":"Kata sandi berhasil diperbarui","data":null}"""
                }
            }
            val bytes = json.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()

        val liveBaseUrl = "http://127.0.0.1:${server.address.port}/api/"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val api = RetrofitClient.create(
                tokenProvider = { activeToken },
                baseUrlProvider = { liveBaseUrl },
                candidateBaseUrlsProvider = { listOf(liveBaseUrl) }
            )
            val sessionStore = FakeSessionStore()
            val repo = AuthRepository(
                api = api,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.Unconfined,
                connectivityChecker = object : ConnectivityChecker {
                    override fun checkCurrentConnectivity(): Boolean = online
                }
            )
            val vm = ProfileViewModel(
                authRepository = repo,
                sessionStore = sessionStore,
                autoLoad = false,
                externalScope = scope,
                ioDispatcher = Dispatchers.Unconfined
            )

            suspend fun awaitIdle() {
                repeat(200) {
                    if (vm.passwordState !is UiState.Loading) return
                    delay(10)
                }
            }

            // 1. Offline / terputus -> gagal cepat tanpa loading menggantung & tidak menghapus sesi
            online = false
            vm.changePassword("SandiLama123!", "SandiBaru456!", "SandiBaru456!")
            awaitIdle()
            assertTrue(vm.passwordState is UiState.Error)
            assertTrue((vm.passwordState as UiState.Error).message.contains("offline", ignoreCase = true))
            assertEquals("Cache User", vm.user.name)

            // 2. Password baru tidak memenuhi syarat -> validasi client jelas
            online = true
            vm.clearPasswordState()
            vm.changePassword("SandiLama123!", "123", "123")
            assertTrue(vm.passwordState is UiState.Error)
            assertTrue((vm.passwordState as UiState.Error).message.contains("minimal 6", ignoreCase = true))

            // 3. Token tidak valid -> 401 jelas
            activeToken = "bad-token"
            vm.clearPasswordState()
            vm.changePassword("SandiLama123!", "SandiBaru456!", "SandiBaru456!")
            awaitIdle()
            assertTrue(vm.passwordState is UiState.Error)
            assertTrue((vm.passwordState as UiState.Error).message.contains("Token", ignoreCase = true))

            // 4. Password lama salah -> 422 jelas dari server
            activeToken = "jwt-session-valid"
            vm.clearPasswordState()
            vm.changePassword("SalahTotal99!", "SandiBaru456!", "SandiBaru456!")
            awaitIdle()
            assertTrue(vm.passwordState is UiState.Error)
            assertTrue((vm.passwordState as UiState.Error).message.contains("Kata sandi lama tidak sesuai"))

            // 5. Sukses -> PUT method, JSON sesuai Laravel, sesi pengguna tetap aman
            vm.clearPasswordState()
            vm.changePassword("SandiLama123!", "SandiBaru456!", "SandiBaru456!")
            awaitIdle()
            assertTrue(vm.passwordState is UiState.Success)
            assertEquals("Cache User", vm.user.name)
            assertTrue(receivedMethods.all { it == "PUT" })
            assertTrue(receivedBodies.last().contains("\"kata_sandi_baru_confirmation\":\"SandiBaru456!\""))

            // 6. Verifikasi helper redaksi log menyembunyikan seluruh sandi & token JWT
            val redacted = com.example.fishid.data.remote.ServerUrlResolver.redactSensitiveLogText(
                """{"kata_sandi_lama":"SandiLama123!","kata_sandi_baru":"SandiBaru456!"} Authorization: Bearer eyJhbGci.eyJzdWI.sig"""
            )
            assertFalse(redacted.contains("SandiLama123!"))
            assertFalse(redacted.contains("SandiBaru456!"))
            assertFalse(redacted.contains("eyJhbGci"))
        } finally {
            scope.cancel()
            server.stop(0)
        }
    }
}
