package com.example.ui.navigation

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Api
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Drafts
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.ScheduleSend
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.auth.GmailAuthOutcome
import com.example.data.auth.GmailOAuthHelper
import com.example.data.auth.signOut
import com.example.data.model.Lead
import com.example.data.repository.OutreachRepository
import com.example.data.service.GeminiOutreachService
import com.example.data.service.GmailSenderService
import com.example.data.service.PlacesResearchService
import com.example.ui.screens.AiResearchScreen
import com.example.ui.screens.ApiSettingsScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.EmailEditorDialog
import com.example.ui.screens.FollowUpsScreen
import com.example.ui.screens.GeneratedEmailsScreen
import com.example.ui.screens.GmailSettingsScreen
import com.example.ui.screens.ImportLeadsScreen
import com.example.ui.screens.LeadsScreen
import com.example.ui.screens.SentEmailsScreen
import com.example.ui.viewmodel.OutreachViewModel
import com.example.ui.viewmodel.StreamState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

enum class AppDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    DASHBOARD("dashboard", "Dashboard", Icons.Default.Dashboard),
    ALL_LEADS("all_leads", "All Leads", Icons.Default.Group),
    IMPORT_LEADS("import_leads", "Import Leads", Icons.Default.UploadFile),
    AI_RESEARCH("ai_research", "AI Research", Icons.Default.AutoAwesome),
    GENERATED_EMAILS("generated_emails", "Generated Emails", Icons.Default.Drafts),
    SENT_EMAILS("sent_emails", "Sent Emails", Icons.Default.MarkEmailRead),
    FOLLOW_UPS("follow_ups", "Follow-ups", Icons.Default.ScheduleSend),
    GMAIL_SETTINGS("gmail_settings", "Gmail Settings", Icons.Default.MailOutline),
    API_SETTINGS("api_settings", "API Settings", Icons.Default.Api)
}

@Composable
fun LeadPulseRoot(
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedWorkspace(
                currentUserId = user.uid,
                userEmail = user.email.orEmpty(),
                userDisplayName = user.displayName.orEmpty(),
                isDarkTheme = isDarkTheme,
                onToggleTheme = onToggleTheme
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedWorkspace(
    currentUserId: String,
    userEmail: String,
    userDisplayName: String,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: OutreachViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                OutreachViewModel(
                    repository = OutreachRepository(db),
                    placesService = PlacesResearchService(),
                    geminiService = GeminiOutreachService(),
                    gmailService = GmailSenderService(),
                    currentUserId = currentUserId,
                    signedInEmail = userEmail,
                    signedInDisplayName = userDisplayName
                )
            }
        }
    )

    val leadsStream by viewModel.leadsState.collectAsStateWithLifecycle()
    val logsStream by viewModel.emailLogsState.collectAsStateWithLifecycle()
    val suppressionStream by viewModel.suppressionState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val stats by viewModel.dashboardStats.collectAsStateWithLifecycle()
    val gmailAuthorized by viewModel.gmailAuthorized.collectAsStateWithLifecycle()
    val processingIds by viewModel.activeLeadIdsProcessing.collectAsStateWithLifecycle()
    val batchProgress by viewModel.batchProgress.collectAsStateWithLifecycle()
    val banner by viewModel.banner.collectAsStateWithLifecycle()

    val leads = (leadsStream as? StreamState.Success)?.data.orEmpty()
    val logs = (logsStream as? StreamState.Success)?.data.orEmpty()
    val suppressed = (suppressionStream as? StreamState.Success)?.data.orEmpty()

    var currentDestination by remember { mutableStateOf(AppDestination.DASHBOARD) }
    var editingLeadId by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    // Back press returns to Dashboard from any secondary screen
    BackHandler(enabled = currentDestination != AppDestination.DASHBOARD) {
        currentDestination = AppDestination.DASHBOARD
    }

    // Gmail OAuth 2.0 Consent Launcher
    val gmailConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            when (val outcome = GmailOAuthHelper.extractTokenFromConsentResult(context, result.data)) {
                is GmailAuthOutcome.Authorized -> viewModel.setGmailAccessToken(outcome.accessToken, userEmail)
                is GmailAuthOutcome.Error -> viewModel.showMessage(outcome.message, isError = true)
                is GmailAuthOutcome.NeedsConsent -> Unit
            }
        } else {
            viewModel.showMessage("Gmail OAuth authorization was cancelled.", isError = true)
        }
    }

    val startGmailOAuth: () -> Unit = {
        scope.launch {
            when (val outcome = GmailOAuthHelper.requestGmailSendAuthorization(context)) {
                is GmailAuthOutcome.Authorized -> viewModel.setGmailAccessToken(outcome.accessToken, userEmail)
                is GmailAuthOutcome.NeedsConsent -> {
                    gmailConsentLauncher.launch(IntentSenderRequest.Builder(outcome.intentSender).build())
                }
                is GmailAuthOutcome.Error -> viewModel.showMessage(outcome.message, isError = true)
            }
        }
    }

    LaunchedEffect(banner?.timestampMs) {
        banner?.let { currentBanner ->
            snackbarHostState.showSnackbar(currentBanner.message)
            viewModel.clearBanner()
        }
    }

    LaunchedEffect(leadsStream) {
        if (leadsStream is StreamState.Error) {
            viewModel.showMessage((leadsStream as StreamState.Error).message, isError = true)
        }
    }

    val drawerContent: @Composable (onSelect: (AppDestination) -> Unit) -> Unit = { onSelect ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.leadpulse_icon_fg_1796477656692),
                    contentDescription = "LeadPulse logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Column {
                    Text("LeadPulse", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = userEmail.ifBlank { "Signed in" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))

            AppDestination.entries.forEach { dest ->
                val badgeText = when (dest) {
                    AppDestination.ALL_LEADS -> stats.totalLeads.takeIf { it > 0 }?.toString()
                    AppDestination.GENERATED_EMAILS -> stats.emailsGenerated.takeIf { it > 0 }?.toString()
                    AppDestination.FOLLOW_UPS -> stats.followUpsDue.takeIf { it > 0 }?.toString()
                    else -> null
                }
                NavigationDrawerItem(
                    label = { Text(dest.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    icon = { Icon(dest.icon, contentDescription = dest.label) },
                    badge = badgeText?.let { { Text(it, style = MaterialTheme.typography.labelSmall) } },
                    selected = currentDestination == dest,
                    onClick = { onSelect(dest) },
                    modifier = Modifier
                        .padding(vertical = 2.dp)
                        .testTag("nav_${dest.route}"),
                    colors = NavigationDrawerItemDefaults.colors()
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))

            NavigationDrawerItem(
                label = { Text(if (isDarkTheme) "Switch to Light Mode" else "Switch to Dark Mode") },
                icon = {
                    Icon(
                        if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                        contentDescription = "Toggle theme"
                    )
                },
                selected = false,
                onClick = onToggleTheme,
                modifier = Modifier.testTag("drawer_theme_toggle")
            )
            NavigationDrawerItem(
                label = { Text("Sign Out") },
                icon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out") },
                selected = false,
                onClick = { signOut(credentialManager, scope) },
                modifier = Modifier.testTag("drawer_sign_out")
            )
        }
    }

    val screenContent: @Composable (Modifier) -> Unit = { contentModifier ->
        Box(modifier = contentModifier.fillMaxSize()) {
            when (currentDestination) {
                AppDestination.DASHBOARD -> DashboardScreen(
                    stats = stats,
                    settings = settings,
                    gmailAuthorized = gmailAuthorized,
                    placesConfigured = viewModel.isPlacesApiConfigured,
                    recentLogs = logs,
                    batchProgress = batchProgress,
                    onNavigateToImport = { currentDestination = AppDestination.IMPORT_LEADS },
                    onNavigateToResearch = { currentDestination = AppDestination.AI_RESEARCH },
                    onNavigateToFollowUps = { currentDestination = AppDestination.FOLLOW_UPS },
                    onNavigateToGmailSettings = { currentDestination = AppDestination.GMAIL_SETTINGS },
                    onAnalyzeAllPending = { viewModel.analyzeAllPendingLeads() },
                    onStartAutoSend = { viewModel.startAutomaticSendingQueue() },
                    onStopBatch = { viewModel.cancelActiveBatch() },
                    onLoadSampleLeads = { viewModel.loadDemoSampleLeads() }
                )

                AppDestination.ALL_LEADS -> LeadsScreen(
                    leads = leads,
                    processingLeadIds = processingIds,
                    onAnalyzeLead = { viewModel.analyzeLead(it) },
                    onOpenEmailEditor = { editingLeadId = it.id },
                    onSendEmail = { viewModel.sendEmailForLead(it) },
                    onDeleteLead = { viewModel.deleteLead(it) },
                    onNavigateToImport = { currentDestination = AppDestination.IMPORT_LEADS },
                    onLoadSampleLeads = { viewModel.loadDemoSampleLeads() }
                )

                AppDestination.IMPORT_LEADS -> ImportLeadsScreen(
                    onAddSingleLead = { name, email, phone, web, addr, loc, cat ->
                        viewModel.addSingleLead(name, email, phone, web, addr, loc, cat)
                    },
                    onImportPastedText = { viewModel.importPastedLeads(it) },
                    onImportFile = { uri, fileName -> viewModel.importFileLeads(context, uri, fileName) },
                    onLoadSampleLeads = { viewModel.loadDemoSampleLeads() }
                )

                AppDestination.AI_RESEARCH -> AiResearchScreen(
                    leads = leads,
                    processingLeadIds = processingIds,
                    batchProgress = batchProgress,
                    placesConfigured = viewModel.isPlacesApiConfigured,
                    analyzeWebsitesEnabled = settings.analyzeWebsitesEnabled,
                    onAnalyzeLead = { viewModel.analyzeLead(it) },
                    onAnalyzeAllPending = { viewModel.analyzeAllPendingLeads() },
                    onStopBatch = { viewModel.cancelActiveBatch() },
                    onOpenEmailEditor = { editingLeadId = it.id },
                    onNavigateToImport = { currentDestination = AppDestination.IMPORT_LEADS },
                    onNavigateToApiSettings = { currentDestination = AppDestination.API_SETTINGS }
                )

                AppDestination.GENERATED_EMAILS -> GeneratedEmailsScreen(
                    leads = leads,
                    settings = settings,
                    processingLeadIds = processingIds,
                    batchProgress = batchProgress,
                    onOpenEditor = { editingLeadId = it.id },
                    onApprove = { viewModel.approveLeadEmail(it) },
                    onSend = { viewModel.sendEmailForLead(it) },
                    onStartAutoSend = { viewModel.startAutomaticSendingQueue() },
                    onStopBatch = { viewModel.cancelActiveBatch() },
                    onNavigateToResearch = { currentDestination = AppDestination.AI_RESEARCH }
                )

                AppDestination.SENT_EMAILS -> SentEmailsScreen(
                    logs = logs,
                    leads = leads,
                    onMarkLeadStatus = { lead, status -> viewModel.markLeadStatus(lead, status) }
                )

                AppDestination.FOLLOW_UPS -> FollowUpsScreen(
                    leads = leads,
                    suppressed = suppressed,
                    settings = settings,
                    processingLeadIds = processingIds,
                    dueCandidates = viewModel.getFollowUpCandidates(leads, suppressed, settings.followUpAfterDays),
                    onGenerateFollowUp = { viewModel.generateFollowUpForLead(it) },
                    onSaveFollowUpDraft = { lead, subj, body -> viewModel.saveFollowUpDraft(lead, subj, body) },
                    onSendFollowUp = { viewModel.sendEmailForLead(it, isFollowUp = true) },
                    onMarkLeadStatus = { lead, status -> viewModel.markLeadStatus(lead, status) }
                )

                AppDestination.GMAIL_SETTINGS -> GmailSettingsScreen(
                    settings = settings,
                    signedInEmail = userEmail,
                    gmailAuthorized = gmailAuthorized,
                    suppressionList = suppressed,
                    onAuthorizeGmail = startGmailOAuth,
                    onDisconnectGmail = { viewModel.setGmailAccessToken(null) },
                    onSaveSettings = { viewModel.updateSettings(it) },
                    onStartAutoSend = { viewModel.startAutomaticSendingQueue() },
                    onAddSuppression = { email, reason, notes ->
                        viewModel.addSuppressionEmail(email, reason, notes)
                    },
                    onRemoveSuppression = { viewModel.removeSuppressionEntry(it) }
                )

                AppDestination.API_SETTINGS -> ApiSettingsScreen(
                    settings = settings,
                    placesConfigured = viewModel.isPlacesApiConfigured,
                    gmailAuthorized = gmailAuthorized,
                    onSaveSettings = { viewModel.updateSettings(it) }
                )
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 840.dp

        if (isExpanded) {
            PermanentNavigationDrawer(
                drawerContent = {
                    PermanentDrawerSheet(modifier = Modifier.width(260.dp)) {
                        drawerContent { currentDestination = it }
                    }
                }
            ) {
                Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        TopAppBar(
                            title = { Text(currentDestination.label) },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            actions = {
                                IconButton(
                                    onClick = onToggleTheme,
                                    modifier = Modifier.testTag("topbar_theme_toggle")
                                ) {
                                    Icon(
                                        if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                        contentDescription = "Toggle theme"
                                    )
                                }
                            }
                        )
                    },
                    snackbarHost = {
                        SnackbarHost(snackbarHostState) { data ->
                            Snackbar(snackbarData = data)
                        }
                    }
                ) { innerPadding ->
                    screenContent(Modifier.padding(innerPadding))
                }
            }
        } else {
            val bottomShortcuts = listOf(
                AppDestination.DASHBOARD,
                AppDestination.ALL_LEADS,
                AppDestination.AI_RESEARCH,
                AppDestination.GENERATED_EMAILS
            )

            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(modifier = Modifier.width(280.dp)) {
                        drawerContent { dest ->
                            currentDestination = dest
                            scope.launch { drawerState.close() }
                        }
                    }
                }
            ) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            navigationIcon = {
                                IconButton(
                                    onClick = { scope.launch { drawerState.open() } },
                                    modifier = Modifier.testTag("open_sidebar_button")
                                ) {
                                    Icon(Icons.Default.Menu, contentDescription = "Open navigation menu")
                                }
                            },
                            title = {
                                Text(
                                    text = currentDestination.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            actions = {
                                IconButton(
                                    onClick = onToggleTheme,
                                    modifier = Modifier.testTag("topbar_theme_toggle")
                                ) {
                                    Icon(
                                        if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                        contentDescription = "Toggle theme"
                                    )
                                }
                            }
                        )
                    },
                    bottomBar = {
                        NavigationBar {
                            bottomShortcuts.forEach { dest ->
                                NavigationBarItem(
                                    selected = currentDestination == dest,
                                    onClick = { currentDestination = dest },
                                    icon = { Icon(dest.icon, contentDescription = dest.label) },
                                    label = {
                                        Text(
                                            text = when (dest) {
                                                AppDestination.GENERATED_EMAILS -> "Emails"
                                                AppDestination.AI_RESEARCH -> "Research"
                                                AppDestination.ALL_LEADS -> "Leads"
                                                else -> dest.label
                                            },
                                            maxLines = 1
                                        )
                                    },
                                    modifier = Modifier.testTag("bottom_nav_${dest.route}")
                                )
                            }
                        }
                    },
                    snackbarHost = {
                        SnackbarHost(snackbarHostState) { data ->
                            Snackbar(snackbarData = data)
                        }
                    }
                ) { innerPadding ->
                    screenContent(Modifier.padding(innerPadding))
                }
            }
        }
    }

    // Global Email Preview & Editor Dialog
    editingLeadId?.let { leadId ->
        val lead: Lead? = leads.firstOrNull { it.id == leadId }
        if (lead != null) {
            EmailEditorDialog(
                lead = lead,
                isProcessing = lead.id in processingIds,
                onDismiss = { editingLeadId = null },
                onSave = { subj, body, approve -> viewModel.saveEditedEmail(lead, subj, body, approve) },
                onRegenerate = { angle -> viewModel.regenerateEmail(lead, angle) },
                onSendNow = { viewModel.sendEmailForLead(lead) },
                onCopiedNotice = { viewModel.showMessage(it) }
            )
        } else {
            editingLeadId = null
        }
    }
}
