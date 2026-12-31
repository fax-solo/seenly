package com.seenly.app.ui.navigation

import android.app.Activity
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.tracking.Incoming
import com.seenly.app.ui.backup.BackupScreen
import com.seenly.app.ui.calendar.CalendarScreen
import com.seenly.app.ui.components.ArtworkAtTop
import com.seenly.app.ui.components.LocalArtworkAtTop
import com.seenly.app.ui.details.DetailsScreen
import com.seenly.app.ui.discover.DiscoverScreen
import com.seenly.app.ui.goals.GoalsScreen
import com.seenly.app.ui.home.HomeScreen
import com.seenly.app.ui.library.LibraryScreen
import com.seenly.app.ui.lists.ListDetailScreen
import com.seenly.app.ui.lists.ListsScreen
import com.seenly.app.ui.manual.ManualAddScreen
import com.seenly.app.ui.recommendations.RecommendationsScreen
import com.seenly.app.ui.reviews.ReviewsScreen
import com.seenly.app.ui.settings.SettingsScreen
import com.seenly.app.ui.account.AccountScreen
import com.seenly.app.ui.sync.PcSyncScreen
import com.seenly.app.ui.player.PlayerScreen
import com.seenly.app.ui.tracking.TrackingScreen
import com.seenly.app.ui.theme.LocalDarkTheme
import com.seenly.app.ui.you.YouScreen
import kotlinx.coroutines.flow.MutableSharedFlow

object Routes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val DISCOVER = "discover"
    const val YOU = "you"
    const val LISTS = "lists"
    const val LIST_DETAIL = "lists/{listId}"
    const val CALENDAR = "calendar"
    const val GOALS = "goals"
    const val REVIEWS = "reviews"
    const val BACKUP = "backup"
    const val SETTINGS = "settings"
    const val PC_SYNC = "pc_sync"
    const val ACCOUNT = "account"
    const val TRACKING = "tracking"
    const val PLAYER = "player/{uri}"
    const val MANUAL_ADD = "manual"
    const val MEDIA_DETAIL = "media/{mediaId}"
    const val RECOMMENDATIONS = "recommendations"

    fun listDetail(listId: Long): String = "lists/$listId"
    fun player(uri: Uri): String = "player/${Uri.encode(uri.toString())}"
    fun mediaDetail(mediaId: Long): String = "media/$mediaId"
}

private data class BottomTab(
    val route: String,
    val icon: ImageVector,
    @param:StringRes val label: Int,
)

private val bottomTabs = listOf(
    BottomTab(Routes.HOME, Icons.Rounded.Home, R.string.nav_home),
    BottomTab(Routes.LIBRARY, Icons.Rounded.VideoLibrary, R.string.nav_library),
    BottomTab(Routes.DISCOVER, Icons.Rounded.Explore, R.string.nav_discover),
    BottomTab(Routes.YOU, Icons.Rounded.BarChart, R.string.nav_you),
)

private fun isTab(route: String?) = bottomTabs.any { it.route == route }

@Composable
fun SeenlyRoot(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // The tab a page was opened from stays marked, and the bar stays on every page.
    var openTab by rememberSaveable { mutableStateOf(Routes.HOME) }
    LaunchedEffect(currentRoute) { if (isTab(currentRoute)) openTab = currentRoute!! }
    val tabAgain = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val openTabPage = { route: String ->
        when {
            route != openTab -> {
                openTab = route
                navController.navigateToTab(route)
            }
            currentRoute != route -> navController.popBackStack(route, inclusive = false)
            else -> tabAgain.tryEmit(Unit)
        }
    }
    val artwork = remember { ArtworkAtTop() }
    // Another app opened a video or shared a page.
    val incoming by container.incoming.collectAsStateWithLifecycle()
    // When it also started the app, the pages are not there yet in the first moment.
    val ready = currentRoute != null
    LaunchedEffect(incoming, ready) {
        if (!ready) return@LaunchedEffect
        when (val asked = incoming) {
            is Incoming.Video -> {
                container.incoming.value = null
                if (currentRoute == Routes.PLAYER) navController.popBackStack()
                navController.navigate(Routes.player(asked.uri))
            }
            // The page itself is read there.
            is Incoming.Page -> navController.navigate(Routes.TRACKING) { launchSingleTop = true }
            null -> Unit
        }
    }
    StatusBarIcons(light = LocalDarkTheme.current || artwork.screens > 0 || currentRoute == Routes.PLAYER)

    CompositionLocalProvider(LocalArtworkAtTop provides artwork, LocalTabAgain provides tabAgain) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                if (currentRoute != Routes.PLAYER) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    bottomTabs.forEach { tab ->
                        NavigationBarItem(
                            selected = openTab == tab.route,
                            onClick = { openTabPage(tab.route) },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = null,
                                )
                            },
                            label = { Text(stringResource(tab.label)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            ),
                        )
                    }
                }
            },
        ) { innerPadding ->
            // Home and the title page draw their artwork behind the status bar; every
            // other route is a page(), which keeps clear of it.
            val direction = LocalLayoutDirection.current
            val edges = PaddingValues(
                start = innerPadding.calculateStartPadding(direction),
                end = innerPadding.calculateEndPadding(direction),
                bottom = innerPadding.calculateBottomPadding(),
            )
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                // Tabs change in place; a page opened from another slides in, and out again.
                enterTransition = {
                    if (isTab(targetState.destination.route)) {
                        fadeIn(tween(200, delayMillis = 60))
                    } else {
                        slideIntoContainer(SlideDirection.Start, tween(260)) { it / 5 } + fadeIn(tween(200))
                    }
                },
                exitTransition = { fadeOut(tween(120)) },
                popEnterTransition = { fadeIn(tween(200)) },
                popExitTransition = {
                    if (isTab(initialState.destination.route)) {
                        fadeOut(tween(120))
                    } else {
                        slideOutOfContainer(SlideDirection.End, tween(220)) { it / 5 } + fadeOut(tween(160))
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(edges)
                    .consumeWindowInsets(edges),
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        container = container,
                        onOpenMedia = { id -> navController.navigate(Routes.mediaDetail(id)) },
                        onOpenDiscover = { openTabPage(Routes.DISCOVER) },
                        onOpenLibrary = { openTabPage(Routes.LIBRARY) },
                        onOpenCalendar = { navController.navigate(Routes.CALENDAR) },
                        onOpenTracking = { navController.navigate(Routes.TRACKING) },
                    )
                }
                page(Routes.LIBRARY) {
                    LibraryScreen(
                        container = container,
                        onOpenMedia = { id -> navController.navigate(Routes.mediaDetail(id)) },
                        onAddManual = { navController.navigate(Routes.MANUAL_ADD) },
                        onDiscover = { openTabPage(Routes.DISCOVER) },
                    )
                }
                page(Routes.DISCOVER) {
                    DiscoverScreen(
                        container = container,
                        onOpenTitle = { id -> navController.navigate(Routes.mediaDetail(id)) },
                        onOpenRecommendations = { navController.navigate(Routes.RECOMMENDATIONS) },
                    )
                }
                page(Routes.YOU) {
                    YouScreen(
                        container = container,
                        onOpenMedia = { id -> navController.navigate(Routes.mediaDetail(id)) },
                        onOpenLists = { navController.navigate(Routes.LISTS) },
                        onOpenCalendar = { navController.navigate(Routes.CALENDAR) },
                        onOpenGoals = { navController.navigate(Routes.GOALS) },
                        onOpenReviews = { navController.navigate(Routes.REVIEWS) },
                        onOpenTracking = { navController.navigate(Routes.TRACKING) },
                        onOpenAccount = { navController.navigate(Routes.ACCOUNT) },
                        onOpenPcSync = { navController.navigate(Routes.PC_SYNC) },
                        onOpenBackup = { navController.navigate(Routes.BACKUP) },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    )
                }
                composable(
                    route = Routes.MEDIA_DETAIL,
                    arguments = listOf(navArgument("mediaId") { type = NavType.LongType }),
                ) { entry ->
                    val mediaId = entry.arguments?.getLong("mediaId") ?: return@composable
                    DetailsScreen(
                        container = container,
                        mediaId = mediaId,
                        onBack = { navController.popBackStack() },
                        onOpenMedia = { id -> navController.navigate(Routes.mediaDetail(id)) },
                    )
                }
                page(Routes.LISTS) {
                    ListsScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onOpenList = { id -> navController.navigate(Routes.listDetail(id)) },
                    )
                }
                page(
                    route = Routes.LIST_DETAIL,
                    arguments = listOf(navArgument("listId") { type = NavType.LongType }),
                ) { entry ->
                    val listId = entry.arguments?.getLong("listId") ?: return@page
                    ListDetailScreen(
                        container = container,
                        listId = listId,
                        onBack = { navController.popBackStack() },
                        onOpenMedia = { id -> navController.navigate(Routes.mediaDetail(id)) },
                    )
                }
                page(Routes.CALENDAR) {
                    CalendarScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onOpenMedia = { id -> navController.navigate(Routes.mediaDetail(id)) },
                    )
                }
                page(Routes.GOALS) {
                    GoalsScreen(container = container, onBack = { navController.popBackStack() })
                }
                page(Routes.REVIEWS) {
                    ReviewsScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onOpenMedia = { id -> navController.navigate(Routes.mediaDetail(id)) },
                    )
                }
                page(Routes.BACKUP) {
                    BackupScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                    )
                }
                page(Routes.ACCOUNT) {
                    AccountScreen(container = container, onBack = { navController.popBackStack() })
                }
                page(Routes.PC_SYNC) {
                    PcSyncScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                    )
                }
                page(Routes.TRACKING) {
                    TrackingScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onOpenVideo = { uri -> navController.navigate(Routes.player(uri)) },
                        onOpenMedia = { id -> navController.navigate(Routes.mediaDetail(id)) },
                    )
                }
                composable(Routes.PLAYER) { entry ->
                    PlayerScreen(
                        container = container,
                        uri = Uri.parse(entry.arguments?.getString("uri").orEmpty()),
                        onBack = { navController.popBackStack() },
                    )
                }
                page(Routes.SETTINGS) {
                    SettingsScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onOpenBackup = { navController.navigate(Routes.BACKUP) },
                    )
                }
                page(Routes.MANUAL_ADD) {
                    ManualAddScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onSaved = { id ->
                            navController.navigate(Routes.mediaDetail(id)) {
                                popUpTo(Routes.MANUAL_ADD) { inclusive = true }
                            }
                        },
                    )
                }
                page(Routes.RECOMMENDATIONS) { entry ->
                    // The same suggestions as the deck, so a choice made here counts there.
                    val discover = remember(entry) { navController.getBackStackEntry(Routes.DISCOVER) }
                    CompositionLocalProvider(LocalViewModelStoreOwner provides discover) {
                        RecommendationsScreen(
                            container = container,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }
        }
    }
}

/** A route whose content stays clear of the status bar. */
private fun NavGraphBuilder.page(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable (NavBackStackEntry) -> Unit,
) = composable(route, arguments) { entry ->
    Box(
        Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) { content(entry) }
}

@Composable
private fun StatusBarIcons(light: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !light
    }
}

private fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
