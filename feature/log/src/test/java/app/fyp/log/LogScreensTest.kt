// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.log

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import app.fyp.core.AppGraph
import app.fyp.core.Dest
import app.fyp.core.data.*
import app.fyp.core.design.*
import app.fyp.testkit.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.annotation.Config

private const val TALL = "w411dp-h2400dp-420dpi"

class LogScreensTest : SnapTest() {
    @Composable private fun Sheet(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().background(Fyp.colors.canvas).padding(top = 28.dp)) { content() }
    private fun AppGraph.log(d: java.time.LocalDate = TODAY) = runBlocking { repo.dao.logNow(d) }
    private fun periods(g: AppGraph) = runBlocking { g.repo.dao.cyclesNow() }
    private fun bleeding() = graph { seedHistory(currentDay = 2); updateNutrition(TODAY) { it.copy(water = 3, iron = 1) } }
    private fun with(change: (Settings) -> Settings) = graph { seedHistory(); updateSettings(change) }

    @Test fun quick() = snap("quick", bleeding()) { Sheet { QuickLogSheet(null) {} } }
    @Test fun quickDark() = snap("quick", bleeding(), dark = true) { Sheet { QuickLogSheet(null) {} } }
    @Test fun quickLargeText() { val g = bleeding(); snap("quick-large-text", g) { val d = LocalDensity.current; CompositionLocalProvider(LocalDensity provides Density(d.density, 1.3f)) { Sheet { QuickLogSheet(null) {} } } } }
    @Test fun quickNoBleeding() { snap("quick-no-bleeding", with { it.copy(noBleeding = true) }) { Sheet { QuickLogSheet(null) {} } }; rule.onNodeWithText("heavy").assertDoesNotExist(); rule.onNodeWithText("period started today").assertDoesNotExist() }

    @Test fun flowAsksInsteadOfStarting() {
        val g = graph(); val before = periods(g)
        show(g) { Sheet { QuickLogSheet(null) {} } }
        rule.onNodeWithText("did your period start?").assertDoesNotExist()
        rule.onNodeWithText("medium").performClick(); settle()
        assertEquals(Flow.MEDIUM, g.log()!!.flow); assertEquals(before, periods(g))
        rule.onNodeWithText("did your period start?").assertIsDisplayed(); rule.onNodeWithContentDescription("saved").assertExists()
        capture("quick-question-light")
        rule.onNodeWithText("yes, it started").performClick(); settle()
        assertEquals(TODAY, periods(g).last().start); rule.onNodeWithText("did your period start?").assertDoesNotExist()
        rule.onNodeWithText("period started").performClick(); settle(); rule.onNodeWithText("remove it").performClick(); settle()
        assertEquals(before, periods(g))
    }
    @Test fun endingAndReopening() {
        val g = bleeding(); show(g) { Sheet { QuickLogSheet(null) {} } }
        rule.onNodeWithText("it ended today").performClick(); settle(); assertEquals(TODAY, periods(g).last().end)
        rule.onNodeWithText("period ended").performClick(); settle(); assertNull(periods(g).last().end)
    }
    @Test fun fastTapsAllCount() {
        val g = graph { }; var closed = false
        show(g) { if (!closed) Sheet { QuickLogSheet(null) { closed = true } } }
        rule.onNodeWithText("iron").performScrollTo()
        repeat(5) { rule.onNode(hasText("iron") and hasClickAction()).performClick() }
        rule.onNodeWithText("tender").performScrollTo().performClick(); rule.onNodeWithText("add more detail").performScrollTo().performClick(); settle()
        assertEquals(5, runBlocking { g.repo.dao.nutritionNow(TODAY)!!.iron }); assertEquals(Mood.TENDER, g.log()!!.mood)
        assertEquals(listOf(Dest.DetailedLog(TODAY)), nav.visited); assertTrue(closed)
    }

    @Test fun detail() = snap("detail") { DetailedLogScreen(null) }
    @Config(qualifiers = TALL) @Test fun detailBleeding() { show(bleeding()) { DetailedLogScreen(null) }; openAll(); capture("detail-bleeding-light") }
    @Config(qualifiers = TALL) @Test fun detailBleedingDark() { show(bleeding(), dark = true) { DetailedLogScreen(null) }; openAll(); capture("detail-bleeding-dark") }
    private fun openAll() = Unit.also { rule.onNodeWithText("body").performScrollTo().performClick(); rule.onNodeWithText("breakouts").performScrollTo().performClick(); rule.onNodeWithText("breakouts").performClick(); settle() }
    @Config(qualifiers = TALL) @Test fun detailFertility() {
        val g = with { it.copy(conditions = setOf(ConditionPack.PMDD), customTags = listOf("cold hands")) }
        runBlocking { g.repo.updateLog(TODAY) { it.copy(lhRatio = .85f, intimacy = true, protectedIntimacy = true) } }
        show(g) { DetailedLogScreen(null) }
        rule.onNodeWithText("pain").performClick()
        listOf("fertility and intimacy", "sleep", "conditions", "your own tags").forEach { rule.onNodeWithText(it).performScrollTo().performClick(); settle(100) }
        settle(); capture("detail-fertility-light")
    }
    @Config(qualifiers = TALL) @Test fun temperatureIsCheckedAndStored() {
        val g = graph { updateSettings { it.copy(stage = LifeStage.TTC) } }; show(g) { DetailedLogScreen(null) }
        rule.onNodeWithText("fertility and intimacy").performClick(); settle()
        val field = rule.onNode(hasSetTextAction() and hasContentDescription("waking temperature in °C"))
        field.performTextInput("3655"); settle(); assertEquals(3655, g.log()!!.bbtCenti)
        field.performTextReplacement("97.7"); settle(); assertNull(g.log()!!.bbtCenti); rule.onNodeWithText("°F. switch", substring = true).assertExists()
        rule.onNodeWithText("°F").performClick(); settle()
        rule.onNode(hasSetTextAction() and hasContentDescription("waking temperature in °F")).performTextInput("97.7"); settle(); assertEquals(3650, g.log()!!.bbtCenti)
    }
    @Test fun teenSeesNoFertility() {
        show(with { it.copy(stage = LifeStage.TEEN) }) { DetailedLogScreen(null) }
        rule.onNodeWithText("fertility", substring = true).assertDoesNotExist(); rule.onNodeWithText("intimacy", substring = true).assertDoesNotExist()
        rule.onNodeWithText("mood and mind").performScrollTo().performClick(); settle(); rule.onNodeWithText("high libido").assertDoesNotExist(); rule.onNodeWithText("brain fog").assertExists()
    }
    @Test fun noteSurvivesLeavingAtOnce() {
        val g = graph { }; var here by mutableStateOf(true)
        show(g) { if (here) DetailedLogScreen(null) }
        val note = rule.onNode(hasSetTextAction() and hasContentDescription("note"))
        // Scroll before freezing the clock: performScrollTo waits for an animation that a frozen clock never finishes.
        note.performScrollTo(); rule.mainClock.autoAdvance = false; note.performTextInput("slept badly")
        here = false; rule.mainClock.advanceTimeBy(100); Thread.sleep(300)
        assertEquals("slept badly", g.log()?.note)
    }
    /** Compose only redraws when state is written, so counting writes finds a screen that never settles. */
    private fun writesDuring(block: () -> Unit): Int {
        var writes = 0; val watch = androidx.compose.runtime.snapshots.Snapshot.registerApplyObserver { changed, _ -> writes += changed.size }
        try { block() } finally { watch.dispose() }
        return writes
    }
    private fun assertQuiet(what: String) {
        settle(1_500); rule.mainClock.advanceTimeBy(1_000); settle() // let it load
        assertEquals(what, 0, writesDuring { rule.mainClock.advanceTimeBy(5_000); settle() })
    }
    @Test fun screensGoQuiet() {
        var step by mutableStateOf(0)
        show(bleeding()) { when (step) { 0 -> DetailedLogScreen(null); 1 -> Sheet { QuickLogSheet(null) {} }; else -> StripScannerScreen(null) } }
        assertQuiet("detail"); rule.onNodeWithText("body").performScrollTo().performClick(); rule.onNodeWithText("breakouts").performScrollTo().performClick(); assertQuiet("detail edited")
        step = 1; assertQuiet("quick")
        assertTrue("the counter sees a tap", writesDuring { rule.onNodeWithText("heavy").performClick(); settle() } > 0)
        assertQuiet("quick edited"); step = 2; assertQuiet("strip")
    }
    @Test fun notesStayWithTheirDay() {
        val g = graph { }; show(g) { DetailedLogScreen(null) }
        rule.onNode(hasSetTextAction() and hasContentDescription("note")).performScrollTo().performTextInput("for today")
        rule.onNodeWithContentDescription("yesterday").performScrollTo().performClick(); settle()
        rule.onNodeWithText("for today").assertDoesNotExist(); assertEquals("for today", g.log()!!.note); assertEquals("", g.log(TODAY.minusDays(1))?.note.orEmpty())
        rule.onNodeWithContentDescription("Week after").assertDoesNotExist()
    }

    @Test fun scanByEye() { snap("strip-by-eye") { StripScannerScreen(null) } }
    @Config(qualifiers = "w411dp-h1100dp-420dpi") @Test fun scanSavesOnlyWhenKindIsPicked() {
        val g = graph { }; show(g) { StripScannerScreen(null) }
        rule.onNodeWithText("test line about as dark as the control").performClick()
        rule.onNodeWithText("save this result").performScrollTo().assertIsNotEnabled().performClick(); settle(); assertNull(g.log())
        rule.onNodeWithText("ovulation test (LH)").performScrollTo().performClick(); capture("strip-picked-light"); rule.onNodeWithText("save this result").performScrollTo().performClick(); settle()
        assertEquals(1f, g.log()!!.lhRatio!!, 0f); assertNull(g.log()!!.hcgRatio); assertEquals(1, nav.backs)
    }
    @Test fun scanAsk() = snap("strip-ask") { Page("read a strip", onBack = {}) { AskCamera({}, {}) } }
    @Test fun scanPane() = snap("strip-camera") { Page("read a strip", onBack = {}) { ScanPane(null, false, { Box(Modifier.fillMaxSize().background(Fyp.colors.textSoft)) }, {}, {}) } }
    @Test fun scanFailed() = snap("strip-camera-failed", dark = true) { Page("read a strip", onBack = {}) { ScanPane(Unreadable.NO_CONTROL_LINE.message, false, { Box(Modifier.fillMaxSize().background(Fyp.colors.textSoft)) }, {}, {}) } }
    @Test fun scanConfirm() = snap("strip-confirm", dark = true) { Page("read a strip", onBack = {}) { StripResult(.72f, true) { _, _ -> } } }
}
