// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import app.fyp.core.AppGraph
import app.fyp.core.CareTab
import app.fyp.core.Dest
import app.fyp.core.data.CycleRow
import app.fyp.testkit.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TodayInteractionTest : SnapTest() {
    private fun AppGraph.rows() = runBlocking { repo.dao.cyclesNow() }
    private fun orb() = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
    private fun orbState() = orb().fetchSemanticsNode().config[SemanticsProperties.StateDescription]

    /** With the clock held, state changes only reach composition after the looper runs. */
    private fun pass(ms: Long) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }

    @Test fun startUndoAndMove() {
        val g = graph(seed = {})
        show(g) { TodayScreen() }
        rule.onNodeWithText("my period started").performClick(); settle()
        assertEquals(listOf(CycleRow(TODAY)), g.rows())
        capture("today-receipt-light")
        rule.onNodeWithText("yesterday").performClick(); settle()
        assertEquals(listOf(CycleRow(TODAY.minusDays(1))), g.rows())
        rule.onNodeWithText("undo").performClick(); settle()
        assertEquals(emptyList<CycleRow>(), g.rows())
    }

    @Test fun endThenReopen() {
        val g = graph { seedHistory(TODAY, 4) }
        show(g) { TodayScreen() }
        rule.onNodeWithText("my period ended").performClick(); settle()
        assertEquals(TODAY, g.rows().last().end)
        rule.onNodeWithText("it hasn't ended yet").performClick(); settle()
        assertNull(g.rows().last().end)
    }

    @Test fun ringTapPreviewsThenReturns() {
        show { TodayScreen() }
        assertTrue(orbState().startsWith("day 24"))
        rule.mainClock.autoAdvance = false
        orb().performTouchInput { val r = width / 2f - 26 * density; click(Offset(width / 2f + r, height / 2f)) }
        pass(700)
        assertTrue(orbState(), orbState().startsWith("day 8, follicular"))
        capture("today-preview-light")
        pass(6000)
        assertTrue(orbState(), orbState().startsWith("day 24"))
    }

    @Test fun ringDragFollowsFinger() {
        show { TodayScreen() }
        rule.mainClock.autoAdvance = false
        orb().performTouchInput {
            val r = width / 2f - 26 * density; val c = Offset(width / 2f, height / 2f)
            down(c + Offset(r, 0f))
            for (a in 5..90 step 5) RingGeometry.radians(a.toFloat()).let { moveTo(c + Offset(r * kotlin.math.cos(it), r * kotlin.math.sin(it))) }
        }
        pass(600)
        assertTrue(orbState(), orbState().startsWith("day 15"))
        orb().performTouchInput { up() }
    }

    @Test fun talkBackCanAdjust() {
        show { TodayScreen() }
        rule.mainClock.autoAdvance = false
        orb().performSemanticsAction(SemanticsActions.SetProgress) { it(3f) }
        pass(300)
        assertTrue(orbState(), orbState().startsWith("day 3, menstrual"))
    }

    @Test fun waterAndLinks() {
        val g = graph(seed = {})
        show(g) { TodayScreen() }
        rule.onNodeWithContentDescription("water, 0 of 8 glasses").performScrollTo().performClick(); settle()
        rule.onNodeWithContentDescription("iron, 0 today").performClick(); settle()
        val n = runBlocking { g.repo.nutrition(TODAY).first() }
        assertEquals(1, n.water); assertEquals(1, n.iron)
        rule.onNodeWithText("food ideas").performClick()
        rule.onNodeWithContentDescription("Profile and privacy").performScrollTo().performClick()
        assertEquals(listOf(Dest.Care(CareTab.EAT), Dest.Profile), nav.visited)
    }
}
