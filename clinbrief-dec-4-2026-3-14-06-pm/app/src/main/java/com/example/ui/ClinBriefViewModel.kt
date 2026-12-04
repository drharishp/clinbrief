package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ClinBriefRepository
import com.example.data.ClinicLogoStore
import com.example.data.model.AssessmentReport
import com.example.data.model.ClinicProfile
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineItem
import com.example.data.model.InvoiceStatus
import com.example.data.model.OcrScan
import com.example.data.model.ReportStatus
import com.example.data.model.ScanSourceType
import com.example.hl7.Hl7Exporter
import com.example.ocr.DocumentOcrEngine
import com.example.pdf.ClinicalPdfGenerator
import com.example.pdf.PdfPrintAndShare
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class PdfPreviewPayload(
    val file: File,
    val pageBitmaps: List<Bitmap>,
    val title: String,
    val recipientEmail: String,
    val emailSubject: String,
    val emailBody: String
)

data class Hl7PreviewPayload(
    val file: File,
    val displayLines: List<String>,
    val segmentCount: Int,
    val title: String,
    val recipientEmail: String,
    val emailSubject: String,
    val emailBody: String
)

class ClinBriefViewModel(
    private val repository: ClinBriefRepository,
    private val currentUserId: String,
    private val userEmail: String,
    private val userDisplayName: String
) : ViewModel() {

    private fun defaultClinicProfile(): ClinicProfile = ClinicProfile(
        userId = currentUserId,
        clinicWordMark = "PsyZen Clinical Care",
        tagline = "Clinical Assessment & Behavioral Health Practice",
        clinicianName = userDisplayName.ifBlank { "Attending Clinician" },
        credentials = "MD / Clinical Specialist",
        licenseNumber = "",
        phone = "",
        email = userEmail,
        website = "",
        address = "",
        footerDisclaimer = "CONFIDENTIAL CLINICAL RECORD: Intended exclusively for the named receiving clinician. Unauthorized disclosure is prohibited.",
        currencySymbol = "$"
    )

    val clinicProfileState: StateFlow<UiState<ClinicProfile>> = repository
        .observeClinicProfile(currentUserId)
        .map<ClinicProfile?, UiState<ClinicProfile>> { profile ->
            UiState.Success(profile ?: defaultClinicProfile())
        }
        .catch { error ->
            val firestoreError = unwrapFirestoreError(error)
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing clinic profile", root)
            emit(UiState.Error(root.message ?: "Failed to load clinic profile"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val reportsState: StateFlow<UiState<List<AssessmentReport>>> = repository
        .observeReports(currentUserId)
        .map<List<AssessmentReport>, UiState<List<AssessmentReport>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = unwrapFirestoreError(error)
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing reports", root)
            emit(UiState.Error(root.message ?: "Failed to load assessment reports"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val ocrScansState: StateFlow<UiState<List<OcrScan>>> = repository
        .observeOcrScans(currentUserId)
        .map<List<OcrScan>, UiState<List<OcrScan>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = unwrapFirestoreError(error)
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing OCR scans", root)
            emit(UiState.Error(root.message ?: "Failed to load OCR scans"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val invoicesState: StateFlow<UiState<List<Invoice>>> = repository
        .observeInvoices(currentUserId)
        .map<List<Invoice>, UiState<List<Invoice>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = unwrapFirestoreError(error)
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing invoices", root)
            emit(UiState.Error(root.message ?: "Failed to load invoices"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _isProcessingOcr = MutableStateFlow(false)
    val isProcessingOcr: StateFlow<Boolean> = _isProcessingOcr.asStateFlow()

    private val _isGeneratingPdf = MutableStateFlow(false)
    val isGeneratingPdf: StateFlow<Boolean> = _isGeneratingPdf.asStateFlow()

    private val _pdfPreview = MutableStateFlow<PdfPreviewPayload?>(null)
    val pdfPreview: StateFlow<PdfPreviewPayload?> = _pdfPreview.asStateFlow()

    private val _hl7Preview = MutableStateFlow<Hl7PreviewPayload?>(null)
    val hl7Preview: StateFlow<Hl7PreviewPayload?> = _hl7Preview.asStateFlow()

    private val _logoRevision = MutableStateFlow(0)
    val logoRevision: StateFlow<Int> = _logoRevision.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    fun currentClinicProfile(): ClinicProfile =
        (clinicProfileState.value as? UiState.Success)?.data ?: defaultClinicProfile()

    fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun dueDateIso(daysAhead: Int = 14): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, daysAhead)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    fun nextReportNumber(): String {
        val count = ((reportsState.value as? UiState.Success)?.data?.size ?: 0) + 1
        val year = SimpleDateFormat("yyyy", Locale.US).format(Date())
        return "ASR-$year-${count.toString().padStart(3, '0')}"
    }

    fun nextInvoiceNumber(): String {
        val count = ((invoicesState.value as? UiState.Success)?.data?.size ?: 0) + 1
        val year = SimpleDateFormat("yyyy", Locale.US).format(Date())
        return "INV-$year-${count.toString().padStart(3, '0')}"
    }

    // --- Clinic Profile & Logo ---

    fun saveClinicProfile(profile: ClinicProfile) {
        viewModelScope.launch {
            repository.saveClinicProfile(profile)
                .onSuccess { _messages.tryEmit("Clinic letterhead & contact details saved.") }
                .onFailure { _messages.tryEmit(it.localizedMessage ?: "Failed to save clinic profile.") }
        }
    }

    fun updateCustomClinicLogo(context: Context, uri: Uri) {
        viewModelScope.launch {
            ClinicLogoStore.saveCustomLogo(context, uri)
                .onSuccess {
                    _logoRevision.value += 1
                    _messages.tryEmit("Custom clinic logo updated for printouts.")
                }
                .onFailure {
                    _messages.tryEmit(it.localizedMessage ?: "Could not load selected logo image.")
                }
        }
    }

    fun resetCustomClinicLogo(context: Context) {
        ClinicLogoStore.clearCustomLogo(context)
        _logoRevision.value += 1
        _messages.tryEmit("Restored default clinic emblem.")
    }

    // --- Assessment Reports ---

    fun saveReport(report: AssessmentReport, onSaved: (String) -> Unit = {}) {
        viewModelScope.launch {
            repository.saveAssessmentReport(report)
                .onSuccess { savedId ->
                    _messages.tryEmit("Assessment report saved.")
                    onSaved(savedId)
                }
                .onFailure {
                    _messages.tryEmit(it.localizedMessage ?: "Could not save assessment report.")
                }
        }
    }

    fun finalizeReport(reportId: String) {
        viewModelScope.launch {
            repository.finalizeReport(reportId)
                .onSuccess { _messages.tryEmit("Report finalized and locked for clinician delivery.") }
                .onFailure { _messages.tryEmit(it.localizedMessage ?: "Could not finalize report.") }
        }
    }

    fun duplicateReportAsDraft(source: AssessmentReport, onCreated: (String) -> Unit = {}) {
        val copy = source.copy(
            id = "",
            reportNumber = nextReportNumber(),
            title = "${source.title} (Follow-Up)".take(150),
            assessmentDate = todayIso(),
            status = ReportStatus.DRAFT.name,
            createdAt = null,
            updatedAt = null
        )
        saveReport(copy, onCreated)
    }

    fun deleteReport(reportId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteReport(reportId)
                .onSuccess {
                    _messages.tryEmit("Assessment report deleted.")
                    onDeleted()
                }
                .onFailure { _messages.tryEmit(it.localizedMessage ?: "Failed to delete report.") }
        }
    }

    // --- OCR Scans ---

    fun processDocumentForOcr(
        context: Context,
        uri: Uri,
        forcedSourceType: ScanSourceType? = null,
        linkToReportId: String = "",
        onScanCreated: (OcrScan) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isProcessingOcr.value = true
            val extraction = DocumentOcrEngine.extractFromUri(context, uri, forcedSourceType)
            extraction.onSuccess { extracted ->
                repository.createOcrScan(
                    documentTitle = extracted.documentTitle,
                    sourceType = extracted.sourceType,
                    extractedText = extracted.extractedText,
                    summaryNote = "",
                    pageCount = extracted.pageCount,
                    linkedReportId = linkToReportId
                ).onSuccess { newScanId ->
                    _messages.tryEmit("OCR extracted ${extracted.pageCount} page(s) from \"${extracted.documentTitle}\".")
                    onScanCreated(
                        OcrScan(
                            id = newScanId,
                            userId = currentUserId,
                            documentTitle = extracted.documentTitle,
                            sourceType = extracted.sourceType.name,
                            extractedText = extracted.extractedText,
                            pageCount = extracted.pageCount,
                            linkedReportId = linkToReportId,
                            integrated = linkToReportId.isNotBlank()
                        )
                    )
                }.onFailure { err ->
                    _messages.tryEmit(err.localizedMessage ?: "OCR succeeded but saving to cloud failed.")
                }
            }.onFailure { err ->
                _messages.tryEmit(err.localizedMessage ?: "Failed to extract text from document.")
            }
            _isProcessingOcr.value = false
        }
    }

    fun createManualOcrEntry(
        title: String,
        extractedText: String,
        summaryNote: String,
        onCreated: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.createOcrScan(
                documentTitle = title,
                sourceType = ScanSourceType.MANUAL_ENTRY,
                extractedText = extractedText,
                summaryNote = summaryNote,
                pageCount = 1L
            ).onSuccess {
                _messages.tryEmit("Document excerpt saved to OCR library.")
                onCreated()
            }.onFailure {
                _messages.tryEmit(it.localizedMessage ?: "Failed to save document excerpt.")
            }
        }
    }

    fun updateOcrScan(scanId: String, title: String, extractedText: String, summaryNote: String, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            repository.updateOcrScanContent(scanId, title, extractedText, summaryNote)
                .onSuccess {
                    _messages.tryEmit("OCR scan updated.")
                    onSaved()
                }
                .onFailure { _messages.tryEmit(it.localizedMessage ?: "Failed to update OCR scan.") }
        }
    }

    fun integrateScanIntoReport(scan: OcrScan, report: AssessmentReport, appendToObservations: Boolean) {
        viewModelScope.launch {
            if (report.statusEnum() == ReportStatus.FINALIZED) {
                _messages.tryEmit("Report is finalized. Duplicate it as a draft to add more OCR scans.")
                return@launch
            }
            val updatedIds = (report.includedScanIds + scan.id).distinct().take(20)
            val baseHistory = report.effectiveClinicalHistory()
            val updatedHistory = if (appendToObservations) {
                buildString {
                    if (baseHistory.isNotBlank()) {
                        append(baseHistory.trimEnd())
                        append("\n\n")
                    }
                    append("[OCR: ${scan.documentTitle}]\n")
                    if (scan.summaryNote.isNotBlank()) {
                        append("Summary: ${scan.summaryNote}\n")
                    }
                    append(scan.extractedText.take(2500))
                }.take(8000)
            } else {
                baseHistory
            }

            val reportResult = repository.saveAssessmentReport(
                report.copy(
                    clinicalHistory = updatedHistory,
                    presentingComplaint = updatedHistory.take(4000),
                    includedScanIds = updatedIds
                )
            )
            val scanResult = repository.linkScanToReport(
                scanId = scan.id,
                reportId = report.id,
                integrated = true
            )
            if (reportResult.isSuccess && scanResult.isSuccess) {
                _messages.tryEmit("Integrated \"${scan.documentTitle}\" into ${report.reportNumber}.")
            } else {
                _messages.tryEmit("Failed to integrate scan into report.")
            }
        }
    }

    fun deleteOcrScan(scanId: String) {
        viewModelScope.launch {
            repository.deleteOcrScan(scanId)
                .onSuccess { _messages.tryEmit("OCR scan deleted.") }
                .onFailure { _messages.tryEmit(it.localizedMessage ?: "Failed to delete OCR scan.") }
        }
    }

    // --- Invoices ---

    fun saveInvoice(invoice: Invoice, items: List<InvoiceLineItem>, onSaved: (String) -> Unit = {}) {
        viewModelScope.launch {
            repository.saveInvoice(invoice, items)
                .onSuccess { id ->
                    _messages.tryEmit("Invoice saved.")
                    onSaved(id)
                }
                .onFailure { _messages.tryEmit(it.localizedMessage ?: "Failed to save invoice.") }
        }
    }

    fun markInvoicePaid(invoiceId: String) {
        viewModelScope.launch {
            repository.markInvoicePaid(invoiceId)
                .onSuccess { _messages.tryEmit("Invoice marked as Paid.") }
                .onFailure { _messages.tryEmit(it.localizedMessage ?: "Failed to mark invoice as Paid.") }
        }
    }

    fun deleteInvoice(invoiceId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteInvoice(invoiceId)
                .onSuccess {
                    _messages.tryEmit("Invoice deleted.")
                    onDeleted()
                }
                .onFailure { _messages.tryEmit(it.localizedMessage ?: "Failed to delete invoice.") }
        }
    }

    fun buildDraftInvoiceForReport(report: AssessmentReport): Pair<Invoice, List<InvoiceLineItem>> {
        val profile = currentClinicProfile()
        val draft = Invoice(
            invoiceNumber = nextInvoiceNumber(),
            issueDate = todayIso(),
            dueDate = dueDateIso(14),
            status = InvoiceStatus.DRAFT.name,
            patientName = report.patientName,
            recipientName = report.recipientClinician,
            recipientAddress = listOf(report.recipientClinic, report.recipientEmail)
                .filter { it.isNotBlank() }
                .joinToString(" • "),
            linkedReportId = report.id,
            currencySymbol = profile.currencySymbol.ifBlank { "$" },
            taxPercent = 0.0,
            discountCents = 0L,
            paymentNotes = "Thank you for your referral. Please include invoice reference with remittance."
        )
        val defaultItems = mutableListOf(
            InvoiceLineItem(
                description = "Comprehensive Clinical Assessment & Report (${report.reportNumber})",
                code = "90791",
                quantity = 1L,
                unitPriceCents = 25000L
            )
        )
        if (report.includedScanIds.isNotEmpty()) {
            defaultItems.add(
                InvoiceLineItem(
                    description = "Collateral Records & OCR Diagnostic Review (${report.includedScanIds.size} doc)",
                    code = "96136",
                    quantity = 1L,
                    unitPriceCents = 7500L
                )
            )
        }
        return draft to defaultItems
    }

    // --- Branded PDF Printout Generation & Preview ---

    fun generateAndPreviewReportPdf(
        context: Context,
        report: AssessmentReport,
        includeLinkedInvoice: Boolean = false
    ) {
        viewModelScope.launch {
            _isGeneratingPdf.value = true
            val profile = currentClinicProfile()
            val allScans = (ocrScansState.value as? UiState.Success)?.data.orEmpty()
            val integratedScans = allScans.filter {
                it.id in report.includedScanIds || it.linkedReportId == report.id
            }
            val linkedInvoice = if (includeLinkedInvoice) {
                (invoicesState.value as? UiState.Success)?.data
                    ?.firstOrNull { it.linkedReportId == report.id }
            } else {
                null
            }

            ClinicalPdfGenerator.generateAssessmentReportPdf(
                context = context,
                profile = profile,
                report = report,
                integratedScans = integratedScans,
                attachedInvoice = linkedInvoice
            ).onSuccess { pdfFile ->
                PdfPrintAndShare.renderPdfPagesToBitmaps(pdfFile)
                    .onSuccess { bitmaps ->
                        _pdfPreview.value = PdfPreviewPayload(
                            file = pdfFile,
                            pageBitmaps = bitmaps,
                            title = if (linkedInvoice != null) {
                                "${report.reportNumber} + Invoice Packet"
                            } else {
                                "${report.reportNumber} Assessment Report"
                            },
                            recipientEmail = report.recipientEmail,
                            emailSubject = "Clinical Assessment Report (${report.reportNumber}) — ${report.patientName}",
                            emailBody = "Dear ${report.recipientClinician.ifBlank { "Colleague" }},\n\n" +
                                "Please find attached the clinical assessment report for ${report.patientName} " +
                                "prepared by ${profile.clinicWordMark}.\n\nRegards,\n${profile.clinicianName}"
                        )
                    }
                    .onFailure {
                        _messages.tryEmit(it.localizedMessage ?: "Failed to render PDF preview.")
                    }
            }.onFailure {
                _messages.tryEmit(it.localizedMessage ?: "Failed to generate assessment PDF.")
            }
            _isGeneratingPdf.value = false
        }
    }

    fun generateAndPreviewInvoicePdf(context: Context, invoice: Invoice) {
        viewModelScope.launch {
            _isGeneratingPdf.value = true
            val profile = currentClinicProfile()
            ClinicalPdfGenerator.generateInvoicePdf(
                context = context,
                profile = profile,
                invoice = invoice
            ).onSuccess { pdfFile ->
                PdfPrintAndShare.renderPdfPagesToBitmaps(pdfFile)
                    .onSuccess { bitmaps ->
                        _pdfPreview.value = PdfPreviewPayload(
                            file = pdfFile,
                            pageBitmaps = bitmaps,
                            title = "Invoice ${invoice.invoiceNumber}",
                            recipientEmail = "",
                            emailSubject = "Invoice ${invoice.invoiceNumber} — ${profile.clinicWordMark}",
                            emailBody = "Please find attached Invoice ${invoice.invoiceNumber} for ${invoice.patientName} from ${profile.clinicWordMark}."
                        )
                    }
                    .onFailure {
                        _messages.tryEmit(it.localizedMessage ?: "Failed to render invoice preview.")
                    }
            }.onFailure {
                _messages.tryEmit(it.localizedMessage ?: "Failed to generate invoice PDF.")
            }
            _isGeneratingPdf.value = false
        }
    }

    fun dismissPdfPreview() {
        _pdfPreview.value = null
    }

    fun generateAndPreviewReportHl7(
        context: Context,
        report: AssessmentReport
    ) {
        viewModelScope.launch {
            _isGeneratingPdf.value = true
            val profile = currentClinicProfile()
            val allScans = (ocrScansState.value as? UiState.Success)?.data.orEmpty()
            val integratedScans = allScans.filter {
                it.id in report.includedScanIds || it.linkedReportId == report.id
            }
            Hl7Exporter.exportAssessmentReportHl7(
                context = context,
                profile = profile,
                report = report,
                integratedScans = integratedScans
            ).onSuccess { result ->
                _hl7Preview.value = Hl7PreviewPayload(
                    file = result.file,
                    displayLines = result.displayLines,
                    segmentCount = result.segmentCount,
                    title = "${report.reportNumber} HL7 v2.5.1",
                    recipientEmail = report.recipientEmail,
                    emailSubject = "HL7 Clinical Assessment (${report.reportNumber}) — ${report.patientName}",
                    emailBody = "Attached is the HL7 v2.5.1 (MDM^T02) clinical assessment record for ${report.patientName} from ${profile.clinicWordMark}."
                )
            }.onFailure {
                _messages.tryEmit(it.localizedMessage ?: "Failed to generate HL7 file.")
            }
            _isGeneratingPdf.value = false
        }
    }

    fun dismissHl7Preview() {
        _hl7Preview.value = null
    }

    fun emitNotice(message: String) {
        _messages.tryEmit(message)
    }

    private companion object {
        const val TAG = "ClinBriefVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
