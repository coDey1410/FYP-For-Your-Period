// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.modes

import androidx.compose.ui.test.*
import app.fyp.core.AppGraph
import app.fyp.core.data.*
import app.fyp.core.design.Page
import app.fyp.core.engine.Phase
import app.fyp.testkit.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.annotation.Config

private const val TALL = "w411dp-h1900dp-420dpi"

@Config(qualifiers = TALL)
class ModesScreensTest : SnapTest() {
    private fun at(stage: LifeStage, day: Int = 24, more: suspend FypRepository.() -> Unit = {}) = graph { seedHistory(currentDay = day); updateSettings { it.copy(stage = stage) }; more() }
    private fun pregnant(days: Long, more: suspend FypRepository.() -> Unit = {}) = at(LifeStage.PREGNANCY) { updateSettings { it.copy(pregnancyLmp = TODAY.minusDays(days)) }; more() }
    private fun cards(name: String, g: AppGraph, dark: Boolean = false, phase: Phase? = null) = snap(name, g, dark, phase) { Page("today") { StageCards() } }
    private fun settings(g: AppGraph) = runBlocking { g.repo.settingsNow() }
    private fun events(g: AppGraph) = runBlocking { g.repo.dao.lifeEventsNow() }

    @Test fun defaultStageIsEmpty() { show { StageCards() }; rule.onRoot().onChildren().assertCountEquals(0) }
    @Test fun ttcFertile() = cards("ttc-fertile", at(LifeStage.TTC, 12))
    @Test fun ttcFertileDark() = cards("ttc-fertile", at(LifeStage.TTC, 12), true)
    @Test fun ttcWait() = cards("ttc-wait", at(LifeStage.TTC))
    @Test fun fam() = cards("fam", at(LifeStage.FAM))
    @Test fun menopause() = cards("menopause", at(LifeStage.MENOPAUSE, 80))
    @Test fun menopauseDark() = cards("menopause", at(LifeStage.MENOPAUSE, 80) { updateLog(TODAY) { it.copy(symptoms = mapOf("hot_flash" to 2, "night_sweats" to 1)) } }, true)
    @Test fun teen() = cards("teen", at(LifeStage.TEEN))
    @Test fun teenFirst() { cards("teen-first", graph { updateSettings { it.copy(stage = LifeStage.TEEN) } }); rule.onNodeWithText("no period yet?").assertExists() }
    @Test fun pregnancy() = cards("pregnancy", pregnant(171))
    @Test fun pregnancyDark() = cards("pregnancy", pregnant(171), true)

    @Test fun contractionsAveragedAndGuided() {
        val g = pregnant(275) {
            val now = clock.millis()
            listOf(24, 18, 12, 6).forEach { dao.addLifeEvent(LifeEvent(type = LifeEventType.CONTRACTION, startMillis = now - it * 60_000L, endMillis = now - it * 60_000L + 55_000)) }
        }
        show(g) { Page("today") { StageCards() } }; settle()
        rule.onNodeWithText("contractions").performClick(); settle()
        rule.onNodeWithText("6:00").assertExists(); rule.onNodeWithText("0:55").assertExists(); capture("contractions-light")
        rule.onNodeWithText("it's starting").performClick(); settle()
        // Already on disk while still running.
        assertNull(events(g).last().endMillis); assertEquals(5, events(g).size)
        rule.onNodeWithText("it's easing").performClick(); settle(); assertNotNull(events(g).last().endMillis)
    }
    @Test fun movementsPersistPerTap() {
        val g = pregnant(200); show(g) { Page("today") { StageCards() } }; settle()
        rule.onNodeWithText("felt the first one").performClick(); settle()
        repeat(4) { rule.onNodeWithText("felt another").performClick() }; settle()
        assertEquals(5, events(g).single().count); assertNull(events(g).single().endMillis)
        rule.onNodeWithText("undo one").performClick(); settle(); assertEquals(4, events(g).single().count); capture("movements-light")
        rule.onNodeWithText("finish").performClick(); settle(); assertNotNull(events(g).single().endMillis)
    }
    @Test fun rapidFirstKicksMakeOneSession() = runBlocking {
        val g = graph { }; val life = LifeLog(g.repo.dao) { 1000L }
        kotlinx.coroutines.coroutineScope { repeat(20) { launch(kotlinx.coroutines.Dispatchers.IO) { life.kick() } } }
        assertEquals(20, events(g).single().count)
        // A fresh instance, as after process death, carries on the same session.
        LifeLog(g.repo.dao) { 2000L }.kick(); assertEquals(21, events(g).single().count)
    }
    @Test fun weightAndHandoff() {
        val g = pregnant(200); show(g) { Page("today") { StageCards() } }; settle()
        rule.onNodeWithText("weight").performClick(); settle()
        rule.onNode(hasSetTextAction()).performTextInput("64.5"); rule.onNodeWithText("add").performClick(); settle()
        assertEquals(64_500, runBlocking { g.repo.dao.logNow(TODAY)!!.weightGrams }); rule.onNodeWithText("64.5 kg").assertExists()
        rule.onNodeWithText("my pregnancy has ended").performClick(); settle(); capture("handoff-light")
        rule.onNodeWithText("close pregnancy mode").performClick(); settle()
        assertEquals(LifeStage.CYCLE, settings(g).stage); assertTrue(settings(g).noBleeding)
    }
    @Test fun hotFlashOneTap() {
        val g = at(LifeStage.MENOPAUSE); show(g) { Page("today") { StageCards() } }; settle()
        rule.onNodeWithText("hot flashes").performClick(); settle(); assertEquals(1, runBlocking { g.repo.dao.logNow(TODAY)!!.symptoms["hot_flash"] })
    }

    @Test fun stage() = snap("stage") { StageScreen() }
    @Test fun stageDark() = snap("stage", dark = true) { StageScreen() }
    @Test fun switchingToPregnancy() {
        val g = graph(); show(g) { StageScreen() }
        rule.onNodeWithText("pregnancy").performClick(); settle(); capture("stage-pregnancy-light")
        rule.onNodeWithText("switch to pregnancy").performClick(); settle()
        assertEquals(LifeStage.PREGNANCY, settings(g).stage); assertEquals(TODAY.minusDays(23), settings(g).pregnancyLmp)
        rule.onNodeWithText("i don't bleed right now").assertDoesNotExist()
    }
    @Test fun dueDatePicker() {
        val g = graph(); show(g) { StageScreen() }
        rule.onNodeWithText("pregnancy").performClick(); settle(); rule.onNodeWithText("due date").performClick(); settle()
        rule.onNodeWithText(", 2027", substring = true).performClick(); settle()
        rule.onNodeWithText("choose").assertExists()
        com.github.takahirom.roborazzi.captureScreenRoboImage("${System.getProperty("snapshotDir")}/date-picker-light.png")
    }

    private suspend fun FypRepository.strips() = listOf(-3L to .2f, -2L to .45f, -1L to 1.2f, 0L to .7f).forEach { (d, r) -> updateLog(TODAY.minusDays(10 - d)) { it.copy(lhRatio = r) } }
    @Test fun chart() = snap("chart", at(LifeStage.FAM) { strips() }) { FertilityChartScreen() }
    @Test fun chartDark() = snap("chart", at(LifeStage.FAM) { strips() }, dark = true) { FertilityChartScreen() }
    @Test fun chartPastCycleAndDayTaps() {
        show(at(LifeStage.FAM) { updateSettings { it.copy(fahrenheit = true) } }) { FertilityChartScreen() }
        rule.onNodeWithContentDescription("Cycle before").performClick(); settle(); rule.onNodeWithText("28 days").assertExists()
        rule.onNodeWithContentDescription("Day before").performClick(); settle(); rule.onNodeWithText("day 27", substring = true).assertExists(); capture("chart-past-light")
    }
    @Test fun chartEmpty() = snap("chart-empty", graph { }) { FertilityChartScreen() }
    @Test fun chartHiddenForTeens() { show(at(LifeStage.TEEN)) { FertilityChartScreen() }; rule.onNodeWithText("first periods stage", substring = true).assertExists() }
}
