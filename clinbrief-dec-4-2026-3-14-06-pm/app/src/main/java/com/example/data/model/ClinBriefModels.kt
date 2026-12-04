package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.DecimalFormat
import kotlin.math.roundToLong

enum class ReportStatus(val label: String) {
    DRAFT("Draft"),
    FINALIZED("Finalized");

    companion object {
        fun fromRaw(raw: String?): ReportStatus =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

enum class ScanSourceType(val label: String) {
    IMAGE_SCAN("Image Scan"),
    PDF_DOCUMENT("PDF Report"),
    CAMERA_CAPTURE("Camera Scan"),
    MANUAL_ENTRY("Manual Excerpt");

    companion object {
        fun fromRaw(raw: String?): ScanSourceType =
            entries.firstOrNull { it.name == raw } ?: IMAGE_SCAN
    }
}

enum class InvoiceStatus(val label: String) {
    DRAFT("Draft"),
    ISSUED("Issued"),
    PAID("Paid");

    companion object {
        fun fromRaw(raw: String?): InvoiceStatus =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

@Keep
@IgnoreExtraProperties
data class ClinicProfile(
    @DocumentId val id: String = "clinic",
    val userId: String = "",
    val clinicWordMark: String = "PsyZen Clinical Care",
    val tagline: String = "Psychological & Diagnostic Assessment Practice",
    val clinicianName: String = "",
    val credentials: String = "",
    val licenseNumber: String = "",
    val phone: String = "",
    val email: String = "",
    val website: String = "",
    val address: String = "",
    val footerDisclaimer: String = "CONFIDENTIAL MEDICAL RECORD: Intended solely for the named receiving clinician. Do not distribute without patient consent.",
    val currencySymbol: String = "$",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AssessmentReport(
    @DocumentId val id: String = "",
    val userId: String = "",
    val reportNumber: String = "",
    val title: String = "",
    val assessmentDate: String = "",
    val status: String = ReportStatus.DRAFT.name,
    val patientName: String = "",
    val patientDob: String = "",
    val patientIdCode: String = "",
    val patientGender: String = "",
    val recipientClinician: String = "",
    val recipientClinic: String = "",
    val recipientEmail: String = "",
    val speechTranscript: String = "",
    val clinicalHistory: String = "",
    val mse: String = "",
    val diagnosis: String = "",
    val prescription: String = "",
    val presentingComplaint: String = "",
    val clinicalObservations: String = "",
    val diagnosticImpression: String = "",
    val recommendations: String = "",
    val includedScanIds: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): ReportStatus = ReportStatus.fromRaw(status)

    fun effectiveClinicalHistory(): String = clinicalHistory.ifBlank { presentingComplaint }
    fun effectiveMse(): String = mse.ifBlank { clinicalObservations }
    fun effectiveDiagnosis(): String = diagnosis.ifBlank { diagnosticImpression }
    fun effectivePrescription(): String = prescription.ifBlank { recommendations }
}

@Keep
@IgnoreExtraProperties
data class OcrScan(
    @DocumentId val id: String = "",
    val userId: String = "",
    val documentTitle: String = "",
    val sourceType: String = ScanSourceType.IMAGE_SCAN.name,
    val extractedText: String = "",
    val summaryNote: String = "",
    val pageCount: Long = 1L,
    val linkedReportId: String = "",
    val integrated: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun sourceEnum(): ScanSourceType = ScanSourceType.fromRaw(sourceType)
}

@Keep
@IgnoreExtraProperties
data class InvoiceLineItem(
    val description: String = "",
    val code: String = "",
    val quantity: Long = 1L,
    val unitPriceCents: Long = 0L
) {
    val lineTotalCents: Long
        get() = (quantity.coerceAtLeast(1L)) * unitPriceCents.coerceAtLeast(0L)

    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "description" to description.take(160),
        "code" to code.take(40),
        "quantity" to quantity.coerceIn(1L, 999L),
        "unitPriceCents" to unitPriceCents.coerceIn(0L, 100_000_000L)
    )

    companion object {
        fun fromMap(map: Map<*, *>): InvoiceLineItem = InvoiceLineItem(
            description = map["description"] as? String ?: "",
            code = map["code"] as? String ?: "",
            quantity = (map["quantity"] as? Number)?.toLong()?.coerceAtLeast(1L) ?: 1L,
            unitPriceCents = (map["unitPriceCents"] as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
        )
    }
}

@Keep
@IgnoreExtraProperties
data class Invoice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val invoiceNumber: String = "",
    val issueDate: String = "",
    val dueDate: String = "",
    val status: String = InvoiceStatus.DRAFT.name,
    val patientName: String = "",
    val recipientName: String = "",
    val recipientAddress: String = "",
    val linkedReportId: String = "",
    val currencySymbol: String = "$",
    val taxPercent: Double = 0.0,
    val discountCents: Long = 0L,
    val subtotalCents: Long = 0L,
    val taxCents: Long = 0L,
    val totalCents: Long = 0L,
    val paymentNotes: String = "",
    val lineItems: List<Map<String, Any>> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): InvoiceStatus = InvoiceStatus.fromRaw(status)

    fun parsedLineItems(): List<InvoiceLineItem> =
        lineItems.map { InvoiceLineItem.fromMap(it) }
}

data class InvoiceTotals(
    val subtotalCents: Long,
    val discountCents: Long,
    val taxCents: Long,
    val totalCents: Long
)

fun calculateInvoiceTotals(
    items: List<InvoiceLineItem>,
    taxPercent: Double,
    discountCents: Long
): InvoiceTotals {
    val subtotal = items.sumOf { it.lineTotalCents }.coerceAtLeast(0L)
    val safeDiscount = discountCents.coerceIn(0L, subtotal)
    val taxableBase = (subtotal - safeDiscount).coerceAtLeast(0L)
    val safeTaxRate = taxPercent.coerceIn(0.0, 100.0)
    val tax = (taxableBase * safeTaxRate / 100.0).roundToLong().coerceAtLeast(0L)
    val total = (taxableBase + tax).coerceAtLeast(0L)
    return InvoiceTotals(
        subtotalCents = subtotal,
        discountCents = safeDiscount,
        taxCents = tax,
        totalCents = total
    )
}

fun formatCurrency(cents: Long, symbol: String = "$"): String {
    val df = DecimalFormat("#,##0.00")
    val safeCents = cents.coerceAtLeast(0L)
    return "$symbol${df.format(safeCents / 100.0)}"
}

fun parseMajorUnitsToCents(input: String): Long {
    val cleaned = input.trim().replace(",", "")
    val value = cleaned.toDoubleOrNull() ?: return 0L
    return (value.coerceAtLeast(0.0) * 100.0).roundToLong()
}
