package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AssessmentReport
import com.example.data.model.ClinicProfile
import com.example.data.model.Invoice
import com.example.data.model.OcrScan
import com.example.data.model.ReportStatus
import com.example.ui.UiState
import com.example.ui.components.ClinicLogoImage
import com.example.ui.components.EmptyWorkspaceState
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusTone

@Composable
fun ReportsTabScreen(
    clinicProfile: ClinicProfile,
    logoRevision: Int,
    reportsState: UiState<List<AssessmentReport>>,
    ocrScans: List<OcrScan>,
    invoices: List<Invoice>,
    onNewReport: () -> Unit,
    onOpenReport: (AssessmentReport) -> Unit,
    onPreviewReportPdf: (AssessmentReport, Boolean) -> Unit,
    onExportReportHl7: (AssessmentReport) -> Unit,
    onCreateInvoiceForReport: (AssessmentReport) -> Unit,
    onOpenClinicTab: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf("ALL") }

    when (reportsState) {
        is UiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = reportsState.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        is UiState.Success -> {
            val allReports = reportsState.data
            val filtered = remember(allReports, selectedFilter) {
                when (selectedFilter) {
                    "DRAFT" -> allReports.filter { it.statusEnum() == ReportStatus.DRAFT }
                    "FINALIZED" -> allReports.filter { it.statusEnum() == ReportStatus.FINALIZED }
                    else -> allReports
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Clinic Identity Compact Banner
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClick = onOpenClinicTab)
                            .testTag("clinic_identity_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.size(46.dp)
                            ) {
                                ClinicLogoImage(
                                    logoRevision = logoRevision,
                                    modifier = Modifier.fillMaxSize().padding(3.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = clinicProfile.clinicWordMark.ifBlank { "Set Clinic Word-Mark" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = listOf(clinicProfile.clinicianName, clinicProfile.phone, clinicProfile.email)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" • ")
                                        .ifBlank { "Tap to configure letterhead contact details" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            StatusPill(label = "Brand", tone = StatusTone.PRIMARY)
                        }
                    }
                }

                // Quick Metrics Strip
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricTile(
                            label = "Reports",
                            value = allReports.size.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "OCR Scans",
                            value = ocrScans.size.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "Finalized",
                            value = allReports.count { it.statusEnum() == ReportStatus.FINALIZED }.toString(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Filter Chips
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedFilter == "ALL",
                                onClick = { selectedFilter = "ALL" },
                                label = { Text("All (${allReports.size})") },
                                modifier = Modifier.testTag("filter_reports_all")
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedFilter == "DRAFT",
                                onClick = { selectedFilter = "DRAFT" },
                                label = { Text("Drafts") },
                                modifier = Modifier.testTag("filter_reports_draft")
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedFilter == "FINALIZED",
                                onClick = { selectedFilter = "FINALIZED" },
                                label = { Text("Finalized") },
                                modifier = Modifier.testTag("filter_reports_finalized")
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item {
                        EmptyWorkspaceState(
                            icon = Icons.Outlined.Description,
                            title = "No Assessment Reports Yet",
                            subtitle = "Create a structured clinical assessment report, integrate OCR outputs from scanned documents, and export a branded PDF for delivery to another clinician.",
                            actionLabel = "Create Assessment Report",
                            onAction = onNewReport,
                            actionTestTag = "empty_new_report_button"
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { report ->
                        val attachedScanCount = ocrScans.count {
                            it.id in report.includedScanIds || it.linkedReportId == report.id
                        }
                        val hasLinkedInvoice = invoices.any { it.linkedReportId == report.id }

                        AssessmentReportCard(
                            report = report,
                            attachedScanCount = attachedScanCount,
                            hasLinkedInvoice = hasLinkedInvoice,
                            onClick = { onOpenReport(report) },
                            onPreviewPdf = { onPreviewReportPdf(report, hasLinkedInvoice) },
                            onExportHl7 = { onExportReportHl7(report) },
                            onCreateInvoice = { onCreateInvoiceForReport(report) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AssessmentReportCard(
    report: AssessmentReport,
    attachedScanCount: Int,
    hasLinkedInvoice: Boolean,
    onClick: () -> Unit,
    onPreviewPdf: () -> Unit,
    onExportHl7: () -> Unit,
    onCreateInvoice: () -> Unit
) {
    val isFinalized = report.statusEnum() == ReportStatus.FINALIZED

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("report_card_${report.id}")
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
                Text(
                    text = "${report.reportNumber}  •  ${report.assessmentDate}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                StatusPill(
                    label = report.statusEnum().label,
                    tone = if (isFinalized) StatusTone.EMERALD else StatusTone.AMBER
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = report.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append("Patient: ${report.patientName}")
                        if (report.recipientClinician.isNotBlank()) {
                            append("  •  To: ${report.recipientClinician}")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Outlined.DocumentScanner,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "$attachedScanCount OCR doc(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (hasLinkedInvoice) {
                    StatusPill(label = "Invoice Linked", tone = StatusTone.PRIMARY)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPreviewPdf,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("report_preview_pdf_${report.id}")
                ) {
                    Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (hasLinkedInvoice) "PDF + Inv" else "PDF",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = onExportHl7,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("report_export_hl7_${report.id}")
                ) {
                    Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "HL7",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                }
                if (!hasLinkedInvoice) {
                    OutlinedButton(
                        onClick = onCreateInvoice,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("report_create_invoice_${report.id}")
                    ) {
                        Icon(Icons.Outlined.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Invoice",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
