package com.billguard.app.presentation.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.billguard.app.R
import com.billguard.app.domain.model.ExpenseCategory
import com.billguard.app.presentation.common.DisclaimerBanner
import com.billguard.app.presentation.common.EmptyStateView
import com.billguard.app.presentation.common.LoadingStateView

@Composable
fun InsightsScreen(
    viewModel: InsightsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.insights_title), fontWeight = FontWeight.Bold) }
            )
        }
    ) { innerPadding ->
        if (state.isLoading) {
            LoadingStateView(message = "Calculating insights...")
            return@Scaffold
        }

        if (state.categorySpends.isEmpty()) {
            EmptyStateView(
                message = "No expense data yet. Scan shopping bills to view GST & category insights.",
                modifier = Modifier.padding(innerPadding)
            )
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item { DisclaimerBanner() }

            // Spend & Tax Summary
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.insights_total_spend, state.totalSpend),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.insights_total_gst, state.totalGst),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Donut Chart
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Spend Breakdown by Category",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        DonutChart(categorySpends = state.categorySpends)
                    }
                }
            }

            // Category filter chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = state.selectedCategory == null,
                            onClick = { viewModel.selectCategory(null) },
                            label = { Text(stringResource(R.string.filter_all)) }
                        )
                    }
                    items(state.categorySpends) { catSpend ->
                        FilterChip(
                            selected = state.selectedCategory == catSpend.category,
                            onClick = { viewModel.selectCategory(catSpend.category) },
                            label = { Text(catSpend.category.displayName) }
                        )
                    }
                }
            }

            // Category List
            val displayedSpends = if (state.selectedCategory != null) {
                state.categorySpends.filter { it.category == state.selectedCategory }
            } else {
                state.categorySpends
            }

            items(displayedSpends) { spend ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = spend.category.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "GST Paid: ₹%.2f".format(spend.totalGst),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "₹%.2f".format(spend.totalSpend),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DonutChart(categorySpends: List<CategorySpend>) {
    val total = categorySpends.sumOf { it.totalSpend }.toFloat()
    if (total <= 0f) return

    val colors = listOf(
        Color(0xFF2E7D32), Color(0xFF1565C0), Color(0xFFC2185B),
        Color(0xFFEF6C00), Color(0xFF6A1B9A), Color(0xFF00838F),
        Color(0xFFF9A825), Color(0xFF4E342E), Color(0xFF37474F)
    )

    Canvas(modifier = Modifier.size(180.dp)) {
        var startAngle = -90f
        val strokeWidth = 36f

        categorySpends.forEachIndexed { index, catSpend ->
            val sweep = (catSpend.totalSpend.toFloat() / total) * 360f
            val color = colors[index % colors.size]

            drawArc(
                color = color,
                startAngle = startAngle,
                sweepAngle = sweep,
                useCenter = false,
                style = Stroke(width = strokeWidth)
            )
            startAngle += sweep
        }
    }
}
