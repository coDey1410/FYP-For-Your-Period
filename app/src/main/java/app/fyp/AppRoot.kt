// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import app.fyp.care.*
import app.fyp.core.*
import app.fyp.core.data.Settings
import app.fyp.core.design.*
import app.fyp.insights.*
import app.fyp.log.*
import app.fyp.modes.*
import app.fyp.move.*
import app.fyp.profile.*
import app.fyp.today.*
import kotlinx.coroutines.flow.map
import java.time.LocalDate

internal fun phaseFlow(graph: AppGraph) = graph.repo.snapshot.map { it.phase }

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    TODAY("today", "Today", Icons.Rounded.Spa), CALENDAR("calendar", "Calendar", Icons.Rounded.CalendarMonth),
    CARE("care", "Care", Icons.Rounded.FavoriteBorder), INSIGHTS("insights", "Insights", Icons.Rounded.AutoGraph)
}

@Composable
fun AppRoot(settings: Settings, target: Dest? = null, onTarget: () -> Unit = {}) {
    LockGate {
        if (!settings.onboarded) OnboardingScreen() else MainShell(target, onTarget)
    }
}

private fun date(d: LocalDate?) = d?.toString() ?: "-"
private fun parse(s: String?): LocalDate? = s?.takeIf { it != "-" }?.let(LocalDate::parse)

/** Route string for every full-screen destination. Tabs and the quick-log sheet are handled separately. */
internal fun Dest.route(): String = when (this) {
    Dest.Today -> "today"; Dest.Calendar -> "calendar"; is Dest.Care -> "care"; Dest.Insights -> "insights"
    is Dest.QuickLog -> "today"
    is Dest.DetailedLog -> "log/${date(date)}"; is Dest.StripScanner -> "scan/${date(date)}"
    Dest.Breathing -> "breathing"; Dest.HeatTimer -> "heat"; is Dest.ReliefGuide -> "guide/$id"; Dest.MealLog -> "meals"
    is Dest.Player -> "player/$routineId"; Dest.Stage -> "stage"; Dest.FertilityChart -> "chart"
    Dest.Report -> "report"; is Dest.Library -> "library/${articleId ?: "-"}"
    Dest.Profile -> "profile"; Dest.Reminders -> "reminders"; Dest.Privacy -> "privacy"; Dest.Partner -> "partner"
}

private fun NavHostController.openTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainShell(target: Dest? = null, onTarget: () -> Unit = {}) {
    val controller = rememberNavController()
    var careTab by rememberSaveable { mutableStateOf(CareTab.RELIEF) }
    var sheetDate by rememberSaveable { mutableStateOf<String?>(null) }
    val nav = remember(controller) {
        object : Navigator {
            override fun go(dest: Dest) = when (dest) {
                is Dest.QuickLog -> sheetDate = date(dest.date)
                is Dest.Care -> { careTab = dest.tab; controller.openTab("care") }
                Dest.Today, Dest.Calendar, Dest.Insights -> controller.openTab(dest.route())
                else -> { sheetDate = null; controller.navigate(dest.route()) { launchSingleTop = true } }
            }
            override fun back() { controller.popBackStack() }
        }
    }
    CompositionLocalProvider(LocalNavigator provides nav) {
        Box(Modifier.fillMaxSize().background(Fyp.colors.canvas)) {
            NavHost(controller, "today", Modifier.fillMaxSize(),
                enterTransition = { fadeIn(Motion.soft()) }, exitTransition = { fadeOut(Motion.soft()) }) {
                composable("today") { TodayScreen({ ReliefPrompt() }, { StageCards() }) }
                composable("calendar") { CalendarScreen() }
                composable("care") { CareScreen(careTab) { careTab = it } }
                composable("insights") { InsightsScreen() }
                composable("log/{date}") { DetailedLogScreen(parse(it.arguments?.getString("date"))) }
                composable("scan/{date}") { StripScannerScreen(parse(it.arguments?.getString("date"))) }
                composable("breathing") { BreathingScreen() }
                composable("heat") { HeatTimerScreen() }
                composable("guide/{id}") { ReliefGuideScreen(it.arguments?.getString("id").orEmpty()) }
                composable("meals") { MealLogScreen() }
                composable("player/{id}") { PlayerScreen(it.arguments?.getString("id").orEmpty()) }
                composable("stage") { StageScreen() }
                composable("chart") { FertilityChartScreen() }
                composable("report") { ReportScreen() }
                composable("library/{id}") { LibraryScreen(it.arguments?.getString("id")?.takeIf { id -> id != "-" }) }
                composable("profile") { ProfileScreen() }
                composable("reminders") { RemindersScreen() }
                composable("privacy") { PrivacyScreen() }
                composable("partner") { PartnerScreen() }
            }
            // After NavHost, so the graph exists by the time this runs.
            LaunchedEffect(target) { if (target != null) { nav.go(target); onTarget() } }
            val route = controller.currentBackStackEntryAsState().value?.destination?.route
            AnimatedVisibility(Tab.entries.any { it.route == route }, Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(Motion.soft()) + slideInVertically(Motion.soft()) { it / 2 }, exit = fadeOut(Motion.soft())) {
                // Content fades out under the bar instead of colliding with the system buttons.
                val canvas = Fyp.colors.canvas
                Box(Modifier.background(Brush.verticalGradient(listOf(canvas.copy(alpha = 0f), canvas)))) {
                NavPill(route, { controller.openTab(it.route) }) { nav.go(Dest.QuickLog()) }
                }
            }
        }
        sheetDate?.let { d ->
            ModalBottomSheet({ sheetDate = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), containerColor = Fyp.colors.canvas, contentColor = Fyp.colors.text) {
                SheetWindowFix()
                QuickLogSheet(parse(d)) { sheetDate = null }
            }
        }
    }
}

@Composable
private fun CareScreen(tab: CareTab, onTab: (CareTab) -> Unit) {
    Page("care", bottomRoom = NavClearance) {
        Segmented(CareTab.entries, tab, { when (it) { CareTab.RELIEF -> "Relief"; CareTab.EAT -> "Eat"; CareTab.MOVE -> "Move" } }, onTab)
        when (tab) { CareTab.RELIEF -> ReliefTab(); CareTab.EAT -> EatTab(); CareTab.MOVE -> MoveTab() }
    }
}

@Composable
private fun NavPill(route: String?, onTab: (Tab) -> Unit, onLog: () -> Unit) {
    val c = Fyp.colors
    Row(
        Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp).widthIn(max = 480.dp).fillMaxWidth()
            .shadow(18.dp, CircleShape, ambientColor = c.text.copy(alpha = .25f), spotColor = c.text.copy(alpha = .25f))
            .clip(CircleShape).background(if (c.isDark) c.card else c.canvas).border(1.dp, c.hairline, CircleShape).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tab.entries.forEachIndexed { i, t ->
            if (i == 2) Box(Modifier.padding(horizontal = 4.dp).size(56.dp).clip(CircleShape).background(c.phase.ink).clickable(role = Role.Button, onClick = onLog), Alignment.Center) {
                Icon(Icons.Rounded.Add, "Quick log", Modifier.size(28.dp), tint = c.onInk)
            }
            val on = t.route == route
            Column(Modifier.weight(1f).height(56.dp).clip(CircleShape).selectable(on, role = Role.Tab) { onTab(t) },
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(t.icon, null, Modifier.size(22.dp), tint = if (on) c.phase.ink else c.textSoft)
                Text(t.label, style = Type.small, color = if (on) c.phase.ink else c.textSoft, maxLines = 1)
            }
        }
    }
}
