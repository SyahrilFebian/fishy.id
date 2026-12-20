package com.example.fishid.data.remote

import com.example.fishid.BuildConfig
import com.example.fishid.data.model.HealthStatusDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.internal.platform.Platform
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

object RetrofitClient {

    private val templateBaseHttpUrl = ServerUrlResolver
        .normalizeApiBaseUrl(BuildConfig.API_BASE_URL)
        .toHttpUrl()

    // Batasi koneksi simultan per host agar server Laravel lokal (php artisan serve) tidak kewalahan
    // dan mengalami antrean TCP connect timeout saat startup memuat beberapa tab sekaligus.
    private val sharedDispatcher = Dispatcher().apply {
        maxRequests = 16
        maxRequestsPerHost = 1
    }

    private val sharedConnectionPool = ConnectionPool(5, 30, TimeUnit.SECONDS)

    internal fun isLoopbackUrl(rawUrl: String): Boolean {
        val host = rawUrl.toHttpUrlOrNull()?.host ?: return false
        return host == "127.0.0.1" || host.equals("localhost", ignoreCase = true) || host == "::1"
    }

    internal fun isConnectTimeoutException(error: IOException): Boolean {
        if (error !is SocketTimeoutException) return false
        val msg = error.message.orEmpty()
        return msg.contains("failed to connect", ignoreCase = true) ||
            msg.contains("connect timed out", ignoreCase = true)
    }

    /**
     * Menentukan apakah request aman dilanjutkan ke kandidat URL server berikutnya.
     * Untuk POST/PUT/DELETE, fallback hanya diperbolehkan bila koneksi TCP belum terbentuk
     * (ConnectException / UnknownHostException / connect timeout), bukan timeout setelah data terkirim.
     */
    internal fun shouldFallbackToNextCandidate(method: String, error: IOException): Boolean {
        val isIdempotentMethod = method.equals("GET", ignoreCase = true) ||
            method.equals("HEAD", ignoreCase = true)
        return isIdempotentMethod ||
            error is ConnectException ||
            error is UnknownHostException ||
            isConnectTimeoutException(error)
    }

    /**
     * Memilih error jaringan paling informatif ketika seluruh kandidat Base URL gagal:
     * mencegah ConnectException dari fallback USB loopback (127.0.0.1) menutupi error utama
     * seperti SocketTimeoutException pada server LAN yang sebenarnya aktif/sibuk.
     */
    internal fun selectPreferredCandidateFailure(
        existingError: IOException?,
        existingUrl: String?,
        incomingError: IOException,
        incomingUrl: String
    ): Pair<IOException, String> {
        if (existingError == null) {
            return incomingError to incomingUrl
        }
        val existingIsLoopbackConnect = existingUrl != null &&
            isLoopbackUrl(existingUrl) &&
            existingError is ConnectException
        val incomingIsLoopbackConnect = isLoopbackUrl(incomingUrl) &&
            incomingError is ConnectException

        val shouldReplace = when {
            existingIsLoopbackConnect && !incomingIsLoopbackConnect -> true
            existingError is UnknownHostException && incomingError !is UnknownHostException -> true
            else -> false
        }
        return if (shouldReplace) {
            incomingError to incomingUrl
        } else {
            existingError to (existingUrl ?: incomingUrl)
        }
    }

    private fun buildOkHttpClient(
        tokenProvider: () -> String?,
        baseUrlProvider: () -> String,
        candidateBaseUrlsProvider: () -> List<String>,
        onWorkingBaseUrlFound: (String) -> Unit,
        includeBodyLogging: Boolean
    ): OkHttpClient {
        val dynamicBaseUrlInterceptor = Interceptor { chain ->
            val original = chain.request()
            val candidates = candidateBaseUrlsProvider()
                .ifEmpty { listOf(baseUrlProvider()) }
                .distinct()

            var preferredError: IOException? = null
            var preferredErrorUrl: String? = null
            for (index in candidates.indices) {
                val candidateUrl = candidates[index]
                val targetBase = candidateUrl.toHttpUrlOrNull()
                val req = if (targetBase != null) {
                    val newUrl = ServerUrlResolver.rewriteRequestUrl(
                        originalUrl = original.url,
                        templateBaseUrl = templateBaseHttpUrl,
                        targetBaseUrl = targetBase
                    )
                    original.newBuilder().url(newUrl).build()
                } else {
                    original
                }

                val maxAttempts = 1
                for (attempt in 0 until maxAttempts) {
                    try {
                        val startNs = System.nanoTime()
                        val response = chain.proceed(req)
                        if (index > 0) {
                            onWorkingBaseUrlFound(candidateUrl)
                        }
                        if (BuildConfig.DEBUG && req.url.encodedPath.contains("kata-sandi")) {
                            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                            Platform.get().log(
                                "FishyNet: ${req.method} ${req.url.encodedPath} -> ${req.url.host}:${req.url.port} HTTP ${response.code} (${elapsedMs}ms)"
                            )
                        }
                        return@Interceptor response
                    } catch (e: IOException) {
                        if (BuildConfig.DEBUG && req.url.encodedPath.contains("kata-sandi")) {
                            Platform.get().log(
                                "FishyNet: ${req.method} ${req.url.encodedPath} -> ${req.url.host}:${req.url.port} GAGAL ${e::class.java.simpleName}"
                            )
                        }
                        if (chain.call().isCanceled()) {
                            throw e
                        }
                        val selected = selectPreferredCandidateFailure(
                            existingError = preferredError,
                            existingUrl = preferredErrorUrl,
                            incomingError = e,
                            incomingUrl = candidateUrl
                        )
                        preferredError = selected.first
                        preferredErrorUrl = selected.second

                        if (!shouldFallbackToNextCandidate(original.method, e)) {
                            throw e
                        }
                        break
                    }
                }
            }
            throw (preferredError ?: IOException("Gagal terhubung ke server"))
        }

        val authInterceptor = Interceptor { chain ->
            val request = chain.request()
            val builder = request.newBuilder()
                .addHeader("Accept", "application/json")
            // Server dev Laravel (php artisan serve port 8000) bersifat single-threaded pada Windows:
            // menjaga soket HTTP keep-alive tetap terbuka memblokir koneksi berikutnya dan memicu
            // SocketTimeoutException 5 detik antarpanggilan.
            if (request.url.port == 8000) {
                builder.header("Connection", "close")
            }
            tokenProvider()?.takeIf { it.isNotBlank() }?.let { token ->
                builder.addHeader("Authorization", "Bearer $token")
            }
            chain.proceed(builder.build())
        }

        val builder = OkHttpClient.Builder()
            .dispatcher(sharedDispatcher)
            .connectionPool(sharedConnectionPool)
            .addInterceptor(dynamicBaseUrlInterceptor)
            .addInterceptor(authInterceptor)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            // Cegah OkHttp mengirim ulang request POST/PUT/registrasi secara diam-diam saat koneksi terputus
            .retryOnConnectionFailure(false)

        if (includeBodyLogging && BuildConfig.DEBUG) {
            val sanitizedLogger = HttpLoggingInterceptor.Logger { message ->
                Platform.get().log(ServerUrlResolver.redactSensitiveLogText(message))
            }
            val logging = HttpLoggingInterceptor(sanitizedLogger).apply {
                redactHeader("Authorization")
                redactHeader("Cookie")
                redactHeader("Set-Cookie")
                level = HttpLoggingInterceptor.Level.BODY
            }
            builder.addInterceptor(logging)
        }

        return builder.build()
    }

    fun create(
        tokenProvider: () -> String?,
        baseUrlProvider: () -> String = { BuildConfig.API_BASE_URL },
        candidateBaseUrlsProvider: () -> List<String> = { listOf(baseUrlProvider()) },
        onWorkingBaseUrlFound: (String) -> Unit = {}
    ): ApiService {
        val client = buildOkHttpClient(
            tokenProvider = tokenProvider,
            baseUrlProvider = baseUrlProvider,
            candidateBaseUrlsProvider = candidateBaseUrlsProvider,
            onWorkingBaseUrlFound = onWorkingBaseUrlFound,
            includeBodyLogging = true
        )

        return Retrofit.Builder()
            .baseUrl(templateBaseHttpUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }

    /**
     * Membuat loader gambar terautentikasi yang mengikuti Base URL aktif secara dinamis.
     */
    fun createAuthenticatedImageFetcher(
        tokenProvider: () -> String?,
        baseUrlProvider: () -> String,
        candidateBaseUrlsProvider: () -> List<String>,
        onWorkingBaseUrlFound: (String) -> Unit
    ): suspend (String) -> Result<ByteArray> {
        val imageClient = buildOkHttpClient(
            tokenProvider = tokenProvider,
            baseUrlProvider = baseUrlProvider,
            candidateBaseUrlsProvider = candidateBaseUrlsProvider,
            onWorkingBaseUrlFound = onWorkingBaseUrlFound,
            includeBodyLogging = false
        )
        return { relativeOrUrl ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val trimmed = relativeOrUrl.trim().trimStart('/')
                    val resolvedUrl = if (trimmed.startsWith("http://", ignoreCase = true) ||
                        trimmed.startsWith("https://", ignoreCase = true)
                    ) {
                        trimmed
                    } else {
                        "${templateBaseHttpUrl}${trimmed}"
                    }
                    val req = Request.Builder()
                        .url(resolvedUrl)
                        .header("Accept", "image/*")
                        .get()
                        .build()
                    imageClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IOException("Gagal memuat foto profil (${resp.code})")
                        }
                        resp.body?.bytes() ?: throw IOException("Data foto profil kosong")
                    }
                }
            }
        }
    }

    /**
     * Menguji konektivitas ke endpoint GET /api/kesehatan pada URL tertentu.
     */
    suspend fun probeHealth(rawUrl: String): Result<HealthStatusDto> {
        val normalized = ServerUrlResolver.normalizeApiBaseUrl(rawUrl)
        val parsed = normalized.toHttpUrlOrNull()
            ?: return Result.failure(IllegalArgumentException("Format URL server tidak valid"))

        val client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request()
                val builder = req.newBuilder().addHeader("Accept", "application/json")
                if (req.url.port == 8000) {
                    builder.header("Connection", "close")
                }
                chain.proceed(builder.build())
            }
            .retryOnConnectionFailure(false)
            .build()

        val probeApi = Retrofit.Builder()
            .baseUrl(parsed)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)

        return try {
            safeApiCall(allowOfflineMessage = false) {
                probeApi.checkHealth()
            }
        } finally {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }
}
