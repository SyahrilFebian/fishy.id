package com.example.fishid

import com.example.fishid.data.model.CycleDto
import com.example.fishid.data.model.DashboardSummaryDto
import com.example.fishid.data.model.HarvestDto
import com.example.fishid.data.model.UserNoteDto
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CatatanAndSyncLogicTest {

    private val gson = Gson()

    @Test
    fun dashboardSummaryAndOptionalFieldsDeserializeFromLaravelJson() {
        val json = """
            {
              "total_lokasi": 1,
              "total_kolam": 2,
              "jumlah_siklus_aktif": 1,
              "jumlah_siklus_dipanen": 1,
              "total_biaya_produksi": 100000,
              "total_penggunaan_pakan_kg": 5,
              "total_berat_panen_kg": 20,
              "total_pendapatan": 500000,
              "keuntungan": 400000,
              "hpp_per_kg": 5000,
              "estimasi_fcr": 0.25,
              "jumlah_kategori_biaya": 1,
              "langganan": {
                "paket": "gratis",
                "tingkat_efektif": "uji_coba",
                "dalam_uji_coba": true,
                "sisa_hari_uji_coba": 60,
                "jumlah_kolam_terpakai": 2,
                "batas_maksimal_kolam": 2
              },
              "aktivitas_terkini": [
                {
                  "tipe": "panen",
                  "judul": "Panen Kolam A",
                  "deskripsi": "20.00 kg • Rp 500.000",
                  "waktu": "2026-12-16T15:00:00+07:00",
                  "nama_kolam": "Kolam A",
                  "referensi_id": 10
                }
              ]
            }
        """.trimIndent()

        val summary = gson.fromJson(json, DashboardSummaryDto::class.java)
        assertEquals(1, summary.costCategoryCount)
        assertNotNull(summary.subscription)
        assertEquals(60, summary.subscription?.trialDaysRemaining)
        assertEquals(1, summary.recentActivities.size)
        assertEquals("panen", summary.recentActivities.first().type)
        assertEquals(400000.0, summary.netProfit, 0.01)
    }

    @Test
    fun cycleHarvestAndUserNoteDtosMapOptionalFields() {
        val cycle = gson.fromJson(
            """{"id_siklus":1,"id_kolam":2,"kode_siklus":"SIK-1","nama_siklus":"Batch 1","jenis_ikan":"Nila Merah","tanggal_mulai":"2026-12-01","jumlah_tebar_awal":1000,"berat_benih_awal_kg":10,"status":"aktif"}""",
            CycleDto::class.java
        )
        assertEquals("Nila Merah", cycle.fishType)

        val harvest = gson.fromJson(
            """{"id_panen":1,"id_siklus":1,"tanggal_panen":"2026-12-16","jumlah_ikan":900,"total_berat_kg":20,"harga_per_kg":25000,"total_pendapatan":500000,"nama_pembeli":"Pengepul Jaya"}""",
            HarvestDto::class.java
        )
        assertEquals("Pengepul Jaya", harvest.buyerName)

        val note = gson.fromJson(
            """{"id_catatan":7,"id_pengguna":3,"id_kolam":2,"nama_kolam":"Kolam A","judul":"Air Jernih","isi":"pH 7.2","kategori":"kualitas_air","versi":2}""",
            UserNoteDto::class.java
        )
        assertEquals(7L, note.id)
        assertEquals("Kolam A", note.pondName)
        assertEquals("kualitas_air", note.category)
        assertEquals(2, note.version)
    }
}
