package com.billguard.app.presentation.review

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.billguard.app.R
import com.billguard.app.domain.model.BillItem
import com.billguard.app.presentation.common.DisclaimerBanner
import com.billguard.app.presentation.common.LoadingStateView

@Composable
fun BillReviewScreen(
    onVerificationStarted: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: BillReviewViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var showAddItemDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<BillItem?>(null) }

    if (state.isVerifying) {
        LoadingStateView(message = "Verifying GSTIN and calculating GST rate compliance...")
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.review_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 8.dp,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding()
            ) {
                Button(
                    onClick = { viewModel.runVerification(onVerificationStarted) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.btn_verify_bill))
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            DisclaimerBanner(modifier = Modifier.padding(bottom = 12.dp))

            Text(
                text = stringResource(R.string.review_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = state.storeName,
                onValueChange = { viewModel.onStoreNameChanged(it) },
                label = { Text(stringResource(R.string.label_store_name)) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = state.gstin,
                onValueChange = { viewModel.onGstinChanged(it) },
                label = { Text(stringResource(R.string.label_gstin)) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = state.invoiceNumber,
                    onValueChange = { viewModel.onInvoiceNumberChanged(it) },
                    label = { Text(stringResource(R.string.label_invoice_number)) },
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedTextField(
                    value = state.invoiceDate,
                    onValueChange = { viewModel.onInvoiceDateChanged(it) },
                    label = { Text(stringResource(R.string.label_invoice_date)) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = state.totalTax,
                    onValueChange = { viewModel.onTotalTaxChanged(it) },
                    label = { Text(stringResource(R.string.label_total_tax)) },
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedTextField(
                    value = state.grandTotal,
                    onValueChange = { viewModel.onGrandTotalChanged(it) },
                    label = { Text(stringResource(R.string.label_grand_total)) },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${stringResource(R.string.label_line_items)} (${state.items.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = { showAddItemDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.btn_add_item))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            state.items.forEach { item ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable { editingItem = item },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Qty: ${"%.3f".format(item.quantity).trimEnd('0').trimEnd('.')} • Total: ₹${"%.2f".format(item.lineTotal)} • HSN: ${item.hsnCode ?: "Auto"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Charged GST: ${item.gstRateCharged ?: 0.0}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row {
                            IconButton(onClick = { editingItem = item }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit Item")
                            }
                            IconButton(onClick = { viewModel.onRemoveItem(item.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Item")
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(80.dp))
        }
    }

    if (showAddItemDialog) {
        ItemEditorDialog(
            title = "Add Line Item",
            initialName = "",
            initialQuantity = "1",
            initialTotal = "",
            initialRate = "5.0",
            initialHsn = "",
            onDismiss = { showAddItemDialog = false },
            onConfirm = { name, qty, total, rate, hsn ->
                val unitPrice = if (qty > 0.0) total / qty else total
                viewModel.onAddItem(name, qty, unitPrice, rate, hsn)
                showAddItemDialog = false
            }
        )
    }

    editingItem?.let { current ->
        ItemEditorDialog(
            title = "Edit Line Item",
            initialName = current.name,
            initialQuantity = current.quantity.toString(),
            initialTotal = "%.2f".format(current.lineTotal),
            initialRate = (current.gstRateCharged ?: 0.0).toString(),
            initialHsn = current.hsnCode.orEmpty(),
            onDismiss = { editingItem = null },
            onConfirm = { name, qty, total, rate, hsn ->
                viewModel.onUpdateItem(current.id, name, qty, total, rate, hsn)
                editingItem = null
            }
        )
    }
}

@Composable
fun ItemEditorDialog(
    title: String,
    initialName: String,
    initialQuantity: String,
    initialTotal: String,
    initialRate: String,
    initialHsn: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, quantity: Double, total: Double, rate: Double, hsn: String?) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var qtyStr by remember { mutableStateOf(initialQuantity) }
    var totalStr by remember { mutableStateOf(initialTotal) }
    var rateStr by remember { mutableStateOf(initialRate) }
    var hsnStr by remember { mutableStateOf(initialHsn) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Item Name") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = qtyStr,
                        onValueChange = { qtyStr = it },
                        label = { Text("Qty") },
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedTextField(
                        value = totalStr,
                        onValueChange = { totalStr = it },
                        label = { Text("Amount (₹)") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = rateStr,
                        onValueChange = { rateStr = it },
                        label = { Text("GST %") },
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedTextField(
                        value = hsnStr,
                        onValueChange = { hsnStr = it },
                        label = { Text("HSN (Optional)") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qty = qtyStr.toDoubleOrNull() ?: 1.0
                    val total = totalStr.toDoubleOrNull() ?: 0.0
                    val rate = rateStr.toDoubleOrNull() ?: 0.0
                    if (name.isNotBlank()) onConfirm(name, qty, total, rate, hsnStr.ifBlank { null })
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
