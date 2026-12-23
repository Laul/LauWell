package com.laul.lauwell.core.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.runtime.CompositionLocalProvider
import com.laul.lauwell.core.di.appViewModel
import com.laul.lauwell.core.ui.LocalWideWindow
import com.laul.lauwell.core.ui.PhoneContentMaxWidth
import com.laul.lauwell.core.ui.isWideWindow
import com.laul.lauwell.core.ui.components.LocalAddRecords
import com.laul.lauwell.feature.add.AddFrom
import com.laul.lauwell.feature.add.AddRecordsScreen
import com.laul.lauwell.feature.add.AddRecordsWideScreen
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.feature.care.CareRoute
import com.laul.lauwell.feature.care.CareSection
import com.laul.lauwell.feature.medications.FormMode
import com.laul.lauwell.feature.medications.MedicationDetailScreen
import com.laul.lauwell.feature.medications.MedicationFormScreen
import com.laul.lauwell.feature.medications.MedicationsScreen
import java.time.LocalDate
import com.laul.lauwell.feature.onboarding.HealthConnectGrantScreen
import com.laul.lauwell.feature.onboarding.OnboardingViewModel
import com.laul.lauwell.feature.records.RecordsScreen
import com.laul.lauwell.feature.settings.SettingsScreen
import com.laul.lauwell.feature.today.TodayScreen
import com.laul.lauwell.feature.tracker.MetricDetailScreen
import com.laul.lauwell.feature.tracker.TrackerListDetail
import com.laul.lauwell.feature.tracker.TrackerScreen

/**
 * Root navigation: the four tabs, each a nested graph, plus Settings and Add records. The one place that knows
 * every screen. The tabs sit in the [BottomNavBar], or in the [NavRail] on a wide window
 * ([isWideWindow]: the Fold open, or a phone on its side); there, Today shows its dashboard, Tracker its
 * week board, a metric opens beside the Tracker list, Add records is the week table beside the rail, and the other screens keep their phone layout,
 * centred at [PhoneContentMaxWidth], until they have a wide one.
 *
 * Screens handle no window insets themselves: this host pads for the status bar and, at the sides,
 * for a navigation bar or camera cutout there; the bottom bar or the rail (or the host, without them)
 * pads for the navigation bar.
 */
@Composable
fun LauWellNavHost(navController: NavHostController = rememberNavController()) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val selectedTab = TopLevelTab.entries.firstOrNull { tab ->
        backStackEntry?.destination?.hierarchy?.any { it.route == tab.graphRoute } == true
    }
    val showBar = selectedTab != null
    // Add records keeps the rail on a wide window (board O), with the tab it was opened from selected.
    val addFromTab = backStackEntry?.takeIf { it.destination.route == Routes.ADD_RECORDS }
        ?.arguments?.getString(Routes.ADD_FROM_ARG)
        ?.let { key -> TopLevelTab.entries.firstOrNull { it.route == key } }

    // Once after sign-in (design: sign-in → Health Connect grant → Today), until answered.
    val onboardingViewModel = appViewModel { OnboardingViewModel(onboarding) }
    val promptSeen by onboardingViewModel.healthConnectPromptSeen.collectAsStateWithLifecycle()
    LaunchedEffect(promptSeen) {
        if (promptSeen == false) navController.navigate(Routes.HEALTH_CONNECT) { launchSingleTop = true }
    }

    // A screen with something to lose (Add records with a value entered) asks before a tab switch.
    val leaveGuard = remember { LeaveGuard() }
    val onSelect: (TopLevelTab) -> Unit = { tab -> leaveGuard.leave { navController.selectTab(tab) } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = isWideWindow(maxWidth)
        val rail = (showBar || addFromTab != null) && wide
        val bottomBar = showBar && !wide
        // One tree for both layouts, so the NavHost (and each screen's state) stays put when the window
        // changes width: folding or unfolding only adds or removes the rail and the bottom bar.
        // The "+" in the shown tab's header opens Add records with that tab's categories first.
        val addRecords: (() -> Unit)? = remember(selectedTab) { selectedTab?.let { tab -> { navController.navigate(Routes.addRecords(tab.route)) } } }
        CompositionLocalProvider(LocalWideWindow provides wide, LocalAddRecords provides addRecords, LocalLeaveGuard provides leaveGuard) {
            Row(Modifier.fillMaxSize()) {
                if (rail) NavRail(selected = selectedTab ?: addFromTab, onSelect = onSelect)
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(if (rail) WindowInsetsSides.End else WindowInsetsSides.Horizontal),
                            )
                            .then(
                                if (bottomBar) Modifier
                                else Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)),
                            ),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = TopLevelTab.Today.graphRoute,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            navigation(route = TopLevelTab.Today.graphRoute, startDestination = TopLevelTab.Today.route) {
                                composable(TopLevelTab.Today.route) {
                                    TodayScreen(
                                        // The detail belongs to Tracker (the metric's whole history): Tracker is
                                        // highlighted while it is open, and Back returns to Today.
                                        onOpenMetric = { navController.navigate(Routes.metricDetail(it)) },
                                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                        // Like a metric: the medication belongs to Care (highlighted while open); Back returns to Today.
                                        onOpenMedication = { navController.navigate(Routes.medicationDetail(it)) },
                                    )
                                }
                            }
                            navigation(route = TopLevelTab.Tracker.graphRoute, startDestination = TopLevelTab.Tracker.route) {
                                composable(TopLevelTab.Tracker.route) {
                                    // Full width: on a wide window it is the week board.
                                    TrackerScreen(
                                        onOpenMetric = { navController.navigate(Routes.metricDetail(it)) },
                                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                    )
                                }
                                composable(
                                    Routes.METRIC_DETAIL,
                                    arguments = listOf(navArgument(Routes.METRIC_ID_ARG) { type = NavType.StringType }),
                                ) { entry ->
                                    // The metric shown: the one opened, or the one picked since in the list (Fold open),
                                    // kept on this screen so folding shows the same metric and Back leaves the screen.
                                    val opened = entry.arguments?.getString(Routes.METRIC_ID_ARG).orEmpty()
                                    val shown by entry.savedStateHandle.getStateFlow(ShownMetricKey, opened)
                                        .collectAsStateWithLifecycle()
                                    if (LocalWideWindow.current) {
                                        TrackerListDetail(
                                            metricId = shown,
                                            onSelectMetric = { entry.savedStateHandle[ShownMetricKey] = it.value },
                                            onBack = navController::popBackStack,
                                            onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                            onAddRecords = { navController.navigate(Routes.addRecords(TopLevelTab.Tracker.route, it)) },
                                        )
                                    } else {
                                        PhoneWidth { key(shown) { MetricDetailScreen(metricId = shown, onBack = navController::popBackStack) } }
                                    }
                                }
                            }
                            navigation(route = TopLevelTab.Care.graphRoute, startDestination = TopLevelTab.Care.route) {
                                composable(TopLevelTab.Care.route) {
                                    PhoneWidth {
                                        CareRoute(
                                            onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                            onOpen = mapOf(CareSection.Medications to { navController.navigate(Routes.MEDICATIONS) }),
                                        )
                                    }
                                }
                                composable(Routes.MEDICATIONS) {
                                    PhoneWidth {
                                        MedicationsScreen(
                                            onBack = navController::popBackStack,
                                            onOpen = { navController.navigate(Routes.medicationDetail(it)) },
                                            onAdd = { navController.navigate(Routes.medicationForm("new")) },
                                        )
                                    }
                                }
                                composable(
                                    Routes.MEDICATION_DETAIL,
                                    arguments = listOf(navArgument(Routes.MEDICATION_ID_ARG) { type = NavType.StringType }),
                                ) { entry ->
                                    val id = ThingId(entry.arguments?.getString(Routes.MEDICATION_ID_ARG).orEmpty())
                                    PhoneWidth {
                                        MedicationDetailScreen(
                                            id = id,
                                            onBack = navController::popBackStack,
                                            onEdit = { navController.navigate(Routes.medicationForm("edit", id)) },
                                            onChangeDose = { navController.navigate(Routes.medicationForm("dose", id, it)) },
                                            onTakeAgain = { navController.navigate(Routes.medicationForm("again", id)) },
                                            onDeleted = navController::popBackStack,
                                        )
                                    }
                                }
                            }
                            navigation(route = TopLevelTab.Records.graphRoute, startDestination = TopLevelTab.Records.route) {
                                composable(TopLevelTab.Records.route) {
                                    PhoneWidth { RecordsScreen(onOpenSettings = { navController.navigate(Routes.SETTINGS) }) }
                                }
                            }
                            composable(Routes.SETTINGS) {
                                PhoneWidth {
                                    SettingsScreen(
                                        onBack = navController::popBackStack,
                                        onOpenHealthConnect = { navController.navigate(Routes.HEALTH_CONNECT) },
                                    )
                                }
                            }
                            composable(
                                Routes.ADD_RECORDS,
                                arguments = listOf(
                                    navArgument(Routes.ADD_FROM_ARG) { type = NavType.StringType; defaultValue = AddFrom.Today.key },
                                    navArgument(Routes.ADD_METRIC_ARG) { type = NavType.StringType; nullable = true; defaultValue = null },
                                ),
                            ) { entry ->
                                val from = AddFrom.fromKey(entry.arguments?.getString(Routes.ADD_FROM_ARG))
                                if (LocalWideWindow.current) {
                                    // The open Fold: the week table beside the rail (board N, O).
                                    val metric = entry.arguments?.getString(Routes.ADD_METRIC_ARG)?.let { runCatching { MetricId(it) }.getOrNull() }
                                    AddRecordsWideScreen(
                                        from = from,
                                        metric = metric,
                                        onClose = navController::popBackStack,
                                        // Saved: the Tracker week board, where the new entries show.
                                        onSaved = { navController.selectTab(TopLevelTab.Tracker) },
                                    )
                                } else {
                                    PhoneWidth { AddRecordsScreen(from = from, onClose = navController::popBackStack) }
                                }
                            }
                            composable(
                                Routes.MEDICATION_FORM,
                                arguments = listOf(
                                    navArgument(Routes.MEDICATION_MODE_ARG) { type = NavType.StringType; defaultValue = "new" },
                                    navArgument(Routes.MEDICATION_ID_ARG) { type = NavType.StringType; nullable = true; defaultValue = null },
                                    navArgument(Routes.MEDICATION_LAST_DAY_ARG) { type = NavType.StringType; nullable = true; defaultValue = null },
                                ),
                            ) { entry ->
                                val args = entry.arguments
                                val id = args?.getString(Routes.MEDICATION_ID_ARG)?.let(::ThingId)
                                val lastDay = args?.getString(Routes.MEDICATION_LAST_DAY_ARG)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                                val mode = when (args?.getString(Routes.MEDICATION_MODE_ARG)) {
                                    "edit" -> id?.let(FormMode::Edit)
                                    "dose" -> if (id != null && lastDay != null) FormMode.ChangeDose(id, lastDay) else null
                                    "again" -> id?.let(FormMode::Again)
                                    else -> FormMode.New
                                } ?: FormMode.New
                                PhoneWidth { MedicationFormScreen(mode, onClose = navController::popBackStack, onDone = navController::popBackStack) }
                            }
                            composable(Routes.HEALTH_CONNECT) {
                                PhoneWidth { HealthConnectGrantScreen(onDone = navController::popBackStack) }
                            }
                        }
                    }
                    if (bottomBar) BottomNavBar(selected = selectedTab, onSelect = onSelect)
                }
            }
        }
    }
}

/** The metric a detail screen shows, once another is picked in its list (Fold open). */
private const val ShownMetricKey = "shownMetric"

/** A screen without a wide layout: its phone layout, centred at [PhoneContentMaxWidth] on a wide window. */
@Composable
private fun PhoneWidth(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = PhoneContentMaxWidth).fillMaxSize()) { content() }
    }
}
