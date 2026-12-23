// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core

import app.fyp.core.engine.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CycleEngineTest {
    private val d = LocalDate.of(2026, 1, 1)
    private fun starts(vararg lengths: Int, atypicalAt: Int = -1): List<Period> {
        var s = d
        val out = mutableListOf(Period(s, s.plusDays(4), atypicalAt == 0))
        lengths.forEachIndexed { i, l -> s = s.plusDays(l.toLong()); out += Period(s, s.plusDays(4), atypicalAt == i + 1) }
        return out
    }
    private fun snap(p: List<Period>, day: Long = 0, ov: List<Ovulation> = emptyList(), c: EngineConfig = EngineConfig()) =
        CycleEngine.snapshot(p.last().start.plusDays(day), p, ov, c)

    @Test fun firstMonthUsesTypicalLength() {
        val s = snap(starts(), 3, c = EngineConfig(typicalCycleLength = 31))
        assertEquals(d.plusDays(31), s.forecast!!.nextPeriod)
        assertEquals(Basis.TYPICAL_LENGTH, s.forecast!!.basis)
        assertEquals(4, s.cycleDay)
        assertEquals(28, s.daysUntilNext)
    }
    @Test fun recentCyclesWeighMore() {
        // (26*1 + 28*2 + 32*3) / 6 = 29.67
        val s = snap(starts(26, 28, 32))
        assertEquals(29.67, s.stats.averageLength, .01)
        assertEquals(s.periods.last().start.plusDays(30), s.forecast!!.nextPeriod)
    }
    @Test fun onlyLastSixCyclesCount() = assertEquals(28.0, snap(starts(40, 40, 28, 28, 28, 28, 28, 28)).stats.averageLength, .001)
    @Test fun atypicalCycleIsExcluded() {
        val s = snap(starts(28, 50, 28, atypicalAt = 1))
        assertEquals(listOf(28, 28), s.stats.lengths)
        assertEquals(28.0, s.stats.averageLength, .001)
    }
    @Test fun missedLogsAreNotACycle() = assertEquals(listOf(28, 29), snap(starts(28, 120, 29)).stats.lengths)
    @Test fun windowGrowsWithVariation() {
        val steady = snap(starts(28, 28, 28)).forecast!!
        val erratic = snap(starts(24, 38, 29, 45)).forecast!!
        assertEquals(1, steady.nextPeriod.toEpochDay() - steady.earliest.toEpochDay())
        assertTrue(erratic.latest.toEpochDay() - erratic.nextPeriod.toEpochDay() >= 8)
    }
    @Test fun confirmedOvulationAnchorsForecast() {
        val p = starts(28, 28)
        val ov = p.last().start.plusDays(19)
        val s = snap(p, 21, listOf(Ovulation(ov, OvulationSource.LH)))
        assertEquals(ov.plusDays(14), s.forecast!!.nextPeriod)
        assertEquals(Basis.CONFIRMED_OVULATION, s.forecast!!.basis)
    }
    @Test fun personalLutealLengthIsLearned() {
        val p = starts(28, 28)
        val ovs = listOf(Ovulation(d.plusDays(16), OvulationSource.BBT), Ovulation(d.plusDays(44), OvulationSource.BBT))
        assertEquals(12, snap(p, ov = ovs).stats.averageLutealLength)
    }
    @Test fun phasesAcrossA28DayCycle() {
        val s = snap(starts(28, 28, 28), 0)
        val start = s.current!!.start
        fun at(day: Int) = s.day(start.plusDays(day - 1L)).phase
        assertEquals(Phase.MENSTRUAL, at(1)); assertEquals(Phase.MENSTRUAL, at(5)); assertEquals(Phase.FOLLICULAR, at(6))
        assertEquals(Phase.OVULATORY, at(15)); assertEquals(Phase.LUTEAL, at(17)); assertEquals(Phase.LUTEAL, at(28))
        assertEquals(Phase.MENSTRUAL, at(29)); assertTrue(s.day(start.plusDays(28)).predictedPeriod)
        assertEquals(1, s.day(start.plusDays(28)).cycleDay)
    }
    @Test fun latePeriodCountsUpAndKeepsProjecting() {
        val s = snap(starts(28, 28, 28), 33)
        assertEquals(-5, s.daysUntilNext); assertEquals(4, s.daysLate)
        assertEquals(34, s.cycleDay); assertEquals(Phase.LUTEAL, s.phase)
        assertFalse(s.day(s.today).predictedPeriod)
        assertTrue(s.upcoming[1].nextPeriod > s.today)
    }
    @Test fun noPredictionMode() {
        val s = snap(starts(28), 40, c = EngineConfig(predict = false))
        assertNull(s.forecast); assertNull(s.phase); assertTrue(s.upcoming.isEmpty()); assertEquals(41, s.cycleDay)
    }
    @Test fun emptyHistoryIsSafe() {
        val s = CycleEngine.snapshot(d, emptyList())
        assertNull(s.forecast); assertNull(s.cycleDay); assertNull(s.phase); assertEquals(28, s.ringLength)
    }
    @Test fun openPeriodRunsToTodayThenStops() {
        val p = listOf(Period(d))
        assertTrue(CycleEngine.snapshot(d.plusDays(7), p).isBleeding)
        assertFalse(CycleEngine.snapshot(d.plusDays(12), p).isBleeding)
        assertTrue(CycleEngine.snapshot(d.plusDays(1), p).day(d.plusDays(3)).predictedPeriod)
    }
    @Test fun futureStartsAreIgnored() = assertTrue(CycleEngine.snapshot(d, listOf(Period(d.plusDays(3)))).periods.isEmpty())

    @Test fun editorMergesAdjacentStarts() {
        val one = PeriodEditor.start(emptyList(), d.plusDays(2))
        assertEquals(listOf(Period(d)), PeriodEditor.start(one, d))
        assertEquals(one, PeriodEditor.start(one, d.plusDays(4)))
        assertEquals(2, PeriodEditor.start(one, d.plusDays(30)).size)
    }
    @Test fun startSoonAfterAPeriodIsNotANewCycle() {
        val closed = listOf(Period(d, d.plusDays(4)))
        assertEquals(listOf(Period(d, d.plusDays(5))), PeriodEditor.start(closed, d.plusDays(5)))
        assertEquals(closed, PeriodEditor.start(closed, d.plusDays(12)))
        assertFalse(PeriodEditor.canStart(closed, d.plusDays(12)))
        assertEquals(2, PeriodEditor.start(closed, d.plusDays(21)).size)
    }
    @Test fun editorEndsAndRefusesDistantEnd() {
        val one = PeriodEditor.start(emptyList(), d)
        assertEquals(d.plusDays(4), PeriodEditor.end(one, d.plusDays(4)).single().end)
        assertNull(PeriodEditor.end(one, d.plusDays(20)).single().end)
    }

    @Test fun bbtThreeOverSix() {
        val temps = listOf(3640, 3645, 3638, 3650, 3642, 3644, 3662, 3668, 3672)
        val shift = Fertility.bbtShift(temps.mapIndexed { i, t -> FertilitySign(d.plusDays(i.toLong()), t) })!!
        assertEquals(d.plusDays(5), shift.ovulation); assertEquals(3655, shift.coverlineCenti)
        assertNull(Fertility.bbtShift(temps.dropLast(1).mapIndexed { i, t -> FertilitySign(d.plusDays(i.toLong()), t) }))
    }
    @Test fun lhAndFluidEvidence() {
        assertEquals(Ovulation(d.plusDays(1), OvulationSource.LH), Fertility.ovulation(listOf(FertilitySign(d.minusDays(1), lhRatio = .5f), FertilitySign(d, lhRatio = 1.1f))))
        val f = listOf(CervicalFluid.EGG_WHITE, CervicalFluid.STICKY, CervicalFluid.DRY, CervicalFluid.DRY).mapIndexed { i, c -> FertilitySign(d.plusDays(i.toLong()), fluid = c) }
        assertEquals(d, Fertility.ovulation(f)!!.date); assertNull(Fertility.ovulation(f.dropLast(1)))
    }
    @Test fun hormonesPeakWhereExpected() {
        val lh = (1..35).maxByOrNull { HormoneCurve.at(it.toFloat(), 35, 21).lh }!!
        val pg = (1..35).maxByOrNull { HormoneCurve.at(it.toFloat(), 35, 21).progesterone }!!
        assertTrue(lh in 19..21); assertTrue(pg in 26..30)
    }
}
