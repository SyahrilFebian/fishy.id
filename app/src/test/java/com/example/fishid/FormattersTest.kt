package com.example.fishid

import com.example.fishid.ui.components.costCategoryLabel
import com.example.fishid.ui.components.cycleStatusLabel
import com.example.fishid.ui.components.pondStatusLabel
import com.example.fishid.ui.components.pondTypeLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {
    @Test
    fun labelsMapToIndonesianCorrectly() {
        assertEquals("Bioflok", pondTypeLabel("bioflok"))
        assertEquals("Aktif", pondStatusLabel("aktif"))
        assertEquals("Kosong", pondStatusLabel("kosong"))
        assertEquals("Persiapan", cycleStatusLabel("persiapan"))
        assertEquals("Aktif", cycleStatusLabel("aktif"))
        assertEquals("Dipanen", cycleStatusLabel("dipanen"))
        assertEquals("Ditutup", cycleStatusLabel("ditutup"))
        assertEquals("Obat & Vitamin", costCategoryLabel("obat"))
        assertEquals("Bahan Pendukung", costCategoryLabel("pendukung"))
        assertEquals("Lainnya", costCategoryLabel("lainnya"))
    }
}
