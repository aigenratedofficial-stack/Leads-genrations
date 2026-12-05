package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.ScheduleSend
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.EmailAuditLog
import com.example.data.model.OutreachSettings
import com.example.data.model.SendingMode
import com.example.ui.components.BatchProgressBanner
import com.example.ui.components.CategoryBreakdownChart
import com.example.ui.components.DeliveryStatusBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MetricStatCard
import com.example.ui.components.OutreachPipelineChart
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCobalt
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusViolet
import com.example.ui.viewmodel.BatchOperationProgress
import com.example.ui.viewmodel.DashboardStats

@Composable
fun DashboardScreen(
    stats: DashboardStats,
    settings: OutreachSettings,
    gmailAuthorized: Boolean,
    placesConfigured: Boolean,
    recentLogs: List<EmailAuditLog>,
    batchProgress: BatchOperationProgress,
    onNavigateToImport: () -> Unit,
    onNavigateToResearch: () -> Unit,
    onNavigateToFollowUps: () -> Unit,
    onNavigateToGmailSettings: () -> Unit,
    onAnalyzeAllPending: () -> Unit,
    onStartAutoSend: () -> Unit,
    onStopBatch: () -> Unit,
    onLoadSampleLeads: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Executive Command Header Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Outreach Command Center",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "B2B Lead Research, Gemini Personalization & Gmail Automation",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill(
                        text = if (settings.sendingEnabled) {
                            if (settings.parsedSendingMode == SendingMode.AUTOMATIC) "Auto Ready" else "Manual Mode"
                        } else {
                            "Sending Paused"
                        },
                        color = if (settings.sendingEnabled) StatusEmerald else StatusAmber
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Quick Readiness Indicators
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        text = "Gemini AI Ready",
                        color = StatusEmerald
                    )
                    StatusPill(
                        text = if (placesConfigured) "Places API Active" else "Places Key Needed",
                        color = if (placesConfigured) StatusCobalt else StatusAmber
                    )
                    StatusPill(
                        text = if (gmailAuthorized) "Gmail Connected" else "Gmail Not Linked",
                        color = if (gmailAuthorized) StatusEmerald else StatusAmber
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onNavigateToImport,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_import_leads_button")
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import Leads", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onAnalyzeAllPending,
                        enabled = !batchProgress.active && stats.totalLeads > 0,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_analyze_all_button")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Analyze All", maxLines = 1)
                    }
                }

                if (settings.sendingEnabled && settings.parsedSendingMode == SendingMode.AUTOMATIC) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onStartAutoSend,
                        enabled = !batchProgress.active,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dashboard_run_auto_send_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Run Automatic Individual Gmail Queue")
                    }
                }
            }
        }

        BatchProgressBanner(progress = batchProgress, onStop = onStopBatch)

        if (stats.totalLeads == 0) {
            EmptyStateCard(
                icon = Icons.Default.Group,
                title = "Ready to Launch Your Outreach Pipeline",
                description = "Upload a CSV or Excel (.xlsx) sheet, paste business leads, or load 5 clearly labeled demonstration sample leads to test Google Places research and Gemini email personalization.",
                primaryActionLabel = "Import Leads",
                onPrimaryAction = onNavigateToImport,
                secondaryActionLabel = "Load Sample Data",
                onSecondaryAction = onLoadSampleLeads,
                testTagPrefix = "dashboard_empty"
            )
        }

        // 7 Core Required Dashboard KPI Cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricStatCard(
                title = "Total Leads",
                value = stats.totalLeads.toString(),
                subtitle = "In workspace",
                icon = Icons.Default.Group,
                accentColor = StatusCobalt,
                modifier = Modifier.weight(1f)
            )
            MetricStatCard(
                title = "Leads Analyzed",
                value = stats.leadsAnalyzed.toString(),
                subtitle = "Places + Gemini",
                icon = Icons.Default.Psychology,
                accentColor = Color(0xFF38BDF8),
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricStatCard(
                title = "Emails Generated",
                value = stats.emailsGenerated.toString(),
                subtitle = "${stats.emailsApproved} approved",
                icon = Icons.Default.AutoAwesome,
                accentColor = StatusViolet,
                modifier = Modifier.weight(1f)
            )
            MetricStatCard(
                title = "Emails Sent",
                value = stats.emailsSent.toString(),
                subtitle = "${stats.sentToday}/${settings.dailySendLimit} today",
                icon = Icons.Default.MarkEmailRead,
                accentColor = StatusEmerald,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricStatCard(
                title = "Pending Emails",
                value = stats.pendingEmails.toString(),
                subtitle = "Awaiting dispatch",
                icon = Icons.Default.PendingActions,
                accentColor = StatusAmber,
                modifier = Modifier.weight(1f)
            )
            MetricStatCard(
                title = "Failed Emails",
                value = stats.failedEmails.toString(),
                subtitle = "Retry or review",
                icon = Icons.Default.ErrorOutline,
                accentColor = StatusCrimson,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricStatCard(
                title = "Duplicate Leads",
                value = stats.duplicateLeads.toString(),
                subtitle = "Auto-blocked",
                icon = Icons.Default.ContentCopy,
                accentColor = StatusAmber,
                modifier = Modifier.weight(1f)
            )
            MetricStatCard(
                title = "Follow-Ups Due",
                value = stats.followUpsDue.toString(),
                subtitle = "After ${settings.followUpAfterDays}d no reply",
                icon = Icons.Default.ScheduleSend,
                accentColor = StatusCobalt,
                modifier = Modifier.weight(1f)
            )
        }

        // Daily Sending Quota Meter
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Daily Gmail Sending Quota",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${stats.sentToday} / ${settings.dailySendLimit}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                val progress = (stats.sentToday.toFloat() / settings.dailySendLimit.coerceAtLeast(1L)).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = if (progress > 0.85f) StatusAmber else StatusEmerald,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Interval: ${settings.sendIntervalSeconds}s between 1-to-1 emails",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = if (stats.followUpsDue > 0) onNavigateToFollowUps else onNavigateToGmailSettings,
                        modifier = Modifier.testTag("dashboard_quota_action_btn")
                    ) {
                        Text(if (stats.followUpsDue > 0) "View Follow-Ups" else "Gmail Settings")
                    }
                }
            }
        }

        // Interactive Canvas Charts
        OutreachPipelineChart(stats = stats)
        CategoryBreakdownChart(categories = stats.categoryCounts, totalLeads = stats.totalLeads)

        // Recent Email Activity Audit Log
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Recent Outreach Audit Log",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (recentLogs.isEmpty()) {
                    Text(
                        text = "No email delivery events recorded yet. Generate drafts and enable sending in Gmail Settings to begin.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    recentLogs.take(5).forEach { log ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = log.businessName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${log.recipientEmail} • ${log.subject}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            DeliveryStatusBadge(status = log.parsedDeliveryStatus)
                        }
                    }
                }
            }
        }
    }
}
