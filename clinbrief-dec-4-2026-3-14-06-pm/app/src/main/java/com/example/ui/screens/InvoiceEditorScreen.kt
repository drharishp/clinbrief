package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AssessmentReport
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineItem
import com.example.data.model.InvoiceStatus
import com.example.data.model.calculateInvoiceTotals
import com.example.data.model.formatCurrency
import com.example.data.model.parseMajorUnitsToCents
import com.example.ui.theme.JetBrainsMonoFamily

private data class EditableLineRow(
    val description: String = "",
    val code: String = "",
    val quantityText: String = "1",
    val unitPriceText: String = "0.00"
) {
    fun toLineItem(): InvoiceLineItem = InvoiceLineItem(
        description = description.trim().ifBlank { "Clinical Service" },
        code = code.trim(),
        quantity = quantityText.trim().toLongOrNull()?.coerceIn(1L, 999L) ?: 1L,
        unitPriceCents = parseMajorUnitsToCents(unitPriceText)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceEditorScreen(
    initialInvoice: Invoice,
    initialLineItems: List<InvoiceLineItem>,
    availableReports: List<AssessmentReport>,
    isGeneratingPdf: Boolean,
    onBack: () -> Unit,
    onSave: (Invoice, List<InvoiceLineItem>, (String) -> Unit) -> Unit,
    onMarkPaid: (String) -> Unit,
    onDelete: (String) -> Unit,
    onPreviewPdf: (Invoice) -> Unit
) {
    BackHandler(onBack = onBack)

    var invoiceId by remember(initialInvoice.id) { mutableStateOf(initialInvoice.id) }
    val isPaid = initialInvoice.statusEnum() == InvoiceStatus.PAID

    var invoiceNumber by remember(initialInvoice.id) { mutableStateOf(initialInvoice.invoiceNumber) }
    var issueDate by remember(initialInvoice.id) { mutableStateOf(initialInvoice.issueDate) }
    var dueDate by remember(initialInvoice.id) { mutableStateOf(initialInvoice.dueDate) }
    var status by remember(initialInvoice.id) { mutableStateOf(initialInvoice.statusEnum()) }
    var patientName by remember(initialInvoice.id) { mutableStateOf(initialInvoice.patientName) }
    var recipientName by remember(initialInvoice.id) { mutableStateOf(initialInvoice.recipientName) }
    var recipientAddress by remember(initialInvoice.id) { mutableStateOf(initialInvoice.recipientAddress) }
    var linkedReportId by remember(initialInvoice.id) { mutableStateOf(initialInvoice.linkedReportId) }
    var currencySymbol by remember(initialInvoice.id) { mutableStateOf(initialInvoice.currencySymbol.ifBlank { "$" }) }
    var taxPercentText by remember(initialInvoice.id) {
        mutableStateOf(if (initialInvoice.taxPercent > 0.0) initialInvoice.taxPercent.toString() else "0")
    }
    var discountText by remember(initialInvoice.id) {
        mutableStateOf(
            if (initialInvoice.discountCents > 0L) {
                String.format("%.2f", initialInvoice.discountCents / 100.0)
            } else {
                "0.00"
            }
        )
    }
    var paymentNotes by remember(initialInvoice.id) { mutableStateOf(initialInvoice.paymentNotes) }

    val rows = remember(initialInvoice.id) {
        val seed = initialLineItems.ifEmpty {
            listOf(InvoiceLineItem("Clinical Assessment & Consultation", "90791", 1L, 20000L))
        }
        mutableStateListOf<EditableLineRow>().apply {
            seed.forEach { item ->
                add(
                    EditableLineRow(
                        description = item.description,
                        code = item.code,
                        quantityText = item.quantity.toString(),
                        unitPriceText = String.format("%.2f", item.unitPriceCents / 100.0)
                    )
                )
            }
        }
    }

    var validationError by remember { mutableStateOf<String?>(null) }
    var showPaidDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val computedItems = rows.map { it.toLineItem() }
    val taxPercent = taxPercentText.trim().toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0
    val discountCents = parseMajorUnitsToCents(discountText)
    val totals = calculateInvoiceTotals(computedItems, taxPercent, discountCents)

    fun buildCurrentInvoice(): Invoice = initialInvoice.copy(
        id = invoiceId,
        invoiceNumber = invoiceNumber.trim(),
        issueDate = issueDate.trim(),
        dueDate = dueDate.trim(),
        status = status.name,
        patientName = patientName.trim(),
        recipientName = recipientName.trim(),
        recipientAddress = recipientAddress.trim(),
        linkedReportId = linkedReportId.trim(),
        currencySymbol = currencySymbol.trim().ifEmpty { "$" },
        taxPercent = taxPercent,
        discountCents = totals.discountCents,
        subtotalCents = totals.subtotalCents,
        taxCents = totals.taxCents,
        totalCents = totals.totalCents,
        paymentNotes = paymentNotes.trim(),
        lineItems = computedItems.map { it.toFirestoreMap() }
    )

    fun validateAndSave(afterSave: (Invoice) -> Unit = {}) {
        val current = buildCurrentInvoice()
        when {
            current.invoiceNumber.isBlank() -> validationError = "Invoice number is required."
            current.patientName.isBlank() -> validationError = "Patient / Client name is required."
            computedItems.isEmpty() -> validationError = "Add at least one billing line item."
            else -> {
                validationError = null
                onSave(current, computedItems) { savedId ->
                    invoiceId = savedId
                    afterSave(current.copy(id = savedId))
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (invoiceId.isBlank()) "New Clinical Invoice" else invoiceNumber.ifBlank { "Invoice" },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (isPaid) "Paid • Locked accounting record" else "${status.label} • Branded billing statement",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("invoice_editor_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (invoiceId.isNotBlank()) {
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            modifier = Modifier.testTag("invoice_delete_button")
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
                    if (!isPaid) {
                        Button(
                            onClick = { validateAndSave() },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("invoice_save_button")
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_save))
                        }
                    }
                    FilledTonalButton(
                        onClick = {
                            if (isPaid) {
                                onPreviewPdf(buildCurrentInvoice())
                            } else {
                                validateAndSave { saved -> onPreviewPdf(saved) }
                            }
                        },
                        enabled = !isGeneratingPdf,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("invoice_preview_pdf_button")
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

            FormSectionCard(title = "Invoice Header") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = invoiceNumber,
                        onValueChange = { invoiceNumber = it },
                        label = { Text("Invoice # *") },
                        enabled = !isPaid,
                        singleLine = true,
                        modifier = Modifier.weight(1.2f).testTag("invoice_number_input")
                    )
                    OutlinedTextField(
                        value = currencySymbol,
                        onValueChange = { currencySymbol = it.take(4) },
                        label = { Text("Currency") },
                        enabled = !isPaid,
                        singleLine = true,
                        modifier = Modifier.weight(0.6f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = issueDate,
                        onValueChange = { issueDate = it },
                        label = { Text("Issue Date") },
                        enabled = !isPaid,
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = dueDate,
                        onValueChange = { dueDate = it },
                        label = { Text("Due Date") },
                        enabled = !isPaid,
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (!isPaid) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = status == InvoiceStatus.DRAFT,
                            onClick = { status = InvoiceStatus.DRAFT },
                            label = { Text("Draft") }
                        )
                        FilterChip(
                            selected = status == InvoiceStatus.ISSUED,
                            onClick = { status = InvoiceStatus.ISSUED },
                            label = { Text("Issued") }
                        )
                    }
                }
            }

            FormSectionCard(title = "Bill To") {
                OutlinedTextField(
                    value = patientName,
                    onValueChange = { patientName = it },
                    label = { Text("Patient / Client Name *") },
                    enabled = !isPaid,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("invoice_patient_input")
                )
                OutlinedTextField(
                    value = recipientName,
                    onValueChange = { recipientName = it },
                    label = { Text("Referring Clinician / Payer (optional)") },
                    enabled = !isPaid,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = recipientAddress,
                    onValueChange = { recipientAddress = it },
                    label = { Text("Billing Address / Email") },
                    enabled = !isPaid,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (availableReports.isNotEmpty()) {
                    val linkedRep = availableReports.firstOrNull { it.id == linkedReportId }
                    Text(
                        text = if (linkedRep != null) {
                            "Linked Assessment: ${linkedRep.reportNumber} (${linkedRep.patientName})"
                        } else {
                            "Standalone invoice (not linked to a report)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            FormSectionCard(title = "Itemized Clinical Services") {
                rows.forEachIndexed { index, row ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Item ${index + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (!isPaid && rows.size > 1) {
                                    IconButton(
                                        onClick = { rows.removeAt(index) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.RemoveCircleOutline,
                                            contentDescription = "Remove line item",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = row.description,
                                onValueChange = { rows[index] = row.copy(description = it) },
                                label = { Text("Service Description") },
                                enabled = !isPaid,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = row.code,
                                    onValueChange = { rows[index] = row.copy(code = it) },
                                    label = { Text("CPT / Code") },
                                    enabled = !isPaid,
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = row.quantityText,
                                    onValueChange = { rows[index] = row.copy(quantityText = it) },
                                    label = { Text("Qty") },
                                    enabled = !isPaid,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(0.7f)
                                )
                                OutlinedTextField(
                                    value = row.unitPriceText,
                                    onValueChange = { rows[index] = row.copy(unitPriceText = it) },
                                    label = { Text("Fee ($currencySymbol)") },
                                    enabled = !isPaid,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                if (!isPaid && rows.size < 25) {
                    OutlinedButton(
                        onClick = { rows.add(EditableLineRow()) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("invoice_add_line_item_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Line Item")
                    }
                }
            }

            FormSectionCard(title = "Tax, Discount & Summary") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = taxPercentText,
                        onValueChange = { taxPercentText = it },
                        label = { Text("Tax (%)") },
                        enabled = !isPaid,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = discountText,
                        onValueChange = { discountText = it },
                        label = { Text("Discount ($currencySymbol)") },
                        enabled = !isPaid,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider()

                SummaryLine("Subtotal", formatCurrency(totals.subtotalCents, currencySymbol))
                if (totals.discountCents > 0L) {
                    SummaryLine("Discount", "-${formatCurrency(totals.discountCents, currencySymbol)}")
                }
                if (taxPercent > 0.0) {
                    SummaryLine("Tax (${String.format("%.1f", taxPercent)}%)", formatCurrency(totals.taxCents, currencySymbol))
                }
                SummaryLine(
                    label = "TOTAL DUE",
                    value = formatCurrency(totals.totalCents, currencySymbol),
                    emphasize = true
                )

                OutlinedTextField(
                    value = paymentNotes,
                    onValueChange = { paymentNotes = it },
                    label = { Text("Payment Instructions / Bank / UPI Notes") },
                    enabled = !isPaid,
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!isPaid && invoiceId.isNotBlank()) {
                    OutlinedButton(
                        onClick = { showPaidDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("invoice_mark_paid_button")
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.action_mark_paid))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (showPaidDialog) {
        AlertDialog(
            onDismissRequest = { showPaidDialog = false },
            title = { Text("Mark Invoice as Paid?") },
            text = { Text("Marking an invoice Paid locks it as a settled clinical billing record. You can still print or share the Paid statement PDF.") },
            confirmButton = {
                Button(
                    onClick = {
                        showPaidDialog = false
                        validateAndSave { saved -> onMarkPaid(saved.id) }
                    }
                ) {
                    Text("Mark Paid")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPaidDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Invoice?") },
            text = { Text("This permanently deletes the invoice from your workspace.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        onDelete(invoiceId)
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
}

@Composable
private fun SummaryLine(
    label: String,
    value: String,
    emphasize: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (emphasize) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (emphasize) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium,
            color = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}
