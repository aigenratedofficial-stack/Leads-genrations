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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScheduleSend
import androidx.compose.material.icons.filled.Security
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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.EmailStatus
import com.example.data.model.Lead
import com.example.data.model.OutreachSettings
import com.example.data.model.SendingMode
import com.example.data.model.ServiceCatalog
import com.example.data.model.SuppressionEntry
import com.example.data.model.SuppressionReason
import com.example.data.service.LeadParser
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCobalt
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusSlate

@Composable
fun FollowUpsScreen(
    leads: List<Lead>,
    suppressed: List<SuppressionEntry>,
    settings: OutreachSettings,
    processingLeadIds: Set<String>,
    dueCandidates: List<Lead>,
    onGenerateFollowUp: (Lead) -> Unit,
    onSaveFollowUpDraft: (Lead, String, String) -> Unit,
    onSendFollowUp: (Lead) -> Unit,
    onMarkLeadStatus: (Lead, EmailStatus) -> Unit
) {
    val suppressedEmails = remember(suppressed) {
        suppressed.map { LeadParser.normalizeEmail(it.email) }.toSet()
    }
    val awaitingWindowLeads = remember(leads, dueCandidates, suppressedEmails) {
        val dueIds = dueCandidates.map { it.id }.toSet()
        leads.filter { lead ->
            lead.id !in dueIds &&
                lead.parsedEmailStatus == EmailStatus.SENT &&
                LeadParser.normalizeEmail(lead.email) !in suppressedEmails
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Spacer(modifier = Modifier.height(4.dp))
        Text("Follow-Up Management", style = MaterialTheme.typography.titleLarge)
        Text(
            text = "Flags sent leads with no reply after ${settings.followUpAfterDays} day(s). Automatically excludes unsubscribed, negative-reply, and suppressed contacts.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (dueCandidates.isEmpty() && awaitingWindowLeads.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Default.ScheduleSend,
                title = "No Follow-Ups Due Right Now",
                description = "Sent leads who haven't replied after ${settings.followUpAfterDays} days will automatically appear here with Gemini follow-up generation."
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (dueCandidates.isNotEmpty()) {
                    item {
                        Text(
                            text = "Due for Follow-Up (${dueCandidates.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    items(dueCandidates, key = { "due_${it.id}" }) { lead ->
                        FollowUpLeadCard(
                            lead = lead,
                            isProcessing = lead.id in processingLeadIds,
                            isDue = true,
                            onGenerate = { onGenerateFollowUp(lead) },
                            onSave = { s, b -> onSaveFollowUpDraft(lead, s, b) },
                            onSend = { onSendFollowUp(lead) },
                            onMarkReplied = { onMarkLeadStatus(lead, EmailStatus.REPLIED) },
                            onMarkOptOut = { onMarkLeadStatus(lead, EmailStatus.UNSUBSCRIBED) }
                        )
                    }
                }

                if (awaitingWindowLeads.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Recently Sent — Awaiting ${settings.followUpAfterDays}-Day Window (${awaitingWindowLeads.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(awaitingWindowLeads, key = { "wait_${it.id}" }) { lead ->
                        FollowUpLeadCard(
                            lead = lead,
                            isProcessing = lead.id in processingLeadIds,
                            isDue = false,
                            onGenerate = { onGenerateFollowUp(lead) },
                            onSave = { s, b -> onSaveFollowUpDraft(lead, s, b) },
                            onSend = { onSendFollowUp(lead) },
                            onMarkReplied = { onMarkLeadStatus(lead, EmailStatus.REPLIED) },
                            onMarkOptOut = { onMarkLeadStatus(lead, EmailStatus.UNSUBSCRIBED) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FollowUpLeadCard(
    lead: Lead,
    isProcessing: Boolean,
    isDue: Boolean,
    onGenerate: () -> Unit,
    onSave: (String, String) -> Unit,
    onSend: () -> Unit,
    onMarkReplied: () -> Unit,
    onMarkOptOut: () -> Unit
) {
    var subject by remember(lead.id, lead.emailDraft?.followUpSubject) {
        mutableStateOf(lead.emailDraft?.followUpSubject.orEmpty())
    }
    var body by remember(lead.id, lead.emailDraft?.followUpBody) {
        mutableStateOf(lead.emailDraft?.followUpBody.orEmpty())
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(lead.businessName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${lead.email} • Follow-ups sent: ${lead.followUpCount}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    text = if (isDue) "Due Now" else "Waiting",
                    color = if (isDue) StatusAmber else StatusSlate
                )
            }

            if (subject.isNotBlank() || body.isNotBlank()) {
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Follow-Up Subject") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Follow-Up Body") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onGenerate,
                    enabled = !isProcessing,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isProcessing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(if (body.isBlank()) "Generate Follow-Up" else "Regenerate")
                }

                if (subject.isNotBlank() && body.isNotBlank()) {
                    Button(
                        onClick = {
                            onSave(subject, body)
                            onSend()
                        },
                        enabled = !isProcessing
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Send")
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onMarkReplied,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Mark Replied", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onMarkOptOut,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Unsubscribe / Stop", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun GmailSettingsScreen(
    settings: OutreachSettings,
    signedInEmail: String,
    gmailAuthorized: Boolean,
    suppressionList: List<SuppressionEntry>,
    onAuthorizeGmail: () -> Unit,
    onDisconnectGmail: () -> Unit,
    onSaveSettings: (OutreachSettings) -> Unit,
    onStartAutoSend: () -> Unit,
    onAddSuppression: (String, SuppressionReason, String) -> Unit,
    onRemoveSuppression: (SuppressionEntry) -> Unit
) {
    var senderName by remember(settings.senderName) { mutableStateOf(settings.senderName) }
    var senderTitle by remember(settings.senderTitle) { mutableStateOf(settings.senderTitle) }
    var sendingEnabled by remember(settings.sendingEnabled) { mutableStateOf(settings.sendingEnabled) }
    var sendingMode by remember(settings.sendingMode) { mutableStateOf(settings.parsedSendingMode) }
    var dailyLimitText by remember(settings.dailySendLimit) { mutableStateOf(settings.dailySendLimit.toString()) }
    var intervalText by remember(settings.sendIntervalSeconds) { mutableStateOf(settings.sendIntervalSeconds.toString()) }
    var followUpDaysText by remember(settings.followUpAfterDays) { mutableStateOf(settings.followUpAfterDays.toString()) }

    var newSuppressEmail by remember { mutableStateOf("") }
    var newSuppressReason by remember { mutableStateOf(SuppressionReason.UNSUBSCRIBED) }

    LaunchedEffect(settings) {
        senderName = settings.senderName
        senderTitle = settings.senderTitle
        sendingEnabled = settings.sendingEnabled
        sendingMode = settings.parsedSendingMode
        dailyLimitText = settings.dailySendLimit.toString()
        intervalText = settings.sendIntervalSeconds.toString()
        followUpDaysText = settings.followUpAfterDays.toString()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Gmail OAuth & Outreach Controls", style = MaterialTheme.typography.headlineSmall)

        // Gmail Account Connection Card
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
                        Text("Connected Gmail Account", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = settings.connectedGmail.ifBlank { signedInEmail }.ifBlank { "Not connected" },
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    StatusPill(
                        text = if (gmailAuthorized) "OAuth Active" else "Not Authorized",
                        color = if (gmailAuthorized) StatusEmerald else StatusAmber
                    )
                }

                Text(
                    text = "Uses secure Google OAuth 2.0 with minimal scope (gmail.send only). Emails are dispatched strictly 1-to-1 — never as bulk CC/BCC.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onAuthorizeGmail,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("connect_gmail_oauth_btn")
                    ) {
                        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (gmailAuthorized) "Refresh Gmail OAuth" else "Connect Gmail (OAuth 2.0)")
                    }
                    if (gmailAuthorized) {
                        OutlinedButton(onClick = onDisconnectGmail) {
                            Icon(Icons.Default.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Disconnect")
                        }
                    }
                }
            }
        }

        // Sending Safeguards & Modes
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable Email Sending", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Master safety switch. No emails can ever be sent while OFF.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = sendingEnabled,
                        onCheckedChange = { sendingEnabled = it },
                        modifier = Modifier.testTag("master_sending_switch")
                    )
                }

                HorizontalDivider()

                Text("Sending Mode", style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SendingMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = sendingMode == mode,
                            onClick = { sendingMode = mode },
                            shape = SegmentedButtonDefaults.itemShape(idx, SendingMode.entries.size),
                            modifier = Modifier.testTag("sending_mode_${mode.name}")
                        ) {
                            Text(mode.label, maxLines = 1)
                        }
                    }
                }
                Text(
                    text = if (sendingMode == SendingMode.MANUAL_APPROVAL) {
                        "MODE 1: Review, edit, and manually approve/send each generated email."
                    } else {
                        "MODE 2: Sends approved/generated emails individually with anti-spam cooldowns and daily quota enforcement."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = dailyLimitText,
                        onValueChange = { dailyLimitText = it.filter(Char::isDigit) },
                        label = { Text("Daily Limit") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = intervalText,
                        onValueChange = { intervalText = it.filter(Char::isDigit) },
                        label = { Text("Interval (sec)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = followUpDaysText,
                        onValueChange = { followUpDaysText = it.filter(Char::isDigit) },
                        label = { Text("Follow-up (d)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = senderName,
                    onValueChange = { senderName = it },
                    label = { Text("Sender Signature Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = senderTitle,
                    onValueChange = { senderTitle = it },
                    label = { Text("Sender Role / Signature Line") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            onSaveSettings(
                                settings.copy(
                                    senderName = senderName.trim().ifBlank { "Yash" },
                                    senderTitle = senderTitle.trim(),
                                    sendingEnabled = sendingEnabled,
                                    sendingMode = sendingMode.name,
                                    dailySendLimit = (dailyLimitText.toLongOrNull() ?: 50L).coerceIn(1L, 500L),
                                    sendIntervalSeconds = (intervalText.toLongOrNull() ?: 30L).coerceIn(5L, 3600L),
                                    followUpAfterDays = (followUpDaysText.toLongOrNull() ?: 5L).coerceIn(1L, 60L)
                                )
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_gmail_settings_btn")
                    ) {
                        Text("Save Outreach Settings")
                    }

                    if (sendingEnabled && sendingMode == SendingMode.AUTOMATIC) {
                        OutlinedButton(onClick = onStartAutoSend) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Run Queue")
                        }
                    }
                }
            }
        }

        // Suppression & Unsubscribe List Manager
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text("Suppression & Unsubscribe List (${suppressionList.size})", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Contacts on this list are strictly blocked from both initial outreach and automated follow-ups.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newSuppressEmail,
                        onValueChange = { newSuppressEmail = it },
                        label = { Text("Email to suppress") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onAddSuppression(newSuppressEmail, newSuppressReason, "Added in Gmail Settings")
                            newSuppressEmail = ""
                        },
                        enabled = newSuppressEmail.isNotBlank(),
                        modifier = Modifier.testTag("add_suppression_btn")
                    ) {
                        Text("Block")
                    }
                }

                suppressionList.forEach { entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.email,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                            Text(
                                text = entry.parsedReason.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onRemoveSuppression(entry) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove from suppression list")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApiSettingsScreen(
    settings: OutreachSettings,
    placesConfigured: Boolean,
    gmailAuthorized: Boolean,
    onSaveSettings: (OutreachSettings) -> Unit
) {
    var analyzeWebsites by remember(settings.analyzeWebsitesEnabled) {
        mutableStateOf(settings.analyzeWebsitesEnabled)
    }
    var selectedServices by remember(settings.enabledServices) {
        mutableStateOf(settings.enabledServices.ifEmpty { ServiceCatalog.DEFAULT_SERVICES })
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("API Configuration & Creative Services", style = MaterialTheme.typography.headlineSmall)

        // 1. Gemini AI Logic Status
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = StatusEmerald)
                        Text("Gemini AI Engine", style = MaterialTheme.typography.titleMedium)
                    }
                    StatusPill(text = "Active (App Check)", color = StatusEmerald)
                }
                Text(
                    text = "Powered securely by Firebase AI Logic with automatic failover (Gemini 4 Hydrogen primary -> Gemini 3.5 Flash-Lite fallback). No manual Gemini API key is needed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 2. Google Maps Places API Configuration Guide
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Map, contentDescription = null, tint = StatusCobalt)
                        Text("Google Maps Places API (New)", style = MaterialTheme.typography.titleMedium)
                    }
                    StatusPill(
                        text = if (placesConfigured) "Configured" else "Key Required",
                        color = if (placesConfigured) StatusEmerald else StatusAmber
                    )
                }
                Text(
                    text = "Retrieves verified business addresses, phone numbers, websites, Google ratings, review counts, opening hours, and descriptions without inventing data.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Where to configure securely:", style = MaterialTheme.typography.labelLarge)
                        }
                        Text(
                            text = "1. Enable 'Places API (New)' in Google Cloud Console.\n" +
                                "2. Open the Secrets panel in AI Studio.\n" +
                                "3. Add secret GOOGLE_MAPS_API_KEY with your Places API key.\n" +
                                "4. Rebuild the app — BuildConfig injects it without hardcoding.",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFontFamily
                        )
                    }
                }
            }
        }

        // 3. Gmail OAuth 2.0 Setup Guide
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = StatusCobalt)
                        Text("Gmail API OAuth 2.0", style = MaterialTheme.typography.titleMedium)
                    }
                    StatusPill(
                        text = if (gmailAuthorized) "Authorized" else "Authorize in Gmail Settings",
                        color = if (gmailAuthorized) StatusEmerald else StatusAmber
                    )
                }
                Text(
                    text = "Ensure the Gmail API is enabled in your Google Cloud Console project and your Google account is listed as a test user on the OAuth Consent Screen for scope: https://www.googleapis.com/auth/gmail.send.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 4. Website Analyzer & Services Catalog
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Public Website Analysis", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Optionally read public homepage metadata to enrich Gemini analysis (blocks private/local networks).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = analyzeWebsites,
                        onCheckedChange = { analyzeWebsites = it }
                    )
                }

                HorizontalDivider()

                Text("Your Creative Services Catalog", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Gemini chooses only the 2–4 most relevant services for each business from the active services below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ServiceCatalog.DEFAULT_SERVICES.forEach { svc ->
                        val active = svc in selectedServices
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedServices = if (active) {
                                    (selectedServices - svc).ifEmpty { listOf(svc) }
                                } else {
                                    selectedServices + svc
                                }
                            },
                            label = { Text(svc) },
                            leadingIcon = if (active) {
                                { Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else {
                                null
                            }
                        )
                    }
                }

                Button(
                    onClick = {
                        onSaveSettings(
                            settings.copy(
                                analyzeWebsitesEnabled = analyzeWebsites,
                                enabledServices = selectedServices
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_api_services_btn")
                ) {
                    Text("Save Research & Service Preferences")
                }
            }
        }
    }
}
