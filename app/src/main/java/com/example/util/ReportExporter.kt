package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.data.AppConstants
import com.example.data.model.Division
import com.example.data.model.EmployeeLedgerRow
import com.example.data.model.KasBonRecord
import com.example.data.model.KeberangkatanRecord
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class PreparedNotaFile(
    val bytes: ByteArray,
    val fileName: String,
    val mimeType: String
)

object ReportExporter {

    fun validateMagicBytes(bytes: ByteArray, mimeType: String): Boolean {
        if (bytes.size < 8) return false
        return when (mimeType) {
            "image/jpeg" -> bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
            "image/png" -> bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
            "image/webp" -> bytes.size >= 12 &&
                bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte() && bytes[3] == 0x46.toByte() &&
                bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte() && bytes[10] == 0x42.toByte() && bytes[11] == 0x50.toByte()
            "application/pdf" -> bytes[0] == 0x25.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x44.toByte() && bytes[3] == 0x46.toByte()
            else -> false
        }
    }

    fun prepareNotaFromUri(context: Context, uri: Uri, maxEdge: Int = 2048): PreparedNotaFile {
        val resolver = context.contentResolver
        val rawMime = resolver.getType(uri)?.lowercase().orEmpty()
        var fileName = "nota_${System.currentTimeMillis()}"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) fileName = cursor.getString(idx) ?: fileName
            }
        }
        val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Gagal membaca file dari perangkat.")

        val resolvedMime = when {
            rawMime == "image/jpg" || rawMime == "image/jpeg" || fileName.endsWith(".jpg", true) || fileName.endsWith(".jpeg", true) -> "image/jpeg"
            rawMime == "image/png" || fileName.endsWith(".png", true) -> "image/png"
            rawMime == "image/webp" || fileName.endsWith(".webp", true) -> "image/webp"
            rawMime == "application/pdf" || fileName.endsWith(".pdf", true) -> "application/pdf"
            else -> throw IllegalArgumentException("Format file nota wajib berupa JPG, PNG, WEBP, atau PDF.")
        }

        if (resolvedMime == "application/pdf") {
            if (rawBytes.size > AppConstants.NOTA_MAX_BYTES) {
                throw IllegalArgumentException("Ukuran berkas PDF maksimal 5 MB.")
            }
            if (!validateMagicBytes(rawBytes, resolvedMime)) {
                throw IllegalArgumentException("Isi biner PDF tidak valid.")
            }
            return PreparedNotaFile(rawBytes, fileName, resolvedMime)
        }

        // Downscale camera/gallery images if larger than 4 MB or oversized dimensions
        val finalBytes = if (rawBytes.size > AppConstants.NOTA_SOFT_LIMIT_BYTES) {
            downscaleBitmapBytes(rawBytes, maxEdge) ?: rawBytes
        } else rawBytes

        val finalMime = if (finalBytes !== rawBytes) "image/jpeg" else resolvedMime
        val finalName = if (finalBytes !== rawBytes) "${fileName.substringBeforeLast('.')}.jpg" else fileName

        if (finalBytes.size > AppConstants.NOTA_MAX_BYTES) {
            throw IllegalArgumentException("Ukuran gambar masih melebihi batas 5 MB setelah kompresi.")
        }
        if (!validateMagicBytes(finalBytes, finalMime)) {
            throw IllegalArgumentException("Isi biner gambar tidak sesuai format JPG/PNG/WEBP.")
        }
        return PreparedNotaFile(finalBytes, finalName, finalMime)
    }

    private fun downscaleBitmapBytes(rawBytes: ByteArray, maxEdge: Int): ByteArray? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sampleSize = 1
        var halfW = rawW / 2
        var halfH = rawH / 2
        while ((halfW / sampleSize) >= maxEdge || (halfH / sampleSize) >= maxEdge) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null
        val scale = minOf(1f, maxEdge.toFloat() / maxOf(decoded.width, decoded.height).toFloat())
        val w = (decoded.width * scale).toInt().coerceAtLeast(1)
        val h = (decoded.height * scale).toInt().coerceAtLeast(1)
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(decoded, w, h, true) else decoded
        if (scaled !== decoded) decoded.recycle()

        for (q in listOf(85, 70, 55)) {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, q, out)
            val candidate = out.toByteArray()
            if (candidate.size <= AppConstants.NOTA_SOFT_LIMIT_BYTES) {
                scaled.recycle()
                return candidate
            }
        }
        val fallbackOut = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 45, fallbackOut)
        scaled.recycle()
        return fallbackOut.toByteArray()
    }

    fun exportCsvFile(
        context: Context,
        periodLabel: String,
        periodKey: String,
        ledgerRows: List<EmployeeLedgerRow>,
        brkRows: List<KeberangkatanRecord>,
        ksbRows: List<KasBonRecord>
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "Laporan_Najwa_$periodKey.csv")
        val sb = StringBuilder()
        sb.appendLine("NAJWA RECORD - LAPORAN KEUANGAN STUDIO ($periodLabel)")
        sb.appendLine("Dicetak: ${WibUtils.getFormattedPrintDateWIB()}")
        sb.appendLine()
        sb.appendLine("RINGKASAN BUKU BESAR KRU")
        sb.appendLine("ID,Nama,Jabatan,Divisi,Saldo Awal,Jml Tugas,Total Hak,Total Kas Bon,Saldo Akhir,Posisi")
        ledgerRows.forEach { r ->
            sb.appendLine(
                listOf(
                    r.employee.id,
                    csvEscape(r.employee.nama),
                    csvEscape(r.employee.jabatan),
                    csvEscape(r.divisiNama),
                    r.saldoAwal,
                    r.jmlTugas,
                    r.totalHak,
                    r.totalKasBon,
                    r.saldoAkhir,
                    csvEscape(r.posisi)
                ).joinToString(",")
            )
        }
        sb.appendLine()
        sb.appendLine("LOG KEBERANGKATAN (${brkRows.size})")
        sb.appendLine("ID,Tanggal,Karyawan,Pekerjaan,Lokasi,Bagian,Tarif,Status")
        brkRows.forEach { b ->
            sb.appendLine(
                listOf(
                    b.id, b.tanggal, csvEscape(b.namaKaryawan), csvEscape(b.detailPekerjaan),
                    csvEscape(b.lokasi), csvEscape(b.bagianTugas), b.tarifManual, csvEscape(b.statusTugas)
                ).joinToString(",")
            )
        }
        sb.appendLine()
        sb.appendLine("LOG KAS BON (${ksbRows.size})")
        sb.appendLine("ID,Tanggal,Karyawan,Diajukan,Disetujui,Keperluan,Status")
        ksbRows.forEach { k ->
            sb.appendLine(
                listOf(
                    k.id, k.tanggalPengajuan, csvEscape(k.namaKaryawan), k.nominalDiajukan,
                    k.nominalDisetujui, csvEscape(k.keperluan), csvEscape(k.statusPersetujuan)
                ).joinToString(",")
            )
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    private fun csvEscape(raw: String): String {
        val clean = raw.replace("\"", "\"\"")
        return "\"$clean\""
    }

    fun generateConsolidatedPdf(
        context: Context,
        periodTitle: String,
        divisions: List<Division>,
        report: ReportFilteredResult
    ): File {
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas

        val titlePaint = Paint().apply {
            color = Color.parseColor("#0F172A")
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint().apply {
            color = Color.parseColor("#475569")
            textSize = 9.5f
        }
        val headerPaint = Paint().apply {
            color = Color.parseColor("#059669")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val rowPaint = Paint().apply {
            color = Color.parseColor("#1E293B")
            textSize = 8.8f
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1f
        }

        fun drawHeader(c: Canvas): Float {
            c.drawText("NAJWA RECORD PRODUCTION — REKAP KONSOLIDASI OWNER", 32f, 40f, titlePaint)
            c.drawText("Periode: $periodTitle  |  Dicetak: ${WibUtils.getFormattedPrintDateWIB()}", 32f, 56f, subPaint)
            c.drawLine(32f, 64f, pageWidth - 32f, 64f, linePaint)
            return 84f
        }

        var y = drawHeader(canvas)
        canvas.drawText(
            "Total Hak: ${LedgerCalculator.formatRupiah(report.totals.totalHak)}   " +
                "Total Kas Bon: ${LedgerCalculator.formatRupiah(report.totals.totalKasBon)}   " +
                "Saldo Akhir Net: ${LedgerCalculator.formatRupiah(report.totals.saldoAkhir)}",
            32f,
            y,
            headerPaint
        )
        y += 22f
        canvas.drawText("NO  KRU / JABATAN                       AWAL          HAK        KAS BON      SALDO AKHIR", 32f, y, headerPaint.apply { textSize = 8.5f })
        y += 12f
        canvas.drawLine(32f, y, pageWidth - 32f, y, linePaint)
        y += 14f

        report.ledgerRows.forEachIndexed { idx, r ->
            if (y > pageHeight - 50) {
                doc.finishPage(page)
                pageNum += 1
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = drawHeader(canvas)
            }
            val nama = "${idx + 1}. ${r.employee.nama.take(22)}"
            canvas.drawText(nama, 32f, y, rowPaint)
            canvas.drawText(LedgerCalculator.formatRupiah(r.saldoAwal), 195f, y, rowPaint)
            canvas.drawText(LedgerCalculator.formatRupiah(r.totalHak), 285f, y, rowPaint)
            canvas.drawText(LedgerCalculator.formatRupiah(r.totalKasBon), 380f, y, rowPaint)
            canvas.drawText(LedgerCalculator.formatRupiah(r.saldoAkhir), 475f, y, rowPaint)
            y += 16f
        }
        doc.finishPage(page)

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "Laporan_Konsolidasi_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun generateEmployeeSlipPdfBytes(
        periodTitle: String,
        row: EmployeeLedgerRow,
        empBrk: List<KeberangkatanRecord>,
        empKsb: List<KasBonRecord>
    ): ByteArray {
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas

        val titlePaint = Paint().apply {
            color = Color.parseColor("#0F172A")
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint().apply { color = Color.parseColor("#475569"); textSize = 9.5f }
        val secPaint = Paint().apply {
            color = Color.parseColor("#059669")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint().apply { color = Color.parseColor("#1E293B"); textSize = 9.2f }
        val linePaint = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 1f }

        canvas.drawText("SLIP HONOR & KAS BON KARYAWAN — NAJWA RECORD", 32f, 40f, titlePaint)
        canvas.drawText("Periode: $periodTitle  |  Dicetak: ${WibUtils.getFormattedPrintDateWIB()}", 32f, 56f, subPaint)
        canvas.drawLine(32f, 64f, pageWidth - 32f, 64f, linePaint)

        var y = 84f
        canvas.drawText("Personel: ${row.employee.nama} (${row.employee.id}) — ${row.employee.jabatan}", 32f, y, bodyPaint)
        y += 15f
        canvas.drawText("Divisi: ${row.divisiNama}   |   Akun Kas: ${row.employee.akunKas.ifBlank { "-" }}", 32f, y, bodyPaint)
        y += 22f
        canvas.drawText(
            "Saldo Awal: ${LedgerCalculator.formatRupiah(row.saldoAwal)}   |   " +
                "Hak (${row.jmlTugas} tugas): ${LedgerCalculator.formatRupiah(row.totalHak)}   |   " +
                "Kas Bon: ${LedgerCalculator.formatRupiah(row.totalKasBon)}",
            32f, y, bodyPaint
        )
        y += 18f
        canvas.drawText("SALDO AKHIR (${row.posisi}): ${LedgerCalculator.formatRupiah(row.saldoAkhir)}", 32f, y, secPaint)
        y += 22f

        canvas.drawText("RINCIAN KEBERANGKATAN (${empBrk.size})", 32f, y, secPaint)
        y += 14f
        empBrk.forEach { b ->
            if (y > pageHeight - 50) {
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = 44f
            }
            canvas.drawText("${b.tanggal} | ${b.detailPekerjaan.take(36)} | ${LedgerCalculator.formatRupiah(b.tarifManual)}", 36f, y, bodyPaint)
            y += 14f
        }

        y += 12f
        canvas.drawText("RINCIAN KAS BON (${empKsb.size})", 32f, y, secPaint)
        y += 14f
        empKsb.forEach { k ->
            if (y > pageHeight - 50) {
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = 44f
            }
            canvas.drawText(
                "${k.tanggalPengajuan} | ${k.keperluan.take(32)} | ${k.statusPersetujuan} | ${LedgerCalculator.formatRupiah(k.nominalDisetujui)}",
                36f, y, bodyPaint
            )
            y += 14f
        }

        doc.finishPage(page)
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        return out.toByteArray()
    }

    fun exportBulkEmployeeSlipsZip(
        context: Context,
        periodTitle: String,
        periodSlug: String,
        report: ReportFilteredResult
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val zipFile = File(dir, "Slip_Semua_Kru_${periodSlug}_${System.currentTimeMillis()}.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            report.ledgerRows.forEach { row ->
                val empBrk = report.brkRows.filter { it.idKaryawan == row.employee.id }
                val empKsb = report.ksbAllStatusRows.filter { it.idKaryawan == row.employee.id }
                val pdfBytes = generateEmployeeSlipPdfBytes(periodTitle, row, empBrk, empKsb)
                val safeName = row.employee.nama.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                zos.putNextEntry(ZipEntry("${row.employee.id}_$safeName.pdf"))
                zos.write(pdfBytes)
                zos.closeEntry()
            }
        }
        return zipFile
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String): Boolean {
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun saveTempNotaAndOpen(context: Context, bytes: ByteArray, mimeType: String, title: String): Uri {
        val ext = when (mimeType) {
            "application/pdf" -> ".pdf"
            "image/png" -> ".png"
            "image/webp" -> ".webp"
            else -> ".jpg"
        }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "${title.replace(Regex("[^a-zA-Z0-9_-]"), "_")}$ext")
        file.writeBytes(bytes)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    const val BACKUP_EXPORT_MAX_AGE_MS = 15L * 60L * 1000L

    fun cleanupBackupExports(context: Context, maxAgeMs: Long = BACKUP_EXPORT_MAX_AGE_MS) {
        runCatching {
            val now = System.currentTimeMillis()
            val dir = File(context.cacheDir, "exports")
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && f.name.startsWith("Najwa_Backup_") && f.name.endsWith(".json")) {
                        val ageMs = now - f.lastModified()
                        if (maxAgeMs <= 0L || ageMs > maxAgeMs) {
                            f.delete()
                        }
                    }
                }
            }
        }
    }
}
