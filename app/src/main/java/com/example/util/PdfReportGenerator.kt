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

    private fun isGerman(locale: Locale): Boolean =
        locale.language.equals("de", ignoreCase = true)

    fun generatePdf(
        context: Context,
        audit: AuditEntity,
        items: List<ChecklistItemEntity>,
        branding: BrandingConfig = BrandingConfig(),
        locale: Locale = Locale.getDefault()
    ): File {
        EvidencePhotoStorage.cleanupOldExportCaches(context)
        val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
        val safeName = audit.title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40).ifBlank { "audit" }
        val outputFile = File(reportsDir, "ComplianceGuard_${safeName}_${audit.id}.pdf")

        // Pass 1: count pages using exact image aspect ratios via bounds-only decoding
        val countingPdf = PdfDocument()
        val totalPages = renderDocument(
            pdf = countingPdf,
            context = context,
            audit = audit,
            items = items,
            branding = branding,
            totalPages = null,
            drawImages = false,
            locale = locale
        )
        countingPdf.close()

        // Pass 2: render final document with exact "Page X of Y" and embedded images
        val finalPdf = PdfDocument()
        renderDocument(
            pdf = finalPdf,
            context = context,
            audit = audit,
            items = items,
            branding = branding,
            totalPages = totalPages,
            drawImages = true,
            locale = locale
        )

        FileOutputStream(outputFile).use { out ->
            finalPdf.writeTo(out)
        }
        finalPdf.close()
        return outputFile
    }

    private fun ellipsizeToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val suffix = "…"
        var end = text.length
        while (end > 0 && paint.measureText(text.substring(0, end) + suffix) > maxWidth) {
            end--
        }
        return if (end <= 0) "" else text.substring(0, end).trimEnd() + suffix
    }

    private fun renderDocument(
        pdf: PdfDocument,
        context: Context,
        audit: AuditEntity,
        items: List<ChecklistItemEntity>,
        branding: BrandingConfig,
        totalPages: Int?,
        drawImages: Boolean,
        locale: Locale
    ): Int {
        val german = isGerman(locale)
        val dateFormat = SimpleDateFormat(if (german) "dd.MM.yyyy HH:mm" else "yyyy-MM-dd HH:mm", locale)
        val refId = resolveAuditRefId(audit)
        val metrics = buildSummaryMetrics(items)
        val scoreDisplay = if (audit.hasAssessedScore()) "${audit.complianceScore} %" else "—"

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
        val footerLabel = resolveFooterLabel(branding, locale)

        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = page.canvas
        var y = MARGIN_TOP

        fun startNewPage() {
            drawFooter(canvas, pageNumber, totalPages, footerLabel, mutedPaint, dividerPaint, locale)
            pdf.finishPage(page)
            pageNumber += 1
            page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            canvas = page.canvas
            val idPrefix = if (german) "Prüf-ID" else "Ref ID"
            val rightHeader = "$idPrefix: $refId  •  ${audit.title.take(28)}"
            val rightWidth = mutedPaint.measureText(rightHeader)
            val leftMaxW = (CONTENT_WIDTH - rightWidth - 16f).coerceAtLeast(80f)
            canvas.drawText(ellipsizeToWidth(headerTitle, mutedPaint, leftMaxW), MARGIN_X, 26f, mutedPaint)
            canvas.drawText(rightHeader, PAGE_WIDTH - MARGIN_X - rightWidth, 26f, mutedPaint)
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

        // Top Header Banner (Page 1) — reserve logo space so text never overlaps logo
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 74f, headerBandPaint)
        val hasLogo = branding.logoPath.isNotBlank() && File(branding.logoPath).exists()
        val maxBox = 48f
        val headerTextMaxW = if (hasLogo) CONTENT_WIDTH - maxBox - 16f else CONTENT_WIDTH
        val headerSubtitle = resolveHeaderSubtitle(branding, dateFormat.format(Date()), locale)
        canvas.drawText(ellipsizeToWidth(headerTitle, headerTitlePaint, headerTextMaxW), MARGIN_X, 34f, headerTitlePaint)
        canvas.drawText(ellipsizeToWidth("$headerSubtitle  •  ID: $refId", headerSubPaint, headerTextMaxW), MARGIN_X, 54f, headerSubPaint)

        if (drawImages && hasLogo) {
            val logoBitmap = runCatching { BitmapFactory.decodeFile(branding.logoPath) }.getOrNull()
            if (logoBitmap != null) {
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
            add((if (german) "Prüf-ID" else "Ref ID") to refId)
            add((if (german) "Kategorie" else "Category") to ComplianceLabels.categoryLabel(audit.category, locale))
            add((if (german) "Status" else "Status") to ComplianceLabels.auditStatusLabel(audit.status, locale))
            add((if (german) "Unternehmen / Objekt" else "Company / Site") to audit.companyName.ifBlank { "—" })
            add((if (german) "Prüfer / Auditor" else "Inspector") to audit.inspectorName.ifBlank { "—" })
            add((if (german) "Prüfdatum" else "Audit Date") to dateFormat.format(Date(audit.createdAt)))
            if (audit.locationAddress.isNotBlank()) {
                add((if (german) "Standort" else "Location") to audit.locationAddress)
            }
            add((if (german) "Compliance-Score" else "Compliance Score") to scoreDisplay)
        }
        metaRows.forEach { (label, value) ->
            ensureSpace(16f)
            canvas.drawText("$label:", MARGIN_X, y, bodyBoldPaint)
            canvas.drawText(ellipsizeToWidth(value, bodyPaint, CONTENT_WIDTH - 145f), MARGIN_X + 145f, y, bodyPaint)
            y += 15f
        }

        // KPI Summary Strip on Page 1
        y += 10f
        ensureSpace(58f)
        val kpiGap = 8f
        val kpiWidth = (CONTENT_WIDTH - kpiGap * 3f) / 4f
        val kpiHeight = 46f
        val totalLabel = if (german) "Gesamt" else "Total"
        val passedLabel = if (german) "Bestanden" else "Passed"
        val failedLabel = if (german) "Mängel" else "Defects"
        val openLabel = if (german) "Offen" else "Open"
        val kpiEntries = listOf(
            totalLabel to "${metrics.total}",
            passedLabel to "${metrics.passed}",
            failedLabel to "${metrics.failed}",
            openLabel to "${metrics.pending}"
        )
        kpiEntries.forEachIndexed { index, (label, value) ->
            val left = MARGIN_X + index * (kpiWidth + kpiGap)
            val rect = RectF(left, y, left + kpiWidth, y + kpiHeight)
            canvas.drawRoundRect(rect, 6f, 6f, sigBoxPaint)
            canvas.drawRoundRect(rect, 6f, 6f, sigBorderPaint)
            kpiValuePaint.color = when {
                label == failedLabel && metrics.failed > 0 -> Color.rgb(185, 28, 28)
                label == passedLabel -> Color.rgb(21, 128, 61)
                else -> Color.rgb(15, 61, 94)
            }
            val valWidth = kpiValuePaint.measureText(value)
            canvas.drawText(value, left + (kpiWidth - valWidth) / 2f, y + 23f, kpiValuePaint)
            val lblWidth = mutedPaint.measureText(label)
            canvas.drawText(label, left + (kpiWidth - lblWidth) / 2f, y + 38f, mutedPaint)
        }
        y += kpiHeight + 14f

        // Priority Defects Overview Box on Page 1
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
            val alertHeader = if (german) {
                "Prioritäre Mängel-Übersicht (${metrics.failed} gesamt, ${metrics.highOrCriticalFailed} hoch/kritisch):"
            } else {
                "Priority Defects Overview (${metrics.failed} total, ${metrics.highOrCriticalFailed} high/critical):"
            }
            canvas.drawText(alertHeader, MARGIN_X + 10f, y + 17f, alertTextPaint)
            var defectY = y + 32f
            val dayShort = if (german) "Tg." else "d."
            topDefects.forEach { defect ->
                val sev = ComplianceLabels.severityLabel(defect.severity, locale)
                val line = ellipsizeToWidth(
                    "• [$sev, ${defect.deadlineDays} $dayShort] ${defect.question}",
                    bodyPaint,
                    CONTENT_WIDTH - 24f
                )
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
            canvas.drawText(if (german) "Zusammenfassung" else "Executive Summary", MARGIN_X, y, sectionTitlePaint)
            y += 18f
            drawWrapped(audit.executiveReport, bodyPaint, 14f)
            y += 10f
            canvas.drawLine(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y, dividerPaint)
            y += 20f
        }

        // Checklist Items
        if (items.isNotEmpty()) {
            ensureSpace(32f)
            canvas.drawText(
                if (german) "Prüfpunkte (${items.size})" else "Checklist Items (${items.size})",
                MARGIN_X,
                y,
                sectionTitlePaint
            )
            y += 18f
            val maxThumbW = 150f
            val maxThumbH = 100f
            items.forEachIndexed { idx, item ->
                ensureSpace(46f)
                val statusLabel = ComplianceLabels.itemStatusLabel(item.status, locale)
                val severityLabel = ComplianceLabels.severityLabel(item.severity, locale)
                drawWrapped("${idx + 1}. ${item.question}", bodyBoldPaint, 13.5f)
                val metaLine = if (german) {
                    "Kategorie: ${ComplianceLabels.categoryLabel(item.category, locale)}  |  Status: $statusLabel  |  Schweregrad: $severityLabel" +
                        if (item.status == "Failed") "  |  Frist: ${item.deadlineDays} Tage" else ""
                } else {
                    "Category: ${ComplianceLabels.categoryLabel(item.category, locale)}  |  Status: $statusLabel  |  Severity: $severityLabel" +
                        if (item.status == "Failed") "  |  Deadline: ${item.deadlineDays} days" else ""
                }
                canvas.drawText(
                    ellipsizeToWidth(metaLine, mutedPaint, CONTENT_WIDTH - 8f),
                    MARGIN_X + 8f,
                    y,
                    mutedPaint
                )
                y += 12f
                if (item.notes.isNotBlank()) {
                    val notePrefix = if (german) "Notiz" else "Note"
                    drawWrapped("$notePrefix: ${item.notes}", bodyPaint, 12.5f, MARGIN_X + 8f, CONTENT_WIDTH - 8f)
                }
                if (item.photoUri.isNotBlank()) {
                    val dims = EvidencePhotoStorage.readImageDimensions(context, item.photoUri)
                    if (dims != null && dims.first > 0 && dims.second > 0) {
                        val ratio = minOf(maxThumbW / dims.first.toFloat(), maxThumbH / dims.second.toFloat())
                        val drawW = (dims.first * ratio).coerceAtLeast(1f)
                        val drawH = (dims.second * ratio).coerceAtLeast(1f)
                        ensureSpace(drawH + 14f)
                        if (drawImages) {
                            val photoBitmap = EvidencePhotoStorage.loadScaledBitmap(context, item.photoUri, maxDimensionPx = 520)
                            if (photoBitmap != null) {
                                val left = MARGIN_X + 8f
                                canvas.drawBitmap(
                                    photoBitmap,
                                    null,
                                    RectF(left, y, left + drawW, y + drawH),
                                    Paint(Paint.FILTER_BITMAP_FLAG)
                                )
                                canvas.drawRect(left, y, left + drawW, y + drawH, sigBorderPaint)
                                photoBitmap.recycle()
                            }
                        }
                        y += drawH + 8f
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
            canvas.drawText(
                if (german) "Digitale Signaturen & Prüfsumme" else "Digital Signatures & Checksum",
                MARGIN_X,
                y,
                sectionTitlePaint
            )
            y += 16f

            val boxWidth = (CONTENT_WIDTH - 20f) / 2f
            val boxHeight = 68f
            drawSignatureBox(
                canvas = canvas,
                label = "${if (german) "Prüfer" else "Inspector"}: ${audit.inspectorName.ifBlank { "—" }}",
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
                label = if (german) "Objekt- / Geschäftsführung" else "Site / Management",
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
                val signedLabel = if (german) "Signiert am" else "Signed at"
                canvas.drawText("$signedLabel: ${dateFormat.format(Date(audit.signedAt))}", MARGIN_X, y, mutedPaint)
                y += 12f
            }
            if (audit.reportHash.isNotBlank()) {
                val hashLabel = if (german) "SHA-256 Prüfsumme" else "SHA-256 Checksum"
                drawWrapped("$hashLabel: ${audit.reportHash}", mutedPaint, 11f)
            }
        }

        drawFooter(canvas, pageNumber, totalPages, footerLabel, mutedPaint, dividerPaint, locale)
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
        canvas.drawText(ellipsizeToWidth(label, mutedPaint, width - 12f), left + 6f, top + height - 5f, mutedPaint)
    }

    private fun drawFooter(
        canvas: Canvas,
        pageNumber: Int,
        totalPages: Int?,
        footerText: String,
        mutedPaint: Paint,
        dividerPaint: Paint,
        locale: Locale
    ) {
        val german = isGerman(locale)
        val footerY = PAGE_HEIGHT - 26f
        canvas.drawLine(MARGIN_X, footerY - 12f, PAGE_WIDTH - MARGIN_X, footerY - 12f, dividerPaint)
        val pageText = if (totalPages != null && totalPages >= pageNumber) {
            if (german) "Seite $pageNumber von $totalPages" else "Page $pageNumber of $totalPages"
        } else {
            if (german) "Seite $pageNumber" else "Page $pageNumber"
        }
        val pageW = mutedPaint.measureText(pageText)
        canvas.drawText(ellipsizeToWidth(footerText, mutedPaint, CONTENT_WIDTH - pageW - 16f), MARGIN_X, footerY, mutedPaint)
        canvas.drawText(pageText, PAGE_WIDTH - MARGIN_X - pageW, footerY, mutedPaint)
    }

    fun sharePdf(context: Context, pdfFile: File, subject: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooserTitle = if (isGerman(Locale.getDefault())) "PDF-Bericht teilen" else "Share PDF report"
        context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
    }

    internal fun resolveHeaderTitle(branding: BrandingConfig): String =
        branding.companyDisplayName.ifBlank { "ComplianceGuard" }

    internal fun resolveHeaderSubtitle(
        branding: BrandingConfig,
        formattedDate: String,
        locale: Locale = Locale.getDefault()
    ): String {
        val german = isGerman(locale)
        return if (branding.companyDisplayName.isNotBlank()) {
            if (german) "Erstellt mit ComplianceGuard  •  $formattedDate" else "Created with ComplianceGuard  •  $formattedDate"
        } else {
            if (german) "Audit- und Prüfbericht  •  Erstellt am $formattedDate" else "Audit & Inspection Report  •  Generated $formattedDate"
        }
    }

    internal fun resolveFooterLabel(
        branding: BrandingConfig,
        locale: Locale = Locale.getDefault()
    ): String {
        val german = isGerman(locale)
        return branding.reportFooterText.ifBlank {
            if (german) "ComplianceGuard  •  Automatisch generierter Prüfbericht"
            else "ComplianceGuard  •  Locally generated inspection report"
        }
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
                    callback?.onWriteFailed("Destination unavailable")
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
                    callback?.onWriteFailed(e.localizedMessage ?: "Print error")
                }
            }
        }
        printManager.print(jobName, adapter, null)
    }
}
