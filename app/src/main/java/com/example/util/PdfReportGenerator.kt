package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.data.AuditEntity
import com.example.data.BrandingConfig
import com.example.data.ChecklistItemEntity
import com.example.ui.components.SignatureData
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfReportGenerator {
    // A4 at 72 dpi
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 42f
    private const val MARGIN_TOP = 48f
    private const val MARGIN_BOTTOM = 48f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2)

    data class PdfSummaryMetrics(
        val total: Int,
        val passed: Int,
        val failed: Int,
        val pending: Int,
        val notApplicable: Int,
        val highOrCriticalFailed: Int
    )

    internal fun buildSummaryMetrics(items: List<ChecklistItemEntity>): PdfSummaryMetrics {
        val failedItems = items.filter { it.status == "Failed" }
        return PdfSummaryMetrics(
            total = items.size,
            passed = items.count { it.status == "Passed" },
            failed = failedItems.size,
            pending = items.count { it.status == "Pending" },
            notApplicable = items.count { it.status == "N/A" },
            highOrCriticalFailed = failedItems.count { it.severity == "Critical" || it.severity == "High" }
        )
    }

    internal fun resolveAuditRefId(audit: AuditEntity): String =
        "CG-${audit.id.coerceAtLeast(0L).toString().padStart(4, '0')}"

    fun generatePdf(
        context: Context,
        audit: AuditEntity,
        items: List<ChecklistItemEntity>,
        branding: BrandingConfig = BrandingConfig()
    ): File {
        val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
        val safeName = audit.title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40).ifBlank { "audit" }
        val outputFile = File(reportsDir, "ComplianceGuard_${safeName}_${audit.id}.pdf")

        // Pass 1: count pages quickly without decoding images
        val countingPdf = PdfDocument()
        val totalPages = renderDocument(
            pdf = countingPdf,
            context = context,
            audit = audit,
            items = items,
            branding = branding,
            totalPages = null,
            drawImages = false
        )
        countingPdf.close()

        // Pass 2: render final document with exact "Seite X von Y" and embedded images
        val finalPdf = PdfDocument()
        renderDocument(
            pdf = finalPdf,
            context = context,
            audit = audit,
            items = items,
            branding = branding,
            totalPages = totalPages,
            drawImages = true
        )

        FileOutputStream(outputFile).use { out ->
            finalPdf.writeTo(out)
        }
        finalPdf.close()
        return outputFile
    }

    private fun renderDocument(
        pdf: PdfDocument,
        context: Context,
        audit: AuditEntity,
        items: List<ChecklistItemEntity>,
        branding: BrandingConfig,
        totalPages: Int?,
        drawImages: Boolean
    ): Int {
        val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY)
        val refId = resolveAuditRefId(audit)
        val metrics = buildSummaryMetrics(items)

        val headerBandPaint = Paint().apply { color = Color.rgb(15, 61, 94) }
        val headerTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(208, 228, 244)
            textSize = 10f
        }
        val sectionTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 61, 94)
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 10f
        }
        val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(100, 116, 139)
            textSize = 8.5f
        }
        val dividerPaint = Paint().apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = 0.8f
        }
        val sigBoxPaint = Paint().apply {
            color = Color.rgb(248, 250, 252)
            style = Paint.Style.FILL
        }
        val sigBorderPaint = Paint().apply {
            color = Color.rgb(148, 163, 184)
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val sigInkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val alertBoxPaint = Paint().apply {
            color = Color.rgb(254, 242, 242)
            style = Paint.Style.FILL
        }
        val alertBorderPaint = Paint().apply {
            color = Color.rgb(220, 38, 38)
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val alertTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(153, 27, 27)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 61, 94)
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val headerTitle = resolveHeaderTitle(branding)
        val footerLabel = resolveFooterLabel(branding)

        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = page.canvas
        var y = MARGIN_TOP

        fun startNewPage() {
            drawFooter(canvas, pageNumber, totalPages, footerLabel, mutedPaint, dividerPaint)
            pdf.finishPage(page)
            pageNumber += 1
            page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            canvas = page.canvas
            // Subtle running header on continuation pages
            canvas.drawText(headerTitle.take(45), MARGIN_X, 26f, mutedPaint)
            val rightHeader = "Prüf-ID: $refId  •  ${audit.title.take(28)}"
            canvas.drawText(rightHeader, PAGE_WIDTH - MARGIN_X - mutedPaint.measureText(rightHeader), 26f, mutedPaint)
            canvas.drawLine(MARGIN_X, 32f, PAGE_WIDTH - MARGIN_X, 32f, dividerPaint)
            y = MARGIN_TOP + 6f
        }

        fun ensureSpace(requiredHeight: Float) {
            if (y + requiredHeight > PAGE_HEIGHT - MARGIN_BOTTOM) {
                startNewPage()
            }
        }

        fun drawWrapped(text: String, paint: Paint, lineHeight: Float, x: Float = MARGIN_X, maxW: Float = CONTENT_WIDTH) {
            val paragraphs = text.replace("\r\n", "\n").split("\n")
            paragraphs.forEach { paragraph ->
                if (paragraph.isBlank()) {
                    y += lineHeight * 0.6f
                    return@forEach
                }
                val words = paragraph.split(Regex("\\s+"))
                var line = ""
                words.forEach { word ->
                    val candidate = if (line.isEmpty()) word else "$line $word"
                    if (paint.measureText(candidate) <= maxW) {
                        line = candidate
                    } else {
                        if (line.isNotEmpty()) {
                            ensureSpace(lineHeight)
                            canvas.drawText(line, x, y, paint)
                            y += lineHeight
                        }
                        line = word
                    }
                }
                if (line.isNotEmpty()) {
                    ensureSpace(lineHeight)
                    canvas.drawText(line, x, y, paint)
                    y += lineHeight
                }
            }
        }

        // Top Header Banner (Page 1)
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 74f, headerBandPaint)
        val headerSubtitle = resolveHeaderSubtitle(branding, dateFormat.format(Date()))
        canvas.drawText(headerTitle.take(40), MARGIN_X, 34f, headerTitlePaint)
        canvas.drawText("$headerSubtitle  •  ID: $refId", MARGIN_X, 54f, headerSubPaint)

        if (drawImages && branding.logoPath.isNotBlank()) {
            val logoBitmap = runCatching { BitmapFactory.decodeFile(branding.logoPath) }.getOrNull()
            if (logoBitmap != null) {
                val maxBox = 48f
                val badgeLeft = PAGE_WIDTH - MARGIN_X - maxBox
                val badgeTop = 13f
                val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                canvas.drawRoundRect(
                    RectF(badgeLeft, badgeTop, badgeLeft + maxBox, badgeTop + maxBox),
                    6f,
                    6f,
                    badgePaint
                )
                val pad = 4f
                val inner = maxBox - pad * 2f
                val scale = minOf(inner / logoBitmap.width.toFloat(), inner / logoBitmap.height.toFloat())
                val drawW = logoBitmap.width * scale
                val drawH = logoBitmap.height * scale
                val dstLeft = badgeLeft + (maxBox - drawW) / 2f
                val dstTop = badgeTop + (maxBox - drawH) / 2f
                canvas.drawBitmap(
                    logoBitmap,
                    null,
                    RectF(dstLeft, dstTop, dstLeft + drawW, dstTop + drawH),
                    Paint(Paint.FILTER_BITMAP_FLAG)
                )
                logoBitmap.recycle()
            }
        }
        y = 104f

        // Title & Metadata
        drawWrapped(audit.title, sectionTitlePaint.apply { textSize = 15f }, 20f)
        sectionTitlePaint.textSize = 13f
        y += 6f

        val metaRows = buildList {
            add("Prüf-ID" to refId)
            add("Kategorie" to ComplianceLabels.categoryLabel(audit.category))
            add("Status" to ComplianceLabels.auditStatusLabel(audit.status))
            add("Unternehmen / Objekt" to audit.companyName.ifBlank { "—" })
            add("Prüfer / Auditor" to audit.inspectorName.ifBlank { "—" })
            add("Prüfdatum" to dateFormat.format(Date(audit.createdAt)))
            if (audit.locationAddress.isNotBlank()) {
                add("Standort" to audit.locationAddress)
            }
            add("Compliance-Score" to "${audit.complianceScore} %")
        }
        metaRows.forEach { (label, value) ->
            ensureSpace(16f)
            canvas.drawText("$label:", MARGIN_X, y, bodyBoldPaint)
            canvas.drawText(value.take(75), MARGIN_X + 145f, y, bodyPaint)
            y += 15f
        }

        // KPI Summary Strip on Page 1
        y += 10f
        ensureSpace(58f)
        val kpiGap = 8f
        val kpiWidth = (CONTENT_WIDTH - kpiGap * 3f) / 4f
        val kpiHeight = 46f
        val kpiEntries = listOf(
            "Gesamt" to "${metrics.total}",
            "Bestanden" to "${metrics.passed}",
            "Mängel" to "${metrics.failed}",
            "Offen" to "${metrics.pending}"
        )
        kpiEntries.forEachIndexed { index, (label, value) ->
            val left = MARGIN_X + index * (kpiWidth + kpiGap)
            val rect = RectF(left, y, left + kpiWidth, y + kpiHeight)
            canvas.drawRoundRect(rect, 6f, 6f, sigBoxPaint)
            canvas.drawRoundRect(rect, 6f, 6f, sigBorderPaint)
            kpiValuePaint.color = when {
                label == "Mängel" && metrics.failed > 0 -> Color.rgb(185, 28, 28)
                label == "Bestanden" -> Color.rgb(21, 128, 61)
                else -> Color.rgb(15, 61, 94)
            }
            val valWidth = kpiValuePaint.measureText(value)
            canvas.drawText(value, left + (kpiWidth - valWidth) / 2f, y + 23f, kpiValuePaint)
            val lblWidth = mutedPaint.measureText(label)
            canvas.drawText(label, left + (kpiWidth - lblWidth) / 2f, y + 38f, mutedPaint)
        }
        y += kpiHeight + 14f

        // Priority Defects Overview Box on Page 1 (if any failed items exist)
        val topDefects = items
            .filter { it.status == "Failed" }
            .sortedWith(
                compareByDescending<ChecklistItemEntity> {
                    when (it.severity) {
                        "Critical" -> 4
                        "High" -> 3
                        "Medium" -> 2
                        "Low" -> 1
                        else -> 0
                    }
                }.thenBy { it.deadlineDays }
            )
            .take(5)
        if (topDefects.isNotEmpty()) {
            val boxHeight = 28f + (topDefects.size * 15f)
            ensureSpace(boxHeight + 14f)
            val boxRect = RectF(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + boxHeight)
            canvas.drawRoundRect(boxRect, 6f, 6f, alertBoxPaint)
            canvas.drawRoundRect(boxRect, 6f, 6f, alertBorderPaint)
            canvas.drawText(
                "Prioritäre Mängel-Übersicht (${metrics.failed} gesamt, ${metrics.highOrCriticalFailed} hoch/kritisch):",
                MARGIN_X + 10f,
                y + 17f,
                alertTextPaint
            )
            var defectY = y + 32f
            topDefects.forEach { defect ->
                val sev = ComplianceLabels.severityLabel(defect.severity)
                val line = "• [$sev, ${defect.deadlineDays} Tg.] ${defect.question}".take(86)
                canvas.drawText(line, MARGIN_X + 12f, defectY, bodyPaint)
                defectY += 14.5f
            }
            y += boxHeight + 14f
        }

        canvas.drawLine(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y, dividerPaint)
        y += 20f

        // Executive Summary
        if (audit.executiveReport.isNotBlank()) {
            ensureSpace(32f)
            canvas.drawText("Zusammenfassung", MARGIN_X, y, sectionTitlePaint)
            y += 18f
            drawWrapped(audit.executiveReport, bodyPaint, 14f)
            y += 10f
            canvas.drawLine(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y, dividerPaint)
            y += 20f
        }

        // Checklist Items
        if (items.isNotEmpty()) {
            ensureSpace(32f)
            canvas.drawText("Prüfpunkte (${items.size})", MARGIN_X, y, sectionTitlePaint)
            y += 18f
            items.forEachIndexed { idx, item ->
                ensureSpace(46f)
                val statusLabel = ComplianceLabels.itemStatusLabel(item.status)
                val severityLabel = ComplianceLabels.severityLabel(item.severity)
                drawWrapped("${idx + 1}. ${item.question}", bodyBoldPaint, 13.5f)
                canvas.drawText(
                    "Kategorie: ${ComplianceLabels.categoryLabel(item.category)}  |  Status: $statusLabel  |  Schweregrad: $severityLabel" +
                        if (item.status == "Failed") "  |  Frist: ${item.deadlineDays} Tage" else "",
                    MARGIN_X + 8f,
                    y,
                    mutedPaint
                )
                y += 12f
                if (item.notes.isNotBlank()) {
                    drawWrapped("Notiz: ${item.notes}", bodyPaint, 12.5f, MARGIN_X + 8f, CONTENT_WIDTH - 8f)
                }
                if (item.photoUri.isNotBlank()) {
                    if (drawImages) {
                        val photoBitmap = EvidencePhotoStorage.loadScaledBitmap(context, item.photoUri, maxDimensionPx = 520)
                        if (photoBitmap != null) {
                            val maxThumbW = 150f
                            val maxThumbH = 100f
                            val ratio = minOf(maxThumbW / photoBitmap.width.toFloat(), maxThumbH / photoBitmap.height.toFloat())
                            val drawW = (photoBitmap.width * ratio).coerceAtLeast(1f)
                            val drawH = (photoBitmap.height * ratio).coerceAtLeast(1f)
                            ensureSpace(drawH + 14f)
                            val left = MARGIN_X + 8f
                            canvas.drawBitmap(
                                photoBitmap,
                                null,
                                RectF(left, y, left + drawW, y + drawH),
                                Paint(Paint.FILTER_BITMAP_FLAG)
                            )
                            canvas.drawRect(left, y, left + drawW, y + drawH, sigBorderPaint)
                            photoBitmap.recycle()
                            y += drawH + 8f
                        }
                    } else if (EvidencePhotoStorage.resolveLocalFile(item.photoUri) != null) {
                        // Reserve approximate thumbnail height in pass 1 so page count matches pass 2
                        ensureSpace(114f)
                        y += 108f
                    }
                }
                y += 6f
            }
            y += 6f
            canvas.drawLine(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y, dividerPaint)
            y += 20f
        }

        // Signatures & Integrity Hash
        if (audit.inspectorSignature.isNotBlank() || audit.managerSignature.isNotBlank() || audit.reportHash.isNotBlank()) {
            ensureSpace(140f)
            canvas.drawText("Digitale Signaturen & Prüfsumme", MARGIN_X, y, sectionTitlePaint)
            y += 16f

            val boxWidth = (CONTENT_WIDTH - 20f) / 2f
            val boxHeight = 68f
            drawSignatureBox(
                canvas = canvas,
                label = "Prüfer: ${audit.inspectorName.ifBlank { "—" }}",
                encoded = audit.inspectorSignature,
                left = MARGIN_X,
                top = y,
                width = boxWidth,
                height = boxHeight,
                mutedPaint = mutedPaint,
                boxPaint = sigBoxPaint,
                borderPaint = sigBorderPaint,
                inkPaint = sigInkPaint
            )
            drawSignatureBox(
                canvas = canvas,
                label = "Objekt- / Geschäftsführung",
                encoded = audit.managerSignature,
                left = MARGIN_X + boxWidth + 20f,
                top = y,
                width = boxWidth,
                height = boxHeight,
                mutedPaint = mutedPaint,
                boxPaint = sigBoxPaint,
                borderPaint = sigBorderPaint,
                inkPaint = sigInkPaint
            )
            y += boxHeight + 18f

            if (audit.signedAt > 0L) {
                canvas.drawText("Signiert am: ${dateFormat.format(Date(audit.signedAt))}", MARGIN_X, y, mutedPaint)
                y += 12f
            }
            if (audit.reportHash.isNotBlank()) {
                drawWrapped("SHA-256 Prüfsumme: ${audit.reportHash}", mutedPaint, 11f)
            }
        }

        drawFooter(canvas, pageNumber, totalPages, footerLabel, mutedPaint, dividerPaint)
        pdf.finishPage(page)
        return pageNumber
    }

    private fun drawSignatureBox(
        canvas: Canvas,
        label: String,
        encoded: String,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        mutedPaint: Paint,
        boxPaint: Paint,
        borderPaint: Paint,
        inkPaint: Paint
    ) {
        canvas.drawRect(left, top, left + width, top + height, boxPaint)
        canvas.drawRect(left, top, left + width, top + height, borderPaint)
        val sig = SignatureData.decode(encoded)
        if (sig != null) {
            val allPts = sig.strokes.flatMap { it.points }
            val minX = allPts.minOfOrNull { it.x } ?: 0f
            val maxX = allPts.maxOfOrNull { it.x } ?: 1f
            val minY = allPts.minOfOrNull { it.y } ?: 0f
            val maxY = allPts.maxOfOrNull { it.y } ?: 1f
            val spanX = (maxX - minX).coerceAtLeast(1f)
            val spanY = (maxY - minY).coerceAtLeast(1f)
            val pad = 8f
            val availW = (width - pad * 2f).coerceAtLeast(1f)
            val availH = (height - 20f).coerceAtLeast(1f)
            val scale = minOf(availW / spanX, availH / spanY)
            val offsetX = left + (width - spanX * scale) / 2f - minX * scale
            val offsetY = top + (height - 14f - spanY * scale) / 2f - minY * scale
            sig.strokes.forEach { stroke ->
                val pts = stroke.points
                if (pts.size >= 2) {
                    val path = Path().apply {
                        moveTo(pts[0].x * scale + offsetX, pts[0].y * scale + offsetY)
                        for (i in 1 until pts.size) {
                            lineTo(pts[i].x * scale + offsetX, pts[i].y * scale + offsetY)
                        }
                    }
                    canvas.drawPath(path, inkPaint)
                }
            }
        }
        canvas.drawText(label.take(36), left + 6f, top + height - 5f, mutedPaint)
    }

    private fun drawFooter(
        canvas: Canvas,
        pageNumber: Int,
        totalPages: Int?,
        footerText: String,
        mutedPaint: Paint,
        dividerPaint: Paint
    ) {
        val footerY = PAGE_HEIGHT - 26f
        canvas.drawLine(MARGIN_X, footerY - 12f, PAGE_WIDTH - MARGIN_X, footerY - 12f, dividerPaint)
        canvas.drawText(footerText.take(78), MARGIN_X, footerY, mutedPaint)
        val pageText = if (totalPages != null && totalPages >= pageNumber) {
            "Seite $pageNumber von $totalPages"
        } else {
            "Seite $pageNumber"
        }
        canvas.drawText(pageText, PAGE_WIDTH - MARGIN_X - mutedPaint.measureText(pageText), footerY, mutedPaint)
    }

    fun sharePdf(context: Context, pdfFile: File, subject: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "PDF-Bericht teilen"))
    }

    internal fun resolveHeaderTitle(branding: BrandingConfig): String =
        branding.companyDisplayName.ifBlank { "ComplianceGuard" }

    internal fun resolveHeaderSubtitle(branding: BrandingConfig, formattedDate: String): String =
        if (branding.companyDisplayName.isNotBlank()) {
            "Erstellt mit ComplianceGuard  •  $formattedDate"
        } else {
            "Audit- und Prüfbericht  •  Erstellt am $formattedDate"
        }

    internal fun resolveFooterLabel(branding: BrandingConfig): String =
        branding.reportFooterText.ifBlank {
            "ComplianceGuard  •  Automatisch generierter Prüfbericht"
        }

    fun printPdf(context: Context, pdfFile: File, jobName: String) {
        val printManager = context.getSystemService(PrintManager::class.java) ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(pdfFile.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) {
                    callback?.onWriteFailed("Ausgabeziel nicht verfügbar")
                    return
                }
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.localizedMessage ?: "Druckfehler")
                }
            }
        }
        printManager.print(jobName, adapter, null)
    }
}
