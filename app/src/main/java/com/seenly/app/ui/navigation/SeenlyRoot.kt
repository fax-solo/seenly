package com.seenly.app.ui.navigation

import android.app.Activity
import androidx.annotation.StringRes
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.seenly.app.ui.sync.PcSyncScreen
import com.seenly.app.ui.theme.LocalDarkTheme
import com.seenly.app.ui.you.YouScreen
import kotlinx.coroutines.flow.map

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
    const val MANUAL_ADD = "manual"
    const val MEDIA_DETAIL = "media/{mediaId}"
    const val RECOMMENDATIONS = "recommendations"

    fun listDetail(listId: Long): String = "lists/$listId"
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

@Composable
fun SeenlyRoot(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in bottomTabs.map { it.route }
    val artwork = remember { ArtworkAtTop() }
    StatusBarIcons(light = LocalDarkTheme.current || artwork.screens > 0)

    CompositionLocalProvider(LocalArtworkAtTop provides artwork) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                if (showBottomBar) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        bottomTabs.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = { navController.navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = null,
                                    )
                                },
                                label = { Text(stringResource(tab.label)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                            )
                        }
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
                modifier = Modifier
                    .fillMaxSize()
                    .padding(edges)
                    .consumeWindowInsets(edges),
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        container = container,
                        onOpenMedia = { id -> navController.navigate(Routes.mediaDetail(id)) },
                        onOpenDiscover = { navController.navigateToTab(Routes.DISCOVER) },
                        onOpenLibrary = { navController.navigateToTab(Routes.LIBRARY) },
                        onOpenCalendar = { navController.navigate(Routes.CALENDAR) },
                    )
                }
                page(Routes.LIBRARY) {
                    LibraryScreen(
                        container = container,
                        onOpenMedia = { id -> navController.navigate(Routes.mediaDetail(id)) },
                        onAddManual = { navController.navigate(Routes.MANUAL_ADD) },
                        onDiscover = { navController.navigateToTab(Routes.DISCOVER) },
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
                page(Routes.PC_SYNC) {
                    PcSyncScreen(
                        container = container,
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
