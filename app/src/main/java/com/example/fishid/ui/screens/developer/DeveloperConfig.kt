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
        "Fishy.id adalah platform digital berbasis mobile untuk pembudidaya ikan nila yang memiliki banyak kolam. Aplikasi ini membantu pembudidaya mencatat biaya produksi, data budidaya, hasil panen, dan penjualan per kolam dan per siklus. Dari data ini, FISHY.ID menghitung total biaya, biaya per kilogram ikan, pendapatan, dan indikator kinerja, lalu menampilkannya dalam dashboard dan laporan. Dengan begitu pembudidaya tidak perlu lagi mencatat manual di buku atau nota, dan bisa membandingkan kolam serta siklus mana yang paling efisien."

    const val APP_PURPOSE =
        "Proyek Fishy.id bertujuan menyediakan satu ruang kerja terpadu bagi pembudidaya ikan nila untuk mengelola data lokasi budidaya, banyak kolam, dan siklus produksi dalam satu akun, sekaligus mencatat biaya produksi serta aktivitas budidaya secara rapi. Sistem ini juga mendukung pencatatan hasil panen dan penjualan beserta perhitungan otomatis total biaya dan pendapatan, lalu menyajikannya dalam bentuk dashboard, laporan per kolam, serta perbandingan kinerja antarkolam dan antarsiklus sebagai dasar evaluasi usaha."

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
