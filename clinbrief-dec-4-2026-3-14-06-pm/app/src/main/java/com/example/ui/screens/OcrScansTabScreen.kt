package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.data.model.AssessmentReport
import com.example.data.model.OcrScan
import com.example.data.model.ReportStatus
import com.example.data.model.ScanSourceType
import com.example.ui.UiState
import com.example.ui.components.EmptyWorkspaceState
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusTone
import java.io.File

@Composable
fun OcrScansTabScreen(
    ocrScansState: UiState<List<OcrScan>>,
    reports: List<AssessmentReport>,
    isProcessingOcr: Boolean,
    onProcessUri: (Uri, ScanSourceType?) -> Unit,
    onCreateManualEntry: (String, String, String) -> Unit,
    onUpdateScan: (String, String, String, String) -> Unit,
    onIntegrateIntoReport: (OcrScan, AssessmentReport, Boolean) -> Unit,
    onDeleteScan: (String) -> Unit
) {
    val context = LocalContext.current
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var editingScan by remember { mutableStateOf<OcrScan?>(null) }
    var integratingScan by remember { mutableStateOf<OcrScan?>(null) }
    var showManualDialog by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            onProcessUri(uri, ScanSourceType.CAMERA_CAPTURE)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onProcessUri(uri, ScanSourceType.IMAGE_SCAN)
        }
    }

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onProcessUri(uri, null)
        }
    }

    fun launchCameraScan() {
        val capturesDir = File(context.cacheDir, "captures").apply { if (!exists()) mkdirs() }
        val photoFile = File(capturesDir, "scan_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile
        )
        pendingCameraUri = uri
        cameraLauncher.launch(uri)
    }

    when (ocrScansState) {
        is UiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(ocrScansState.message, color = MaterialTheme.colorScheme.error)
            }
        }
        is UiState.Success -> {
            val scans = ocrScansState.data

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Scan & Upload Workbench Card
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Document OCR Workbench",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Upload scanned PDF reports, lab sheets, or clinical photos. On-device OCR extracts text so you can verify and integrate it into any assessment report.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { documentPicker.launch(arrayOf("application/pdf", "image/*")) },
                                    enabled = !isProcessingOcr,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(1f).testTag("ocr_upload_pdf_button")
                                ) {
                                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Upload PDF", maxLines = 1)
                                }
                                FilledTonalButton(
                                    onClick = {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    enabled = !isProcessingOcr,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(1f).testTag("ocr_pick_photo_button")
                                ) {
                                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Scan Image", maxLines = 1)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { launchCameraScan() },
                                    enabled = !isProcessingOcr,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("ocr_camera_button")
                                ) {
                                    Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Camera Capture", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { showManualDialog = true },
                                    enabled = !isProcessingOcr,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("ocr_manual_entry_button")
                                ) {
                                    Icon(Icons.Filled.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Manual Text", maxLines = 1)
                                }
                            }

                            if (isProcessingOcr) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = "Extracting text from document pages…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                if (scans.isEmpty()) {
                    item {
                        EmptyWorkspaceState(
                            icon = Icons.Outlined.DocumentScanner,
                            title = "No OCR Outputs Yet",
                            subtitle = "Upload a scanned referral PDF, lab sheet photo, or capture a page with your camera to generate editable OCR outputs.",
                            actionLabel = "Upload PDF or Scan",
                            onAction = { documentPicker.launch(arrayOf("application/pdf", "image/*")) },
                            actionTestTag = "empty_ocr_upload_button"
                        )
                    }
                } else {
                    items(scans, key = { it.id }) { scan ->
                        val linkedReport = reports.firstOrNull {
                            it.id == scan.linkedReportId || scan.id in it.includedScanIds
                        }
                        OcrScanCard(
                            scan = scan,
                            linkedReportLabel = linkedReport?.let { "${it.reportNumber} • ${it.patientName}" },
                            onEdit = { editingScan = scan },
                            onIntegrate = { integratingScan = scan },
                            onDelete = { onDeleteScan(scan.id) }
                        )
                    }
                }
            }
        }
    }

    // Edit OCR Output Dialog
    editingScan?.let { scan ->
        var title by remember(scan.id) { mutableStateOf(scan.documentTitle) }
        var summary by remember(scan.id) { mutableStateOf(scan.summaryNote) }
        var text by remember(scan.id) { mutableStateOf(scan.extractedText) }

        AlertDialog(
            onDismissRequest = { editingScan = null },
            title = { Text("Verify & Edit OCR Output") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Document Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = summary,
                        onValueChange = { summary = it },
                        label = { Text("Clinician Summary Note (optional)") },
                        minLines = 2,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Extracted OCR Text") },
                        minLines = 6,
                        maxLines = 12,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            onUpdateScan(scan.id, title, text, summary)
                            editingScan = null
                        }
                    }
                ) {
                    Text("Save Changes")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingScan = null }) { Text("Cancel") }
            }
        )
    }

    // Manual Excerpt Dialog
    if (showManualDialog) {
        var title by remember { mutableStateOf("") }
        var summary by remember { mutableStateOf("") }
        var text by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showManualDialog = false },
            title = { Text("Add Collateral Document Excerpt") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Document Title *") },
                        placeholder = { Text("e.g., Lab Blood Panel / Referral Letter") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = summary,
                        onValueChange = { summary = it },
                        label = { Text("Key Finding Highlight") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Document Content") },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            onCreateManualEntry(title, text, summary)
                            showManualDialog = false
                        }
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Integrate OCR Scan into Report Dialog
    integratingScan?.let { scan ->
        val draftReports = remember(reports) {
            reports.filter { it.statusEnum() == ReportStatus.DRAFT }
        }
        var selectedReportId by remember(scan.id, draftReports) {
            mutableStateOf(draftReports.firstOrNull()?.id.orEmpty())
        }
        var appendToObservations by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { integratingScan = null },
            title = { Text("Integrate into Assessment Report") },
            text = {
                if (draftReports.isEmpty()) {
                    Text("No draft assessment reports found. Create a draft report in the Reports tab first, then integrate this OCR output.")
                } else {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Select a draft report to attach \"${scan.documentTitle}\":",
                            style = MaterialTheme.typography.bodySmall
                        )
                        draftReports.forEach { rep ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                RadioButton(
                                    selected = selectedReportId == rep.id,
                                    onClick = { selectedReportId = rep.id }
                                )
                                Column {
                                    Text(rep.title, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${rep.reportNumber} • ${rep.patientName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = appendToObservations,
                                onCheckedChange = { appendToObservations = it }
                            )
                            Text(
                                text = "Also append OCR text into Clinical Observations",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (draftReports.isNotEmpty()) {
                    Button(
                        onClick = {
                            val target = draftReports.firstOrNull { it.id == selectedReportId }
                            if (target != null) {
                                onIntegrateIntoReport(scan, target, appendToObservations)
                            }
                            integratingScan = null
                        }
                    ) {
                        Text("Integrate")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { integratingScan = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun OcrScanCard(
    scan: OcrScan,
    linkedReportLabel: String?,
    onEdit: () -> Unit,
    onIntegrate: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ocr_scan_card_${scan.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(label = scan.sourceEnum().label, tone = StatusTone.AMBER)
                    Text(
                        text = "${scan.pageCount} page(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (linkedReportLabel != null || scan.integrated) {
                    StatusPill(label = "Integrated", tone = StatusTone.EMERALD)
                }
            }

            Text(
                text = scan.documentTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (!linkedReportLabel.isNullOrBlank()) {
                Text(
                    text = "Linked to: $linkedReportLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (scan.summaryNote.isNotBlank()) {
                Text(
                    text = "Note: ${scan.summaryNote}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = scan.extractedText.ifBlank { "[Empty OCR text]" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(10.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onIntegrate,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).testTag("ocr_integrate_button_${scan.id}")
                ) {
                    Icon(Icons.Filled.PostAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Integrate into Report", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("ocr_edit_button_${scan.id}")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit OCR output")
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("ocr_delete_button_${scan.id}")
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete OCR scan", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
