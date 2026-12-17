package com.example.fishid.data.model

import com.google.gson.annotations.SerializedName

data class LocationDto(
    @SerializedName("id_lokasi") val id: Long,
    @SerializedName("nama_lokasi") val name: String,
    @SerializedName("alamat") val address: String? = null,
    @SerializedName("keterangan") val description: String? = null,
    @SerializedName("jumlah_kolam") val pondCount: Int = 0,
    @SerializedName("jumlah_siklus_aktif") val activeCycleCount: Int = 0
)

data class LocationRequest(
    @SerializedName("nama_lokasi") val name: String,
    @SerializedName("alamat") val address: String? = null,
    @SerializedName("keterangan") val description: String? = null
)

data class PondDto(
    @SerializedName("id_kolam") val id: Long,
    @SerializedName("id_lokasi") val locationId: Long,
    @SerializedName("nama_lokasi") val locationName: String? = null,
    @SerializedName("kode_kolam") val code: String = "",
    @SerializedName("nama_kolam") val name: String,
    @SerializedName("jenis_kolam") val pondType: String,
    @SerializedName("luas_m2") val areaM2: Double,
    @SerializedName("kapasitas_ikan") val capacityFish: Int,
    @SerializedName("status") val status: String,
    @SerializedName("kode_siklus_aktif") val activeCycleCode: String? = null
)

data class PondRequest(
    @SerializedName("id_lokasi") val locationId: Long,
    @SerializedName("kode_kolam") val code: String,
    @SerializedName("nama_kolam") val name: String,
    @SerializedName("jenis_kolam") val pondType: String,
    @SerializedName("luas_m2") val areaM2: Double,
    @SerializedName("kapasitas_ikan") val capacityFish: Int,
    @SerializedName("status") val status: String
)
