package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Lead
import com.example.data.model.ResearchStatus
import com.example.ui.components.BatchProgressBanner
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ResearchStatusBadge
import com.example.ui.components.SampleDataTag
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCobalt
import com.example.ui.theme.StatusEmerald
import com.example.ui.viewmodel.BatchOperationProgress

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiResearchScreen(
    leads: List<Lead>,
    processingLeadIds: Set<String>,
    batchProgress: BatchOperationProgress,
    placesConfigured: Boolean,
    analyzeWebsitesEnabled: Boolean,
    onAnalyzeLead: (Lead) -> Unit,
    onAnalyzeAllPending: () -> Unit,
    onStopBatch: () -> Unit,
    onOpenEmailEditor: (Lead) -> Unit,
    onNavigateToImport: () -> Unit,
    onNavigateToApiSettings: () -> Unit
) {
    var detailLead by remember { mutableStateOf<Lead?>(null) }
    val pendingCount = leads.count { !it.duplicateFlag && it.parsedResearchStatus != ResearchStatus.ANALYZED }
    val analyzedCount = leads.count { it.parsedResearchStatus == ResearchStatus.ANALYZED }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AI Business Research Engine", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Google Maps Places API + Optional Public Website Analysis + Gemini AI",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.Default.TravelExplore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(text = "$pendingCount Pending", color = StatusAmber)
                    StatusPill(text = "$analyzedCount Analyzed", color = StatusEmerald)
                    StatusPill(
                        text = if (placesConfigured) "Places API Connected" else "Places Key Missing",
                        color = if (placesConfigured) StatusCobalt else StatusAmber
                    )
                    StatusPill(
                        text = if (analyzeWebsitesEnabled) "Website Scan On" else "Website Scan Off",
                        color = StatusCobalt
                    )
                }

                if (!placesConfigured) {
                    Text(
                        text = "Tip: Configure GOOGLE_MAPS_API_KEY in AI Studio Secrets to pull live Google ratings, reviews, hours, and verified websites. Gemini will never invent unavailable fields.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusAmber
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onAnalyzeAllPending,
                        enabled = pendingCount > 0 && !batchProgress.active,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_research_run_batch_btn")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Analyze All Pending ($pendingCount)")
                    }
                    OutlinedButton(
                        onClick = onNavigateToApiSettings,
                        modifier = Modifier.testTag("ai_research_api_settings_btn")
                    ) {
                        Text("API Config")
                    }
                }
            }
        }

        BatchProgressBanner(progress = batchProgress, onStop = onStopBatch)

        if (leads.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Default.Psychology,
                title = "No Leads in Research Queue",
                description = "Import businesses first so LeadPulse can research them via Google Places and analyze them individually with Gemini.",
                primaryActionLabel = "Import Leads",
                onPrimaryAction = onNavigateToImport,
                testTagPrefix = "research_empty"
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(leads.filter { !it.duplicateFlag }, key = { it.id }) { lead ->
                    val isBusy = lead.id in processingLeadIds
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = lead.businessName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (lead.sampleData) SampleDataTag()
                                }
                                ResearchStatusBadge(status = lead.parsedResearchStatus)
                            }

                            val rating = lead.research?.googleRating ?: -1.0
                            val reviews = lead.research?.reviewCount ?: -1L
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = lead.research?.source?.ifBlank { "Awaiting research" } ?: "Awaiting research",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                if (rating >= 0.0) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.Star,
                                            contentDescription = null,
                                            tint = StatusAmber,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(3.dp))
                                        Text(
                                            text = "${"%.1f".format(rating)} ($reviews)",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }

                            lead.aiAnalysis?.let { ai ->
                                Text(
                                    text = ai.summary.ifBlank { ai.businessType },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (ai.recommendedServices.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        ai.recommendedServices.forEach { svc ->
                                            AssistChip(
                                                onClick = { detailLead = lead },
                                                label = { Text(svc, style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onAnalyzeLead(lead) },
                                    enabled = !isBusy && !batchProgress.active,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Researching...")
                                    } else {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (lead.parsedResearchStatus == ResearchStatus.ANALYZED) "Re-Analyze" else "Research & Analyze")
                                    }
                                }
                                OutlinedButton(onClick = { detailLead = lead }) {
                                    Text("Inspect")
                                }
                                if (!lead.emailDraft?.subject.isNullOrBlank()) {
                                    OutlinedButton(onClick = { onOpenEmailEditor(lead) }) {
                                        Text("Email")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    detailLead?.let { current ->
        val fresh = leads.firstOrNull { it.id == current.id } ?: current
        LeadDetailsDialog(
            lead = fresh,
            onDismiss = { detailLead = null },
            onAnalyze = { onAnalyzeLead(fresh) },
            onOpenEmail = {
                detailLead = null
                onOpenEmailEditor(fresh)
            }
        )
    }
}
