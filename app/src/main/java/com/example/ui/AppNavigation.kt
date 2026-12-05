package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ai.BotAiEngine
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.BotEngineCache
import com.example.data.BotRepository
import com.example.ui.components.FreeForeverBadge
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BotEditorScreen
import com.example.ui.screens.BotsDashboardScreen
import com.example.ui.screens.LogsScreen
import com.example.ui.screens.SimulatorScreen
import com.example.ui.screens.TemplatesScreen
import com.example.viewmodel.BotForgeViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

const val ROUTE_BOTS = "bots"
const val ROUTE_TEMPLATES = "templates"
const val ROUTE_SIMULATOR = "simulator"
const val ROUTE_LOGS = "logs"
const val ROUTE_EDITOR = "editor"

private data class TopLevelDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val topLevelDestinations = listOf(
    TopLevelDestination(ROUTE_BOTS, "Bots", Icons.Rounded.SmartToy, Icons.Outlined.SmartToy),
    TopLevelDestination(ROUTE_TEMPLATES, "Templates", Icons.Rounded.AutoAwesomeMosaic, Icons.Outlined.AutoAwesomeMosaic),
    TopLevelDestination(ROUTE_SIMULATOR, "Simulator", Icons.Rounded.PlayCircle, Icons.Outlined.PlayCircle),
    TopLevelDestination(ROUTE_LOGS, "Activity", Icons.Rounded.History, Icons.Outlined.History)
)

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen()
    } else {
        val uid = user.uid
        key(uid) {
            val viewModel: BotForgeViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        BotForgeViewModel(
                            repository = BotRepository(db, Firebase.auth),
                            aiEngine = BotAiEngine(),
                            engineCache = BotEngineCache(app),
                            currentUserId = uid
                        )
                    }
                }
            )
            BotForgeMainShell(viewModel = viewModel)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotForgeMainShell(viewModel: BotForgeViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val botsState by viewModel.botsState.collectAsStateWithLifecycle()
    val logsState by viewModel.logsState.collectAsStateWithLifecycle()
    val masterEngineEnabled by viewModel.masterEngineEnabled.collectAsStateWithLifecycle()
    val aiArchitectState by viewModel.aiArchitectState.collectAsStateWithLifecycle()
    val simulatorMessages by viewModel.simulatorMessages.collectAsStateWithLifecycle()
    val isSimulating by viewModel.isSimulating.collectAsStateWithLifecycle()
    val simulatorError by viewModel.simulatorError.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    var simulatorBotId by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val isEditorScreen = currentRoute?.startsWith(ROUTE_EDITOR) == true

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.navigationBars,
            topBar = {
                if (!isEditorScreen) {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "BotForge",
                                    fontWeight = FontWeight.Bold
                                )
                                FreeForeverBadge(modifier = Modifier.padding(start = 10.dp))
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = {
                                    signOut(credentialManager = credentialManager, scope = scope)
                                },
                                modifier = Modifier.testTag("sign_out_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = "Sign out"
                                )
                            }
                        }
                    )
                }
            },
            bottomBar = {
                if (!useNavRail && !isEditorScreen) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        topLevelDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) }
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (currentRoute == ROUTE_BOTS) {
                    ExtendedFloatingActionButton(
                        onClick = { navController.navigate("$ROUTE_EDITOR/new") },
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        text = { Text("Create Bot") },
                        modifier = Modifier.testTag("create_bot_fab")
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail && !isEditorScreen) {
                    NavigationRail {
                        topLevelDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_BOTS,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 840.dp)
                    ) {
                        composable(ROUTE_BOTS) {
                            BotsDashboardScreen(
                                botsState = botsState,
                                masterEngineEnabled = masterEngineEnabled,
                                onToggleMasterEngine = viewModel::setMasterEngineEnabled,
                                onToggleBotActive = viewModel::toggleBotActive,
                                onCreateBotClick = { navController.navigate("$ROUTE_EDITOR/new") },
                                onBrowseTemplatesClick = {
                                    navController.navigate(ROUTE_TEMPLATES) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                onEditBotClick = { bot -> navController.navigate("$ROUTE_EDITOR/${bot.id}") },
                                onDuplicateBotClick = viewModel::duplicateBot,
                                onDeleteBotClick = viewModel::deleteBot,
                                onTestBotClick = { bot ->
                                    simulatorBotId = bot.id
                                    navController.navigate(ROUTE_SIMULATOR) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            )
                        }

                        composable(ROUTE_TEMPLATES) {
                            TemplatesScreen(
                                isInstalling = isSaving,
                                onInstallTemplate = { template ->
                                    viewModel.installTemplate(template) {
                                        navController.navigate(ROUTE_BOTS) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                }
                            )
                        }

                        composable(ROUTE_SIMULATOR) {
                            SimulatorScreen(
                                botsState = botsState,
                                initialBotId = simulatorBotId,
                                messages = simulatorMessages,
                                isSimulating = isSimulating,
                                simulatorError = simulatorError,
                                onSendMessage = viewModel::sendSimulatedMessage,
                                onClearChat = viewModel::clearSimulatorChat
                            )
                        }

                        composable(ROUTE_LOGS) {
                            LogsScreen(
                                logsState = logsState,
                                onDeleteLog = viewModel::deleteLog
                            )
                        }

                        composable(
                            route = "$ROUTE_EDITOR/{botId}",
                            arguments = listOf(navArgument("botId") { type = NavType.StringType })
                        ) { entry ->
                            val botIdArg = entry.arguments?.getString("botId") ?: "new"
                            val existingBot = if (botIdArg == "new") {
                                null
                            } else {
                                (botsState as? UiState.Success)?.data?.firstOrNull { it.id == botIdArg }
                            }
                            BotEditorScreen(
                                existingBot = existingBot,
                                isSaving = isSaving,
                                aiArchitectState = aiArchitectState,
                                onGenerateWithAi = viewModel::generateBotWithAi,
                                onResetAiArchitect = viewModel::resetAiArchitect,
                                onSaveBot = { bot ->
                                    viewModel.saveBot(bot) {
                                        navController.popBackStack()
                                    }
                                },
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}
