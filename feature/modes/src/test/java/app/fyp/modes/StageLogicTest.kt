// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.modes

import app.fyp.core.data.*
import app.fyp.core.engine.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class StageLogicTest {
    private val today = LocalDate.of(2026, 12, 20)
    private fun ago(n: Long) = today.minusDays(n)
    private fun snap(start: Long, config: EngineConfig = EngineConfig()) = CycleEngine.snapshot(today, listOf(Period(ago(start), ago((start - 4).coerceAtLeast(0)))), emptyList(), config)

    @Test fun `weeks and days from last period`() {
        val p = Pregnancy(ago(171), today)
        assertEquals(24 to 3, p.week to p.day); assertEquals(109, p.daysToGo); assertEquals(today.plusDays(109), p.due)
        assertEquals(ago(171), Pregnancy.lmpFrom(p.due))
    }
    @Test fun `pregnancy dates must be plausible`() {
        assertNull(Pregnancy.problem(today, today)); assertNull(Pregnancy.problem(ago(301), today))
        assertNotNull(Pregnancy.problem(ago(302), today)); assertNotNull(Pregnancy.problem(today.plusDays(1), today))
    }
    @Test fun `there is a note for every week from 4 to 41`() {
        assertTrue(WeekNotes.weeks.all { WeekNotes.at(it) != null }); assertNull(WeekNotes.at(3)); assertNull(WeekNotes.at(42))
        assertTrue(WeekNotes.at(37)!!.baby.contains("37 weeks")); assertTrue(WeekNotes.at(24)!!.you.contains("24 weeks")); assertTrue(WeekNotes.at(40)!!.baby.contains("due date"))
    }

    @Test fun `switching to a fertility stage brings bleeding back`() {
        val s = Settings(noBleeding = true)
        assertFalse(s.switchTo(LifeStage.TTC).noBleeding); assertTrue(s.switchTo(LifeStage.MENOPAUSE).noBleeding)
        assertEquals(today, s.switchTo(LifeStage.PREGNANCY, today).pregnancyLmp)
    }
    @Test fun `after pregnancy forecasts stay paused`() {
        val s = Settings(stage = LifeStage.PREGNANCY, pregnancyLmp = today).afterPregnancy()
        assertEquals(LifeStage.CYCLE, s.stage); assertFalse(s.predicts); assertNull(s.pregnancyLmp)
    }

    @Test fun `chance words follow the days around ovulation`() {
        val o = today
        assertEquals(listOf(Chance.LOW, Chance.MEDIUM, Chance.MEDIUM, Chance.MEDIUM, Chance.HIGHER, Chance.HIGHER, Chance.HIGHER, Chance.LOW), (-6L..1L).map { Chance.on(o.plusDays(it), o) })
    }
    @Test fun `countdown through a 28 day cycle`() {
        // Ovulation is estimated on day 15.
        assertEquals("fertile days may start in 4 days", TtcState.of(snap(5))!!.headline)
        assertEquals("fertile days may start tomorrow", TtcState.of(snap(8))!!.headline)
        assertEquals("ovulation may be in 5 days", TtcState.of(snap(9))!!.headline)
        assertEquals("ovulation may be today", TtcState.of(snap(14))!!.headline)
        val wait = TtcState.of(snap(20))!!
        assertEquals("the two-week wait, day 6", wait.headline); assertEquals(today.plusDays(8), wait.periodDue)
        assertEquals(today.plusDays(8 + 9), wait.nextWindow)
        assertEquals("your period is later than expected", TtcState.of(snap(35))!!.headline)
    }
    @Test fun `no ttc estimate without data or forecasts`() {
        assertNull(TtcState.of(CycleEngine.snapshot(today, emptyList()))); assertNull(TtcState.of(snap(5, EngineConfig(predict = false))))
    }

    @Test fun `twelve month count restarts on any bleeding`() {
        val c = PeriodFreeCount.of(snap(200), emptyList())!!
        assertEquals(196, c.days); assertFalse(c.reached); assertEquals(ago(196).plusYears(1), c.goal)
        assertEquals(30, PeriodFreeCount.of(snap(200), listOf(DailyLog(ago(30), flow = Flow.SPOTTING)))!!.days)
        assertTrue(PeriodFreeCount.of(snap(380), emptyList())!!.reached)
        assertNull(PeriodFreeCount.of(CycleEngine.snapshot(today, emptyList()), emptyList()))
    }

    private fun contraction(startMin: Double, seconds: Int?) = LifeEvent(type = LifeEventType.CONTRACTION, startMillis = (startMin * 60_000).toLong(), endMillis = seconds?.let { (startMin * 60_000).toLong() + it * 1000L })
    @Test fun `contraction averages`() {
        val now = 200 * 60_000L
        val s = ContractionSummary.of(listOf(contraction(10.0, 60), contraction(180.0, 40), contraction(186.0, 50), contraction(191.0, 60), contraction(199.5, null)), now)
        assertEquals(4, s.count); assertEquals(50, s.lastingSeconds); assertEquals(390, s.everySeconds)
        assertEquals(ContractionSummary(0, null, null), ContractionSummary.of(emptyList(), now))
        assertNull(ContractionSummary.of(listOf(contraction(150.0, 1200)), now).lastingSeconds)
    }
    @Test fun `weights in both units`() {
        assertEquals(64_500, Weight.parse("64,5", false)); assertEquals("142.0 lb", Weight.format(Weight.parse("142", true)!!, true)); assertNull(Weight.parse("6", false)); assertNull(Weight.parse("x", false))
    }

    @Test fun `chart covers the cycle, finds the shift and breaks the line at gaps`() {
        val span = snap(24).current!!
        val logs = (0..24).filter { it !in 8..10 }.map { DailyLog(span.start.plusDays(it.toLong()), bbtCenti = if (it >= 17) 3680 else 3640) } + DailyLog(ago(100), bbtCenti = 3900)
        val m = ChartModel.of(span, logs, today)
        assertEquals(25, m.days.size); assertEquals(2, m.lines.size); assertEquals(3645, m.shift!!.coverlineCenti); assertEquals(OvulationSource.BBT, m.ovulation!!.source)
        assertTrue(m.range.last - m.range.first >= 80); assertTrue(m.days[4].bleeding); assertFalse(m.days[5].bleeding)
        assertTrue(ChartModel.of(span, emptyList(), today).isEmpty)
    }
}
