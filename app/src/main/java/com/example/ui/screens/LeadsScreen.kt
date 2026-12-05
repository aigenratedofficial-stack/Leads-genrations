package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.EmailStatus
import com.example.data.model.Lead
import com.example.ui.components.EmailStatusBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ResearchStatusBadge
import com.example.ui.components.SampleDataTag
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCobalt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LeadsScreen(
    leads: List<Lead>,
    processingLeadIds: Set<String>,
    onAnalyzeLead: (Lead) -> Unit,
    onOpenEmailEditor: (Lead) -> Unit,
    onSendEmail: (Lead) -> Unit,
    onDeleteLead: (Lead) -> Unit,
    onNavigateToImport: () -> Unit,
    onLoadSampleLeads: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedLocation by remember { mutableStateOf("All") }
    var selectedStatus by remember { mutableStateOf("All") }
    var detailLead by remember { mutableStateOf<Lead?>(null) }

    val categories = remember(leads) {
        listOf("All") + leads.mapNotNull { it.category.takeIf(String::isNotBlank) }.distinct().sorted()
    }
    val locations = remember(leads) {
        listOf("All") + leads.mapNotNull { it.location.takeIf(String::isNotBlank) }.distinct().sorted()
    }
    val statuses = remember {
        listOf("All") + EmailStatus.entries.map { it.name }
    }

    val filteredLeads = remember(leads, searchQuery, selectedCategory, selectedLocation, selectedStatus) {
        val q = searchQuery.trim().lowercase()
        leads.filter { lead ->
            val matchesQuery = q.isBlank() ||
                lead.businessName.lowercase().contains(q) ||
                lead.email.lowercase().contains(q) ||
                lead.location.lowercase().contains(q) ||
                lead.category.lowercase().contains(q)
            val matchesCat = selectedCategory == "All" || lead.category.equals(selectedCategory, ignoreCase = true)
            val matchesLoc = selectedLocation == "All" || lead.location.equals(selectedLocation, ignoreCase = true)
            val matchesStatus = selectedStatus == "All" || lead.emailStatus == selectedStatus
            matchesQuery && matchesCat && matchesLoc && matchesStatus
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search business name, email, category, location...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search leads") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("leads_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Filter row: Email Status
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            statuses.forEach { statusKey ->
                val label = if (statusKey == "All") "All Statuses" else EmailStatus.fromRaw(statusKey).label
                FilterChip(
                    selected = selectedStatus == statusKey,
                    onClick = { selectedStatus = statusKey },
                    label = { Text(label) }
                )
            }
        }

        // Filter row: Category & Location
        if (categories.size > 1 || locations.size > 1) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(if (cat == "All") "All Categories" else cat) }
                    )
                }
                locations.drop(1).forEach { loc ->
                    FilterChip(
                        selected = selectedLocation == loc,
                        onClick = { selectedLocation = if (selectedLocation == loc) "All" else loc },
                        label = { Text("Loc: $loc") }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Showing ${filteredLeads.size} of ${leads.size} leads",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (leads.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Default.Business,
                title = "No Leads Yet",
                description = "Import businesses from CSV/Excel, paste a list, add manually, or try our clearly labeled demonstration sample leads.",
                primaryActionLabel = "Import Leads",
                onPrimaryAction = onNavigateToImport,
                secondaryActionLabel = "Load Sample Data",
                onSecondaryAction = onLoadSampleLeads,
                testTagPrefix = "leads_empty"
            )
        } else if (filteredLeads.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Default.Search,
                title = "No Matching Leads",
                description = "Try clearing your category, location, or status filters."
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filteredLeads, key = { it.id }) { lead ->
                    LeadTableCard(
                        lead = lead,
                        isProcessing = lead.id in processingLeadIds,
                        onAnalyze = { onAnalyzeLead(lead) },
                        onViewDetails = { detailLead = lead },
                        onEditPreviewEmail = { onOpenEmailEditor(lead) },
                        onSend = { onSendEmail(lead) },
                        onDelete = { onDeleteLead(lead) }
                    )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LeadTableCard(
    lead: Lead,
    isProcessing: Boolean,
    onAnalyze: () -> Unit,
    onViewDetails: () -> Unit,
    onEditPreviewEmail: () -> Unit,
    onSend: () -> Unit,
    onDelete: () -> Unit
) {
    val rating = lead.research?.googleRating ?: -1.0
    val reviews = lead.research?.reviewCount ?: -1L
    val hasEmailDraft = !lead.emailDraft?.subject.isNullOrBlank() && !lead.emailDraft?.body.isNullOrBlank()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lead_card_${lead.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = lead.businessName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (lead.sampleData) SampleDataTag()
                    }
                    Text(
                        text = listOf(lead.category.ifBlank { "Uncategorized" }, lead.location.ifBlank { "Location unavailable" })
                            .joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                EmailStatusBadge(status = lead.parsedEmailStatus)
            }

            // Key contact & rating row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Default.Email,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = lead.email.ifBlank { "Email unavailable" },
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Star,
                        contentDescription = "Google rating",
                        tint = if (rating >= 0) StatusAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = if (rating >= 0) {
                            "${"%.1f".format(rating)}${if (reviews >= 0) " ($reviews)" else ""}"
                        } else {
                            "N/A"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = JetBrainsMonoFontFamily
                    )
                }
            }

            if (lead.effectiveWebsite.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Language,
                        contentDescription = null,
                        tint = StatusCobalt,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = lead.effectiveWebsite,
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusCobalt,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // AI Business Analysis Preview
            lead.aiAnalysis?.let { ai ->
                if (ai.summary.isNotBlank()) {
                    Text(
                        text = ai.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (ai.recommendedServices.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ai.recommendedServices.forEach { svc ->
                            AssistChip(
                                onClick = onViewDetails,
                                label = { Text(svc, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            } ?: Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ResearchStatusBadge(status = lead.parsedResearchStatus)
                Text(
                    text = if (isProcessing) "Researching & analyzing with Gemini..." else "Tap Analyze to research business & write email",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!lead.emailDraft?.lastError.isNullOrBlank()) {
                Text(
                    text = "Error: ${lead.emailDraft?.lastError}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Actions row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onAnalyze,
                    enabled = !isProcessing,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("analyze_lead_btn_${lead.id}")
                ) {
                    if (isProcessing) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.AutoAwesome, contentDescription = "Analyze lead", modifier = Modifier.size(15.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text("Analyze", style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = onViewDetails,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("details_lead_btn_${lead.id}")
                ) {
                    Icon(Icons.Default.Visibility, contentDescription = "View business details", modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Details", style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = onEditPreviewEmail,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("email_lead_btn_${lead.id}")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Preview or edit email", modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (hasEmailDraft) "Email" else "Draft", style = MaterialTheme.typography.labelMedium)
                }

                Button(
                    onClick = onSend,
                    enabled = hasEmailDraft && !isProcessing && !lead.duplicateFlag,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("send_lead_btn_${lead.id}")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send email", modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Send", style = MaterialTheme.typography.labelMedium)
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_lead_btn_${lead.id}")
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Delete lead",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
fun LeadDetailsDialog(
    lead: Lead,
    onDismiss: () -> Unit,
    onAnalyze: () -> Unit,
    onOpenEmail: () -> Unit
) {
    val research = lead.research
    val ai = lead.aiAnalysis

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(lead.businessName, style = MaterialTheme.typography.titleLarge)
                    if (lead.sampleData) SampleDataTag()
                }
                Text(
                    text = "${lead.category.ifBlank { "Uncategorized" }} • ${lead.location.ifBlank { "Location unavailable" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DetailSectionHeader("Verified Google Maps & Business Profile")
                DetailField("Research Source", research?.source?.ifBlank { "Not researched yet" } ?: "Not researched yet")
                DetailField("Email", lead.email.ifBlank { "Unavailable" })
                DetailField("Address", lead.effectiveAddress.ifBlank { "Unavailable" })
                DetailField("Phone", lead.effectivePhone.ifBlank { "Unavailable" })
                DetailField("Website", lead.effectiveWebsite.ifBlank { "Unavailable" })
                DetailField("Google Maps URL", research?.googleMapsUrl?.ifBlank { "Unavailable" } ?: "Unavailable")
                DetailField(
                    "Google Rating & Reviews",
                    if (research != null && research.googleRating >= 0.0) {
                        "${"%.1f".format(research.googleRating)} / 5.0 (${if (research.reviewCount >= 0) "${research.reviewCount} reviews" else "reviews unavailable"})"
                    } else {
                        "Unavailable"
                    }
                )
                DetailField("Opening Hours", research?.openingHours?.ifBlank { "Unavailable" } ?: "Unavailable")
                DetailField("Business Description", research?.businessDescription?.ifBlank { "Unavailable" } ?: "Unavailable")
                DetailField("Public Website Insights", research?.websiteSummary?.ifBlank { "Unavailable" } ?: "Unavailable")

                HorizontalDivider()

                DetailSectionHeader("Gemini AI Business Analysis")
                if (ai == null) {
                    Text(
                        text = "Run AI Analysis to identify business offerings, visual content needs, and matching creative services.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    DetailField("Business Type", ai.businessType.ifBlank { "Unavailable" })
                    DetailField("Products / Services", ai.productsServices.ifBlank { "Unavailable" })
                    DetailField("Marketing Requirements", ai.marketingNeeds.ifBlank { "Unavailable" })
                    DetailField("Visual Content Needs", ai.visualContentNeeds.ifBlank { "Unavailable" })
                    DetailField("Problems Your Services Solve", ai.problemsSolved.ifBlank { "Unavailable" })
                    DetailField(
                        "Recommended Services",
                        ai.recommendedServices.joinToString("\n• ", prefix = if (ai.recommendedServices.isNotEmpty()) "• " else "")
                            .ifBlank { "None selected" }
                    )
                    if (ai.personalizationFacts.isNotEmpty()) {
                        DetailField(
                            "Verified Facts Used in Email",
                            ai.personalizationFacts.joinToString("\n• ", prefix = "• ")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onOpenEmail) {
                Text("Preview Email")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onAnalyze) { Text("Re-Analyze") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}

@Composable
private fun DetailSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun DetailField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
