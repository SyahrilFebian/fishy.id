package com.example.fishid.data.model

import com.google.gson.annotations.SerializedName

data class ApiResponse<T>(
    @SerializedName("berhasil") val status: Boolean,
    @SerializedName("pesan") val message: String,
    @SerializedName("data") val data: T?,
    @SerializedName("kesalahan") val errors: Map<String, List<String>>? = null
)

data class HealthStatusDto(
    @SerializedName("layanan") val service: String = "",
    @SerializedName("versi_laravel") val laravelVersion: String = "",
    @SerializedName("versi_php") val phpVersion: String = "",
    @SerializedName("database") val database: String = "",
    @SerializedName("database_terhubung") val databaseConnected: Boolean = false
)
