package com.billguard.app.presentation.detail

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.billguard.app.domain.model.ExpenseCategory
import com.billguard.app.presentation.common.DisclaimerBanner
import com.billguard.app.presentation.common.LoadingStateView
import com.billguard.app.presentation.common.StatusBadge

@Composable
fun BillDetailScreen(
    billId: String,
    onBack: () -> Unit,
    onCheckShopTrust: (String) -> Unit,
    viewModel: BillDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var showCategoryMenu by remember { mutableStateOf(false) }

    LaunchedEffect(billId) {
        viewModel.loadBill(billId)
    }

    if (state.isLoading) {
        LoadingStateView(message = "Loading bill details...")
        return
    }

    val bill = state.bill

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = bill?.storeName ?: "Bill Details",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.deleteBill(billId, onBack) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Bill")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 40.dp)
        ) {
            item { DisclaimerBanner() }

            // Metadata card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Grand Total: ₹%.2f".format(bill?.grandTotal ?: 0.0),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            StatusBadge(status = bill?.overallStatus ?: com.billguard.app.domain.model.VerificationStatus.NEEDS_REVIEW)
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(text = "GSTIN: ${bill?.gstin ?: "N/A"}")
                        Text(text = "Date: ${bill?.invoiceDate ?: "N/A"}")
                        Text(text = "Invoice #: ${bill?.invoiceNumber ?: "N/A"}")
                        Text(text = "Total GST: ₹%.2f".format(bill?.totalTax ?: 0.0))

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Category: ${bill?.primaryCategory?.displayName}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Box {
                                OutlinedButton(onClick = { showCategoryMenu = true }) {
                                    Text("Change")
                                }
                                DropdownMenu(
                                    expanded = showCategoryMenu,
                                    onDismissRequest = { showCategoryMenu = false }
                                ) {
                                    ExpenseCategory.entries.forEach { cat ->
                                        DropdownMenuItem(
                                            text = { Text(cat.displayName) },
                                            onClick = {
                                                viewModel.updatePrimaryCategory(cat)
                                                showCategoryMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (!bill?.gstin.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { onCheckShopTrust(bill?.gstin.orEmpty()) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Store, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Check Shop Trust Score")
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Items (${bill?.items?.size ?: 0})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            items(bill?.items ?: emptyList(), key = { it.id }) { item ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(text = "₹%.2f".format(item.lineTotal), fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "Charged: ${item.gstRateCharged ?: 0.0}% • Expected: ${item.expectedGstRate ?: 0.0}% • ${item.category.displayName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (item.hasRateMismatch) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
