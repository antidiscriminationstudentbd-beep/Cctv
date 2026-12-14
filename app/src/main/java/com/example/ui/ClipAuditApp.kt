package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.SavedSearch
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SavedSearch
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.auth.signOutUser
import com.example.data.local.PreferencesManager
import com.example.data.remote.FirestoreAuditRepository
import com.example.model.AppLanguage
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.InspectScreen
import com.example.ui.screens.ReportDetailScreen
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

const val ROUTE_INSPECT = "inspect"
const val ROUTE_HISTORY = "history"
const val ROUTE_REPORT = "report/{reportId}"

@Composable
fun ClipAuditRoot(
    sharedText: String?,
    onSharedTextConsumed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferencesManager = remember(context) { PreferencesManager(context.applicationContext) }
    val preAuthLanguage by preferencesManager.languageFlow.collectAsStateWithLifecycle(
        initialValue = AppLanguage.BENGALI
    )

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
        AuthScreen(
            language = preAuthLanguage,
            onToggleLanguage = {
                val next = if (preAuthLanguage == AppLanguage.BENGALI) {
                    AppLanguage.ENGLISH
                } else {
                    AppLanguage.BENGALI
                }
                scope.launch { preferencesManager.setLanguage(next) }
            },
            onAuthSuccess = {
                currentUser = Firebase.auth.currentUser
            },
            modifier = modifier
        )
    } else {
        val uid = user.uid
        val displayName = user.displayName ?: user.email ?: "ClipAudit User"
        key(uid) {
            val auditViewModel: AuditViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        AuditViewModel(
                            repository = FirestoreAuditRepository(db),
                            preferencesManager = PreferencesManager(app.applicationContext),
                            currentUserId = uid,
                            userDisplayName = displayName
                        )
                    }
                }
            )

            LaunchedEffect(sharedText) {
                if (!sharedText.isNullOrBlank()) {
                    auditViewModel.onIncomingSharedText(sharedText)
                    onSharedTextConsumed()
                }
            }

            ClipAuditApp(
                viewModel = auditViewModel,
                onSignOut = {
                    val credentialManager = CredentialManager.create(context)
                    signOutUser(credentialManager, scope)
                },
                modifier = modifier
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClipAuditApp(
    viewModel: AuditViewModel,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val historyUiState by viewModel.historyState.collectAsStateWithLifecycle()
    val followUpMap by viewModel.followUpByReportId.collectAsStateWithLifecycle()

    val strings = remember(uiState.language) { stringsFor(uiState.language) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val isTopLevelRoute = currentRoute == ROUTE_INSPECT || currentRoute == ROUTE_HISTORY

    val history = (historyUiState as? HistoryUiState.Success)?.items.orEmpty()

    LaunchedEffect(historyUiState) {
        val err = historyUiState as? HistoryUiState.Error
        if (err != null) {
            snackbarHostState.showSnackbar(err.message)
        }
    }

    LaunchedEffect(uiState.analysisState) {
        val success = uiState.analysisState as? AnalysisUiState.Success
        if (success != null) {
            viewModel.consumeNavigationSuccess()
            navController.navigate("report/${success.reportId}")
        }
    }

    val filteredHistory = remember(history, uiState.historySearchQuery, uiState.historyFilter) {
        viewModel.filterHistory(history, uiState.historySearchQuery, uiState.historyFilter)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            topBar = {
                if (isTopLevelRoute) {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Shield,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = strings.appTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = strings.appSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        },
                        actions = {
                            Surface(
                                onClick = { viewModel.toggleLanguage() },
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("language_toggle_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Translate,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (uiState.language == AppLanguage.BENGALI) "বাং / EN" else "EN / বাং",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                            IconButton(
                                onClick = onSignOut,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("sign_out_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Logout,
                                    contentDescription = stringResource(R.string.cd_sign_out)
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        )
                    )
                }
            },
            bottomBar = {
                if (isTopLevelRoute && !useNavigationRail) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = currentRoute == ROUTE_INSPECT,
                            onClick = {
                                navController.navigate(ROUTE_INSPECT) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_INSPECT) {
                                        Icons.Rounded.SavedSearch
                                    } else {
                                        Icons.Outlined.SavedSearch
                                    },
                                    contentDescription = strings.navInspect
                                )
                            },
                            label = { Text(strings.navInspect) },
                            modifier = Modifier.testTag("nav_inspect_tab")
                        )
                        NavigationBarItem(
                            selected = currentRoute == ROUTE_HISTORY,
                            onClick = {
                                navController.navigate(ROUTE_HISTORY) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_HISTORY) {
                                        Icons.Rounded.History
                                    } else {
                                        Icons.Outlined.History
                                    },
                                    contentDescription = strings.navHistory
                                )
                            },
                            label = { Text(strings.navHistory) },
                            modifier = Modifier.testTag("nav_history_tab")
                        )
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isTopLevelRoute && useNavigationRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        Spacer(modifier = Modifier.weight(0.1f))
                        NavigationRailItem(
                            selected = currentRoute == ROUTE_INSPECT,
                            onClick = {
                                navController.navigate(ROUTE_INSPECT) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_INSPECT) {
                                        Icons.Rounded.SavedSearch
                                    } else {
                                        Icons.Outlined.SavedSearch
                                    },
                                    contentDescription = strings.navInspect
                                )
                            },
                            label = { Text(strings.navInspect) }
                        )
                        NavigationRailItem(
                            selected = currentRoute == ROUTE_HISTORY,
                            onClick = {
                                navController.navigate(ROUTE_HISTORY) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_HISTORY) {
                                        Icons.Rounded.History
                                    } else {
                                        Icons.Outlined.History
                                    },
                                    contentDescription = strings.navHistory
                                )
                            },
                            label = { Text(strings.navHistory) }
                        )
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_INSPECT,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 840.dp)
                    ) {
                        composable(ROUTE_INSPECT) {
                            InspectScreen(
                                uiState = uiState,
                                recentHistory = history,
                                strings = strings,
                                onUrlChange = viewModel::onUrlInputChange,
                                onApplySample = viewModel::applySampleLink,
                                onFocusSelected = viewModel::onFocusSelected,
                                onAnalyzeClick = viewModel::analyzeCurrentUrl,
                                onShowClipboardError = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                },
                                onReportClick = { id ->
                                    navController.navigate("report/$id")
                                },
                                onDeleteReport = { id ->
                                    viewModel.deleteReport(id) { err ->
                                        scope.launch { snackbarHostState.showSnackbar(err) }
                                    }
                                },
                                onViewAllHistory = {
                                    navController.navigate(ROUTE_HISTORY) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            )
                        }

                        composable(ROUTE_HISTORY) {
                            HistoryScreen(
                                itemsList = filteredHistory,
                                searchQuery = uiState.historySearchQuery,
                                activeFilter = uiState.historyFilter,
                                strings = strings,
                                onSearchChange = viewModel::onHistorySearchChange,
                                onFilterChange = viewModel::onHistoryFilterChange,
                                onReportClick = { id ->
                                    navController.navigate("report/$id")
                                },
                                onDeleteReport = { id ->
                                    viewModel.deleteReport(id) { err ->
                                        scope.launch { snackbarHostState.showSnackbar(err) }
                                    }
                                },
                                onClearAll = {
                                    viewModel.clearHistory { err ->
                                        scope.launch { snackbarHostState.showSnackbar(err) }
                                    }
                                }
                            )
                        }

                        composable(
                            route = ROUTE_REPORT,
                            arguments = listOf(navArgument("reportId") { type = NavType.StringType })
                        ) { backStackEntry ->
                            val reportId = backStackEntry.arguments?.getString("reportId").orEmpty()
                            val reportFlow = remember(reportId) { viewModel.observeReport(reportId) }
                            val report by reportFlow.collectAsStateWithLifecycle(initialValue = null)
                            val followUpState = followUpMap[reportId] ?: FollowUpState()

                            ReportDetailScreen(
                                report = report,
                                followUpState = followUpState,
                                strings = strings,
                                onBack = { navController.popBackStack() },
                                onAskFollowUp = viewModel::askFollowUp
                            )
                        }
                    }
                }
            }
        }
    }
}
