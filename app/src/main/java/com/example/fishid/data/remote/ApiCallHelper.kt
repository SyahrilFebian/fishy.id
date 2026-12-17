package com.example.fishid.data.remote

import com.example.fishid.data.model.ApiResponse
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import retrofit2.Response
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

private val sharedGson = Gson()

class ApiNetworkException(message: String) : Exception(message)

class PremiumRequiredException(
    message: String,
    val code: String = "PAKET_PREMIUM_DIPERLUKAN"
) : Exception(message)

/**
 * Menjalankan pemanggilan Retrofit dan menormalisasi format JSON Laravel ke Kotlin Result.
 */
suspend fun <T> safeApiCall(
    allowOfflineMessage: Boolean = true,
    call: suspend () -> Response<ApiResponse<T>>
): Result<T> {
    return try {
        val response = call()
        if (response.isSuccessful) {
            val body = response.body()
            if (body != null && body.status) {
                @Suppress("UNCHECKED_CAST")
                return Result.success(body.data ?: (Unit as T))
            }
            return Result.failure(Exception(body?.message ?: "Permintaan gagal"))
        }

        val errorBody = response.errorBody()?.string()
        val parsed = parseErrorPayload(errorBody)
        val defaultHttpMessage = when (response.code()) {
            401 -> "Belum login atau sesi berakhir, silakan masuk kembali"
            403 -> "Akses ditolak"
            404 -> "Endpoint API tidak ditemukan. Periksa URL Server (/api/)."
            422 -> "Validasi data gagal"
            429 -> "Terlalu banyak percobaan. Tunggu sebentar lalu coba lagi."
            in 500..599 -> "Terjadi kesalahan internal server (${response.code()})"
            else -> "Kesalahan server (${response.code()})"
        }
        val parsedMessage = parsed.first
            ?: if (errorBody != null && errorBody.trimStart().startsWith("<")) {
                "Respons server bukan JSON API (${response.code()}). Pastikan URL Server mengarah ke /api/."
            } else {
                defaultHttpMessage
            }

        if (response.code() == 403) {
            return Result.failure(
                PremiumRequiredException(parsedMessage, parsed.second ?: "PAKET_PREMIUM_DIPERLUKAN")
            )
        }
        Result.failure(Exception(parsedMessage))
    } catch (e: ConnectException) {
        val msg = if (allowOfflineMessage) {
            "Tidak dapat terhubung ke server Laravel. Mode offline aktif atau periksa URL Server."
        } else {
            "Tidak dapat terhubung ke server Laravel. Pastikan server aktif dan periksa URL Server."
        }
        Result.failure(ApiNetworkException(msg))
    } catch (e: SocketTimeoutException) {
        val msg = if (allowOfflineMessage) {
            "Koneksi ke server timeout. Mode offline aktif atau periksa jaringan."
        } else {
            "Koneksi ke server timeout. Periksa jaringan dan pastikan server Laravel dapat dijangkau."
        }
        Result.failure(ApiNetworkException(msg))
    } catch (e: UnknownHostException) {
        Result.failure(
            ApiNetworkException("Alamat server tidak dikenali. Periksa pengaturan URL Server.")
        )
    } catch (e: SSLException) {
        Result.failure(
            ApiNetworkException("Koneksi aman (HTTPS/SSL) ke server gagal. Periksa URL atau sertifikat server.")
        )
    } catch (e: JsonSyntaxException) {
        Result.failure(
            Exception("Format respons server tidak sesuai JSON Fishy.id. Periksa URL Server (/api/).")
        )
    } catch (e: IOException) {
        val msg = if (allowOfflineMessage) {
            "Koneksi ke server terputus. Mode offline aktif untuk data yang didukung."
        } else {
            "Koneksi ke server terputus. Periksa jaringan Wi-Fi atau USB Anda."
        }
        Result.failure(ApiNetworkException(msg))
    } catch (e: Exception) {
        Result.failure(Exception(e.message ?: "Gagal terhubung ke server Fishy.id"))
    }
}

private fun parseErrorPayload(rawJson: String?): Pair<String?, String?> {
    if (rawJson.isNullOrBlank()) return null to null
    return try {
        val type = object : TypeToken<ApiResponse<Any>>() {}.type
        val parsed: ApiResponse<Any> = sharedGson.fromJson(rawJson, type)
        val errorCode = parsed.errors?.get("kode")?.firstOrNull()
        val firstFieldError = parsed.errors?.entries
            ?.firstOrNull { it.key != "kode" }
            ?.value
            ?.firstOrNull()
        val combined = if (!firstFieldError.isNullOrBlank() && parsed.message == "Validasi data gagal") {
            firstFieldError
        } else {
            parsed.message.ifBlank { firstFieldError }
        }
        combined to errorCode
    } catch (_: Exception) {
        null to null
    }
}
