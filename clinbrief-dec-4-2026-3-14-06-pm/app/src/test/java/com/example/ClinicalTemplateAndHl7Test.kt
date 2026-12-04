package com.example

import com.example.data.model.AssessmentReport
import com.example.data.model.ClinicProfile
import com.example.data.model.OcrScan
import com.example.hl7.Hl7Exporter
import com.example.template.ClinicalTemplateEngine
import com.example.template.ClinicalTemplatePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClinicalTemplateAndHl7Test {

    @Test
    fun parseTranscript_withSpokenSectionHeadings_extractsAllFourFields() {
        val transcript = """
            Clinical history: 34-year-old presents with six weeks of insomnia, fatigue, and heightened worry after job relocation.
            MSE: Well-groomed, cooperative, normal speech rate, anxious mood, linear thought process, denies suicidal ideation, insight good.
            Diagnosis: Generalized anxiety disorder F41.1.
            Prescription: Start Escitalopram 10 mg once daily for 4 weeks. Follow-up CBT in 2 weeks.
        """.trimIndent()

        val parsed = ClinicalTemplateEngine.parseTranscript(
            rawTranscript = transcript,
            preset = ClinicalTemplatePreset.PSYCHIATRIC_ASSESSMENT
        )

        assertTrue(parsed.clinicalHistory.contains("six weeks of insomnia", ignoreCase = true))
        assertTrue(parsed.mse.contains("Mood & Affect:", ignoreCase = true))
        assertTrue(parsed.mse.contains("anxious mood", ignoreCase = true))
        assertTrue(parsed.diagnosis.contains("F41.1"))
        assertTrue(parsed.prescription.contains("Escitalopram 10 mg"))
        assertEquals(
            listOf("Clinical History", "MSE", "Diagnosis", "Prescription"),
            parsed.detectedSections
        )
    }

    @Test
    fun parseTranscript_withoutHeadings_classifiesContinuousSpeechInput() {
        val transcript = "Patient complains of persistent migraine and poor appetite for 2 weeks. " +
            "Alert and oriented to person, place, and time with euthymic mood and intact judgment. " +
            "Provisional impression is Major Depressive Episode F32.0. " +
            "Prescribe Sertraline 50 mg once daily after food."

        val parsed = ClinicalTemplateEngine.parseTranscript(
            rawTranscript = transcript,
            preset = ClinicalTemplatePreset.GENERAL_CLINICAL
        )

        assertTrue(parsed.clinicalHistory.contains("migraine", ignoreCase = true))
        assertTrue(parsed.mse.contains("oriented", ignoreCase = true))
        assertTrue(parsed.diagnosis.contains("F32.0"))
        assertTrue(parsed.prescription.contains("Sertraline 50 mg"))
    }

    @Test
    fun buildHl7Message_includesStructuredObxSegmentsOcrExhibitsAndEscapesDelimiters() {
        val profile = ClinicProfile(
            clinicWordMark = "PsyZen | Care & Diagnostics",
            clinicianName = "Dr. Harish Rao",
            credentials = "MD",
            licenseNumber = "LIC-8841",
            phone = "+1-555-0100",
            email = "clinic@psyzen.care"
        )
        val report = AssessmentReport(
            reportNumber = "ASR-2026-019",
            title = "Neuropsychiatric Assessment",
            assessmentDate = "2026-12-03",
            status = "FINALIZED",
            patientName = "Jane Doe",
            patientDob = "1990-05-14",
            patientIdCode = "MRN-902",
            patientGender = "Female",
            recipientClinician = "Dr. Elena Vance",
            recipientClinic = "Metro Neurology",
            recipientEmail = "evance@metro.org",
            clinicalHistory = "Onset 3 months ago | worse at night\nNo known drug allergies.",
            mse = "Alert, oriented x3^good eye contact.",
            diagnosis = "Generalized anxiety disorder (F41.1)",
            prescription = "1. Escitalopram 10 mg PO OD & CBT weekly"
        )
        val scans = listOf(
            OcrScan(
                id = "scan_1",
                documentTitle = "CBC & TSH Lab Sheet",
                extractedText = "TSH 2.0 mIU/L ~ Normal",
                summaryNote = "Baseline normal"
            )
        )

        val message = Hl7Exporter.buildHl7Message(
            profile = profile,
            report = report,
            integratedScans = scans,
            timestampOverride = "20261203103000"
        )

        val lines = message.trimEnd('\r').split("\r")
        assertTrue(lines.first().startsWith("MSH|^~\\&|CLINBRIEF|"))
        assertTrue(lines.first().contains("MDM^T02^MDM_T02"))
        assertTrue(lines.first().contains("2.5.1"))
        assertTrue(lines.any { it.startsWith("PID|1||MRN-902^^^CLINBRIEF^MR||Doe^Jane||19900514|F") })
        assertTrue(lines.any { it.startsWith("TXA|1|AR^Neuropsychiatric Assessment^CLINBRIEF|TX|") && it.contains("|AU||AV") })

        val obxLines = lines.filter { it.startsWith("OBX|") }
        assertEquals(5, obxLines.size)
        assertTrue(obxLines[0].contains("11369-6^Clinical History^LN") && obxLines[0].contains("\\F\\") && obxLines[0].contains("\\.br\\"))
        assertTrue(obxLines[1].contains("10190-7^MSE^LN") && obxLines[1].contains("\\S\\"))
        assertTrue(obxLines[2].contains("29548-5^Diagnosis^LN") && obxLines[2].contains("F41.1"))
        assertTrue(obxLines[3].contains("57833-6^Prescription^LN") && obxLines[3].contains("\\T\\"))
        assertTrue(obxLines[4].contains("OCR Exhibit: CBC & TSH Lab Sheet") && obxLines[4].contains("\\R\\"))
    }
}
