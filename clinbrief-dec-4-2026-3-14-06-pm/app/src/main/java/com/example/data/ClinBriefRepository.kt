package com.example.data

import android.content.Context
import com.example.R
import com.example.data.model.AssessmentReport
import com.example.data.model.ClinicProfile
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineItem
import com.example.data.model.InvoiceStatus
import com.example.data.model.OcrScan
import com.example.data.model.ReportStatus
import com.example.data.model.ScanSourceType
import com.example.data.model.calculateInvoiceTotals
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ClinBriefRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        }
        return uid
    }

    private fun userRoot(uid: String) = db.collection("users").document(uid)

    // --- Real-Time Observations ---

    fun observeClinicProfile(userId: String): Flow<ClinicProfile?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/profile/clinic"
        emitAll(
            userRoot(userId).collection("profile").document("clinic")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            ClinicProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    fun observeReports(userId: String): Flow<List<AssessmentReport>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/reports"
        emitAll(
            userRoot(userId).collection("reports")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AssessmentReport::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeOcrScans(userId: String): Flow<List<OcrScan>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/ocrScans"
        emitAll(
            userRoot(userId).collection("ocrScans")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        OcrScan::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeInvoices(userId: String): Flow<List<Invoice>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/invoices"
        emitAll(
            userRoot(userId).collection("invoices")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Invoice::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    private fun logStreamErrorIfActive(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    // --- Clinic Profile Mutations ---

    suspend fun saveClinicProfile(profile: ClinicProfile): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/profile/clinic"
        return try {
            val uid = requireUserId()
            val wordMark = profile.clinicWordMark.trim().take(120)
            require(wordMark.isNotEmpty()) { "Clinic word-mark is required." }
            val currency = profile.currencySymbol.trim().ifEmpty { "$" }.take(8)

            val docRef = userRoot(uid).collection("profile").document("clinic")
            docPath = docRef.path
            val existingSnap = docRef.get().await()

            if (existingSnap.exists()) {
                val updatePayload = mapOf(
                    "clinicWordMark" to wordMark,
                    "tagline" to profile.tagline.trim().take(180),
                    "clinicianName" to profile.clinicianName.trim().take(120),
                    "credentials" to profile.credentials.trim().take(120),
                    "licenseNumber" to profile.licenseNumber.trim().take(80),
                    "phone" to profile.phone.trim().take(40),
                    "email" to profile.email.trim().take(120),
                    "website" to profile.website.trim().take(160),
                    "address" to profile.address.trim().take(300),
                    "footerDisclaimer" to profile.footerDisclaimer.trim().take(400),
                    "currencySymbol" to currency,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf(
                    "userId" to uid,
                    "clinicWordMark" to wordMark,
                    "tagline" to profile.tagline.trim().take(180),
                    "clinicianName" to profile.clinicianName.trim().take(120),
                    "credentials" to profile.credentials.trim().take(120),
                    "licenseNumber" to profile.licenseNumber.trim().take(80),
                    "phone" to profile.phone.trim().take(40),
                    "email" to profile.email.trim().take(120),
                    "website" to profile.website.trim().take(160),
                    "address" to profile.address.trim().take(300),
                    "footerDisclaimer" to profile.footerDisclaimer.trim().take(400),
                    "currencySymbol" to currency,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    // --- Assessment Report Mutations ---

    suspend fun saveAssessmentReport(report: AssessmentReport): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reports"
        return try {
            val uid = requireUserId()
            val title = report.title.trim().take(160)
            val patientName = report.patientName.trim().take(120)
            val reportNumber = report.reportNumber.trim().take(60)
            val assessmentDate = report.assessmentDate.trim().take(40)
            require(title.isNotEmpty()) { "Assessment title is required." }
            require(patientName.isNotEmpty()) { "Patient name is required." }
            require(reportNumber.isNotEmpty()) { "Report reference number is required." }
            require(assessmentDate.isNotEmpty()) { "Assessment date is required." }

            val scanIds = report.includedScanIds.distinct().take(20)
            val col = userRoot(uid).collection("reports")

            if (report.id.isBlank()) {
                val docRef = col.document()
                docPath = docRef.path
                val payload = mapOf(
                    "userId" to uid,
                    "reportNumber" to reportNumber,
                    "title" to title,
                    "assessmentDate" to assessmentDate,
                    "status" to ReportStatus.DRAFT.name,
                    "patientName" to patientName,
                    "patientDob" to report.patientDob.trim().take(40),
                    "patientIdCode" to report.patientIdCode.trim().take(60),
                    "patientGender" to report.patientGender.trim().take(40),
                    "recipientClinician" to report.recipientClinician.trim().take(120),
                    "recipientClinic" to report.recipientClinic.trim().take(160),
                    "recipientEmail" to report.recipientEmail.trim().take(120),
                    "speechTranscript" to report.speechTranscript.trim().take(12000),
                    "clinicalHistory" to report.clinicalHistory.trim().take(8000),
                    "mse" to report.mse.trim().take(8000),
                    "diagnosis" to report.diagnosis.trim().take(4000),
                    "prescription" to report.prescription.trim().take(6000),
                    "presentingComplaint" to report.clinicalHistory.ifBlank { report.presentingComplaint }.trim().take(4000),
                    "clinicalObservations" to report.mse.ifBlank { report.clinicalObservations }.trim().take(8000),
                    "diagnosticImpression" to report.diagnosis.ifBlank { report.diagnosticImpression }.trim().take(4000),
                    "recommendations" to report.prescription.ifBlank { report.recommendations }.trim().take(6000),
                    "includedScanIds" to scanIds,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(docRef.id)
            } else {
                val docRef = col.document(report.id)
                docPath = docRef.path
                val updatePayload = mapOf(
                    "reportNumber" to reportNumber,
                    "title" to title,
                    "assessmentDate" to assessmentDate,
                    "patientName" to patientName,
                    "patientDob" to report.patientDob.trim().take(40),
                    "patientIdCode" to report.patientIdCode.trim().take(60),
                    "patientGender" to report.patientGender.trim().take(40),
                    "recipientClinician" to report.recipientClinician.trim().take(120),
                    "recipientClinic" to report.recipientClinic.trim().take(160),
                    "recipientEmail" to report.recipientEmail.trim().take(120),
                    "speechTranscript" to report.speechTranscript.trim().take(12000),
                    "clinicalHistory" to report.clinicalHistory.trim().take(8000),
                    "mse" to report.mse.trim().take(8000),
                    "diagnosis" to report.diagnosis.trim().take(4000),
                    "prescription" to report.prescription.trim().take(6000),
                    "presentingComplaint" to report.clinicalHistory.ifBlank { report.presentingComplaint }.trim().take(4000),
                    "clinicalObservations" to report.mse.ifBlank { report.clinicalObservations }.trim().take(8000),
                    "diagnosticImpression" to report.diagnosis.ifBlank { report.diagnosticImpression }.trim().take(4000),
                    "recommendations" to report.prescription.ifBlank { report.recommendations }.trim().take(6000),
                    "includedScanIds" to scanIds,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
                Result.success(report.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun finalizeReport(reportId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reports/$reportId"
        return try {
            val uid = requireUserId()
            require(reportId.isNotBlank()) { "Report ID is required." }
            val docRef = userRoot(uid).collection("reports").document(reportId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to ReportStatus.FINALIZED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteReport(reportId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reports/$reportId"
        return try {
            val uid = requireUserId()
            require(reportId.isNotBlank()) { "Report ID is required." }
            val docRef = userRoot(uid).collection("reports").document(reportId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- OCR Scan Mutations ---

    suspend fun createOcrScan(
        documentTitle: String,
        sourceType: ScanSourceType,
        extractedText: String,
        summaryNote: String,
        pageCount: Long,
        linkedReportId: String = ""
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/ocrScans"
        return try {
            val uid = requireUserId()
            val cleanTitle = documentTitle.trim().take(160)
            require(cleanTitle.isNotEmpty()) { "Document title is required." }
            val docRef = userRoot(uid).collection("ocrScans").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "documentTitle" to cleanTitle,
                "sourceType" to sourceType.name,
                "extractedText" to extractedText.trim().take(20000),
                "summaryNote" to summaryNote.trim().take(2000),
                "pageCount" to pageCount.coerceIn(1L, 100L),
                "linkedReportId" to linkedReportId.trim().take(128),
                "integrated" to linkedReportId.isNotBlank(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateOcrScanContent(
        scanId: String,
        documentTitle: String,
        extractedText: String,
        summaryNote: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/ocrScans/$scanId"
        return try {
            val uid = requireUserId()
            require(scanId.isNotBlank()) { "Scan ID is required." }
            val cleanTitle = documentTitle.trim().take(160)
            require(cleanTitle.isNotEmpty()) { "Document title is required." }
            val docRef = userRoot(uid).collection("ocrScans").document(scanId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "documentTitle" to cleanTitle,
                    "extractedText" to extractedText.trim().take(20000),
                    "summaryNote" to summaryNote.trim().take(2000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun linkScanToReport(
        scanId: String,
        reportId: String,
        integrated: Boolean
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/ocrScans/$scanId"
        return try {
            val uid = requireUserId()
            require(scanId.isNotBlank()) { "Scan ID is required." }
            val docRef = userRoot(uid).collection("ocrScans").document(scanId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "linkedReportId" to reportId.trim().take(128),
                    "integrated" to integrated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteOcrScan(scanId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/ocrScans/$scanId"
        return try {
            val uid = requireUserId()
            require(scanId.isNotBlank()) { "Scan ID is required." }
            val docRef = userRoot(uid).collection("ocrScans").document(scanId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- Invoice Mutations ---

    suspend fun saveInvoice(
        invoice: Invoice,
        items: List<InvoiceLineItem>
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/invoices"
        return try {
            val uid = requireUserId()
            val invoiceNumber = invoice.invoiceNumber.trim().take(60)
            val patientName = invoice.patientName.trim().take(120)
            val issueDate = invoice.issueDate.trim().take(40)
            val currency = invoice.currencySymbol.trim().ifEmpty { "$" }.take(8)
            require(invoiceNumber.isNotEmpty()) { "Invoice number is required." }
            require(patientName.isNotEmpty()) { "Patient name is required." }
            require(issueDate.isNotEmpty()) { "Issue date is required." }

            val boundedItems = items.take(25)
            val totals = calculateInvoiceTotals(boundedItems, invoice.taxPercent, invoice.discountCents)
            val serializedItems = boundedItems.map { it.toFirestoreMap() }
            val col = userRoot(uid).collection("invoices")

            val targetStatus = when (invoice.statusEnum()) {
                InvoiceStatus.PAID -> InvoiceStatus.ISSUED.name // Paid transition uses markInvoicePaid
                else -> invoice.statusEnum().name
            }

            if (invoice.id.isBlank()) {
                val docRef = col.document()
                docPath = docRef.path
                val payload = mapOf(
                    "userId" to uid,
                    "invoiceNumber" to invoiceNumber,
                    "issueDate" to issueDate,
                    "dueDate" to invoice.dueDate.trim().take(40),
                    "status" to targetStatus,
                    "patientName" to patientName,
                    "recipientName" to invoice.recipientName.trim().take(120),
                    "recipientAddress" to invoice.recipientAddress.trim().take(240),
                    "linkedReportId" to invoice.linkedReportId.trim().take(128),
                    "currencySymbol" to currency,
                    "taxPercent" to invoice.taxPercent.coerceIn(0.0, 100.0),
                    "discountCents" to totals.discountCents.coerceIn(0L, 100_000_000L),
                    "subtotalCents" to totals.subtotalCents.coerceIn(0L, 1_000_000_000L),
                    "taxCents" to totals.taxCents.coerceIn(0L, 1_000_000_000L),
                    "totalCents" to totals.totalCents.coerceIn(0L, 1_000_000_000L),
                    "paymentNotes" to invoice.paymentNotes.trim().take(1000),
                    "lineItems" to serializedItems,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(docRef.id)
            } else {
                val docRef = col.document(invoice.id)
                docPath = docRef.path
                val updatePayload = mapOf(
                    "invoiceNumber" to invoiceNumber,
                    "issueDate" to issueDate,
                    "dueDate" to invoice.dueDate.trim().take(40),
                    "status" to targetStatus,
                    "patientName" to patientName,
                    "recipientName" to invoice.recipientName.trim().take(120),
                    "recipientAddress" to invoice.recipientAddress.trim().take(240),
                    "linkedReportId" to invoice.linkedReportId.trim().take(128),
                    "currencySymbol" to currency,
                    "taxPercent" to invoice.taxPercent.coerceIn(0.0, 100.0),
                    "discountCents" to totals.discountCents.coerceIn(0L, 100_000_000L),
                    "subtotalCents" to totals.subtotalCents.coerceIn(0L, 1_000_000_000L),
                    "taxCents" to totals.taxCents.coerceIn(0L, 1_000_000_000L),
                    "totalCents" to totals.totalCents.coerceIn(0L, 1_000_000_000L),
                    "paymentNotes" to invoice.paymentNotes.trim().take(1000),
                    "lineItems" to serializedItems,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
                Result.success(invoice.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markInvoicePaid(invoiceId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/invoices/$invoiceId"
        return try {
            val uid = requireUserId()
            require(invoiceId.isNotBlank()) { "Invoice ID is required." }
            val docRef = userRoot(uid).collection("invoices").document(invoiceId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to InvoiceStatus.PAID.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteInvoice(invoiceId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/invoices/$invoiceId"
        return try {
            val uid = requireUserId()
            require(invoiceId.isNotBlank()) { "Invoice ID is required." }
            val docRef = userRoot(uid).collection("invoices").document(invoiceId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
