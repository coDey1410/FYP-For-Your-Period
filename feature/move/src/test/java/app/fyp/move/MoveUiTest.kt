// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import app.fyp.core.AppGraph
import app.fyp.core.LocalGraph
import app.fyp.core.data.*
import app.fyp.core.design.*
import app.fyp.core.engine.Phase
import app.fyp.testkit.*
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.annotation.Config

private const val TALL = "w411dp-h2300dp-420dpi"

class MoveUiTest : SnapTest() {
    @Volatile private var t = 0L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val link = object : HealthLink { override fun status() = HealthStatus.READY; override suspend fun allowed() = true; override suspend fun write(row: WorkoutSession, activity: Activity) {} }
    private fun history(day: Int, pain: Int? = null, recent: Boolean = true, stage: LifeStage = LifeStage.CYCLE) = graph {
        seedHistory(currentDay = day); updateSettings { it.copy(stage = stage) }; updateLog(TODAY) { it.copy(pain = pain) }
        if (recent) listOf(Triple("melt", 5, 2), Triple("pilates", null, null), Triple("restore", 4, 4)).forEachIndexed { i, (id, a, b) -> val r = Catalog.routine(id)!!
            dao.addWorkout(WorkoutSession(0, TODAY.minusDays(3L * i + 1), 1000L - i, id, r.title, r.steps.sumOf { it.seconds }, r.steps.size, 1, Phase.MENSTRUAL, a, b)) }
    }.also { SessionControl.use(it, SessionControl(it, scope, { t })) }
    private fun tab(name: String, g: AppGraph, dark: Boolean = false) = snap(name, g, dark) { Page("care") { MoveTab(); HealthConnectSetting(link) } }
    private fun player(g: AppGraph, id: String = "melt", dark: Boolean = false, then: (SessionControl) -> Unit = {}) { then(SessionControl.of(g)); show(g, dark) { PlayerScreen(id) }; settle(700) }
    @After fun stop() { scope.cancel() }

    @Test @Config(qualifiers = TALL) fun tabLight() = tab("tab-luteal", history(24))
    @Test @Config(qualifiers = TALL) fun tabDark() = tab("tab-menstrual", history(2, 5), dark = true)
    @Test fun tabPregnant() = tab("tab-pregnancy", history(20, recent = false, stage = LifeStage.PREGNANCY))
    @Test @Config(qualifiers = TALL) fun preStartLight() { player(history(2, 6)); capture("prestart-light") }
    @Test fun preStartDark() { player(history(2, 6), dark = true); rule.onNodeWithText("6 · moderate").assertExists(); capture("prestart-dark") }
    @Test fun preStartRefusedInPregnancy() { player(history(20, stage = LifeStage.PREGNANCY)); rule.onNodeWithText("begin").assertDoesNotExist(); capture("prestart-pregnancy-light") }

    private fun live(name: String, id: String, day: Int, at: Long, dark: Boolean = false, pause: Boolean = false) {
        player(history(day), id, dark) { c -> c.start(Catalog.routine(id)!!, 6); t = at; if (pause) c.pause() else c.skip().let { c.previous() } }
        capture("$name-${if (dark) "dark" else "light"}")
    }
    @Test fun playerActiveLight() = live("player-active", "melt", 2, 95_000, pause = true)
    @Test fun playerActiveDark() { player(history(24), "wind-down", dark = true) { c -> c.start(Catalog.routine("wind-down")!!, 6); t = 160_000 }; settle(300); capture("player-active-dark") }
    @Test fun playerRestLight() { player(history(9), "energy") { c -> c.start(Catalog.routine("energy")!!, null); t = 58_000 }; settle(300); capture("player-rest-light") }
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi", fontScale = 1.3f) fun playerSmallBigText() { player(history(9), "strength") { c -> c.start(Catalog.routine("strength")!!, null); t = 100_000 }; settle(300); capture("player-small-light") }
    @Test @Config(qualifiers = "w891dp-h411dp-420dpi") fun playerLandscape() { player(history(14), "pilates") { c -> c.start(Catalog.routine("pilates")!!, null); t = 80_000 }; settle(300); capture("player-landscape-light") }

    @Test fun beginPauseSkipEndAndAnswer() {
        val g = history(2, 6, recent = false); player(g); val c = SessionControl.of(g)
        org.robolectric.Shadows.shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        rule.onNodeWithText("begin").performClick(); settle()
        rule.onNodeWithText("get ready").assertExists(); assertEquals(6, c.session.value!!.painBefore)
        t = 75_000; settle(1200)
        rule.onNodeWithText("Wide-Legged Child's Pose").assertExists()
        rule.onNodeWithContentDescription("Pause").performClick(); settle(); assertTrue(c.session.value!!.paused)
        rule.onNodeWithContentDescription("Resume").performClick(); settle(); assertTrue(c.session.value!!.running)
        rule.onNodeWithContentDescription("End session").performClick(); settle(900)
        rule.onNodeWithText("end here?").assertExists(); assertTrue("waits while asking", c.session.value!!.paused)
        rule.onNodeWithText("end session").performClick(); settle(900)
        rule.onNodeWithText("that counts").assertExists(); capture("summary-asking-light")
        rule.onNodeWithText("3").performScrollTo().performClick(); settle(600)
        rule.onNodeWithText("from 6 to 3", substring = true).assertExists()
        rule.onNodeWithText("done").performScrollTo().performClick(); settle()
        assertEquals(1, nav.backs); assertNull(c.session.value)
        runBlocking { g.repo.dao.workoutsNow().single() }.let { assertEquals(6, it.painBefore); assertEquals(3, it.painAfter); assertEquals(1, it.exercisesCompleted) }
    }
    @Test fun summaryDark() { player(history(24, recent = false), "wind-down", dark = true) { c -> c.start(Catalog.routine("wind-down")!!, 5); t = 3_600_000; Thread.sleep(1500); c.painAfter(2) }; capture("summary-dark") }
    @Test fun leaveSheet() = snap("leave-sheet") { Box(Modifier.background(Fyp.colors.canvas).padding(top = 24.dp)) { LeaveSheet(Session("melt", 0, Catalog.routine("melt")!!.beats(), activeMs = 185_000), {}, {}) } }
    @Test fun rationale() = snap("health-rationale") { HealthRationale {} }

    /** Every exercise at six moments, painted by the real composable's palette. Look at these after touching Motions or Sculpt. */
    private fun sheet(name: String, ids: List<String>, dark: Boolean, phase: Phase) {
        show(dark = dark, phase = phase) {
            Column(Modifier.background(Fyp.colors.phase.aura)) { ids.forEach { id -> Row(Modifier.height(150.dp)) {
                for (i in 0 until 6) Avatar(Catalog.exercise(id), Modifier.weight(1f).fillMaxHeight(), at = i / 6f)
            } } }
        }
        settle(900); capture("figures-$name-${if (dark) "dark" else "light"}")
    }
    private val ids = Catalog.exercises.map { it.id }
    @Test @Config(qualifiers = "w900dp-h1350dp-320dpi") fun figures1() = sheet("1", ids.take(9), false, Phase.MENSTRUAL)
    @Test @Config(qualifiers = "w900dp-h1350dp-320dpi") fun figures2() = sheet("2", ids.drop(9).take(9), false, Phase.FOLLICULAR)
    @Test @Config(qualifiers = "w900dp-h1200dp-320dpi") fun figures3() = sheet("3", ids.drop(18), true, Phase.LUTEAL)
}
