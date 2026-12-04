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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.formatCurrency
import com.example.ui.UiState
import com.example.ui.components.EmptyWorkspaceState
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusTone
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun InvoicesTabScreen(
    invoicesState: UiState<List<Invoice>>,
    defaultCurrency: String,
    onNewInvoice: () -> Unit,
    onOpenInvoice: (Invoice) -> Unit,
    onPreviewInvoicePdf: (Invoice) -> Unit
) {
    var filter by remember { mutableStateOf("ALL") }

    when (invoicesState) {
        is UiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(invoicesState.message, color = MaterialTheme.colorScheme.error)
            }
        }
        is UiState.Success -> {
            val allInvoices = invoicesState.data
            val filtered = remember(allInvoices, filter) {
                when (filter) {
                    "DRAFT" -> allInvoices.filter { it.statusEnum() == InvoiceStatus.DRAFT }
                    "ISSUED" -> allInvoices.filter { it.statusEnum() == InvoiceStatus.ISSUED }
                    "PAID" -> allInvoices.filter { it.statusEnum() == InvoiceStatus.PAID }
                    else -> allInvoices
                }
            }

            val paidTotal = allInvoices.filter { it.statusEnum() == InvoiceStatus.PAID }.sumOf { it.totalCents }
            val outstandingTotal = allInvoices.filter { it.statusEnum() != InvoiceStatus.PAID }.sumOf { it.totalCents }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Billing Summary Banner
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "COLLECTED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatCurrency(paidTotal, defaultCurrency),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "OUTSTANDING",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatCurrency(outstandingTotal, defaultCurrency),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Filter Chips
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("ALL" to "All", "DRAFT" to "Draft", "ISSUED" to "Issued", "PAID" to "Paid").forEach { (key, label) ->
                            item {
                                FilterChip(
                                    selected = filter == key,
                                    onClick = { filter = key },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("filter_invoice_${key.lowercase()}")
                                )
                            }
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item {
                        EmptyWorkspaceState(
                            icon = Icons.Outlined.ReceiptLong,
                            title = "No Clinical Invoices Yet",
                            subtitle = "Create itemized assessment invoices with your clinic logo, word-mark, tax breakdown, and payment instructions.",
                            actionLabel = "Create Invoice",
                            onAction = onNewInvoice,
                            actionTestTag = "empty_new_invoice_button"
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { invoice ->
                        InvoiceCard(
                            invoice = invoice,
                            onClick = { onOpenInvoice(invoice) },
                            onPreviewPdf = { onPreviewInvoicePdf(invoice) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InvoiceCard(
    invoice: Invoice,
    onClick: () -> Unit,
    onPreviewPdf: () -> Unit
) {
    val statusTone = when (invoice.statusEnum()) {
        InvoiceStatus.PAID -> StatusTone.EMERALD
        InvoiceStatus.ISSUED -> StatusTone.PRIMARY
        InvoiceStatus.DRAFT -> StatusTone.AMBER
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("invoice_card_${invoice.id}")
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
                    text = "${invoice.invoiceNumber}  •  ${invoice.issueDate}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                StatusPill(label = invoice.statusEnum().label, tone = statusTone)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = invoice.patientName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append("${invoice.lineItems.size} item(s)")
                            if (invoice.recipientName.isNotBlank()) append("  •  Attn: ${invoice.recipientName}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatCurrency(invoice.totalCents, invoice.currencySymbol),
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            OutlinedButton(
                onClick = onPreviewPdf,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .testTag("invoice_preview_pdf_${invoice.id}")
            ) {
                Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Preview & Print Invoice PDF", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
