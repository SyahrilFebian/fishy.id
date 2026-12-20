package com.example.fishid.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates real PDF, Excel (.xlsx), and native Android Print jobs from tabular Fishy.id reports.
 */
object ReportExporter {

    suspend fun exportPdfAndShareAsync(
        context: Context,
        title: String,
        subtitle: String,
        headers: List<String>,
        rows: List<List<String>>
    ): File {
        val file = withContext(Dispatchers.IO) {
            generatePdfFile(context, title, subtitle, headers, rows)
        }
        openOrShareFile(context, file, "application/pdf", "Bagikan / Buka Laporan PDF")
        return file
    }

    fun exportPdfAndShare(
        context: Context,
        title: String,
        subtitle: String,
        headers: List<String>,
        rows: List<List<String>>
    ): File {
        val file = generatePdfFile(context, title, subtitle, headers, rows)
        openOrShareFile(context, file, "application/pdf", "Bagikan / Buka Laporan PDF")
        return file
    }

    private fun generatePdfFile(
        context: Context,
        title: String,
        subtitle: String,
        headers: List<String>,
        rows: List<List<String>>
    ): File {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, "laporan_fishyid_${System.currentTimeMillis()}.pdf")

        val pdf = PdfDocument()
        val pageWidth = 842 // A4 landscape width in points
        val pageHeight = 595
        val margin = 36f
        val usableWidth = pageWidth - margin * 2
        val colCount = headers.size.coerceAtLeast(1)
        val colWidth = usableWidth / colCount

        val headerBgPaint = Paint().apply { color = Color.rgb(11, 110, 153) }
        val tableHeadBgPaint = Paint().apply { color = Color.rgb(214, 240, 250) }
        val zebraPaint = Paint().apply { color = Color.rgb(246, 249, 251) }
        val titlePaint = Paint().apply {
            color = Color.WHITE
            textSize = 18f
            isFakeBoldText = true
        }
        val subtitlePaint = Paint().apply {
            color = Color.WHITE
            textSize = 10f
        }
        val headTextPaint = Paint().apply {
            color = Color.rgb(4, 45, 64)
            textSize = 9.5f
            isFakeBoldText = true
        }
        val cellPaint = Paint().apply {
            color = Color.rgb(15, 36, 48)
            textSize = 9f
        }

        var pageNumber = 1
        var rowIndex = 0

        while (rowIndex < rows.size || pageNumber == 1) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            val page = pdf.startPage(pageInfo)
            val canvas = page.canvas

            // Branded Blue Header
            canvas.drawRect(0f, 0f, pageWidth.toFloat(), 68f, headerBgPaint)
            canvas.drawText("Fishy.id • $title", margin, 30f, titlePaint)
            canvas.drawText(subtitle, margin, 50f, subtitlePaint)

            var y = 86f
            // Table Header
            canvas.drawRect(margin, y, pageWidth - margin, y + 24f, tableHeadBgPaint)
            headers.forEachIndexed { idx, h ->
                canvas.drawText(ellipsize(h, 18), margin + idx * colWidth + 4f, y + 16f, headTextPaint)
            }
            y += 26f

            if (rows.isEmpty()) {
                canvas.drawText("Tidak ada data untuk periode/filter yang dipilih.", margin + 4f, y + 18f, cellPaint)
                pdf.finishPage(page)
                break
            }

            while (rowIndex < rows.size && y + 22f < pageHeight - 30f) {
                if (rowIndex % 2 == 1) {
                    canvas.drawRect(margin, y, pageWidth - margin, y + 20f, zebraPaint)
                }
                val row = rows[rowIndex]
                headers.indices.forEach { col ->
                    val cellText = row.getOrNull(col).orEmpty()
                    canvas.drawText(
                        ellipsize(cellText, 20),
                        margin + col * colWidth + 4f,
                        y + 14f,
                        cellPaint
                    )
                }
                y += 20f
                rowIndex++
            }

            pdf.finishPage(page)
            pageNumber++
            if (rowIndex >= rows.size) break
        }

        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }

    suspend fun exportExcelAndShareAsync(
        context: Context,
        title: String,
        headers: List<String>,
        rows: List<List<String>>
    ): File {
        val file = withContext(Dispatchers.IO) {
            generateExcelFile(context, title, headers, rows)
        }
        openOrShareFile(
            context,
            file,
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "Bagikan / Buka Laporan Excel"
        )
        return file
    }

    fun exportExcelAndShare(
        context: Context,
        title: String,
        headers: List<String>,
        rows: List<List<String>>
    ): File {
        val file = generateExcelFile(context, title, headers, rows)
        openOrShareFile(
            context,
            file,
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "Bagikan / Buka Laporan Excel"
        )
        return file
    }

    private fun generateExcelFile(
        context: Context,
        title: String,
        headers: List<String>,
        rows: List<List<String>>
    ): File {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, "laporan_fishyid_${System.currentTimeMillis()}.xlsx")

        val allRows = buildList {
            add(listOf("Fishy.id: $title"))
            add(headers)
            addAll(rows)
        }

        ZipOutputStream(FileOutputStream(file)).use { zip ->
            writeZipEntry(
                zip,
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""
            )
            writeZipEntry(
                zip,
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )
            writeZipEntry(
                zip,
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Laporan Fishy.id" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""
            )
            writeZipEntry(
                zip,
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>"""
            )
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", buildWorksheetXml(allRows))
        }
        return file
    }

    fun printReport(
        context: Context,
        title: String,
        subtitle: String,
        headers: List<String>,
        rows: List<List<String>>
    ) {
        val html = buildString {
            append("<html><head><style>")
            append("body{font-family:sans-serif;padding:16px;color:#0F2430;}")
            append("h2{color:#0B6E99;margin-bottom:4px;} p{color:#4E6573;margin-top:0;font-size:12px;}")
            append("table{width:100%;border-collapse:collapse;font-size:11px;margin-top:12px;}")
            append("th{background:#0B6E99;color:#fff;padding:6px;text-align:left;}")
            append("td{border-bottom:1px solid #C7D6DF;padding:6px;}")
            append("tr:nth-child(even){background:#F6F9FB;}")
            append("</style></head><body>")
            append("<h2>Fishy.id — ${escapeXml(title)}</h2>")
            append("<p>${escapeXml(subtitle)}</p>")
            append("<table><thead><tr>")
            headers.forEach { append("<th>${escapeXml(it)}</th>") }
            append("</tr></thead><tbody>")
            if (rows.isEmpty()) {
                append("<tr><td colspan='${headers.size.coerceAtLeast(1)}'>Tidak ada data</td></tr>")
            } else {
                rows.forEach { row ->
                    append("<tr>")
                    headers.indices.forEach { idx ->
                        append("<td>${escapeXml(row.getOrNull(idx).orEmpty())}</td>")
                    }
                    append("</tr>")
                }
            }
            append("</tbody></table></body></html>")
        }

        val webView = WebView(context)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                val printManager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
                val adapter = view.createPrintDocumentAdapter("Laporan_Fishyid")
                printManager.print("Laporan Fishy.id - $title", adapter, PrintAttributes.Builder().build())
            }
        }
        webView.loadDataWithBaseURL(null, html, "text/HTML", "UTF-8", null)
    }

    private fun openOrShareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(viewIntent))
        }
        context.startActivity(chooser)
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun buildWorksheetXml(rows: List<List<String>>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        rows.forEachIndexed { rIdx, row ->
            val rowNum = rIdx + 1
            append("""<row r="$rowNum">""")
            row.forEachIndexed { cIdx, cellVal ->
                val ref = "${colLetter(cIdx)}$rowNum"
                val num = cellVal.toDoubleOrNull()
                if (num != null && !cellVal.startsWith("0") && !cellVal.contains("-")) {
                    append("""<c r="$ref"><v>$num</v></c>""")
                } else {
                    append("""<c r="$ref" t="inlineStr"><is><t>${escapeXml(cellVal)}</t></is></c>""")
                }
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    private fun colLetter(index: Int): String {
        var idx = index
        val sb = StringBuilder()
        while (idx >= 0) {
            sb.append(('A'.code + (idx % 26)).toChar())
            idx = idx / 26 - 1
        }
        return sb.reverse().toString()
    }

    private fun escapeXml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

    private fun ellipsize(text: String, maxLen: Int): String =
        if (text.length <= maxLen) text else text.take(maxLen - 1) + "…"
}
