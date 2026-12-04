package com.example.hl7

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.model.AssessmentReport
import com.example.data.model.ClinicProfile
import com.example.data.model.OcrScan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Hl7ExportResult(
    val file: File,
    val messageText: String,
    val displayLines: List<String>,
    val segmentCount: Int
)

object Hl7Exporter {

    private const val FIELD_SEP = "|"
    private const val ENCODING_CHARS = "^~\\&"

    fun buildHl7Message(
        profile: ClinicProfile,
        report: AssessmentReport,
        integratedScans: List<OcrScan>,
        timestampOverride: String? = null
    ): String {
        val hl7Now = timestampOverride ?: SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date())
        val controlId = (report.reportNumber.ifBlank { "CB-${hl7Now}" })
            .replace(Regex("[^a-zA-Z0-9_-]"), "")
            .take(20)

        val sendingFacility = buildString {
            append(escapeHl7(profile.clinicWordMark.ifBlank { "ClinBrief Practice" }))
            if (profile.phone.isNotBlank() || profile.email.isNotBlank()) {
                append("^")
                append(escapeHl7(listOf(profile.phone, profile.email).filter { it.isNotBlank() }.joinToString(" ")))
            }
        }
        val receivingFacility = escapeHl7(
            profileOrFallback(report.recipientClinic, report.recipientClinician, "RECEIVING_CLINIC")
        )

        val segments = mutableListOf<String>()

        // MSH: Message Header (MDM^T02 Original Document Notification with Content)
        segments.add(
            listOf(
                "MSH",
                ENCODING_CHARS,
                "CLINBRIEF",
                sendingFacility,
                "EHR_RECIPIENT",
                receivingFacility,
                hl7Now,
                "",
                "MDM^T02^MDM_T02",
                controlId,
                "P",
                "2.5.1"
            ).joinToString(FIELD_SEP)
        )

        // EVN: Event Type
        segments.add("EVN|T02|$hl7Now")

        // PID: Patient Identification
        val nameParts = splitName(report.patientName)
        val pidName = "${escapeHl7(nameParts.second)}^${escapeHl7(nameParts.first)}"
        val dobCompact = report.patientDob.filter { it.isDigit() }.take(8)
        val genderCode = mapGenderCode(report.patientGender)
        val mrn = escapeHl7(report.patientIdCode.ifBlank { report.reportNumber.ifBlank { "UNKNOWN" } })
        segments.add(
            listOf(
                "PID",
                "1",
                "",
                "$mrn^^^CLINBRIEF^MR",
                "",
                pidName,
                "",
                dobCompact,
                genderCode
            ).joinToString(FIELD_SEP)
        )

        // PV1: Patient Visit & Attending/Consulting Clinician
        val clinicianParts = splitName(profile.clinicianName.ifBlank { profile.clinicWordMark })
        val clinicianField = listOf(
            escapeHl7(profile.licenseNumber.ifBlank { "CLIN01" }),
            escapeHl7(clinicianParts.second),
            escapeHl7(clinicianParts.first),
            "",
            "",
            escapeHl7(profile.credentials)
        ).joinToString("^")

        val recipientParts = splitName(report.recipientClinician)
        val referringField = if (report.recipientClinician.isNotBlank()) {
            listOf(
                escapeHl7(report.recipientEmail.ifBlank { "REF01" }),
                escapeHl7(recipientParts.second),
                escapeHl7(recipientParts.first)
            ).joinToString("^")
        } else {
            ""
        }

        segments.add(
            listOf(
                "PV1",
                "1",
                "O",
                "",
                "",
                "",
                "",
                clinicianField,
                referringField
            ).joinToString(FIELD_SEP)
        )

        // TXA: Transcription Document Header
        val docDate = report.assessmentDate.filter { it.isDigit() }.take(8).ifBlank { hl7Now.take(8) }
        val availStatus = if (report.status == "FINALIZED") "AU" else "IP"
        segments.add(
            listOf(
                "TXA",
                "1",
                "AR^${escapeHl7(report.title.ifBlank { "Clinical Assessment Report" })}^CLINBRIEF",
                "TX",
                hl7Now,
                "",
                docDate,
                "",
                "",
                clinicianField,
                "",
                "",
                escapeHl7(report.reportNumber.ifBlank { controlId }),
                "",
                "",
                "",
                "",
                availStatus,
                "",
                "AV"
            ).joinToString(FIELD_SEP)
        )

        // OBX: Structured Clinical Template Fields
        var setId = 1
        fun addObx(code: String, label: String, value: String) {
            val cleanVal = value.trim().ifBlank { "Not recorded." }
            segments.add(
                listOf(
                    "OBX",
                    setId.toString(),
                    "TX",
                    "$code^$label^LN",
                    "",
                    escapeHl7(cleanVal),
                    "",
                    "",
                    "",
                    "",
                    "",
                    "F"
                ).joinToString(FIELD_SEP)
            )
            setId++
        }

        val clinicalHistory = report.effectiveClinicalHistory()
        val mse = report.effectiveMse()
        val diagnosis = report.effectiveDiagnosis()
        val prescription = report.effectivePrescription()

        addObx("11369-6", "Clinical History", clinicalHistory)
        addObx("10190-7", "MSE", mse)
        addObx("29548-5", "Diagnosis", diagnosis)
        addObx("57833-6", "Prescription", prescription)

        // Additional OBX segments for integrated OCR document scans
        integratedScans.forEachIndexed { idx, scan ->
            val ocrBody = buildString {
                if (scan.summaryNote.isNotBlank()) {
                    append("Note: ").append(scan.summaryNote).append("\n")
                }
                append(scan.extractedText.ifBlank { "[Empty OCR output]" })
            }
            addObx(
                code = "OCR-${idx + 1}",
                label = "OCR Exhibit: ${scan.documentTitle.take(40)}",
                value = ocrBody
            )
        }

        return segments.joinToString("\r") + "\r"
    }

    suspend fun exportAssessmentReportHl7(
        context: Context,
        profile: ClinicProfile,
        report: AssessmentReport,
        integratedScans: List<OcrScan>
    ): Result<Hl7ExportResult> = withContext(Dispatchers.IO) {
        try {
            val message = buildHl7Message(profile, report, integratedScans)
            val exportDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
            val safeRef = report.reportNumber.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "report" }
            val outFile = File(exportDir, "Assessment_${safeRef}.hl7")
            outFile.writeText(message, Charsets.UTF_8)

            val displayLines = message.trimEnd('\r').split("\r")
            Result.success(
                Hl7ExportResult(
                    file = outFile,
                    messageText = message,
                    displayLines = displayLines,
                    segmentCount = displayLines.size
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun shareHl7File(
        context: Context,
        hl7File: File,
        recipientEmail: String,
        subject: String,
        body: String
    ) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            hl7File
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            if (recipientEmail.isNotBlank()) {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipientEmail.trim()))
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Export HL7 Clinical Record"))
    }

    fun escapeHl7(raw: String): String {
        return raw
            .replace("\\", "\\E\\")
            .replace("|", "\\F\\")
            .replace("^", "\\S\\")
            .replace("~", "\\R\\")
            .replace("&", "\\T\\")
            .replace("\r\n", "\\.br\\")
            .replace("\n", "\\.br\\")
            .replace("\r", "\\.br\\")
    }

    private fun splitName(fullName: String): Pair<String, String> {
        val cleaned = fullName.trim()
        if (cleaned.isBlank()) return "" to ""
        val parts = cleaned.split(Regex("""\s+"""))
        return if (parts.size == 1) {
            parts[0] to ""
        } else {
            parts.dropLast(1).joinToString(" ") to parts.last()
        }
    }

    private fun mapGenderCode(gender: String): String {
        return when (gender.trim().lowercase(Locale.US)) {
            "male", "m" -> "M"
            "female", "f" -> "F"
            "other", "non-binary", "nonbinary", "o" -> "O"
            "" -> "U"
            else -> "U"
        }
    }

    private fun profileOrFallback(primary: String, secondary: String, fallback: String): String =
        primary.trim().ifBlank { secondary.trim().ifBlank { fallback } }
}
