package com.example.fishid.ui.components

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private val indonesianLocale = Locale.forLanguageTag("id-ID")

fun formatRupiah(amount: Double): String {
    val formatter = NumberFormat.getCurrencyInstance(indonesianLocale).apply {
        maximumFractionDigits = 0
    }
    return formatter.format(amount)
}

fun formatRupiahCompact(amount: Double): String {
    val absVal = abs(amount)
    val sign = if (amount < 0) "-" else ""
    return when {
        absVal >= 1_000_000_000 -> "${sign}Rp ${String.format(indonesianLocale, "%.2f", absVal / 1_000_000_000)} M"
        absVal >= 1_000_000 -> "${sign}Rp ${String.format(indonesianLocale, "%.2f", absVal / 1_000_000)} Jt"
        else -> formatRupiah(amount)
    }
}

fun formatInt(value: Int): String =
    NumberFormat.getIntegerInstance(indonesianLocale).format(value)

fun formatNumber(value: Double, decimals: Int = 1): String =
    String.format(indonesianLocale, "%.${decimals}f", value)

fun todayDateString(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

fun currentTimeString(): String =
    SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

fun daysSinceDate(dateStr: String?): Long? {
    if (dateStr.isNullOrBlank()) return null
    return runCatching {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val parsed = sdf.parse(dateStr.take(10)) ?: return null
        val diffMs = Date().time - parsed.time
        TimeUnit.MILLISECONDS.toDays(diffMs).coerceAtLeast(1)
    }.getOrNull()
}

fun formatIndonesianDate(dateStr: String?): String {
    if (dateStr.isNullOrBlank()) return "-"
    return runCatching {
        val input = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val parsed = input.parse(dateStr.take(10)) ?: return dateStr
        val output = SimpleDateFormat("dd MMMM yyyy", indonesianLocale)
        output.format(parsed)
    }.getOrElse { dateStr }
}

fun pondTypeLabel(type: String): String = when (type.lowercase()) {
    "terpal" -> "Terpal"
    "beton" -> "Beton"
    "tanah" -> "Tanah"
    "bioflok" -> "Bioflok"
    else -> type.replaceFirstChar { it.uppercase() }
}

fun pondStatusLabel(status: String): String = when (status.lowercase()) {
    "aktif", "active" -> "Aktif"
    "perawatan", "maintenance" -> "Perawatan"
    "kosong", "empty" -> "Kosong"
    else -> status
}

fun cycleStatusLabel(status: String): String = when (status.lowercase()) {
    "persiapan", "preparation" -> "Persiapan"
    "aktif", "active" -> "Aktif"
    "dipanen", "harvested" -> "Dipanen"
    "ditutup", "closed" -> "Ditutup"
    else -> status
}

fun costCategoryLabel(category: String): String = when (category.lowercase()) {
    "benih", "seed" -> "Benih Nila"
    "pakan", "feed" -> "Pakan"
    "obat", "medicine" -> "Obat & Vitamin"
    "pendukung", "support" -> "Bahan Pendukung"
    "lainnya", "other", "operational" -> "Lainnya"
    else -> category
}

val ALL_COST_CATEGORIES = listOf("benih", "pakan", "obat", "pendukung", "lainnya")
