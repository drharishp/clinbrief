package com.example.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.ClinicLogoStore
import com.example.data.model.AssessmentReport
import com.example.data.model.ClinicProfile
import com.example.data.model.Invoice
import com.example.data.model.OcrScan
import com.example.data.model.formatCurrency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object ClinicalPdfGenerator {
    private const val PAGE_WIDTH = 595   // A4 portrait width in points (72 dpi)
    private const val PAGE_HEIGHT = 842  // A4 portrait height in points
    private const val MARGIN_H = 40f
    private const val MARGIN_TOP = 38f
    private const val FOOTER_HEIGHT = 48f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_H * 2)

    private val COLOR_TEAL = Color.parseColor("#0D5C56")
    private val COLOR_TEAL_DARK = Color.parseColor("#083E3A")
    private val COLOR_SAGE_BG = Color.parseColor("#EEF5F2")
    private val COLOR_OCHRE = Color.parseColor("#B97828")
    private val COLOR_OCHRE_BG = Color.parseColor("#FDF5E9")
    private val COLOR_INK = Color.parseColor("#142220")
    private val COLOR_MUTED = Color.parseColor("#516560")
    private val COLOR_RULE = Color.parseColor("#CFDAD6")
    private val COLOR_ROW_ALT = Color.parseColor("#F7F9F8")

    private class PagedCanvasWriter(
        private val document: PdfDocument,
        private val profile: ClinicProfile,
        private val docReference: String,
        private val serifBold: Typeface,
        private val sansRegular: Typeface,
        private val sansBold: Typeface,
        private val monoRegular: Typeface
    ) {
        var pageNumber = 0
            private set
        var currentPage: PdfDocument.Page? = null
            private set
        var canvas: Canvas = Canvas()
            private set
        var cursorY: Float = MARGIN_TOP

        val bottomLimit: Float = PAGE_HEIGHT - FOOTER_HEIGHT - 14f

        fun startFirstPage(logoBitmap: Bitmap?) {
            finishCurrentPage()
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = document.startPage(info)
            currentPage = page
            canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            cursorY = drawFullLetterhead(canvas, profile, logoBitmap, serifBold, sansRegular, sansBold)
        }

        fun startContinuationPage(runningTitle: String) {
            finishCurrentPage()
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = document.startPage(info)
            currentPage = page
            canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            cursorY = drawCompactHeader(canvas, profile, runningTitle, docReference, serifBold, sansRegular, monoRegular)
        }

        fun ensureSpace(neededHeight: Float, runningTitle: String) {
            if (cursorY + neededHeight > bottomLimit) {
                startContinuationPage(runningTitle)
            }
        }

        fun finishCurrentPage() {
            currentPage?.let { page ->
                drawFooter(page.canvas, profile, pageNumber, docReference, sansRegular, monoRegular)
                document.finishPage(page)
                currentPage = null
            }
        }
    }

    suspend fun generateAssessmentReportPdf(
        context: Context,
        profile: ClinicProfile,
        report: AssessmentReport,
        integratedScans: List<OcrScan>,
        attachedInvoice: Invoice? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        val document = PdfDocument()
        try {
            val serifBold = loadTypeface(context, R.font.fraunces, Typeface.SERIF, Typeface.BOLD)
            val sansRegular = loadTypeface(context, R.font.plus_jakarta_sans, Typeface.SANS_SERIF, Typeface.NORMAL)
            val sansBold = Typeface.create(sansRegular, Typeface.BOLD)
            val monoRegular = loadTypeface(context, R.font.jetbrains_mono, Typeface.MONOSPACE, Typeface.NORMAL)
            val logoBitmap = ClinicLogoStore.loadLogoBitmap(context)

            val writer = PagedCanvasWriter(
                document = document,
                profile = profile,
                docReference = report.reportNumber.ifBlank { "CLINICAL-REPORT" },
                serifBold = serifBold,
                sansRegular = sansRegular,
                sansBold = sansBold,
                monoRegular = monoRegular
            )

            writer.startFirstPage(logoBitmap)
            val runningTitle = "Clinical Assessment Report — ${report.patientName}"

            // Document Title Banner
            drawDocumentBanner(
                writer = writer,
                categoryLabel = "CONFIDENTIAL CLINICAL ASSESSMENT REPORT",
                title = report.title.ifBlank { "Clinical Assessment Report" },
                refNumber = report.reportNumber,
                dateText = report.assessmentDate,
                statusText = report.statusEnum().label.uppercase(),
                accentColor = COLOR_TEAL,
                serifBold = serifBold,
                sansBold = sansBold,
                monoRegular = monoRegular
            )

            // Two-column Receiving Clinician & Patient Card
            drawClinicianAndPatientGrid(writer, report, sansRegular, sansBold, monoRegular)

            // Clinical Sections (Structured Template Fields)
            drawNarrativeSection(
                writer = writer,
                heading = "1. Clinical History",
                body = report.effectiveClinicalHistory().ifBlank { "Not recorded." },
                runningTitle = runningTitle,
                sansRegular = sansRegular,
                sansBold = sansBold
            )

            drawNarrativeSection(
                writer = writer,
                heading = "2. MSE (Mental Status Examination)",
                body = report.effectiveMse().ifBlank { "Not recorded." },
                runningTitle = runningTitle,
                sansRegular = sansRegular,
                sansBold = sansBold
            )

            drawNarrativeSection(
                writer = writer,
                heading = "3. Diagnosis",
                body = report.effectiveDiagnosis().ifBlank { "Pending clinical formulation." },
                runningTitle = runningTitle,
                sansRegular = sansRegular,
                sansBold = sansBold
            )

            drawNarrativeSection(
                writer = writer,
                heading = "4. Prescription",
                body = report.effectivePrescription().ifBlank { "No prescriptions recorded." },
                runningTitle = runningTitle,
                sansRegular = sansRegular,
                sansBold = sansBold
            )

            // Integrated OCR Outputs Section
            if (integratedScans.isNotEmpty()) {
                writer.ensureSpace(72f, runningTitle)
                drawSectionTitleBar(writer, "5. Integrated OCR Document Outputs (${integratedScans.size})", sansBold)
                integratedScans.forEachIndexed { idx, scan ->
                    drawOcrScanBlock(writer, idx + 1, scan, runningTitle, sansRegular, sansBold, monoRegular)
                }
            }

            // Clinician Signature Block
            drawSignatureBlock(writer, profile, report.assessmentDate, runningTitle, serifBold, sansRegular, sansBold)

            // Optional Combined Invoice Page
            if (attachedInvoice != null) {
                writer.startFirstPage(logoBitmap)
                renderInvoiceBody(
                    writer = writer,
                    invoice = attachedInvoice,
                    serifBold = serifBold,
                    sansRegular = sansRegular,
                    sansBold = sansBold,
                    monoRegular = monoRegular
                )
            }

            writer.finishCurrentPage()

            val exportDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
            val safeRef = report.reportNumber.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "report" }
            val suffix = if (attachedInvoice != null) "_with_invoice" else ""
            val outFile = File(exportDir, "Assessment_${safeRef}${suffix}.pdf")
            FileOutputStream(outFile).use { document.writeTo(it) }
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            document.close()
        }
    }

    suspend fun generateInvoicePdf(
        context: Context,
        profile: ClinicProfile,
        invoice: Invoice
    ): Result<File> = withContext(Dispatchers.IO) {
        val document = PdfDocument()
        try {
            val serifBold = loadTypeface(context, R.font.fraunces, Typeface.SERIF, Typeface.BOLD)
            val sansRegular = loadTypeface(context, R.font.plus_jakarta_sans, Typeface.SANS_SERIF, Typeface.NORMAL)
            val sansBold = Typeface.create(sansRegular, Typeface.BOLD)
            val monoRegular = loadTypeface(context, R.font.jetbrains_mono, Typeface.MONOSPACE, Typeface.NORMAL)
            val logoBitmap = ClinicLogoStore.loadLogoBitmap(context)

            val writer = PagedCanvasWriter(
                document = document,
                profile = profile,
                docReference = invoice.invoiceNumber.ifBlank { "INVOICE" },
                serifBold = serifBold,
                sansRegular = sansRegular,
                sansBold = sansBold,
                monoRegular = monoRegular
            )

            writer.startFirstPage(logoBitmap)
            renderInvoiceBody(writer, invoice, serifBold, sansRegular, sansBold, monoRegular)
            writer.finishCurrentPage()

            val exportDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
            val safeRef = invoice.invoiceNumber.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "invoice" }
            val outFile = File(exportDir, "Invoice_${safeRef}.pdf")
            FileOutputStream(outFile).use { document.writeTo(it) }
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            document.close()
        }
    }

    private fun renderInvoiceBody(
        writer: PagedCanvasWriter,
        invoice: Invoice,
        serifBold: Typeface,
        sansRegular: Typeface,
        sansBold: Typeface,
        monoRegular: Typeface
    ) {
        val runningTitle = "Invoice ${invoice.invoiceNumber} — ${invoice.patientName}"

        drawDocumentBanner(
            writer = writer,
            categoryLabel = "CLINICAL SERVICES INVOICE",
            title = "Statement & Fee Schedule",
            refNumber = invoice.invoiceNumber,
            dateText = "Issued: ${invoice.issueDate}" + if (invoice.dueDate.isNotBlank()) "  |  Due: ${invoice.dueDate}" else "",
            statusText = invoice.statusEnum().label.uppercase(),
            accentColor = COLOR_OCHRE,
            serifBold = serifBold,
            sansBold = sansBold,
            monoRegular = monoRegular
        )

        // Bill-To Card
        val billBoxTop = writer.cursorY
        val billPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ROW_ALT }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_RULE
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val boxRect = RectF(MARGIN_H, billBoxTop, PAGE_WIDTH - MARGIN_H, billBoxTop + 68f)
        writer.canvas.drawRoundRect(boxRect, 6f, 6f, billPaint)
        writer.canvas.drawRoundRect(boxRect, 6f, 6f, borderPaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 8f
            typeface = sansBold
        }
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            textSize = 10f
            typeface = sansBold
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 8.5f
            typeface = sansRegular
        }

        writer.canvas.drawText("BILL TO / PATIENT", MARGIN_H + 12f, billBoxTop + 16f, labelPaint)
        writer.canvas.drawText(invoice.patientName, MARGIN_H + 12f, billBoxTop + 31f, valPaint)
        if (invoice.recipientName.isNotBlank()) {
            writer.canvas.drawText("Attn: ${invoice.recipientName}", MARGIN_H + 12f, billBoxTop + 45f, subPaint)
        }
        if (invoice.recipientAddress.isNotBlank()) {
            writer.canvas.drawText(invoice.recipientAddress.take(78), MARGIN_H + 12f, billBoxTop + 58f, subPaint)
        }

        writer.cursorY = billBoxTop + 82f

        // Table Header
        val colDescX = MARGIN_H + 8f
        val colCodeX = MARGIN_H + 265f
        val colQtyX = MARGIN_H + 345f
        val colRateX = MARGIN_H + 415f
        val colAmtRight = PAGE_WIDTH - MARGIN_H - 8f

        val headerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEAL }
        writer.canvas.drawRect(MARGIN_H, writer.cursorY, PAGE_WIDTH - MARGIN_H, writer.cursorY + 24f, headerBg)

        val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.5f
            typeface = sansBold
        }
        val thRight = Paint(thPaint).apply { textAlign = Paint.Align.RIGHT }

        val hy = writer.cursorY + 15.5f
        writer.canvas.drawText("SERVICE DESCRIPTION", colDescX, hy, thPaint)
        writer.canvas.drawText("CODE", colCodeX, hy, thPaint)
        writer.canvas.drawText("QTY", colQtyX, hy, thPaint)
        writer.canvas.drawText("UNIT FEE", colRateX, hy, thPaint)
        writer.canvas.drawText("AMOUNT", colAmtRight, hy, thRight)
        writer.cursorY += 24f

        val items = invoice.parsedLineItems()
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            textSize = 9.2f
            typeface = sansRegular
        }
        val monoCell = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            textSize = 8.8f
            typeface = monoRegular
        }
        val monoRight = Paint(monoCell).apply { textAlign = Paint.Align.RIGHT }
        val altBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ROW_ALT }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_RULE
            strokeWidth = 0.6f
        }

        items.forEachIndexed { idx, item ->
            writer.ensureSpace(28f, runningTitle)
            val rowTop = writer.cursorY
            if (idx % 2 == 1) {
                writer.canvas.drawRect(MARGIN_H, rowTop, PAGE_WIDTH - MARGIN_H, rowTop + 24f, altBg)
            }
            val ry = rowTop + 15.5f
            writer.canvas.drawText(item.description.take(44), colDescX, ry, cellPaint)
            writer.canvas.drawText(item.code.ifBlank { "—" }.take(12), colCodeX, ry, monoCell)
            writer.canvas.drawText(item.quantity.toString(), colQtyX, ry, monoCell)
            writer.canvas.drawText(
                formatCurrency(item.unitPriceCents, invoice.currencySymbol),
                colRateX,
                ry,
                monoCell
            )
            writer.canvas.drawText(
                formatCurrency(item.lineTotalCents, invoice.currencySymbol),
                colAmtRight,
                ry,
                monoRight
            )
            writer.canvas.drawLine(MARGIN_H, rowTop + 24f, PAGE_WIDTH - MARGIN_H, rowTop + 24f, linePaint)
            writer.cursorY += 24f
        }

        writer.cursorY += 14f
        writer.ensureSpace(120f, runningTitle)

        // Totals Summary Box on Right
        val sumLeft = PAGE_WIDTH - MARGIN_H - 220f
        val sumRight = PAGE_WIDTH - MARGIN_H
        val sumTop = writer.cursorY

        fun drawSummaryRow(label: String, amount: String, bold: Boolean = false, bg: Int? = null) {
            if (bg != null) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg }
                writer.canvas.drawRoundRect(
                    RectF(sumLeft, writer.cursorY - 12f, sumRight, writer.cursorY + 9f),
                    4f,
                    4f,
                    p
                )
            }
            val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (bold) COLOR_TEAL_DARK else COLOR_MUTED
                textSize = if (bold) 10.5f else 9f
                typeface = if (bold) sansBold else sansRegular
            }
            val vp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (bold) COLOR_TEAL_DARK else COLOR_INK
                textSize = if (bold) 11f else 9.2f
                typeface = if (bold) Typeface.create(monoRegular, Typeface.BOLD) else monoRegular
                textAlign = Paint.Align.RIGHT
            }
            writer.canvas.drawText(label, sumLeft + 8f, writer.cursorY, lp)
            writer.canvas.drawText(amount, sumRight - 8f, writer.cursorY, vp)
            writer.cursorY += if (bold) 24f else 18f
        }

        writer.cursorY = sumTop + 12f
        drawSummaryRow("Subtotal", formatCurrency(invoice.subtotalCents, invoice.currencySymbol))
        if (invoice.discountCents > 0L) {
            drawSummaryRow("Discount", "-${formatCurrency(invoice.discountCents, invoice.currencySymbol)}")
        }
        if (invoice.taxPercent > 0.0) {
            drawSummaryRow(
                "Tax (${String.format("%.1f", invoice.taxPercent)}%)",
                formatCurrency(invoice.taxCents, invoice.currencySymbol)
            )
        }
        writer.cursorY += 4f
        drawSummaryRow(
            "TOTAL DUE",
            formatCurrency(invoice.totalCents, invoice.currencySymbol),
            bold = true,
            bg = COLOR_SAGE_BG
        )

        // Payment Notes
        if (invoice.paymentNotes.isNotBlank()) {
            writer.cursorY += 12f
            drawNarrativeSection(
                writer = writer,
                heading = "Payment Instructions & Notes",
                body = invoice.paymentNotes,
                runningTitle = runningTitle,
                sansRegular = sansRegular,
                sansBold = sansBold
            )
        }
    }

    private fun drawFullLetterhead(
        canvas: Canvas,
        profile: ClinicProfile,
        logoBitmap: Bitmap?,
        serifBold: Typeface,
        sansRegular: Typeface,
        sansBold: Typeface
    ): Float {
        // Top Teal Accent Bar
        val topBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEAL }
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 8f, topBarPaint)
        val goldBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_OCHRE }
        canvas.drawRect(0f, 8f, 140f, 10.5f, goldBarPaint)

        val headerTop = 26f
        val logoSize = 54f
        val logoLeft = MARGIN_H
        val logoRect = RectF(logoLeft, headerTop, logoLeft + logoSize, headerTop + logoSize)

        if (logoBitmap != null) {
            val frameBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            val frameBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_RULE
                style = Paint.Style.STROKE
                strokeWidth = 0.8f
            }
            canvas.drawRoundRect(logoRect, 8f, 8f, frameBg)
            val innerRect = RectF(
                logoRect.left + 3f,
                logoRect.top + 3f,
                logoRect.right - 3f,
                logoRect.bottom - 3f
            )
            canvas.drawBitmap(logoBitmap, null, innerRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            canvas.drawRoundRect(logoRect, 8f, 8f, frameBorder)
        }

        // Word-mark + Tagline beside logo
        val wordMarkX = logoLeft + logoSize + 12f
        val wordMarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEAL_DARK
            textSize = 18f
            typeface = serifBold
        }
        canvas.drawText(
            profile.clinicWordMark.ifBlank { "ClinBrief Clinical Practice" }.take(34),
            wordMarkX,
            headerTop + 22f,
            wordMarkPaint
        )

        val taglinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 8.8f
            typeface = sansRegular
        }
        if (profile.tagline.isNotBlank()) {
            canvas.drawText(profile.tagline.take(48), wordMarkX, headerTop + 36f, taglinePaint)
        }
        val clinicianLine = listOf(profile.clinicianName, profile.credentials)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        if (clinicianLine.isNotBlank()) {
            val credPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_INK
                textSize = 8.5f
                typeface = sansBold
            }
            canvas.drawText(clinicianLine.take(48), wordMarkX, headerTop + 50f, credPaint)
        }

        // Contact Details right-aligned
        val contactPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 7.8f
            typeface = sansRegular
            textAlign = Paint.Align.RIGHT
        }
        val rightX = PAGE_WIDTH - MARGIN_H
        val contactLines = buildList {
            if (profile.address.isNotBlank()) add(profile.address.replace('\n', ' ').take(44))
            val phoneEmail = listOf(profile.phone, profile.email).filter { it.isNotBlank() }.joinToString("  •  ")
            if (phoneEmail.isNotBlank()) add(phoneEmail.take(48))
            if (profile.website.isNotBlank()) add(profile.website.take(44))
            if (profile.licenseNumber.isNotBlank()) add("Reg / License: ${profile.licenseNumber.take(30)}")
        }
        var contactY = headerTop + 13f
        contactLines.forEach { line ->
            canvas.drawText(line, rightX, contactY, contactPaint)
            contactY += 11.5f
        }

        val dividerY = maxOf(headerTop + logoSize + 12f, contactY + 4f)
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEAL
            strokeWidth = 1.4f
        }
        canvas.drawLine(MARGIN_H, dividerY, PAGE_WIDTH - MARGIN_H, dividerY, rulePaint)
        return dividerY + 14f
    }

    private fun drawCompactHeader(
        canvas: Canvas,
        profile: ClinicProfile,
        runningTitle: String,
        docReference: String,
        serifBold: Typeface,
        sansRegular: Typeface,
        monoRegular: Typeface
    ): Float {
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEAL }
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 4f, barPaint)

        val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEAL_DARK
            textSize = 9.5f
            typeface = serifBold
        }
        val midPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 8f
            typeface = sansRegular
        }
        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 8f
            typeface = monoRegular
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(profile.clinicWordMark.take(28), MARGIN_H, 26f, leftPaint)
        canvas.drawText(runningTitle.take(44), MARGIN_H, 38f, midPaint)
        canvas.drawText(docReference, PAGE_WIDTH - MARGIN_H, 26f, rightPaint)

        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_RULE
            strokeWidth = 0.8f
        }
        canvas.drawLine(MARGIN_H, 45f, PAGE_WIDTH - MARGIN_H, 45f, rulePaint)
        return 58f
    }

    private fun drawDocumentBanner(
        writer: PagedCanvasWriter,
        categoryLabel: String,
        title: String,
        refNumber: String,
        dateText: String,
        statusText: String,
        accentColor: Int,
        serifBold: Typeface,
        sansBold: Typeface,
        monoRegular: Typeface
    ) {
        val top = writer.cursorY
        val catPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 8f
            typeface = sansBold
            letterSpacing = 0.12f
        }
        writer.canvas.drawText(categoryLabel, MARGIN_H, top + 8f, catPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            textSize = 16.5f
            typeface = serifBold
        }
        writer.canvas.drawText(title.take(54), MARGIN_H, top + 27f, titlePaint)

        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 8.5f
            typeface = monoRegular
        }
        val metaLine = buildString {
            if (refNumber.isNotBlank()) append("REF: $refNumber")
            if (dateText.isNotBlank()) {
                if (isNotEmpty()) append("   |   ")
                append(dateText)
            }
        }
        writer.canvas.drawText(metaLine, MARGIN_H, top + 41f, metaPaint)

        // Status Pill on right
        val pillWidth = 76f
        val pillRect = RectF(
            PAGE_WIDTH - MARGIN_H - pillWidth,
            top + 6f,
            PAGE_WIDTH - MARGIN_H,
            top + 24f
        )
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (accentColor == COLOR_OCHRE) COLOR_OCHRE_BG else COLOR_SAGE_BG
        }
        writer.canvas.drawRoundRect(pillRect, 9f, 9f, pillBg)
        val pillText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 7.8f
            typeface = sansBold
            textAlign = Paint.Align.CENTER
        }
        writer.canvas.drawText(statusText, pillRect.centerX(), pillRect.centerY() + 2.8f, pillText)

        writer.cursorY = top + 54f
    }

    private fun drawClinicianAndPatientGrid(
        writer: PagedCanvasWriter,
        report: AssessmentReport,
        sansRegular: Typeface,
        sansBold: Typeface,
        monoRegular: Typeface
    ) {
        val top = writer.cursorY
        val cardHeight = 76f
        val halfW = (CONTENT_WIDTH - 10f) / 2f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ROW_ALT }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_RULE
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val leftRect = RectF(MARGIN_H, top, MARGIN_H + halfW, top + cardHeight)
        val rightRect = RectF(MARGIN_H + halfW + 10f, top, PAGE_WIDTH - MARGIN_H, top + cardHeight)

        writer.canvas.drawRoundRect(leftRect, 6f, 6f, bgPaint)
        writer.canvas.drawRoundRect(leftRect, 6f, 6f, borderPaint)
        writer.canvas.drawRoundRect(rightRect, 6f, 6f, bgPaint)
        writer.canvas.drawRoundRect(rightRect, 6f, 6f, borderPaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEAL
            textSize = 7.6f
            typeface = sansBold
        }
        val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            textSize = 10f
            typeface = sansBold
        }
        val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 8.4f
            typeface = sansRegular
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 8f
            typeface = monoRegular
        }

        // Left: Receiving Clinician
        val lx = leftRect.left + 10f
        writer.canvas.drawText("PREPARED FOR (RECEIVING CLINICIAN)", lx, top + 15f, labelPaint)
        writer.canvas.drawText(
            report.recipientClinician.ifBlank { "Attending / Referring Clinician" }.take(34),
            lx,
            top + 31f,
            mainPaint
        )
        if (report.recipientClinic.isNotBlank()) {
            writer.canvas.drawText(report.recipientClinic.take(38), lx, top + 45f, detailPaint)
        }
        if (report.recipientEmail.isNotBlank()) {
            writer.canvas.drawText(report.recipientEmail.take(38), lx, top + 59f, monoPaint)
        }

        // Right: Patient Particulars
        val rx = rightRect.left + 10f
        writer.canvas.drawText("PATIENT PARTICULARS", rx, top + 15f, labelPaint)
        writer.canvas.drawText(report.patientName.take(34), rx, top + 31f, mainPaint)
        val demoLine = listOfNotNull(
            report.patientDob.takeIf { it.isNotBlank() }?.let { "DOB/Age: $it" },
            report.patientGender.takeIf { it.isNotBlank() }
        ).joinToString("  •  ")
        if (demoLine.isNotBlank()) {
            writer.canvas.drawText(demoLine.take(38), rx, top + 45f, detailPaint)
        }
        if (report.patientIdCode.isNotBlank()) {
            writer.canvas.drawText("Chart / MRN: ${report.patientIdCode.take(26)}", rx, top + 59f, monoPaint)
        }

        writer.cursorY = top + cardHeight + 16f
    }

    private fun drawSectionTitleBar(
        writer: PagedCanvasWriter,
        heading: String,
        sansBold: Typeface
    ) {
        val barRect = RectF(MARGIN_H, writer.cursorY, PAGE_WIDTH - MARGIN_H, writer.cursorY + 20f)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_SAGE_BG }
        writer.canvas.drawRoundRect(barRect, 4f, 4f, bg)
        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEAL }
        writer.canvas.drawRect(MARGIN_H, writer.cursorY, MARGIN_H + 3.5f, writer.cursorY + 20f, accent)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEAL_DARK
            textSize = 9.5f
            typeface = sansBold
        }
        writer.canvas.drawText(heading, MARGIN_H + 10f, writer.cursorY + 13.5f, textPaint)
        writer.cursorY += 26f
    }

    private fun drawNarrativeSection(
        writer: PagedCanvasWriter,
        heading: String,
        body: String,
        runningTitle: String,
        sansRegular: Typeface,
        sansBold: Typeface
    ) {
        writer.ensureSpace(56f, runningTitle)
        drawSectionTitleBar(writer, heading, sansBold)

        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            textSize = 9.4f
            typeface = sansRegular
        }
        drawPaginatedText(writer, body, bodyPaint, MARGIN_H + 2f, CONTENT_WIDTH - 4f, runningTitle)
        writer.cursorY += 12f
    }

    private fun drawOcrScanBlock(
        writer: PagedCanvasWriter,
        index: Int,
        scan: OcrScan,
        runningTitle: String,
        sansRegular: Typeface,
        sansBold: Typeface,
        monoRegular: Typeface
    ) {
        writer.ensureSpace(64f, runningTitle)
        val headerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_OCHRE_BG }
        val headerRect = RectF(MARGIN_H, writer.cursorY, PAGE_WIDTH - MARGIN_H, writer.cursorY + 20f)
        writer.canvas.drawRoundRect(headerRect, 4f, 4f, headerBg)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            textSize = 9f
            typeface = sansBold
        }
        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_OCHRE
            textSize = 7.6f
            typeface = monoRegular
            textAlign = Paint.Align.RIGHT
        }
        writer.canvas.drawText(
            "OCR Exhibit $index: ${scan.documentTitle.take(46)}",
            MARGIN_H + 8f,
            writer.cursorY + 13.2f,
            titlePaint
        )
        writer.canvas.drawText(
            "${scan.sourceEnum().label} • ${scan.pageCount}p",
            PAGE_WIDTH - MARGIN_H - 8f,
            writer.cursorY + 13.2f,
            tagPaint
        )
        writer.cursorY += 25f

        if (scan.summaryNote.isNotBlank()) {
            val notePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEAL_DARK
                textSize = 8.8f
                typeface = sansBold
            }
            drawPaginatedText(
                writer,
                "Clinician Note: ${scan.summaryNote}",
                notePaint,
                MARGIN_H + 8f,
                CONTENT_WIDTH - 16f,
                runningTitle
            )
            writer.cursorY += 4f
        }

        val ocrTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            textSize = 8.6f
            typeface = sansRegular
        }
        drawPaginatedText(
            writer,
            scan.extractedText.ifBlank { "[Empty OCR output]" },
            ocrTextPaint,
            MARGIN_H + 8f,
            CONTENT_WIDTH - 16f,
            runningTitle
        )
        writer.cursorY += 12f
    }

    private fun drawPaginatedText(
        writer: PagedCanvasWriter,
        text: String,
        paint: TextPaint,
        leftX: Float,
        width: Float,
        runningTitle: String
    ) {
        val paragraphs = text.split("\n")
        for (paragraph in paragraphs) {
            if (paragraph.isBlank()) {
                writer.cursorY += 6f
                continue
            }
            val layout = StaticLayout.Builder
                .obtain(paragraph, 0, paragraph.length, paint, width.toInt().coerceAtLeast(100))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2.5f, 1.0f)
                .setIncludePad(false)
                .build()

            for (lineIndex in 0 until layout.lineCount) {
                val lineTop = layout.getLineTop(lineIndex)
                val lineBottom = layout.getLineBottom(lineIndex)
                val lineHeight = (lineBottom - lineTop).toFloat()
                writer.ensureSpace(lineHeight + 4f, runningTitle)

                val lineStart = layout.getLineStart(lineIndex)
                val lineEnd = layout.getLineEnd(lineIndex)
                val lineText = paragraph.substring(lineStart, lineEnd)
                val baselineOffset = layout.getLineBaseline(lineIndex) - lineTop
                writer.canvas.drawText(lineText, leftX, writer.cursorY + baselineOffset, paint)
                writer.cursorY += lineHeight
            }
            writer.cursorY += 3f
        }
    }

    private fun drawSignatureBlock(
        writer: PagedCanvasWriter,
        profile: ClinicProfile,
        assessmentDate: String,
        runningTitle: String,
        serifBold: Typeface,
        sansRegular: Typeface,
        sansBold: Typeface
    ) {
        writer.ensureSpace(88f, runningTitle)
        writer.cursorY += 10f
        val top = writer.cursorY

        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_RULE
            strokeWidth = 0.8f
        }
        writer.canvas.drawLine(MARGIN_H, top, PAGE_WIDTH - MARGIN_H, top, rulePaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 8f
            typeface = sansRegular
        }
        val sigNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEAL_DARK
            textSize = 12f
            typeface = serifBold
        }
        val credPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            textSize = 8.6f
            typeface = sansBold
        }

        writer.canvas.drawText("Assessed & Signed By:", MARGIN_H, top + 18f, labelPaint)
        writer.canvas.drawText(
            profile.clinicianName.ifBlank { profile.clinicWordMark },
            MARGIN_H,
            top + 36f,
            sigNamePaint
        )
        val details = listOf(profile.credentials, profile.licenseNumber.takeIf { it.isNotBlank() }?.let { "Reg: $it" })
            .filterNotNull()
            .filter { it.isNotBlank() }
            .joinToString("  •  ")
        if (details.isNotBlank()) {
            writer.canvas.drawText(details, MARGIN_H, top + 50f, credPaint)
        }
        writer.canvas.drawText("Date: $assessmentDate", MARGIN_H, top + 64f, labelPaint)
        writer.cursorY = top + 74f
    }

    private fun drawFooter(
        canvas: Canvas,
        profile: ClinicProfile,
        pageNumber: Int,
        docReference: String,
        sansRegular: Typeface,
        monoRegular: Typeface
    ) {
        val footerTop = PAGE_HEIGHT - FOOTER_HEIGHT
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_RULE
            strokeWidth = 0.7f
        }
        canvas.drawLine(MARGIN_H, footerTop, PAGE_WIDTH - MARGIN_H, footerTop, rulePaint)

        val disclaimerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 7f
            typeface = sansRegular
        }
        val disclaimer = profile.footerDisclaimer.ifBlank {
            "CONFIDENTIAL CLINICAL RECORD — Prepared by ${profile.clinicWordMark}."
        }
        val layout = StaticLayout.Builder
            .obtain(disclaimer, 0, disclaimer.length, disclaimerPaint, (CONTENT_WIDTH - 90f).toInt())
            .setMaxLines(2)
            .build()
        canvas.save()
        canvas.translate(MARGIN_H, footerTop + 8f)
        layout.draw(canvas)
        canvas.restore()

        val pagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 7.5f
            typeface = monoRegular
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("$docReference  •  Page $pageNumber", PAGE_WIDTH - MARGIN_H, footerTop + 20f, pagePaint)
    }

    private fun loadTypeface(context: Context, fontRes: Int, fallback: Typeface, style: Int): Typeface {
        return try {
            val loaded = ResourcesCompat.getFont(context, fontRes)
            if (loaded != null) Typeface.create(loaded, style) else Typeface.create(fallback, style)
        } catch (_: Exception) {
            Typeface.create(fallback, style)
        }
    }
}
