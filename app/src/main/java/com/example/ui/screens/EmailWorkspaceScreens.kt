package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Drafts
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.EmailAuditLog
import com.example.data.model.EmailStatus
import com.example.data.model.Lead
import com.example.data.model.OutreachSettings
import com.example.data.model.SendingMode
import com.example.ui.components.BatchProgressBanner
import com.example.ui.components.DeliveryStatusBadge
import com.example.ui.components.EmailStatusBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SampleDataTag
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusCobalt
import com.example.ui.theme.StatusEmerald
import com.example.ui.viewmodel.BatchOperationProgress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GeneratedEmailsScreen(
    leads: List<Lead>,
    settings: OutreachSettings,
    processingLeadIds: Set<String>,
    batchProgress: BatchOperationProgress,
    onOpenEditor: (Lead) -> Unit,
    onApprove: (Lead) -> Unit,
    onSend: (Lead) -> Unit,
    onStartAutoSend: () -> Unit,
    onStopBatch: () -> Unit,
    onNavigateToResearch: () -> Unit
) {
    var filter by remember { mutableStateOf("ALL") }
    val draftLeads = remember(leads) {
        leads.filter {
            !it.emailDraft?.subject.isNullOrBlank() && !it.emailDraft?.body.isNullOrBlank()
        }
    }
    val filtered = remember(draftLeads, filter) {
        when (filter) {
            "DRAFT" -> draftLeads.filter { it.parsedEmailStatus == EmailStatus.DRAFT_GENERATED }
            "APPROVED" -> draftLeads.filter { it.parsedEmailStatus == EmailStatus.APPROVED }
            "FAILED" -> draftLeads.filter { it.parsedEmailStatus == EmailStatus.FAILED }
            else -> draftLeads
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Generated Personalized Emails", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Review, edit, approve, or send 1-to-1 via Gmail (${settings.parsedSendingMode.label})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (settings.sendingEnabled && settings.parsedSendingMode == SendingMode.AUTOMATIC && draftLeads.isNotEmpty()) {
                Button(
                    onClick = onStartAutoSend,
                    enabled = !batchProgress.active,
                    modifier = Modifier.testTag("generated_run_auto_send_btn")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Auto Send")
                }
            }
        }

        BatchProgressBanner(progress = batchProgress, onStop = onStopBatch)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "ALL" to "All (${draftLeads.size})",
                "DRAFT" to "Needs Review (${draftLeads.count { it.parsedEmailStatus == EmailStatus.DRAFT_GENERATED }})",
                "APPROVED" to "Approved (${draftLeads.count { it.parsedEmailStatus == EmailStatus.APPROVED }})",
                "FAILED" to "Failed (${draftLeads.count { it.parsedEmailStatus == EmailStatus.FAILED }})"
            ).forEach { (key, label) ->
                FilterChip(
                    selected = filter == key,
                    onClick = { filter = key },
                    label = { Text(label) }
                )
            }
        }

        if (draftLeads.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Default.Drafts,
                title = "No Generated Emails Yet",
                description = "Run AI Research on your leads so Gemini can analyze each business and craft a unique personalized email.",
                primaryActionLabel = "Go to AI Research",
                onPrimaryAction = onNavigateToResearch,
                testTagPrefix = "generated_empty"
            )
        } else if (filtered.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Default.Drafts,
                title = "No Emails in This Filter",
                description = "Select All to view your other personalized email drafts."
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered, key = { it.id }) { lead ->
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
                                EmailStatusBadge(status = lead.parsedEmailStatus)
                            }

                            Text(
                                text = "To: ${lead.email.ifBlank { "No email" }}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Subject: ${lead.emailDraft?.subject.orEmpty()}",
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = lead.emailDraft?.body.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (!lead.emailDraft?.lastError.isNullOrBlank()) {
                                Text(
                                    text = "Last error: ${lead.emailDraft?.lastError}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onOpenEditor(lead) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Preview & Edit")
                                }
                                if (lead.parsedEmailStatus == EmailStatus.DRAFT_GENERATED) {
                                    OutlinedButton(onClick = { onApprove(lead) }) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Approve")
                                    }
                                }
                                Button(
                                    onClick = { onSend(lead) },
                                    enabled = !isBusy && !lead.duplicateFlag && lead.parsedEmailStatus != EmailStatus.SENT
                                ) {
                                    if (isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Send")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmailEditorDialog(
    lead: Lead,
    isProcessing: Boolean,
    onDismiss: () -> Unit,
    onSave: (subject: String, body: String, approve: Boolean) -> Unit,
    onRegenerate: (customAngle: String) -> Unit,
    onSendNow: () -> Unit,
    onCopiedNotice: (String) -> Unit
) {
    val context = LocalContext.current
    var subject by remember(lead.id, lead.emailDraft?.subject) {
        mutableStateOf(lead.emailDraft?.subject.orEmpty())
    }
    var body by remember(lead.id, lead.emailDraft?.body) {
        mutableStateOf(lead.emailDraft?.body.orEmpty())
    }
    var customAngle by remember(lead.id) { mutableStateOf("") }

    LaunchedEffect(lead.emailDraft?.subject, lead.emailDraft?.body) {
        subject = lead.emailDraft?.subject.orEmpty()
        body = lead.emailDraft?.body.orEmpty()
    }

    val facts = lead.aiAnalysis?.personalizationFacts.orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Email Preview & Editor", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "${lead.businessName} • ${lead.email.ifBlank { "No recipient email" }}",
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
                // Personalization transparency panel
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StatusCobalt.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, StatusCobalt.copy(alpha = 0.25f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Verified Business Details Used by Gemini",
                            style = MaterialTheme.typography.labelLarge,
                            color = StatusCobalt
                        )
                        if (facts.isEmpty()) {
                            Text(
                                text = "Run AI Analysis or Regenerate to view the exact verified facts referenced.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                facts.forEach { fact ->
                                    AssistChip(
                                        onClick = {},
                                        label = { Text(fact, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Subject Line") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_subject_input")
                )

                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Personalized Email Body") },
                    minLines = 8,
                    maxLines = 15,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_body_input")
                )

                HorizontalDivider()

                OutlinedTextField(
                    value = customAngle,
                    onValueChange = { customAngle = it },
                    label = { Text("Optional Regeneration Angle") },
                    placeholder = { Text("e.g. Focus more on Instagram Reels & festival offers") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onRegenerate(customAngle) },
                        enabled = !isProcessing,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("editor_regenerate_btn")
                    ) {
                        if (isProcessing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(if (body.isBlank()) "Generate" else "Regenerate")
                    }
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText(
                                    "Personalized Email",
                                    "Subject: $subject\n\n$body"
                                )
                            )
                            onCopiedNotice("Copied subject and email body to clipboard.")
                        },
                        enabled = subject.isNotBlank() || body.isNotBlank(),
                        modifier = Modifier.testTag("editor_copy_btn")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy")
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onSave(subject, body, true) },
                    enabled = subject.isNotBlank() && body.isNotBlank(),
                    modifier = Modifier.testTag("editor_approve_btn")
                ) {
                    Text("Save & Approve")
                }
                Button(
                    onClick = {
                        onSave(subject, body, true)
                        onSendNow()
                    },
                    enabled = subject.isNotBlank() && body.isNotBlank() && !isProcessing,
                    modifier = Modifier.testTag("editor_send_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Send")
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = { onSave(subject, body, false) },
                    enabled = subject.isNotBlank() && body.isNotBlank()
                ) {
                    Text("Save Draft")
                }
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    )
}

@Composable
fun SentEmailsScreen(
    logs: List<EmailAuditLog>,
    leads: List<Lead>,
    onMarkLeadStatus: (Lead, EmailStatus) -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Spacer(modifier = Modifier.height(4.dp))
        Text("Sent Emails & Immutable Audit Log", style = MaterialTheme.typography.titleLarge)
        Text(
            text = "Tracks every 1-to-1 Gmail delivery, failure, and anti-spam safeguard block.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (logs.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Default.MarkEmailRead,
                title = "No Email Activity Yet",
                description = "Once you authorize Gmail and send personalized emails, every delivery attempt, Gmail message ID, and error will be logged here."
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(logs, key = { it.id }) { log ->
                    val matchingLead = leads.firstOrNull { it.id == log.leadId }
                    val timeLabel = log.createdAt?.toDate()?.let { dateFormat.format(it) } ?: "Just now"

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = log.businessName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${log.recipientEmail} • $timeLabel • ${log.emailType}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                DeliveryStatusBadge(status = log.parsedDeliveryStatus)
                            }

                            Text(
                                text = log.subject,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (log.bodyPreview.isNotBlank()) {
                                Text(
                                    text = log.bodyPreview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (log.gmailMessageId.isNotBlank()) {
                                Text(
                                    text = "Gmail Message ID: ${log.gmailMessageId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = StatusEmerald
                                )
                            }
                            if (log.errorMessage.isNotBlank()) {
                                Text(
                                    text = log.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            if (matchingLead != null &&
                                matchingLead.parsedEmailStatus != EmailStatus.UNSUBSCRIBED &&
                                matchingLead.parsedEmailStatus != EmailStatus.DO_NOT_CONTACT
                            ) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onMarkLeadStatus(matchingLead, EmailStatus.REPLIED) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("Mark Replied", style = MaterialTheme.typography.labelMedium)
                                    }
                                    OutlinedButton(
                                        onClick = { onMarkLeadStatus(matchingLead, EmailStatus.UNSUBSCRIBED) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("Unsubscribe", style = MaterialTheme.typography.labelMedium)
                                    }
                                    OutlinedButton(
                                        onClick = { onMarkLeadStatus(matchingLead, EmailStatus.DO_NOT_CONTACT) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("Negative Reply / Suppress", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
