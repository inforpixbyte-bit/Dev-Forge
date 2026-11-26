package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.ai.AiStudioRepository
import com.example.data.board.OfflineFirstKanbanRepository
import com.example.data.cloud.FirestoreWorkspaceRepository
import com.example.data.local.AppDatabase
import com.example.data.remote.PackageSearchRepository
import com.example.firebase.attemptAutoSignIn
import com.example.firebase.authStateFlow
import com.example.firebase.signOut
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CloudScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.KanbanBoard
import com.example.ui.screens.StudioScreen
import com.example.viewmodel.CloudViewModel
import com.example.viewmodel.DiscoverViewModel
import com.example.viewmodel.StudioViewModel
import com.example.viewmodel.TaskViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

const val ROUTE_DISCOVER = "discover"
const val ROUTE_STUDIO = "studio"
const val ROUTE_BOARD = "board"
const val ROUTE_CLOUD = "cloud"

private data class TopDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TOP_DESTINATIONS = listOf(
    TopDestination(ROUTE_DISCOVER, R.string.nav_discover, Icons.Filled.Explore, Icons.Outlined.Explore, "nav_discover"),
    TopDestination(ROUTE_STUDIO, R.string.nav_studio, Icons.Filled.Code, Icons.Outlined.Code, "nav_studio"),
    TopDestination(ROUTE_BOARD, R.string.nav_board, Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_board"),
    TopDestination(ROUTE_CLOUD, R.string.nav_cloud, Icons.Filled.Cloud, Icons.Outlined.Cloud, "nav_cloud")
)

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {},
            onUnauthenticated = {},
            scope = scope
        )
    }

    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            MainWorkspaceShell(
                currentUserId = user.uid,
                userEmail = user.email.orEmpty(),
                onSignOut = {
                    signOut(credentialManager = credentialManager, scope = scope)
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainWorkspaceShell(
    currentUserId: String,
    userEmail: String,
    onSignOut: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    val discoverViewModel: DiscoverViewModel = viewModel(
        key = "discover_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                DiscoverViewModel(
                    packageRepo = PackageSearchRepository(app),
                    aiRepo = AiStudioRepository(),
                    cloudRepo = FirestoreWorkspaceRepository(db)
                )
            }
        }
    )

    val studioViewModel: StudioViewModel = viewModel(
        key = "studio_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                StudioViewModel(
                    cloudRepo = FirestoreWorkspaceRepository(db),
                    aiRepo = AiStudioRepository(),
                    packageRepo = PackageSearchRepository(app),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val taskViewModel: TaskViewModel = viewModel(key = "board_$currentUserId")
    LaunchedEffect(currentUserId) {
        val db = FirebaseFirestore.getInstance(
            navController.context.getString(R.string.firestore_database_id)
        )
        taskViewModel.bindUserSession(
            userId = currentUserId,
            cloudRepo = FirestoreWorkspaceRepository(db)
        )
    }

    val cloudViewModel: CloudViewModel = viewModel(
        key = "cloud_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                CloudViewModel(
                    cloudRepo = FirestoreWorkspaceRepository(db),
                    localDb = AppDatabase.getInstance(app),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val navigateTo: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    actions = {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Text(
                                text = "SYNC ON",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        TOP_DESTINATIONS.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        TOP_DESTINATIONS.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_DISCOVER
                    ) {
                        composable(ROUTE_DISCOVER) {
                            DiscoverScreen(
                                viewModel = discoverViewModel,
                                onOpenFileInStudio = { file ->
                                    if (file.name.endsWith(".html", ignoreCase = true) ||
                                        file.name.endsWith(".htm", ignoreCase = true)
                                    ) {
                                        studioViewModel.updateHtmlDraft(file.content)
                                    } else {
                                        studioViewModel.updateKotlinDraft(file.content)
                                    }
                                    navigateTo(ROUTE_STUDIO)
                                }
                            )
                        }
                        composable(ROUTE_STUDIO) {
                            StudioScreen(viewModel = studioViewModel)
                        }
                        composable(ROUTE_BOARD) {
                            KanbanBoard(viewModel = taskViewModel)
                        }
                        composable(ROUTE_CLOUD) {
                            CloudScreen(
                                viewModel = cloudViewModel,
                                userEmail = userEmail,
                                onSignOut = onSignOut
                            )
                        }
                    }
                }
            }
        }
    }
}
