package com.example.fishid.data.model

import com.google.gson.annotations.SerializedName

data class LoginRequest(
    @SerializedName("email") val email: String,
    @SerializedName("kata_sandi") val password: String
)

data class RegisterRequest(
    @SerializedName("nama") val name: String,
    @SerializedName("email") val email: String,
    @SerializedName("kata_sandi") val password: String,
    @SerializedName("nomor_telepon") val phone: String? = null
)

data class UpdateProfileRequest(
    @SerializedName("nama") val name: String,
    @SerializedName("nomor_telepon") val phone: String? = null,
    @SerializedName("alamat") val address: String? = null
)

data class ChangePasswordRequest(
    @SerializedName("kata_sandi_lama") val oldPassword: String,
    @SerializedName("kata_sandi_baru") val newPassword: String,
    @SerializedName("kata_sandi_baru_confirmation") val confirmPassword: String
)

data class UserDto(
    @SerializedName("id_pengguna") val id: Long,
    @SerializedName("nama") val name: String,
    @SerializedName("email") val email: String,
    @SerializedName("nomor_telepon") val phone: String? = null,
    @SerializedName("alamat") val address: String? = null,
    @SerializedName("foto_profil_url") val photoUrl: String? = null,
    @SerializedName("lokasi_utama") val primaryLocation: String? = null,
    @SerializedName("peran") val role: String = "pembudidaya",
    @SerializedName("dibuat_pada") val createdAt: String? = null,
    @SerializedName("diperbarui_pada") val updatedAt: String? = null,
    @SerializedName("langganan") val subscription: SubscriptionSummaryDto? = null
)

data class AuthData(
    @SerializedName("pengguna") val user: UserDto,
    @SerializedName("token") val token: String,
    @SerializedName("langganan") val subscription: SubscriptionSummaryDto? = null
)
