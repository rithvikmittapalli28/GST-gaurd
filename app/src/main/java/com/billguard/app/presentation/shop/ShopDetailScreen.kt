package com.billguard.app.presentation.shop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.billguard.app.R
import com.billguard.app.presentation.common.DisclaimerBanner
import com.billguard.app.presentation.common.LoadingStateView

@Composable
fun ShopDetailScreen(
    gstin: String,
    onBack: () -> Unit,
    viewModel: ShopDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var searchGstinInput by remember { mutableStateOf(gstin) }
    var showDisputeDialog by remember { mutableStateOf(false) }

    LaunchedEffect(gstin) {
        if (gstin.isNotBlank()) {
            viewModel.loadShopTrust(gstin)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.shop_detail_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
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

            // Search by GSTIN bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchGstinInput,
                    onValueChange = { searchGstinInput = it },
                    label = { Text("Search by GSTIN") },
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = { viewModel.loadShopTrust(searchGstinInput.trim().uppercase()) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Search")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (state.isLoading) {
                LoadingStateView(message = "Fetching verified shop statistics...")
                return@Column
            }

            val score = state.trustScore
            if (score == null || !score.isEligibleForDisplay) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = stringResource(R.string.shop_not_enough_data),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "To ensure statistical fairness and privacy, shop trust counts are only displayed once 5 or more unique consumers have contributed scans for this GSTIN.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // Factual counts card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "GSTIN: ${score.gstin}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = score.getFactualSummary(),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        Text(text = "• Total bills checked: ${score.totalBillsChecked}")
                        Text(text = "• Bills with no issues found: ${score.billsWithNoIssues}")
                        Text(text = "• Distinct consumers contributing: ${score.distinctUsersCount}")
                        Text(text = "• Last verification recorded: ${score.lastCheckedDate}")

                        if (score.hasActiveDispute) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.dispute_under_review_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.shop_disclaimer),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = { showDisputeDialog = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.btn_report_dispute))
                }
            }
        }
    }

    if (showDisputeDialog) {
        DisputeDialog(
            gstin = searchGstinInput,
            onDismiss = { showDisputeDialog = false },
            onSubmit = { reason, email ->
                viewModel.submitDispute(searchGstinInput, reason, email)
                showDisputeDialog = false
            }
        )
    }
}

@Composable
fun DisputeDialog(
    gstin: String,
    onDismiss: () -> Unit,
    onSubmit: (reason: String, email: String?) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dispute_dialog_title)) },
        text = {
            Column {
                Text(text = "GSTIN: $gstin", style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason for Dispute") },
                    placeholder = { Text(stringResource(R.string.dispute_reason_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Contact Email (Optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (reason.isNotBlank()) onSubmit(reason, email.ifBlank { null })
                }
            ) {
                Text(stringResource(R.string.btn_submit))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) }
        }
    )
}
