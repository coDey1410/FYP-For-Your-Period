// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import app.fyp.core.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ReliefLogicTest {
    private val day = LocalDate.of(2026, 12, 1)
    private var clock = 0L
    private fun relief(t: ReliefType, b: Int?, a: Int?) = ReliefSession(0, day, clock++, t, 300, painBefore = b, painAfter = a)
    private fun workout(at: Long, b: Int?, a: Int?) = WorkoutSession(0, day, at, "r", "r", 300, 3, painBefore = b, painAfter = a)

    @Test fun ranksByAverageDropAndNeedsTwoRatedSessions() {
        val r = effectiveness(rated(listOf(
            relief(ReliefType.HEAT, 7, 4), relief(ReliefType.HEAT, 6, 3),
            relief(ReliefType.BREATHING, 5, 4), relief(ReliefType.BREATHING, 5, 4), relief(ReliefType.BREATHING, 5, null),
            relief(ReliefType.MASSAGE, 9, 0),
        ), emptyList()))
        assertEquals(listOf(ReliefType.HEAT, ReliefType.BREATHING), r.map { it.type })
        assertEquals(3.0, r[0].drop, 1e-9); assertEquals(2, r[1].sessions)
    }
    @Test fun painFreeAndUnratedSessionsAreIgnored() =
        assertTrue(rated(listOf(relief(ReliefType.HEAT, 0, 0), relief(ReliefType.HEAT, null, 3)), emptyList()).isEmpty())
    @Test fun workoutsCountAsStretchOnce() {
        val s = ReliefSession(0, day, 500, ReliefType.STRETCH, 300, painBefore = 6, painAfter = 3)
        val r = effectiveness(rated(listOf(s), listOf(workout(500, 6, 3), workout(900, 5, 4))))
        assertEquals(2, r.single().sessions); assertEquals(2.0, r.single().drop, 1e-9)
    }

    @Test fun provenComesFirstThenDefaultsThenWhatDidNotHelp() {
        val h = listOf(Helped(ReliefType.REST, 3, 6.0, 3.0), Helped(ReliefType.HEAT, 2, 5.0, 5.0))
        val s = suggestions(h, setOf(PainArea.PELVIS), 5, LifeStage.CYCLE, 5)
        assertEquals(ReliefType.REST, s.first().type); assertNotNull(s.first().helped)
        assertEquals(ReliefType.HEAT, s.last().type); assertNull(s.last().helped)
    }
    @Test fun pregnancyNeverPushesHeatOrMassage() {
        val h = listOf(Helped(ReliefType.HEAT, 5, 8.0, 2.0), Helped(ReliefType.MASSAGE, 5, 8.0, 2.0))
        assertEquals(setOf(ReliefType.BREATHING, ReliefType.REST), suggestions(h, emptySet(), 6, LifeStage.PREGNANCY).map { it.type }.toSet())
    }
    @Test fun headacheAloneSkipsHeat() = assertFalse(suggestions(emptyList(), setOf(PainArea.HEAD), 6, LifeStage.CYCLE).any { it.type == ReliefType.HEAT })
    @Test fun decimals() { assertEquals("2.5", oneDecimal(2.46)); assertEquals("3", oneDecimal(2.96)); assertEquals("0.3", oneDecimal(1 / 3.0)) }

    @Test fun breathFollowsFourFourSix() {
        assertEquals(14, BREATH_SECONDS)
        assertEquals(Breath(BreathStep.IN, 1, 0f, 0), breathAt(0))
        assertEquals(BreathStep.IN, breathAt(3_999).step); assertEquals(4, breathAt(3_999).count); assertEquals(1f, breathAt(3_999).fullness, .001f)
        assertEquals(Breath(BreathStep.HOLD, 1, 1f, 0), breathAt(4_000))
        assertEquals(BreathStep.OUT, breathAt(8_000).step); assertEquals(1f, breathAt(8_000).fullness, .001f)
        assertEquals(.5f, breathAt(11_000).fullness, .001f)
        assertEquals(6, breathAt(13_999).count)
        assertEquals(Breath(BreathStep.IN, 1, 0f, 1), breathAt(14_000))
        BreathLength.entries.forEach { assertEquals(0, it.seconds % BREATH_SECONDS) }
    }

    private val run = HeatRun(startElapsed = 10_000, endElapsed = 10_000 + 20 * 60_000L, startWall = 1_000_000, boot = 3, painBefore = 6)
    @Test fun heatRemaining() {
        assertEquals(1200, run.remainingSeconds(10_000, 3)); assertEquals(1200, run.remainingSeconds(10_001, 3))
        assertEquals(1, run.remainingSeconds(run.endElapsed - 1, 3)); assertEquals(0, run.remainingSeconds(run.endElapsed, 3))
        assertEquals(0, run.remainingSeconds(run.endElapsed + 99_999, 3))
        assertFalse(run.isOver(run.endElapsed - 1, 3)); assertTrue(run.isOver(run.endElapsed, 3))
    }
    @Test fun heatSpentIsClampedAndSurvivesReboot() {
        assertEquals(65, run.spentSeconds(75_900, 3, 0)); assertEquals(1200, run.spentSeconds(99_999_999, 3, 0))
        assertTrue(run.isOver(500, 4)); assertEquals(0, run.remainingSeconds(500, 4))
        assertEquals(300, run.spentSeconds(500, 4, 1_300_000)); assertEquals(0, run.spentSeconds(500, 4, 5))
    }

    @Test fun guidesAreShortAndStepThrough() {
        Guides.all.forEach { assertTrue(it.id, it.seconds in 60..90) }
        val g = Guides.find(Guides.MASSAGE)!!
        assertEquals(0 to 12, g.at(0)); assertEquals(0 to 1, g.at(11_500)); assertEquals(1 to 25, g.at(12_000)); assertEquals(4 to 0, g.at(999_999))
        assertNull(Guides.find("nope"))
    }
    @Test fun words() {
        assertEquals("45 sec", duration(45)); assertEquals("1 min 15 sec", duration(75)); assertEquals("20 min", duration(1200))
        assertTrue(closing(8, 8).contains("doctor")); assertTrue(closing(6, 3).contains("helped"))
    }
}
