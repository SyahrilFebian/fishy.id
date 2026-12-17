package com.example.fishid.ui.screens.developer

import androidx.annotation.DrawableRes
import com.example.fishid.R

/**
 * Konfigurasi terpusat halaman About / Tim Developer Fishy.id.
 * Seluruh identitas tim dan deskripsi aplikasi dikelola di sini.
 */
object DeveloperConfig {

    data class TeamMember(
        val name: String,
        val nim: String,
        val role: String,
        val responsibilities: List<String>,
        @get:DrawableRes val photoRes: Int? = null
    )

    // Identitas Tim & Aplikasi
    const val APP_NAME = "Fishy.id"
    const val TEAM_SUBTITLE = "Tim Pengembang Fishy.id"

    const val APP_DESCRIPTION =
        "Fishy.id merupakan aplikasi manajemen budidaya ikan yang dirancang untuk membantu pembudidaya dalam mengelola kegiatan budidaya secara digital, mulai dari pengelolaan kolam, siklus budidaya, pemberian pakan, pencatatan biaya, hingga pemantauan hasil panen."

    const val APP_PURPOSE =
        "Memudahkan pembudidaya memantau siklus budidaya secara terstruktur, menyimpan data secara persisten di database, menyajikan ringkasan keuangan serta estimasi panen otomatis, dan mendukung antrean pencatatan saat offline."

    const val COPYRIGHT_TEXT = "© 2026 Fishy.id. Hak cipta dilindungi."

    // Daftar 3 Anggota Tim Pengembang Fishy.id
    val teamMembers: List<TeamMember> = listOf(
        TeamMember(
            name = "Syahril Nur Febian",
            nim = "6304240006",
            role = "Frontend Developer",
            responsibilities = listOf(
                "Mengembangkan tampilan antarmuka aplikasi.",
                "Membuat komponen UI/UX.",
                "Mengimplementasikan navigasi aplikasi.",
                "Mengintegrasikan tampilan frontend dengan API backend."
            ),
            photoRes = R.drawable.dev_syahril_nur_febian
        ),
        TeamMember(
            name = "Suci Rahmawati",
            nim = "6304240019",
            role = "Backend Developer",
            responsibilities = listOf(
                "Mengembangkan backend menggunakan Laravel.",
                "Mengelola API aplikasi.",
                "Mengembangkan integrasi database MySQL.",
                "Mengelola autentikasi dan pengolahan data aplikasi."
            ),
            photoRes = R.drawable.dev_suci_rahmawati
        ),
        TeamMember(
            name = "Indri Nabila",
            nim = "6304240020",
            role = "Documentation",
            responsibilities = listOf(
                "Menyusun dokumentasi pengembangan aplikasi.",
                "Membuat dokumentasi fitur dan sistem.",
                "Mendokumentasikan proses pengujian.",
                "Menyusun laporan dan kebutuhan dokumentasi proyek."
            ),
            photoRes = R.drawable.dev_indri_nabila
        )
    )
}
