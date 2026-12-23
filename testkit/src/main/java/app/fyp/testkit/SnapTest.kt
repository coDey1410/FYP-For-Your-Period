// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.testkit

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.fyp.core.*
import app.fyp.core.data.*
import app.fyp.core.design.*
import app.fyp.core.engine.CervicalFluid
import app.fyp.core.engine.Phase
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.*

/** Tests run on this fixed day. */
val TODAY: LocalDate = LocalDate.of(2026, 12, 20)

class RecordingNavigator : Navigator {
    val visited = mutableListOf<Dest>(); var backs = 0
    override fun go(dest: Dest) { visited += dest }
    override fun back() { backs++ }
}

/**
 * Base for UI tests. `snap("name") { YourScreen() }` renders on a 411x891dp phone and writes
 * snapshots/<module>/<name>-<light|dark>.png, which you can open and look at. One snap() per @Test.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi", application = android.app.Application::class)
abstract class SnapTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    val context: Context get() = ApplicationProvider.getApplicationContext()
    val nav = RecordingNavigator()

    /** In-memory graph with the clock fixed at noon on [TODAY] (or [today]). */
    fun graph(today: LocalDate = TODAY, seed: suspend FypRepository.() -> Unit = { seedHistory(today) }): AppGraph {
        val clock = Clock.fixed(today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault())
        return AppGraph(context, FypDatabase.inMemory(context), clock).also { g -> runBlocking { g.repo.seed() } }
    }

    fun show(graph: AppGraph = graph(), dark: Boolean = false, phase: Phase? = null, theme: ThemeId = ThemeId.BOTANICAL, content: @Composable () -> Unit) {
        val p = phase ?: runBlocking { graph.repo.snapshotNow().phase }
        rule.setContent {
            CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides nav, LocalReduceMotion provides true) {
                FypTheme(theme, if (dark) DarkMode.DARK else DarkMode.LIGHT, p) { content() }
            }
        }
        settle()
    }
    /** Room emits off the main thread: call after an action until your data is on screen. */
    fun settle(ms: Long = 400) { Thread.sleep(ms); rule.waitForIdle() }
    /** Waits for loaded data to put [text] on screen. Prefer it to a fixed [settle] before tapping. */
    fun awaitText(text: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    fun capture(name: String) = rule.onRoot().captureRoboImage("${System.getProperty("snapshotDir")}/$name.png")
    fun snap(name: String, graph: AppGraph = graph(), dark: Boolean = false, phase: Phase? = null, theme: ThemeId = ThemeId.BOTANICAL, content: @Composable () -> Unit) {
        show(graph, dark, phase, theme, content); capture("$name-${if (dark) "dark" else "light"}")
    }
}

/** Four finished cycles plus a current one on day 24 (luteal), with plausible logs. */
suspend fun FypRepository.seedHistory(today: LocalDate = TODAY, currentDay: Int = 24) {
    updateSettings { it.copy(onboarded = true) }
    val lengths = listOf(29, 27, 30, 28)
    var start = today.minusDays(currentDay - 1L + lengths.sum())
    val rows = mutableListOf<CycleRow>(); val logs = mutableListOf<DailyLog>(); val food = mutableListOf<NutritionLog>()
    (lengths + currentDay).forEachIndexed { i, len ->
        val finished = i < lengths.size || currentDay > 5
        rows += CycleRow(start, if (finished) start.plusDays(4) else null)
        for (d in 0 until len) {
            val date = start.plusDays(d.toLong())
            val pain = when (d) { 0 -> 6; 1 -> 7; 2 -> 4; 3 -> 2; len - 1 -> 3; else -> 0 }
            logs += DailyLog(
                date, flow = listOf(Flow.MEDIUM, Flow.HEAVY, Flow.MEDIUM, Flow.LIGHT, Flow.SPOTTING).getOrNull(d), pain = pain,
                mood = if (d > 21) Mood.TENDER else if (d in 6..15) Mood.ENERGISED else Mood.CALM,
                painAreas = if (pain >= 4) setOf(PainArea.PELVIS, PainArea.LOWER_BACK) else emptySet(),
                symptoms = if (d > 21) mapOf("bloating" to 2, "cravings" to 1) else emptyMap(),
                bbtCenti = 3638 + (d * 7) % 9 + if (d >= 15) 32 else 0,
                fluid = when (d) { in 5..8 -> CervicalFluid.STICKY; in 9..11 -> CervicalFluid.CREAMY; in 12..14 -> CervicalFluid.EGG_WHITE; else -> null },
                sleepMinutes = 420 + (d * 13) % 60,
            )
            food += NutritionLog(date, water = 4 + d % 5, iron = d % 3, magnesium = (d + i) % 3, protein = 2, fiber = d % 2, caffeine = d % 3, salt = if (i % 2 == 0 && d > 20) 2 else 0)
        }
        start = start.plusDays(len.toLong())
    }
    dao.putCycles(rows); dao.putLogs(logs); dao.putNutrition(food)
}
