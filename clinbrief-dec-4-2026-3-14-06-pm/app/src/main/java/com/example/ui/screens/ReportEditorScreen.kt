package com.example.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AssessmentReport
import com.example.data.model.OcrScan
import com.example.data.model.ReportStatus
import com.example.data.model.ScanSourceType
import com.example.template.ClinicalTemplateEngine
import com.example.template.ClinicalTemplatePreset
import com.example.template.ParsedClinicalTemplate
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusTone
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportEditorScreen(
    initialReport: AssessmentReport,
    allOcrScans: List<OcrScan>,
    hasLinkedInvoice: Boolean,
    isProcessingOcr: Boolean,
    isGeneratingPdf: Boolean,
    onBack: () -> Unit,
    onSave: (AssessmentReport, (String) -> Unit) -> Unit,
    onFinalize: (String) -> Unit,
    onDuplicate: (AssessmentReport) -> Unit,
    onDelete: (String) -> Unit,
    onScanDocumentForReport: (android.net.Uri, ScanSourceType?, String, (OcrScan) -> Unit) -> Unit,
    onPreviewPdf: (AssessmentReport, Boolean) -> Unit,
    onExportHl7: (AssessmentReport) -> Unit,
    onCreateInvoice: (AssessmentReport) -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    var reportId by remember(initialReport.id) { mutableStateOf(initialReport.id) }
    val isFinalized = initialReport.statusEnum() == ReportStatus.FINALIZED

    var reportNumber by remember(initialReport.id) { mutableStateOf(initialReport.reportNumber) }
    var assessmentDate by remember(initialReport.id) { mutableStateOf(initialReport.assessmentDate) }
    var title by remember(initialReport.id) { mutableStateOf(initialReport.title) }

    var patientName by remember(initialReport.id) { mutableStateOf(initialReport.patientName) }
    var patientDob by remember(initialReport.id) { mutableStateOf(initialReport.patientDob) }
    var patientIdCode by remember(initialReport.id) { mutableStateOf(initialReport.patientIdCode) }
    var patientGender by remember(initialReport.id) { mutableStateOf(initialReport.patientGender) }

    var recipientClinician by remember(initialReport.id) { mutableStateOf(initialReport.recipientClinician) }
    var recipientClinic by remember(initialReport.id) { mutableStateOf(initialReport.recipientClinic) }
    var recipientEmail by remember(initialReport.id) { mutableStateOf(initialReport.recipientEmail) }

    var speechTranscript by remember(initialReport.id) { mutableStateOf(initialReport.speechTranscript) }
    var selectedPreset by remember { mutableStateOf(ClinicalTemplatePreset.PSYCHIATRIC_ASSESSMENT) }
    var clinicalHistory by remember(initialReport.id) { mutableStateOf(initialReport.effectiveClinicalHistory()) }
    var mse by remember(initialReport.id) { mutableStateOf(initialReport.effectiveMse()) }
    var diagnosis by remember(initialReport.id) { mutableStateOf(initialReport.effectiveDiagnosis()) }
    var prescription by remember(initialReport.id) { mutableStateOf(initialReport.effectivePrescription()) }
    var includedScanIds by remember(initialReport.id) { mutableStateOf(initialReport.includedScanIds) }

    var showFinalizeDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showAttachOcrDialog by remember { mutableStateOf(false) }
    var pendingParsedTemplate by remember { mutableStateOf<ParsedClinicalTemplate?>(null) }
    var templateStatusBanner by remember { mutableStateOf<String?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }

    fun applyParsedTemplate(parsed: ParsedClinicalTemplate, append: Boolean) {
        fun merge(existing: String, incoming: String, limit: Int): String {
            if (incoming.isBlank()) return existing
            return if (!append || existing.isBlank()) {
                incoming.take(limit)
            } else {
                "${existing.trimEnd()}\n\n$incoming".take(limit)
            }
        }
        clinicalHistory = merge(clinicalHistory, parsed.clinicalHistory, 8000)
        mse = merge(mse, parsed.mse, 8000)
        diagnosis = merge(diagnosis, parsed.diagnosis, 4000)
        prescription = merge(prescription, parsed.prescription, 6000)

        templateStatusBanner = if (parsed.detectedSections.isEmpty()) {
            "No structured clinical statements detected in transcript."
        } else {
            "Structured into ${parsed.detectedSections.joinToString(", ")} (${selectedPreset.label}). All fields remain editable."
        }
    }

    fun buildCurrentReport(): AssessmentReport {
        val cleanHistory = clinicalHistory.trim()
        val cleanMse = mse.trim()
        val cleanDiagnosis = diagnosis.trim()
        val cleanPrescription = prescription.trim()
        return initialReport.copy(
            id = reportId,
            reportNumber = reportNumber.trim(),
            title = title.trim(),
            assessmentDate = assessmentDate.trim(),
            patientName = patientName.trim(),
            patientDob = patientDob.trim(),
            patientIdCode = patientIdCode.trim(),
            patientGender = patientGender.trim(),
            recipientClinician = recipientClinician.trim(),
            recipientClinic = recipientClinic.trim(),
            recipientEmail = recipientEmail.trim(),
            speechTranscript = speechTranscript.trim(),
            clinicalHistory = cleanHistory,
            mse = cleanMse,
            diagnosis = cleanDiagnosis,
            prescription = cleanPrescription,
            presentingComplaint = cleanHistory.take(4000),
            clinicalObservations = cleanMse.take(8000),
            diagnosticImpression = cleanDiagnosis.take(4000),
            recommendations = cleanPrescription.take(4000),
            includedScanIds = includedScanIds.distinct()
        )
    }

    fun validateAndSave(afterSave: (AssessmentReport) -> Unit = {}) {
        val current = buildCurrentReport()
        when {
            current.title.isBlank() -> validationError = "Please enter an assessment report title."
            current.patientName.isBlank() -> validationError = "Please enter the patient's full name."
            current.reportNumber.isBlank() -> validationError = "Report reference number is required."
            else -> {
                validationError = null
                onSave(current) { savedId ->
                    reportId = savedId
                    afterSave(current.copy(id = savedId))
                }
            }
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val dictated = matches?.firstOrNull()?.trim().orEmpty()
            if (dictated.isNotBlank()) {
                speechTranscript = if (speechTranscript.isBlank()) {
                    dictated
                } else {
                    "${speechTranscript.trimEnd()}\n$dictated"
                }.take(12000)
                validationError = null
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onScanDocumentForReport(uri, ScanSourceType.IMAGE_SCAN, reportId) { newScan ->
                includedScanIds = (includedScanIds + newScan.id).distinct()
            }
        }
    }

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onScanDocumentForReport(uri, null, reportId) { newScan ->
                includedScanIds = (includedScanIds + newScan.id).distinct()
            }
        }
    }

    val attachedScans = remember(allOcrScans, includedScanIds, reportId) {
        allOcrScans.filter { it.id in includedScanIds || (reportId.isNotBlank() && it.linkedReportId == reportId) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (reportId.isBlank()) "New Assessment Report" else reportNumber.ifBlank { "Assessment Report" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isFinalized) "Finalized • Read-only clinical record" else "Draft • Template, OCR, PDF & HL7 ready",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("report_editor_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (reportId.isNotBlank()) {
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            modifier = Modifier.testTag("report_delete_button")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                tonalElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isFinalized) {
                        Button(
                            onClick = { validateAndSave() },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("report_save_button")
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_save))
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onDuplicate(buildCurrentReport()) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("report_duplicate_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Duplicate Draft")
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            if (isFinalized) {
                                onPreviewPdf(buildCurrentReport(), false)
                            } else {
                                validateAndSave { saved -> onPreviewPdf(saved, false) }
                            }
                        },
                        enabled = !isGeneratingPdf,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("report_preview_printout_button")
                    ) {
                        if (isGeneratingPdf) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Printout PDF")
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (validationError != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = validationError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Section 1: Metadata
            FormSectionCard(title = "Assessment Overview") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = reportNumber,
                        onValueChange = { reportNumber = it },
                        label = { Text("Reference #") },
                        enabled = !isFinalized,
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("report_number_input")
                    )
                    OutlinedTextField(
                        value = assessmentDate,
                        onValueChange = { assessmentDate = it },
                        label = { Text("Date") },
                        enabled = !isFinalized,
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("report_date_input")
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Assessment Report Title *") },
                    placeholder = { Text("e.g., Comprehensive Clinical Assessment") },
                    enabled = !isFinalized,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("report_title_input")
                )
            }

            // Section 2: Patient Particulars
            FormSectionCard(title = "Patient Particulars") {
                OutlinedTextField(
                    value = patientName,
                    onValueChange = { patientName = it },
                    label = { Text("Patient Full Name *") },
                    enabled = !isFinalized,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("report_patient_name_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = patientDob,
                        onValueChange = { patientDob = it },
                        label = { Text("DOB / Age") },
                        placeholder = { Text("1991-04-12") },
                        enabled = !isFinalized,
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = patientGender,
                        onValueChange = { patientGender = it },
                        label = { Text("Gender") },
                        enabled = !isFinalized,
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = patientIdCode,
                    onValueChange = { patientIdCode = it },
                    label = { Text("Chart / MRN ID") },
                    enabled = !isFinalized,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Section 3: Receiving Clinician (Delivery)
            FormSectionCard(title = "Deliver To (Receiving Clinician)") {
                OutlinedTextField(
                    value = recipientClinician,
                    onValueChange = { recipientClinician = it },
                    label = { Text("Receiving Clinician Name") },
                    placeholder = { Text("Dr. Elena Vance, MD") },
                    enabled = !isFinalized,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("report_recipient_clinician_input")
                )
                OutlinedTextField(
                    value = recipientClinic,
                    onValueChange = { recipientClinic = it },
                    label = { Text("Clinic / Hospital / Specialty") },
                    enabled = !isFinalized,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = recipientEmail,
                    onValueChange = { recipientEmail = it },
                    label = { Text("Clinician Email (PDF / HL7 delivery)") },
                    enabled = !isFinalized,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Section 4: Speech-to-Text Clinical Template Engine
            FormSectionCard(title = "Speech-to-Text Clinical Template Engine") {
                Text(
                    text = "Dictate or paste processed speech-to-text transcript below. The template engine classifies spoken cues and clinical statements into editable Clinical History, MSE, Diagnosis, and Prescription fields.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ClinicalTemplatePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = selectedPreset == preset,
                            onClick = { if (!isFinalized) selectedPreset = preset },
                            enabled = !isFinalized,
                            label = { Text(preset.label) },
                            modifier = Modifier.testTag("template_preset_${preset.name.lowercase(Locale.US)}")
                        )
                    }
                }

                OutlinedTextField(
                    value = speechTranscript,
                    onValueChange = { speechTranscript = it },
                    label = { Text("Processed Speech-to-Text Transcript") },
                    placeholder = {
                        Text("Dictate or paste transcript (e.g., \"Clinical history: 3 weeks of insomnia... MSE: Alert, coherent speech, anxious affect... Diagnosis: Generalized anxiety disorder F41.1. Prescription: Escitalopram 10 mg once daily...\")")
                    },
                    enabled = !isFinalized,
                    minLines = 4,
                    maxLines = 10,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_speech_transcript_input")
                )

                if (!isFinalized) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(
                                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                    )
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Dictate clinical assessment notes")
                                }
                                try {
                                    speechLauncher.launch(intent)
                                } catch (_: ActivityNotFoundException) {
                                    validationError = "Device speech recognizer unavailable. Paste or enter processed speech-to-text input directly."
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("report_dictate_button")
                        ) {
                            Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_dictate), maxLines = 1)
                        }

                        Button(
                            onClick = {
                                if (speechTranscript.isBlank()) {
                                    validationError = "Enter or dictate speech-to-text input before parsing."
                                    return@Button
                                }
                                validationError = null
                                val parsed = ClinicalTemplateEngine.parseTranscript(
                                    rawTranscript = speechTranscript,
                                    preset = selectedPreset
                                )
                                val hasExistingFields = listOf(
                                    clinicalHistory,
                                    mse,
                                    diagnosis,
                                    prescription
                                ).any { it.isNotBlank() }

                                if (hasExistingFields) {
                                    pendingParsedTemplate = parsed
                                } else {
                                    applyParsedTemplate(parsed, append = false)
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1.25f)
                                .height(48.dp)
                                .testTag("report_parse_template_button")
                        ) {
                            Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_parse_template), maxLines = 1)
                        }
                    }
                }

                if (templateStatusBanner != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = templateStatusBanner!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            // Section 5: Structured Editable Clinical Fields
            FormSectionCard(title = "Structured Clinical Record (Editable)") {
                OutlinedTextField(
                    value = clinicalHistory,
                    onValueChange = { clinicalHistory = it },
                    label = { Text("1. Clinical History") },
                    placeholder = { Text("Presenting symptoms, onset, medical & psychiatric history, collateral OCR notes") },
                    enabled = !isFinalized,
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_clinical_history_input")
                )
                OutlinedTextField(
                    value = mse,
                    onValueChange = { mse = it },
                    label = { Text("2. MSE (Mental Status Examination)") },
                    placeholder = { Text("Appearance, behavior, speech, mood/affect, thought process/content, cognition, insight/judgment") },
                    enabled = !isFinalized,
                    minLines = 4,
                    maxLines = 10,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_mse_input")
                )
                OutlinedTextField(
                    value = diagnosis,
                    onValueChange = { diagnosis = it },
                    label = { Text("3. Diagnosis") },
                    placeholder = { Text("Primary & differential diagnoses, DSM-5 / ICD-10 codes") },
                    enabled = !isFinalized,
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_diagnosis_input")
                )
                OutlinedTextField(
                    value = prescription,
                    onValueChange = { prescription = it },
                    label = { Text("4. Prescription") },
                    placeholder = { Text("Medications, dosage, frequency, duration, therapy & follow-up instructions") },
                    enabled = !isFinalized,
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_prescription_input")
                )
            }

            // Section 6: OCR Document Integration
            FormSectionCard(title = "Integrated OCR Document Scans (${attachedScans.size})") {
                Text(
                    text = "Scan or upload PDF reports and lab sheets to extract text via OCR and include them in both PDF printouts and HL7 exports.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!isFinalized) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                documentPicker.launch(arrayOf("application/pdf", "image/*"))
                            },
                            enabled = !isProcessingOcr,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("report_upload_ocr_doc_button")
                        ) {
                            Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("PDF / File", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !isProcessingOcr,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("report_pick_ocr_photo_button")
                        ) {
                            Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Photo OCR", style = MaterialTheme.typography.labelMedium)
                        }
                        if (allOcrScans.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = { showAttachOcrDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("report_attach_library_ocr_button")
                            ) {
                                Text("Library", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                if (isProcessingOcr) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 6.dp)
                    ) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = "Running on-device OCR extraction…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (attachedScans.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        attachedScans.forEach { scan ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = scan.documentTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        StatusPill(label = scan.sourceEnum().label, tone = StatusTone.AMBER)
                                    }
                                    Text(
                                        text = scan.extractedText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!isFinalized) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(
                                                onClick = {
                                                    val snippet = "[OCR: ${scan.documentTitle}]\n${scan.extractedText}"
                                                    clinicalHistory = if (clinicalHistory.isBlank()) {
                                                        snippet.take(8000)
                                                    } else {
                                                        "${clinicalHistory.trimEnd()}\n\n$snippet".take(8000)
                                                    }
                                                }
                                            ) {
                                                Text("Insert into Clinical History")
                                            }
                                            TextButton(
                                                onClick = {
                                                    includedScanIds = includedScanIds.filterNot { it == scan.id }
                                                }
                                            ) {
                                                Text("Detach", color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Section 7: Export (PDF & HL7), Billing & Finalization Actions
            FormSectionCard(title = "Export (PDF / HL7) & Billing Actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (isFinalized) {
                                onPreviewPdf(buildCurrentReport(), false)
                            } else {
                                validateAndSave { saved -> onPreviewPdf(saved, false) }
                            }
                        },
                        enabled = !isGeneratingPdf,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("report_export_pdf_button")
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export PDF")
                    }

                    OutlinedButton(
                        onClick = {
                            if (isFinalized) {
                                onExportHl7(buildCurrentReport())
                            } else {
                                validateAndSave { saved -> onExportHl7(saved) }
                            }
                        },
                        enabled = !isGeneratingPdf,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("report_export_hl7_button")
                    ) {
                        Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_export_hl7))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (isFinalized) {
                                onCreateInvoice(buildCurrentReport())
                            } else {
                                validateAndSave { saved -> onCreateInvoice(saved) }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("report_editor_create_invoice_button")
                    ) {
                        Icon(Icons.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (hasLinkedInvoice) "New Invoice" else "Generate Invoice")
                    }

                    if (hasLinkedInvoice) {
                        OutlinedButton(
                            onClick = {
                                if (isFinalized) {
                                    onPreviewPdf(buildCurrentReport(), true)
                                } else {
                                    validateAndSave { saved -> onPreviewPdf(saved, true) }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("report_preview_packet_button")
                        ) {
                            Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Report + Invoice")
                        }
                    }
                }

                if (!isFinalized && reportId.isNotBlank()) {
                    HorizontalDivider()
                    OutlinedButton(
                        onClick = { showFinalizeDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("report_finalize_button")
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.action_finalize))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (pendingParsedTemplate != null) {
        val parsed = pendingParsedTemplate!!
        AlertDialog(
            onDismissRequest = { pendingParsedTemplate = null },
            title = { Text("Apply Parsed Template?") },
            text = {
                Text("Some structured fields already contain text. Replace them with the parsed Clinical History, MSE, Diagnosis, and Prescription sections, or append to your existing entries?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        applyParsedTemplate(parsed, append = false)
                        pendingParsedTemplate = null
                    },
                    modifier = Modifier.testTag("template_apply_replace_button")
                ) {
                    Text("Replace")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { pendingParsedTemplate = null }) {
                        Text("Cancel")
                    }
                    FilledTonalButton(
                        onClick = {
                            applyParsedTemplate(parsed, append = true)
                            pendingParsedTemplate = null
                        },
                        modifier = Modifier.testTag("template_apply_append_button")
                    ) {
                        Text("Append")
                    }
                }
            }
        )
    }

    if (showFinalizeDialog) {
        AlertDialog(
            onDismissRequest = { showFinalizeDialog = false },
            title = { Text("Finalize Clinical Report?") },
            text = {
                Text("Finalizing locks this assessment record for audit integrity before delivering to another clinician. You can still print, export PDF/HL7, or duplicate it as a new follow-up draft.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFinalizeDialog = false
                        validateAndSave { saved -> onFinalize(saved.id) }
                    }
                ) {
                    Text("Finalize & Lock")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFinalizeDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Assessment Report?") },
            text = { Text("This permanently removes the assessment report from your cloud workspace.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        onDelete(reportId)
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAttachOcrDialog) {
        AlertDialog(
            onDismissRequest = { showAttachOcrDialog = false },
            title = { Text("Include OCR Scans in Report") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allOcrScans.forEach { scan ->
                        val checked = scan.id in includedScanIds
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    includedScanIds = if (isChecked) {
                                        (includedScanIds + scan.id).distinct()
                                    } else {
                                        includedScanIds.filterNot { it == scan.id }
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(scan.documentTitle, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${scan.sourceEnum().label} • ${scan.pageCount} page(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showAttachOcrDialog = false }) { Text("Done") }
            }
        )
    }
}

@Composable
fun FormSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}
