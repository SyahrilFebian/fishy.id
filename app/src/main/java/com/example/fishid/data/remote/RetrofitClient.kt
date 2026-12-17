package com.example.fishid.data.remote

import com.example.fishid.BuildConfig
import com.example.fishid.data.model.HealthStatusDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

object RetrofitClient {

    private val templateBaseHttpUrl = ServerUrlResolver
        .normalizeApiBaseUrl(BuildConfig.API_BASE_URL)
        .toHttpUrl()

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
            val isIdempotentMethod = original.method.equals("GET", ignoreCase = true) ||
                original.method.equals("HEAD", ignoreCase = true)

            var lastError: IOException? = null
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

                try {
                    val response = chain.proceed(req)
                    if (index > 0) {
                        onWorkingBaseUrlFound(candidateUrl)
                    }
                    return@Interceptor response
                } catch (e: IOException) {
                    lastError = e
                    val canTryNextCandidate = isIdempotentMethod ||
                        e is ConnectException ||
                        e is UnknownHostException
                    if (!canTryNextCandidate) {
                        throw e
                    }
                }
            }
            throw (lastError ?: IOException("Gagal terhubung ke server"))
        }

        val authInterceptor = Interceptor { chain ->
            val builder = chain.request().newBuilder()
                .addHeader("Accept", "application/json")
            tokenProvider()?.takeIf { it.isNotBlank() }?.let { token ->
                builder.addHeader("Authorization", "Bearer $token")
            }
            chain.proceed(builder.build())
        }

        val builder = OkHttpClient.Builder()
            .addInterceptor(dynamicBaseUrlInterceptor)
            .addInterceptor(authInterceptor)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            // Cegah OkHttp mengirim ulang request POST/registrasi secara diam-diam saat koneksi terputus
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
            .retryOnConnectionFailure(false)
            .build()

        val probeApi = Retrofit.Builder()
            .baseUrl(parsed)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)

        return safeApiCall(allowOfflineMessage = false) {
            probeApi.checkHealth()
        }
    }
}
