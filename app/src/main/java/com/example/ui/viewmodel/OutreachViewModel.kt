package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.DeliveryStatus
import com.example.data.model.EmailAuditLog
import com.example.data.model.EmailStatus
import com.example.data.model.Lead
import com.example.data.model.LeadEmailDraft
import com.example.data.model.OutreachSettings
import com.example.data.model.ResearchStatus
import com.example.data.model.SampleLeadsFactory
import com.example.data.model.SendingMode
import com.example.data.model.SuppressionEntry
import com.example.data.model.SuppressionReason
import com.example.data.repository.OutreachRepository
import com.example.data.service.GeminiOutreachService
import com.example.data.service.GmailSendResult
import com.example.data.service.GmailSenderService
import com.example.data.service.LeadParser
import com.example.data.service.PlacesResearchService
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

private const val TAG = "OutreachViewModel"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface StreamState<out T> {
    data object Loading : StreamState<Nothing>
    data class Success<T>(val data: T) : StreamState<T>
    data class Error(val message: String) : StreamState<Nothing>
}

data class BatchOperationProgress(
    val active: Boolean = false,
    val label: String = "",
    val currentItemName: String = "",
    val completed: Int = 0,
    val total: Int = 0,
    val statusDetail: String = ""
)

data class DashboardStats(
    val totalLeads: Int = 0,
    val leadsAnalyzed: Int = 0,
    val emailsGenerated: Int = 0,
    val emailsApproved: Int = 0,
    val emailsSent: Int = 0,
    val failedEmails: Int = 0,
    val pendingEmails: Int = 0,
    val duplicateLeads: Int = 0,
    val sentToday: Int = 0,
    val followUpsDue: Int = 0,
    val categoryCounts: List<Pair<String, Int>> = emptyList()
)

data class UiBanner(
    val message: String,
    val isError: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

class OutreachViewModel(
    private val repository: OutreachRepository,
    private val placesService: PlacesResearchService,
    private val geminiService: GeminiOutreachService,
    private val gmailService: GmailSenderService,
    val currentUserId: String,
    val signedInEmail: String,
    val signedInDisplayName: String
) : ViewModel() {

    private fun <T> kotlinx.coroutines.flow.Flow<T>.toStreamState(fallbackMsg: String): StateFlow<StreamState<T>> =
        map<T, StreamState<T>> { StreamState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, fallbackMsg, rootError)
                emit(StreamState.Error(rootError.message ?: fallbackMsg))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = StreamState.Loading
            )

    val leadsState: StateFlow<StreamState<List<Lead>>> =
        repository.observeLeads(currentUserId).toStreamState("Failed to load leads")

    val emailLogsState: StateFlow<StreamState<List<EmailAuditLog>>> =
        repository.observeEmailLogs(currentUserId).toStreamState("Failed to load email logs")

    val suppressionState: StateFlow<StreamState<List<SuppressionEntry>>> =
        repository.observeSuppressionList(currentUserId).toStreamState("Failed to load suppression list")

    private val rawSettingsState: StateFlow<StreamState<OutreachSettings?>> =
        repository.observeSettings(currentUserId).toStreamState("Failed to load outreach settings")

    val settings: StateFlow<OutreachSettings> = rawSettingsState
        .map { state ->
            when (state) {
                is StreamState.Success -> state.data ?: defaultSettings()
                else -> defaultSettings()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), defaultSettings())

    private val hasRemoteSettings: Boolean
        get() = (rawSettingsState.value as? StreamState.Success)?.data != null

    val currentLeads: List<Lead>
        get() = (leadsState.value as? StreamState.Success)?.data.orEmpty()

    val currentLogs: List<EmailAuditLog>
        get() = (emailLogsState.value as? StreamState.Success)?.data.orEmpty()

    val currentSuppression: List<SuppressionEntry>
        get() = (suppressionState.value as? StreamState.Success)?.data.orEmpty()

    // In-memory Gmail OAuth 2.0 access token (never persisted in Firestore or plaintext storage)
    private val _gmailAccessToken = MutableStateFlow<String?>(null)
    val gmailAuthorized: StateFlow<Boolean> = _gmailAccessToken
        .map { !it.isNullOrBlank() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    private val _activeLeadIdsProcessing = MutableStateFlow<Set<String>>(emptySet())
    val activeLeadIdsProcessing: StateFlow<Set<String>> = _activeLeadIdsProcessing.asStateFlow()

    private val _batchProgress = MutableStateFlow(BatchOperationProgress())
    val batchProgress: StateFlow<BatchOperationProgress> = _batchProgress.asStateFlow()

    private val _banner = MutableStateFlow<UiBanner?>(null)
    val banner: StateFlow<UiBanner?> = _banner.asStateFlow()

    private var batchJob: Job? = null

    val isPlacesApiConfigured: Boolean
        get() = placesService.isPlacesApiConfigured()

    val dashboardStats: StateFlow<DashboardStats> = combine(
        leadsState,
        emailLogsState,
        suppressionState,
        settings
    ) { leadsStream, logsStream, suppressionStream, cfg ->
        val leads = (leadsStream as? StreamState.Success)?.data.orEmpty()
        val logs = (logsStream as? StreamState.Success)?.data.orEmpty()
        val suppressed = (suppressionStream as? StreamState.Success)?.data
            .orEmpty().map { LeadParser.normalizeEmail(it.email) }.toSet()

        val startOfTodayMs = startOfTodayMillis()
        val sentToday = logs.count { log ->
            log.parsedDeliveryStatus == DeliveryStatus.SENT &&
                (log.createdAt?.toDate()?.time ?: 0L) >= startOfTodayMs
        }

        val followUpDueCount = computeFollowUpCandidates(leads, suppressed, cfg.followUpAfterDays).size

        val catCounts = leads
            .groupingBy { it.category.ifBlank { "Uncategorized" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(6)
            .map { it.key to it.value }

        DashboardStats(
            totalLeads = leads.size,
            leadsAnalyzed = leads.count { it.parsedResearchStatus == ResearchStatus.ANALYZED },
            emailsGenerated = leads.count { !it.emailDraft?.subject.isNullOrBlank() && !it.emailDraft?.body.isNullOrBlank() },
            emailsApproved = leads.count { it.parsedEmailStatus == EmailStatus.APPROVED },
            emailsSent = leads.count { it.parsedEmailStatus == EmailStatus.SENT || it.parsedEmailStatus == EmailStatus.REPLIED },
            failedEmails = leads.count { it.parsedEmailStatus == EmailStatus.FAILED },
            pendingEmails = leads.count {
                it.parsedEmailStatus == EmailStatus.PENDING ||
                    it.parsedEmailStatus == EmailStatus.DRAFT_GENERATED ||
                    it.parsedEmailStatus == EmailStatus.APPROVED
            },
            duplicateLeads = leads.count { it.duplicateFlag || it.parsedEmailStatus == EmailStatus.DUPLICATE },
            sentToday = sentToday,
            followUpsDue = followUpDueCount,
            categoryCounts = catCounts
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DashboardStats())

    private fun defaultSettings(): OutreachSettings = OutreachSettings(
        userId = currentUserId,
        senderName = signedInDisplayName.ifBlank { "Yash" },
        senderTitle = "Video Editor & Graphic Designer",
        connectedGmail = signedInEmail
    )

    fun clearBanner() {
        _banner.value = null
    }

    fun showMessage(message: String, isError: Boolean = false) {
        _banner.value = UiBanner(message = message, isError = isError)
    }

    fun setGmailAccessToken(token: String?, connectedEmail: String? = null) {
        _gmailAccessToken.value = token
        if (!token.isNullOrBlank()) {
            val emailToSave = connectedEmail?.takeIf { it.isNotBlank() } ?: signedInEmail
            updateSettings(settings.value.copy(connectedGmail = emailToSave))
            showMessage("Gmail OAuth 2.0 sending access connected for $emailToSave.")
        } else {
            showMessage("Gmail OAuth session disconnected.")
        }
    }

    fun cancelActiveBatch() {
        batchJob?.cancel()
        batchJob = null
        _batchProgress.value = BatchOperationProgress()
        showMessage("Background operation stopped.")
    }

    // --- LEAD IMPORT & MANAGEMENT ---

    fun addSingleLead(
        businessName: String,
        email: String,
        phone: String,
        website: String,
        address: String,
        location: String,
        category: String
    ) {
        val cleanName = businessName.trim()
        val cleanEmail = LeadParser.normalizeEmail(email)
        if (cleanName.isBlank()) {
            showMessage("Business name is required.", isError = true)
            return
        }
        if (cleanEmail.isNotBlank() && !LeadParser.isValidEmail(cleanEmail)) {
            showMessage("Please enter a valid email address.", isError = true)
            return
        }

        val existingEmails = currentLeads.map { LeadParser.normalizeEmail(it.email) }.filter { it.isNotBlank() }.toSet()
        val isDuplicate = cleanEmail.isNotBlank() && cleanEmail in existingEmails

        val lead = Lead(
            businessName = cleanName,
            email = cleanEmail,
            phone = phone.trim(),
            website = website.trim(),
            address = address.trim(),
            location = location.trim(),
            category = category.trim(),
            sampleData = false,
            duplicateFlag = isDuplicate,
            duplicateOfEmail = if (isDuplicate) cleanEmail else "",
            emailStatus = if (isDuplicate) EmailStatus.DUPLICATE.name else EmailStatus.PENDING.name
        )

        viewModelScope.launch {
            repository.addLead(currentUserId, lead).fold(
                onSuccess = {
                    val note = if (isDuplicate) " (flagged as duplicate email)" else ""
                    showMessage("Added ${lead.businessName}$note.")
                },
                onFailure = { e ->
                    showMessage("Failed to save lead: ${e.localizedMessage}", isError = true)
                }
            )
        }
    }

    fun importPastedLeads(rawText: String) {
        val existingEmails = currentLeads.map { LeadParser.normalizeEmail(it.email) }.filter { it.isNotBlank() }.toSet()
        val parsed = LeadParser.parseRawText(rawText, existingEmails)
        if (parsed.leads.isEmpty()) {
            showMessage(parsed.warnings.firstOrNull() ?: "No valid leads detected in pasted text.", isError = true)
            return
        }
        viewModelScope.launch {
            repository.addLeadsBatch(currentUserId, parsed.leads).fold(
                onSuccess = { count ->
                    val extras = parsed.warnings.joinToString(" ")
                    showMessage("Imported $count lead(s). $extras".trim())
                },
                onFailure = { e ->
                    showMessage("Import failed: ${e.localizedMessage}", isError = true)
                }
            )
        }
    }

    fun importFileLeads(context: Context, uri: Uri, fileName: String) {
        viewModelScope.launch {
            try {
                val existingEmails = currentLeads.map { LeadParser.normalizeEmail(it.email) }
                    .filter { it.isNotBlank() }.toSet()
                val parsed = LeadParser.parseUri(context, uri, fileName, existingEmails)
                if (parsed.leads.isEmpty()) {
                    showMessage(parsed.warnings.firstOrNull() ?: "No leads found in $fileName.", isError = true)
                    return@launch
                }
                repository.addLeadsBatch(currentUserId, parsed.leads).fold(
                    onSuccess = { count ->
                        val extras = parsed.warnings.joinToString(" ")
                        showMessage("Imported $count lead(s) from $fileName. $extras".trim())
                    },
                    onFailure = { e ->
                        showMessage("File import failed: ${e.localizedMessage}", isError = true)
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error parsing file", e)
                showMessage("Could not parse $fileName: ${e.localizedMessage}", isError = true)
            }
        }
    }

    fun loadDemoSampleLeads() {
        val existingEmails = currentLeads.map { LeadParser.normalizeEmail(it.email) }.filter { it.isNotBlank() }.toSet()
        val demoLeads = SampleLeadsFactory.buildDemoLeads().map { lead ->
            val norm = LeadParser.normalizeEmail(lead.email)
            val isDup = norm in existingEmails
            lead.copy(
                duplicateFlag = isDup,
                duplicateOfEmail = if (isDup) norm else "",
                emailStatus = if (isDup) EmailStatus.DUPLICATE.name else EmailStatus.PENDING.name
            )
        }
        viewModelScope.launch {
            repository.addLeadsBatch(currentUserId, demoLeads).fold(
                onSuccess = { count ->
                    showMessage("Loaded $count clearly labeled sample leads for demonstration.")
                },
                onFailure = { e ->
                    showMessage("Failed to load sample leads: ${e.localizedMessage}", isError = true)
                }
            )
        }
    }

    fun deleteLead(lead: Lead) {
        viewModelScope.launch {
            repository.deleteLead(currentUserId, lead.id).fold(
                onSuccess = { showMessage("Deleted ${lead.businessName}.") },
                onFailure = { e -> showMessage("Delete failed: ${e.localizedMessage}", isError = true) }
            )
        }
    }

    // --- GOOGLE MAPS RESEARCH + GEMINI AI ANALYSIS & EMAIL GENERATION ---

    fun analyzeLead(lead: Lead) {
        if (lead.id in _activeLeadIdsProcessing.value) return
        viewModelScope.launch {
            processSingleLeadResearchAndAi(lead)
        }
    }

    fun analyzeAllPendingLeads() {
        if (_batchProgress.value.active) {
            showMessage("A batch job is already running.")
            return
        }
        val targets = currentLeads.filter {
            !it.duplicateFlag &&
                it.parsedResearchStatus != ResearchStatus.ANALYZED
        }
        if (targets.isEmpty()) {
            showMessage("All non-duplicate leads have already been researched and analyzed.")
            return
        }
        batchJob = viewModelScope.launch {
            _batchProgress.value = BatchOperationProgress(
                active = true,
                label = "AI Business Research & Email Generation",
                completed = 0,
                total = targets.size,
                statusDetail = "Researching leads individually..."
            )
            var succeeded = 0
            var failed = 0
            for ((index, lead) in targets.withIndex()) {
                _batchProgress.value = _batchProgress.value.copy(
                    currentItemName = lead.businessName,
                    completed = index,
                    statusDetail = "Researching Places API & analyzing with Gemini (${index + 1}/${targets.size})"
                )
                val ok = processSingleLeadResearchAndAi(lead, quiet = true)
                if (ok) succeeded++ else failed++
                _batchProgress.value = _batchProgress.value.copy(completed = index + 1)
            }
            _batchProgress.value = BatchOperationProgress()
            showMessage(
                "Batch research complete: $succeeded analyzed${if (failed > 0) ", $failed failed" else ""}.",
                isError = failed > 0 && succeeded == 0
            )
        }
    }

    private suspend fun processSingleLeadResearchAndAi(lead: Lead, quiet: Boolean = false): Boolean {
        _activeLeadIdsProcessing.value = _activeLeadIdsProcessing.value + lead.id
        return try {
            repository.updateLeadResearchStatus(currentUserId, lead.id, ResearchStatus.RESEARCHING)
            val cfg = settings.value

            // Step 1: Google Maps Platform Places API + optional safe website lookup
            val research = placesService.researchBusiness(lead, analyzeWebsite = cfg.analyzeWebsitesEnabled)

            // Step 2: Gemini AI business analysis & personalized email generation
            val aiResult = geminiService.analyzeAndGenerateEmail(lead, research, cfg)

            val nextEmailStatus = when {
                lead.duplicateFlag -> EmailStatus.DUPLICATE
                lead.parsedEmailStatus == EmailStatus.SENT -> EmailStatus.SENT
                lead.parsedEmailStatus == EmailStatus.REPLIED -> EmailStatus.REPLIED
                lead.parsedEmailStatus == EmailStatus.UNSUBSCRIBED -> EmailStatus.UNSUBSCRIBED
                lead.parsedEmailStatus == EmailStatus.DO_NOT_CONTACT -> EmailStatus.DO_NOT_CONTACT
                cfg.parsedSendingMode == SendingMode.AUTOMATIC -> EmailStatus.APPROVED
                else -> EmailStatus.DRAFT_GENERATED
            }

            val draft = (lead.emailDraft ?: LeadEmailDraft()).copy(
                subject = aiResult.emailSubject,
                body = aiResult.emailBody,
                lastError = ""
            )

            repository.saveLeadResearchAndEmail(
                userId = currentUserId,
                leadId = lead.id,
                research = research,
                analysis = aiResult.analysis,
                emailDraft = draft,
                emailStatus = nextEmailStatus
            ).fold(
                onSuccess = {
                    if (!quiet) showMessage("Researched ${lead.businessName} and generated personalized email.")
                    true
                },
                onFailure = { e ->
                    if (!quiet) showMessage("Failed saving analysis: ${e.localizedMessage}", isError = true)
                    false
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Research/AI failed for ${lead.businessName}", e)
            val err = e.localizedMessage ?: "AI analysis failed."
            repository.updateLeadResearchStatus(currentUserId, lead.id, ResearchStatus.FAILED, err)
            if (!quiet) showMessage("Analysis failed for ${lead.businessName}: $err", isError = true)
            false
        } finally {
            _activeLeadIdsProcessing.value = _activeLeadIdsProcessing.value - lead.id
        }
    }

    fun regenerateEmail(lead: Lead, customAngle: String = "") {
        if (lead.id in _activeLeadIdsProcessing.value) return
        viewModelScope.launch {
            _activeLeadIdsProcessing.value = _activeLeadIdsProcessing.value + lead.id
            try {
                val result = geminiService.regeneratePersonalizedEmail(lead, settings.value, customAngle)
                val updatedDraft = (lead.emailDraft ?: LeadEmailDraft()).copy(
                    subject = result.subject,
                    body = result.body,
                    lastError = ""
                )
                val updatedAnalysis = lead.aiAnalysis?.copy(
                    personalizationFacts = result.personalizationFacts.ifEmpty {
                        lead.aiAnalysis.personalizationFacts
                    }
                )
                val nextStatus = if (lead.parsedEmailStatus == EmailStatus.SENT || lead.parsedEmailStatus == EmailStatus.REPLIED) {
                    lead.parsedEmailStatus
                } else {
                    EmailStatus.DRAFT_GENERATED
                }
                repository.updateLeadEmail(
                    userId = currentUserId,
                    leadId = lead.id,
                    emailDraft = updatedDraft,
                    emailStatus = nextStatus,
                    updatedAnalysis = updatedAnalysis
                ).fold(
                    onSuccess = { showMessage("Generated fresh personalized email for ${lead.businessName}.") },
                    onFailure = { e -> showMessage("Failed to save draft: ${e.localizedMessage}", isError = true) }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Regenerate email failed", e)
                showMessage("Email generation failed: ${e.localizedMessage}", isError = true)
            } finally {
                _activeLeadIdsProcessing.value = _activeLeadIdsProcessing.value - lead.id
            }
        }
    }

    fun saveEditedEmail(lead: Lead, subject: String, body: String, approveForSending: Boolean = false) {
        val cleanSubject = subject.trim()
        val cleanBody = body.trim()
        if (cleanSubject.isBlank() || cleanBody.isBlank()) {
            showMessage("Subject and email body cannot be blank.", isError = true)
            return
        }
        viewModelScope.launch {
            val updatedDraft = (lead.emailDraft ?: LeadEmailDraft()).copy(
                subject = cleanSubject,
                body = cleanBody,
                lastError = ""
            )
            val nextStatus = when {
                lead.parsedEmailStatus == EmailStatus.SENT -> EmailStatus.SENT
                approveForSending -> EmailStatus.APPROVED
                else -> EmailStatus.DRAFT_GENERATED
            }
            repository.updateLeadEmail(currentUserId, lead.id, updatedDraft, nextStatus).fold(
                onSuccess = {
                    showMessage(if (approveForSending) "Email approved for sending." else "Email draft saved.")
                },
                onFailure = { e -> showMessage("Failed to save edit: ${e.localizedMessage}", isError = true) }
            )
        }
    }

    fun approveLeadEmail(lead: Lead) {
        if (lead.emailDraft?.subject.isNullOrBlank() || lead.emailDraft?.body.isNullOrBlank()) {
            showMessage("Generate an email draft first before approving.", isError = true)
            return
        }
        viewModelScope.launch {
            repository.updateLeadStatusOnly(currentUserId, lead.id, EmailStatus.APPROVED).fold(
                onSuccess = { showMessage("${lead.businessName} approved for sending.") },
                onFailure = { e -> showMessage("Approval failed: ${e.localizedMessage}", isError = true) }
            )
        }
    }

    fun markLeadStatus(lead: Lead, status: EmailStatus, addToSuppressionIfOptOut: Boolean = true) {
        viewModelScope.launch {
            repository.updateLeadStatusOnly(currentUserId, lead.id, status)
            if (addToSuppressionIfOptOut &&
                (status == EmailStatus.UNSUBSCRIBED || status == EmailStatus.DO_NOT_CONTACT) &&
                lead.email.isNotBlank()
            ) {
                val reason = if (status == EmailStatus.UNSUBSCRIBED) {
                    SuppressionReason.UNSUBSCRIBED
                } else {
                    SuppressionReason.NEGATIVE_REPLY
                }
                addSuppressionEmail(lead.email, reason, "Marked from lead ${lead.businessName}")
            }
            showMessage("Updated ${lead.businessName} to ${status.label}.")
        }
    }

    // --- GMAIL SENDING & AUTOMATIC OUTREACH ENGINE ---

    fun sendEmailForLead(lead: Lead, isFollowUp: Boolean = false) {
        if (lead.id in _activeLeadIdsProcessing.value) return
        viewModelScope.launch {
            executeIndividualSend(lead, isFollowUp = isFollowUp, quiet = false)
        }
    }

    fun startAutomaticSendingQueue() {
        if (_batchProgress.value.active) {
            showMessage("Another batch task is currently running.")
            return
        }
        val cfg = settings.value
        if (!cfg.sendingEnabled) {
            showMessage("Sending is currently paused. Enable 'Master Email Sending' in Gmail Settings first.", isError = true)
            return
        }
        if (cfg.parsedSendingMode != SendingMode.AUTOMATIC) {
            showMessage("Switch Sending Mode to 'Automatic Sending' in Gmail Settings to run automatic dispatch.", isError = true)
            return
        }
        if (_gmailAccessToken.value.isNullOrBlank()) {
            showMessage("Connect & authorize Gmail OAuth 2.0 in Gmail Settings before sending.", isError = true)
            return
        }

        val queue = currentLeads.filter { lead ->
            !lead.duplicateFlag &&
                (lead.parsedEmailStatus == EmailStatus.APPROVED || lead.parsedEmailStatus == EmailStatus.DRAFT_GENERATED) &&
                !lead.emailDraft?.subject.isNullOrBlank() &&
                !lead.emailDraft?.body.isNullOrBlank()
        }

        if (queue.isEmpty()) {
            showMessage("No approved or generated emails are queued for automatic sending.")
            return
        }

        batchJob = viewModelScope.launch {
            _batchProgress.value = BatchOperationProgress(
                active = true,
                label = "Automatic Individual Gmail Outreach",
                completed = 0,
                total = queue.size,
                statusDetail = "Respecting ${cfg.sendIntervalSeconds}s interval & ${cfg.dailySendLimit}/day limit"
            )
            var sentCount = 0
            var failOrSkipCount = 0

            for ((idx, lead) in queue.withIndex()) {
                val liveCfg = settings.value
                if (!liveCfg.sendingEnabled) {
                    showMessage("Sending disabled mid-run. Stopped after $sentCount sent.")
                    break
                }
                _batchProgress.value = _batchProgress.value.copy(
                    currentItemName = lead.businessName,
                    completed = idx,
                    statusDetail = "Sending individually to ${lead.email} (${idx + 1}/${queue.size})"
                )
                val ok = executeIndividualSend(lead, isFollowUp = false, quiet = true)
                if (ok) sentCount++ else failOrSkipCount++
                _batchProgress.value = _batchProgress.value.copy(completed = idx + 1)

                if (idx < queue.lastIndex) {
                    val waitSec = liveCfg.sendIntervalSeconds.coerceIn(5L, 3600L)
                    for (rem in waitSec downTo 1L) {
                        _batchProgress.value = _batchProgress.value.copy(
                            statusDetail = "Anti-spam cooldown: next individual email in ${rem}s..."
                        )
                        delay(1000L)
                    }
                }
            }

            _batchProgress.value = BatchOperationProgress()
            showMessage(
                "Automatic outreach finished: $sentCount sent${if (failOrSkipCount > 0) ", $failOrSkipCount skipped/failed" else ""}.",
                isError = sentCount == 0 && failOrSkipCount > 0
            )
        }
    }

    private suspend fun executeIndividualSend(
        lead: Lead,
        isFollowUp: Boolean,
        quiet: Boolean
    ): Boolean {
        val cfg = settings.value
        val recipient = LeadParser.normalizeEmail(lead.email)
        val sender = cfg.connectedGmail.ifBlank { signedInEmail }
        val subject = if (isFollowUp) lead.emailDraft?.followUpSubject.orEmpty() else lead.emailDraft?.subject.orEmpty()
        val body = if (isFollowUp) lead.emailDraft?.followUpBody.orEmpty() else lead.emailDraft?.body.orEmpty()
        val emailType = if (isFollowUp) "FOLLOW_UP" else "INITIAL"

        // Safeguard 1: Master Sending Switch
        if (!cfg.sendingEnabled) {
            if (!quiet) showMessage("Sending is disabled. Enable sending in Gmail Settings first.", isError = true)
            return false
        }

        // Safeguard 2: Valid recipient email
        if (!LeadParser.isValidEmail(recipient)) {
            val err = "Blocked: invalid recipient email address (${lead.email.ifBlank { "missing" }})."
            logSendAttempt(lead, sender, subject, body, DeliveryStatus.FAILED, emailType, errorMsg = err)
            if (!quiet) showMessage(err, isError = true)
            return false
        }

        // Safeguard 3: Suppression / Unsubscribe / Negative Reply list
        val suppressedSet = currentSuppression.map { LeadParser.normalizeEmail(it.email) }.toSet()
        if (recipient in suppressedSet ||
            lead.parsedEmailStatus == EmailStatus.UNSUBSCRIBED ||
            lead.parsedEmailStatus == EmailStatus.DO_NOT_CONTACT
        ) {
            val err = "Blocked: $recipient is on your suppression / unsubscribe list."
            logSendAttempt(lead, sender, subject, body, DeliveryStatus.BLOCKED_SUPPRESSED, emailType, errorMsg = err)
            if (!quiet) showMessage(err, isError = true)
            return false
        }

        // Safeguard 4: Prevent duplicate initial sending
        val alreadySentEmails = currentLogs
            .filter { it.parsedDeliveryStatus == DeliveryStatus.SENT && it.emailType == "INITIAL" }
            .map { LeadParser.normalizeEmail(it.recipientEmail) }
            .toSet()

        if (!isFollowUp && (lead.duplicateFlag || recipient in alreadySentEmails || lead.parsedEmailStatus == EmailStatus.SENT)) {
            val err = "Blocked: an initial email was already sent to $recipient (duplicate prevention)."
            logSendAttempt(lead, sender, subject, body, DeliveryStatus.BLOCKED_DUPLICATE, emailType, errorMsg = err)
            if (!quiet) showMessage(err, isError = true)
            return false
        }

        // Safeguard 5: Daily sending limit
        val startOfTodayMs = startOfTodayMillis()
        val sentToday = currentLogs.count {
            it.parsedDeliveryStatus == DeliveryStatus.SENT &&
                (it.createdAt?.toDate()?.time ?: 0L) >= startOfTodayMs
        }
        if (sentToday >= cfg.dailySendLimit) {
            val err = "Blocked: daily sending limit (${cfg.dailySendLimit}/day) reached."
            logSendAttempt(lead, sender, subject, body, DeliveryStatus.BLOCKED_LIMIT, emailType, errorMsg = err)
            if (!quiet) showMessage(err, isError = true)
            return false
        }

        // Safeguard 6: Gmail OAuth 2.0 Access Token
        val token = _gmailAccessToken.value
        if (token.isNullOrBlank()) {
            val err = "Gmail OAuth 2.0 is not connected. Open Gmail Settings and tap Connect Gmail."
            if (!quiet) showMessage(err, isError = true)
            return false
        }

        if (subject.isBlank() || body.isBlank()) {
            val err = "Email subject and body must be generated before sending."
            if (!quiet) showMessage(err, isError = true)
            return false
        }

        _activeLeadIdsProcessing.value = _activeLeadIdsProcessing.value + lead.id
        return try {
            when (val result = gmailService.sendIndividualEmail(token, sender, recipient, subject, body)) {
                is GmailSendResult.Sent -> {
                    val now = System.currentTimeMillis()
                    val updatedDraft = (lead.emailDraft ?: LeadEmailDraft()).copy(
                        lastSentMessageId = result.messageId,
                        lastError = "",
                        sentAtEpochMs = if (!isFollowUp) now else (lead.emailDraft?.sentAtEpochMs ?: now),
                        lastFollowUpAtEpochMs = if (isFollowUp) now else (lead.emailDraft?.lastFollowUpAtEpochMs ?: 0L)
                    )
                    val newFollowUpCount = if (isFollowUp) lead.followUpCount + 1L else lead.followUpCount
                    repository.updateLeadEmail(
                        userId = currentUserId,
                        leadId = lead.id,
                        emailDraft = updatedDraft,
                        emailStatus = EmailStatus.SENT,
                        followUpCount = newFollowUpCount
                    )
                    logSendAttempt(
                        lead = lead,
                        sender = sender,
                        subject = subject,
                        body = body,
                        status = DeliveryStatus.SENT,
                        emailType = emailType,
                        gmailMessageId = result.messageId
                    )
                    if (!quiet) showMessage("Sent ${if (isFollowUp) "follow-up" else "email"} to ${lead.businessName} ($recipient).")
                    true
                }
                is GmailSendResult.Failed -> {
                    if (result.httpCode == 401) {
                        _gmailAccessToken.value = null
                    }
                    val updatedDraft = (lead.emailDraft ?: LeadEmailDraft()).copy(
                        lastError = result.errorMessage
                    )
                    val targetStatus = if (isFollowUp) lead.parsedEmailStatus else EmailStatus.FAILED
                    repository.updateLeadEmail(currentUserId, lead.id, updatedDraft, targetStatus)
                    logSendAttempt(
                        lead = lead,
                        sender = sender,
                        subject = subject,
                        body = body,
                        status = DeliveryStatus.FAILED,
                        emailType = emailType,
                        errorMsg = result.errorMessage
                    )
                    if (!quiet) showMessage(result.errorMessage, isError = true)
                    false
                }
            }
        } finally {
            _activeLeadIdsProcessing.value = _activeLeadIdsProcessing.value - lead.id
        }
    }

    private suspend fun logSendAttempt(
        lead: Lead,
        sender: String,
        subject: String,
        body: String,
        status: DeliveryStatus,
        emailType: String,
        gmailMessageId: String = "",
        errorMsg: String = ""
    ) {
        repository.appendEmailLog(
            currentUserId,
            EmailAuditLog(
                userId = currentUserId,
                leadId = lead.id,
                businessName = lead.businessName,
                recipientEmail = lead.email,
                senderEmail = sender,
                subject = subject.ifBlank { "(No Subject)" },
                bodyPreview = body.take(280),
                deliveryStatus = status.name,
                emailType = emailType,
                gmailMessageId = gmailMessageId,
                errorMessage = errorMsg
            )
        )
    }

    // --- FOLLOW-UP MANAGEMENT ---

    fun getFollowUpCandidates(
        leads: List<Lead>,
        suppressed: List<SuppressionEntry>,
        daysThreshold: Long
    ): List<Lead> {
        val suppressedSet = suppressed.map { LeadParser.normalizeEmail(it.email) }.toSet()
        return computeFollowUpCandidates(leads, suppressedSet, daysThreshold)
    }

    private fun computeFollowUpCandidates(
        leads: List<Lead>,
        suppressedEmails: Set<String>,
        daysThreshold: Long
    ): List<Lead> {
        val now = System.currentTimeMillis()
        val thresholdMs = daysThreshold.coerceAtLeast(1L) * 24L * 60L * 60L * 1000L
        return leads.filter { lead ->
            val normEmail = LeadParser.normalizeEmail(lead.email)
            val eligibleStatus = lead.parsedEmailStatus == EmailStatus.SENT
            val notSuppressed = normEmail.isNotBlank() && normEmail !in suppressedEmails
            val lastContact = maxOf(
                lead.emailDraft?.lastFollowUpAtEpochMs ?: 0L,
                lead.emailDraft?.sentAtEpochMs ?: 0L
            )
            eligibleStatus && notSuppressed && lastContact > 0L && (now - lastContact) >= thresholdMs
        }
    }

    fun generateFollowUpForLead(lead: Lead) {
        if (lead.id in _activeLeadIdsProcessing.value) return
        val normEmail = LeadParser.normalizeEmail(lead.email)
        val suppressedSet = currentSuppression.map { LeadParser.normalizeEmail(it.email) }.toSet()
        if (normEmail in suppressedSet ||
            lead.parsedEmailStatus == EmailStatus.UNSUBSCRIBED ||
            lead.parsedEmailStatus == EmailStatus.DO_NOT_CONTACT
        ) {
            showMessage("Cannot generate follow-up for suppressed or unsubscribed contact.", isError = true)
            return
        }

        viewModelScope.launch {
            _activeLeadIdsProcessing.value = _activeLeadIdsProcessing.value + lead.id
            try {
                val lastContact = maxOf(
                    lead.emailDraft?.lastFollowUpAtEpochMs ?: 0L,
                    lead.emailDraft?.sentAtEpochMs ?: 0L
                )
                val daysElapsed = if (lastContact > 0L) {
                    ((System.currentTimeMillis() - lastContact) / (24L * 60L * 60L * 1000L)).coerceAtLeast(1L)
                } else {
                    settings.value.followUpAfterDays
                }

                val result = geminiService.generateFollowUpEmail(lead, settings.value, daysElapsed)
                val updatedDraft = (lead.emailDraft ?: LeadEmailDraft()).copy(
                    followUpSubject = result.subject,
                    followUpBody = result.body,
                    lastError = ""
                )
                repository.updateLeadEmail(currentUserId, lead.id, updatedDraft, lead.parsedEmailStatus).fold(
                    onSuccess = { showMessage("Generated follow-up email for ${lead.businessName}.") },
                    onFailure = { e -> showMessage("Failed to save follow-up: ${e.localizedMessage}", isError = true) }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Follow-up generation failed", e)
                showMessage("Follow-up generation failed: ${e.localizedMessage}", isError = true)
            } finally {
                _activeLeadIdsProcessing.value = _activeLeadIdsProcessing.value - lead.id
            }
        }
    }

    fun saveFollowUpDraft(lead: Lead, subject: String, body: String) {
        viewModelScope.launch {
            val updatedDraft = (lead.emailDraft ?: LeadEmailDraft()).copy(
                followUpSubject = subject.trim(),
                followUpBody = body.trim()
            )
            repository.updateLeadEmail(currentUserId, lead.id, updatedDraft, lead.parsedEmailStatus).fold(
                onSuccess = { showMessage("Saved follow-up draft for ${lead.businessName}.") },
                onFailure = { e -> showMessage("Failed saving follow-up: ${e.localizedMessage}", isError = true) }
            )
        }
    }

    // --- SUPPRESSION LIST & SETTINGS ---

    fun addSuppressionEmail(email: String, reason: SuppressionReason, notes: String = "") {
        val norm = LeadParser.normalizeEmail(email)
        if (!LeadParser.isValidEmail(norm)) {
            showMessage("Enter a valid email address to suppress.", isError = true)
            return
        }
        if (currentSuppression.any { LeadParser.normalizeEmail(it.email) == norm }) {
            showMessage("$norm is already on the suppression list.")
            return
        }
        viewModelScope.launch {
            repository.addSuppressionEntry(
                currentUserId,
                SuppressionEntry(email = norm, reason = reason.name, notes = notes)
            ).fold(
                onSuccess = { showMessage("Added $norm to suppression list.") },
                onFailure = { e -> showMessage("Failed to add suppression: ${e.localizedMessage}", isError = true) }
            )
        }
    }

    fun removeSuppressionEntry(entry: SuppressionEntry) {
        viewModelScope.launch {
            repository.removeSuppressionEntry(currentUserId, entry.id).fold(
                onSuccess = { showMessage("Removed ${entry.email} from suppression list.") },
                onFailure = { e -> showMessage("Remove failed: ${e.localizedMessage}", isError = true) }
            )
        }
    }

    fun updateSettings(updated: OutreachSettings) {
        viewModelScope.launch {
            repository.saveSettings(
                userId = currentUserId,
                settings = updated.copy(userId = currentUserId),
                existsInFirestore = hasRemoteSettings
            ).fold(
                onSuccess = { showMessage("Outreach settings saved.") },
                onFailure = { e -> showMessage("Failed to save settings: ${e.localizedMessage}", isError = true) }
            )
        }
    }

    private fun startOfTodayMillis(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
