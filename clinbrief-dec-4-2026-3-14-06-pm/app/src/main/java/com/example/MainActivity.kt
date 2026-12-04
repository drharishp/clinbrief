package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ClinBriefRepository
import com.example.data.model.AssessmentReport
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineItem
import com.example.data.model.InvoiceStatus
import com.example.data.model.ReportStatus
import com.example.ui.ClinBriefViewModel
import com.example.ui.UiState
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.Hl7PreviewScreen
import com.example.ui.components.PdfPrintoutPreviewScreen
import com.example.ui.screens.ClinicProfileTabScreen
import com.example.ui.screens.InvoiceEditorScreen
import com.example.ui.screens.InvoicesTabScreen
import com.example.ui.screens.OcrScansTabScreen
import com.example.ui.screens.ReportEditorScreen
import com.example.ui.screens.ReportsTabScreen
import com.example.ui.theme.ClinBriefTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class WorkspaceTab(
    val titleRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    REPORTS(R.string.nav_reports, Icons.Filled.Description, Icons.Outlined.Description, "nav_tab_reports"),
    OCR(R.string.nav_ocr, Icons.Filled.DocumentScanner, Icons.Outlined.DocumentScanner, "nav_tab_ocr"),
    INVOICES(R.string.nav_invoices, Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong, "nav_tab_invoices"),
    CLINIC(R.string.nav_clinic, Icons.Filled.Badge, Icons.Outlined.Badge, "nav_tab_clinic")
}

private sealed interface ActiveEditor {
    data class ReportEditor(val report: AssessmentReport) : ActiveEditor
    data class InvoiceEditor(val invoice: Invoice, val lineItems: List<InvoiceLineItem>) : ActiveEditor
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ClinBriefTheme {
                ClinBriefRoot()
            }
        }
    }
}

@Composable
private fun ClinBriefRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            ClinBriefWorkspace(
                currentUserId = user.uid,
                userEmail = user.email.orEmpty(),
                userDisplayName = user.displayName.orEmpty(),
                onSignedOut = { currentUser = null }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClinBriefWorkspace(
    currentUserId: String,
    userEmail: String,
    userDisplayName: String,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: ClinBriefViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                ClinBriefViewModel(
                    repository = ClinBriefRepository(db),
                    currentUserId = currentUserId,
                    userEmail = userEmail,
                    userDisplayName = userDisplayName
                )
            }
        }
    )

    val clinicProfileState by viewModel.clinicProfileState.collectAsStateWithLifecycle()
    val reportsState by viewModel.reportsState.collectAsStateWithLifecycle()
    val ocrScansState by viewModel.ocrScansState.collectAsStateWithLifecycle()
    val invoicesState by viewModel.invoicesState.collectAsStateWithLifecycle()
    val isProcessingOcr by viewModel.isProcessingOcr.collectAsStateWithLifecycle()
    val isGeneratingPdf by viewModel.isGeneratingPdf.collectAsStateWithLifecycle()
    val pdfPreview by viewModel.pdfPreview.collectAsStateWithLifecycle()
    val hl7Preview by viewModel.hl7Preview.collectAsStateWithLifecycle()
    val logoRevision by viewModel.logoRevision.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    var activeTab by remember { mutableStateOf(WorkspaceTab.REPORTS) }
    var activeEditor by remember { mutableStateOf<ActiveEditor?>(null) }

    val reportsList = (reportsState as? UiState.Success)?.data.orEmpty()
    val ocrScansList = (ocrScansState as? UiState.Success)?.data.orEmpty()
    val invoicesList = (invoicesState as? UiState.Success)?.data.orEmpty()
    val currentProfile = viewModel.currentClinicProfile()

    // Full-screen PDF Printout Preview Overlay
    val preview = pdfPreview
    if (preview != null) {
        PdfPrintoutPreviewScreen(
            payload = preview,
            onClose = { viewModel.dismissPdfPreview() },
            onFileSaved = { notice -> viewModel.emitNotice(notice) }
        )
        return
    }

    // Full-screen HL7 v2.5.1 Preview Overlay
    val hl7 = hl7Preview
    if (hl7 != null) {
        Hl7PreviewScreen(
            payload = hl7,
            onClose = { viewModel.dismissHl7Preview() },
            onFileSaved = { notice -> viewModel.emitNotice(notice) }
        )
        return
    }

    // Active Editor Sub-screens (Report Editor / Invoice Editor)
    when (val editor = activeEditor) {
        is ActiveEditor.ReportEditor -> {
            // Keep editor synced if report gets finalized in Firestore
            val latestReport = reportsList.firstOrNull { it.id == editor.report.id } ?: editor.report
            val hasLinkedInvoice = latestReport.id.isNotBlank() &&
                invoicesList.any { it.linkedReportId == latestReport.id }

            ReportEditorScreen(
                initialReport = latestReport,
                allOcrScans = ocrScansList,
                hasLinkedInvoice = hasLinkedInvoice,
                isProcessingOcr = isProcessingOcr,
                isGeneratingPdf = isGeneratingPdf,
                onBack = { activeEditor = null },
                onSave = { updated, onSaved ->
                    viewModel.saveReport(updated) { savedId ->
                        activeEditor = ActiveEditor.ReportEditor(updated.copy(id = savedId))
                        onSaved(savedId)
                    }
                },
                onFinalize = { id -> viewModel.finalizeReport(id) },
                onDuplicate = { source ->
                    viewModel.duplicateReportAsDraft(source) { newId ->
                        val created = reportsList.firstOrNull { it.id == newId }
                        if (created != null) {
                            activeEditor = ActiveEditor.ReportEditor(created)
                        } else {
                            activeEditor = null
                        }
                    }
                },
                onDelete = { id ->
                    viewModel.deleteReport(id) { activeEditor = null }
                },
                onScanDocumentForReport = { uri, sourceType, linkId, onCreated ->
                    viewModel.processDocumentForOcr(
                        context = context,
                        uri = uri,
                        forcedSourceType = sourceType,
                        linkToReportId = linkId,
                        onScanCreated = onCreated
                    )
                },
                onPreviewPdf = { rep, includeInvoice ->
                    viewModel.generateAndPreviewReportPdf(context, rep, includeInvoice)
                },
                onExportHl7 = { rep ->
                    viewModel.generateAndPreviewReportHl7(context, rep)
                },
                onCreateInvoice = { rep ->
                    val (draftInv, items) = viewModel.buildDraftInvoiceForReport(rep)
                    activeEditor = ActiveEditor.InvoiceEditor(draftInv, items)
                }
            )
            return
        }

        is ActiveEditor.InvoiceEditor -> {
            val latestInvoice = invoicesList.firstOrNull { it.id == editor.invoice.id } ?: editor.invoice
            val itemsToPass = if (latestInvoice.id.isNotBlank() && latestInvoice.lineItems.isNotEmpty()) {
                latestInvoice.parsedLineItems()
            } else {
                editor.lineItems
            }

            InvoiceEditorScreen(
                initialInvoice = latestInvoice,
                initialLineItems = itemsToPass,
                availableReports = reportsList,
                isGeneratingPdf = isGeneratingPdf,
                onBack = { activeEditor = null },
                onSave = { updated, items, onSaved ->
                    viewModel.saveInvoice(updated, items) { savedId ->
                        activeEditor = ActiveEditor.InvoiceEditor(updated.copy(id = savedId), items)
                        onSaved(savedId)
                    }
                },
                onMarkPaid = { id -> viewModel.markInvoicePaid(id) },
                onDelete = { id ->
                    viewModel.deleteInvoice(id) { activeEditor = null }
                },
                onPreviewPdf = { inv ->
                    viewModel.generateAndPreviewInvoicePdf(context, inv)
                }
            )
            return
        }

        null -> Unit
    }

    fun openNewReport() {
        val draft = AssessmentReport(
            reportNumber = viewModel.nextReportNumber(),
            assessmentDate = viewModel.todayIso(),
            status = ReportStatus.DRAFT.name
        )
        activeEditor = ActiveEditor.ReportEditor(draft)
    }

    fun openNewInvoice() {
        val draft = Invoice(
            invoiceNumber = viewModel.nextInvoiceNumber(),
            issueDate = viewModel.todayIso(),
            dueDate = viewModel.dueDateIso(14),
            status = InvoiceStatus.DRAFT.name,
            currencySymbol = currentProfile.currencySymbol.ifBlank { "$" },
            paymentNotes = "Please include invoice number as payment reference."
        )
        val defaultItems = listOf(
            InvoiceLineItem("Clinical Assessment & Report Preparation", "90791", 1L, 25000L)
        )
        activeEditor = ActiveEditor.InvoiceEditor(draft, defaultItems)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavigationRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    WorkspaceTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { activeTab = tab },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = stringResource(tab.titleRes)
                                )
                            },
                            label = { Text(stringResource(tab.titleRes)) },
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = when (activeTab) {
                                    WorkspaceTab.REPORTS -> "Assessment Reports"
                                    WorkspaceTab.OCR -> "Document OCR Scans"
                                    WorkspaceTab.INVOICES -> "Clinical Invoices"
                                    WorkspaceTab.CLINIC -> "Clinic Branding"
                                },
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        )
                    )
                },
                bottomBar = {
                    if (!useNavigationRail) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            WorkspaceTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { activeTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.titleRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.titleRes)) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                },
                floatingActionButton = {
                    when (activeTab) {
                        WorkspaceTab.REPORTS -> {
                            ExtendedFloatingActionButton(
                                onClick = { openNewReport() },
                                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                                text = { Text(stringResource(R.string.action_new_report)) },
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.testTag("fab_new_report")
                            )
                        }
                        WorkspaceTab.INVOICES -> {
                            ExtendedFloatingActionButton(
                                onClick = { openNewInvoice() },
                                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                                text = { Text(stringResource(R.string.action_new_invoice)) },
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary,
                                modifier = Modifier.testTag("fab_new_invoice")
                            )
                        }
                        else -> Unit
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(modifier = Modifier.fillMaxSize().widthIn(max = 760.dp)) {
                        when (activeTab) {
                            WorkspaceTab.REPORTS -> {
                                ReportsTabScreen(
                                    clinicProfile = currentProfile,
                                    logoRevision = logoRevision,
                                    reportsState = reportsState,
                                    ocrScans = ocrScansList,
                                    invoices = invoicesList,
                                    onNewReport = { openNewReport() },
                                    onOpenReport = { rep ->
                                        activeEditor = ActiveEditor.ReportEditor(rep)
                                    },
                                    onPreviewReportPdf = { rep, includeInvoice ->
                                        viewModel.generateAndPreviewReportPdf(context, rep, includeInvoice)
                                    },
                                    onExportReportHl7 = { rep ->
                                        viewModel.generateAndPreviewReportHl7(context, rep)
                                    },
                                    onCreateInvoiceForReport = { rep ->
                                        val (draftInv, items) = viewModel.buildDraftInvoiceForReport(rep)
                                        activeEditor = ActiveEditor.InvoiceEditor(draftInv, items)
                                    },
                                    onOpenClinicTab = { activeTab = WorkspaceTab.CLINIC }
                                )
                            }

                            WorkspaceTab.OCR -> {
                                OcrScansTabScreen(
                                    ocrScansState = ocrScansState,
                                    reports = reportsList,
                                    isProcessingOcr = isProcessingOcr,
                                    onProcessUri = { uri, sourceType ->
                                        viewModel.processDocumentForOcr(
                                            context = context,
                                            uri = uri,
                                            forcedSourceType = sourceType
                                        )
                                    },
                                    onCreateManualEntry = { title, text, note ->
                                        viewModel.createManualOcrEntry(title, text, note)
                                    },
                                    onUpdateScan = { scanId, title, text, note ->
                                        viewModel.updateOcrScan(scanId, title, text, note)
                                    },
                                    onIntegrateIntoReport = { scan, report, append ->
                                        viewModel.integrateScanIntoReport(scan, report, append)
                                    },
                                    onDeleteScan = { scanId ->
                                        viewModel.deleteOcrScan(scanId)
                                    }
                                )
                            }

                            WorkspaceTab.INVOICES -> {
                                InvoicesTabScreen(
                                    invoicesState = invoicesState,
                                    defaultCurrency = currentProfile.currencySymbol.ifBlank { "$" },
                                    onNewInvoice = { openNewInvoice() },
                                    onOpenInvoice = { inv ->
                                        activeEditor = ActiveEditor.InvoiceEditor(inv, inv.parsedLineItems())
                                    },
                                    onPreviewInvoicePdf = { inv ->
                                        viewModel.generateAndPreviewInvoicePdf(context, inv)
                                    }
                                )
                            }

                            WorkspaceTab.CLINIC -> {
                                ClinicProfileTabScreen(
                                    profileState = clinicProfileState,
                                    logoRevision = logoRevision,
                                    accountEmail = userEmail,
                                    onSaveProfile = { updated -> viewModel.saveClinicProfile(updated) },
                                    onPickCustomLogo = { uri -> viewModel.updateCustomClinicLogo(context, uri) },
                                    onResetLogo = { viewModel.resetCustomClinicLogo(context) },
                                    onSignOut = {
                                        signOutUser(
                                            credentialManager = credentialManager,
                                            scope = scope,
                                            onSignOutComplete = onSignedOut
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
