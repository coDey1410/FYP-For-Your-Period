// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import androidx.compose.ui.test.*
import app.fyp.core.data.*
import app.fyp.core.AppGraph
import app.fyp.core.Dest
import app.fyp.testkit.*
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CalendarSnapTest : SnapTest() {
    private fun stage(s: LifeStage) = graph { seedHistory(); updateSettings { it.copy(stage = s) } }
    private fun sheet(name: String, day: String, g: AppGraph = graph(), dark: Boolean = false) {
        show(g, dark) { CalendarScreen() }
        rule.onNode(hasContentDescription(day, substring = true) and hasClickAction()).performClick()
        settle()
        rule.onAllNodes(isRoot())[1].captureRoboImage("${System.getProperty("snapshotDir")}/$name.png")
    }

    @Test fun light() = snap("calendar") { CalendarScreen() }
    @Test fun dark() = snap("calendar", dark = true) { CalendarScreen() }
    @Test fun ongoingPeriod() = snap("calendar-ongoing", graph { seedHistory(TODAY, 2) }) { CalendarScreen() }
    @Test fun teen() = snap("calendar-teen", stage(LifeStage.TEEN)) { CalendarScreen() }
    @Test fun pregnancy() = snap("calendar-pregnancy", stage(LifeStage.PREGNANCY)) { CalendarScreen() }
    @Test fun empty() = snap("calendar-empty", graph { }) { CalendarScreen() }
    @Test fun mono() = snap("calendar-mono", theme = ThemeId.MONO) { CalendarScreen() }
    @Test fun sheetPeriodDay() = sheet("calendar-sheet-period-light", "December 1,")
    @Test fun sheetDark() = sheet("calendar-sheet-dark", "December 10", dark = true)

    @Test fun futureDayCannotBeLogged() {
        sheet("calendar-sheet-future-light", "December 27")
        rule.onNodeWithText("this day hasn't happened yet", substring = true).assertExists()
        rule.onNodeWithText("edit log").assertDoesNotExist()
        rule.onNodeWithText("log this day").assertDoesNotExist()
        rule.onNodeWithText("period started this day").assertDoesNotExist()
    }

    @Test fun removeThenUndo() {
        val g = graph()
        sheet("calendar-sheet-tmp", "December 1,", g)
        rule.onNodeWithText("remove this period").performScrollTo().performClick(); settle()
        assertEquals(4, runBlocking { g.repo.dao.cyclesNow().size })
        rule.onNodeWithText("undo").performScrollTo().performClick(); settle()
        assertEquals(5, runBlocking { g.repo.dao.cyclesNow().size })
    }

    @Test fun markAtypical() {
        val g = graph()
        sheet("calendar-sheet-tmp", "December 10", g)
        rule.onNodeWithText("travel").performScrollTo().performClick(); settle()
        runBlocking { g.repo.dao.cyclesNow().last() }.let { assertTrue(it.atypical); assertEquals("travel", it.atypicalReason) }
        rule.onNodeWithText("travel").performClick(); settle()
        assertFalse(runBlocking { g.repo.dao.cyclesNow().last().atypical })
    }

    @Test fun sheetOpensLogs() {
        sheet("calendar-sheet-tmp", "December 10")
        rule.onNodeWithText("edit log").performClick(); settle()
        assertEquals(listOf<Dest>(Dest.QuickLog(TODAY.withDayOfMonth(10))), nav.visited)
    }

    @Test fun todayShortcutComesBack() {
        show { CalendarScreen() }
        rule.onNodeWithText("today").assertDoesNotExist()
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(24); settle()
        rule.onNodeWithText("december", substring = true).assertTextContains("2027", substring = true)
        rule.onNodeWithText("today").performClick(); settle()
        rule.onNode(hasContentDescription("today, Sunday, December 20", substring = true)).assertIsDisplayed()
    }
}
