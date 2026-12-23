// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import app.fyp.core.data.*
import app.fyp.core.engine.*
import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

class LogicTest {
    private val today = LocalDate.of(2026, 12, 20)
    private val plain = Settings()
    private fun on(day: Int, end: Int? = 5, settings: Settings = plain, history: Boolean = true): CycleSnapshot {
        val start = today.minusDays(day - 1L)
        val past = if (history) listOf(56L, 28L).map { Period(start.minusDays(it), start.minusDays(it - 4)) } else emptyList()
        return CycleEngine.snapshot(today, past + Period(start, end?.let { start.plusDays(it - 1L) }), config = EngineConfig(predict = settings.predicts))
    }
    private val nothing = CycleEngine.snapshot(today, emptyList())

    // ring
    @Test fun ringAnglesAndHitTestingAgree() {
        for (n in listOf(21, 28, 29, 45, 120)) for (d in 1..n) {
            val a = RingGeometry.radians(RingGeometry.midAngle(d, n))
            assertEquals(d, RingGeometry.dayAt(100 * kotlin.math.cos(a), 100 * kotlin.math.sin(a), n))
        }
        assertEquals(-90f, RingGeometry.startAngle(1, 28), 0f)
        assertEquals(360f, RingGeometry.sweep(1, 28, 28), .001f)
    }
    @Test fun movementAcrossTheRingIsLeftToThePage() {
        assertTrue(RingGeometry.follows(100f, 0f, 0f, 10f))
        assertFalse(RingGeometry.follows(0f, -100f, 0f, 10f))
        assertFalse(RingGeometry.follows(100f, 0f, 0f, 0f))
    }
    @Test fun arcsCoverEveryDayOnceInOrder() {
        for (day in listOf(1, 12, 28, 36)) {
            val s = on(day); val arcs = ringArcs(s)
            assertEquals((1..s.ringLength).toList(), arcs.flatMap { it.first..it.last })
        }
        assertEquals(listOf(Phase.MENSTRUAL, Phase.FOLLICULAR, Phase.OVULATORY, Phase.LUTEAL), ringArcs(on(12)).map { it.phase })
        assertNull(ringArcs(on(36)).last().phase)
    }

    // modes and copy
    @Test fun modes() {
        assertEquals(Mode.EMPTY, modeOf(nothing, plain))
        assertEquals(Mode.CYCLE, modeOf(on(12), plain))
        assertEquals(Mode.LATE, modeOf(on(34), plain))
        assertEquals(Mode.PREGNANCY, modeOf(on(12), plain.copy(stage = LifeStage.PREGNANCY)))
        assertEquals(Mode.NO_BLEEDING, modeOf(on(12), plain.copy(noBleeding = true)))
    }
    @Test fun outlookSaysTheWindow() {
        assertEquals(Outlook("period in about 5 days", "expected Dec 25 · Dec 23–27"), outlook(on(24), plain))
        assertEquals("period likely tomorrow", outlook(on(28), plain).headline)
        assertEquals("period expected today", outlook(on(29), plain).headline)
        assertEquals("period due any day now", outlook(on(30), plain).headline)
    }
    @Test fun noPhaseOrForecastWithoutPrediction() {
        for (set in listOf(plain.copy(stage = LifeStage.PREGNANCY, pregnancyLmp = today.minusDays(101)), plain.copy(noBleeding = true))) {
            val s = on(12, settings = set)
            val all = (orbText(s, set).toString() + outlook(s, set) + insight(s, set)).lowercase()
            Phase.entries.forEach { assertFalse(all, phaseName(it, false) in all) }
            assertFalse("expected" in all)
            assertNull(periodButton(s, set))
            assertFalse(showsHormones(modeOf(s, set), set))
        }
    }
    @Test fun teensNeverReadAboutFertility() {
        val teen = plain.copy(stage = LifeStage.TEEN)
        for (day in 1..120) {
            val s = on(day); val all = (orbText(s, teen).toString() + outlook(s, teen) + insight(s, teen)).lowercase()
            listOf("ovulat", "fertil", "pregnan").forEach { assertFalse("day $day: $all", it in all) }
        }
        assertFalse(showsHormones(Mode.CYCLE, teen))
        assertFalse("emergency contraception" in atypicalReasons(LifeStage.TEEN))
    }
    @Test fun lateCopy() {
        assertTrue("normal" in outlook(on(70), plain.copy(stage = LifeStage.MENOPAUSE)).headline)
        assertTrue("doctor" in insight(on(100), plain).body)
        assertTrue("calendar" in insight(on(60), plain).body)
        assertEquals("running long", orbText(on(34), plain).name)
    }
    @Test fun copyFollowsTheVoice() {
        for (st in LifeStage.entries) for (day in 1..120) {
            val set = plain.copy(stage = st); val s = on(day, settings = set)
            val i = insight(s, set)
            assertFalse("!" in i.title + i.body + outlook(s, set))
            assertEquals(i.title.lowercase(), i.title)
        }
    }
    @Test fun gestationWeeks() { assertEquals(14 to 3, gestation(today.minusDays(101), today)); assertNull(gestation(null, today)); assertNull(gestation(today.plusDays(1), today)) }

    // period button
    @Test fun buttonFitsTheState() {
        fun b(s: CycleSnapshot) = periodButton(s, plain)
        assertEquals(PeriodButton(PeriodAction.START, true), b(nothing))
        assertEquals(PeriodButton(PeriodAction.END, false), b(on(1, null)))
        assertEquals(PeriodButton(PeriodAction.END, true), b(on(4, null)))
        assertEquals(PeriodAction.REOPEN, b(on(5))!!.action)
        assertEquals(PeriodAction.LOG_BLEEDING, b(on(10))!!.action)
        assertEquals(PeriodButton(PeriodAction.START, false), b(on(17)))
        assertEquals(PeriodButton(PeriodAction.START, true), b(on(26)))
        assertEquals(PeriodButton(PeriodAction.START, true), b(on(40)))
        // Never closed: after two weeks a new start is what matters.
        assertEquals(PeriodAction.START, b(on(27, null))!!.action)
    }
    @Test fun earlierDaysStayPlausible() {
        assertEquals(3, earlierDays(PeriodAction.START, today, emptyList()).size)
        assertEquals(listOf(today.minusDays(1)), earlierDays(PeriodAction.START, today, listOf(today.minusDays(16))))
        assertEquals(listOf(today.minusDays(1), today.minusDays(2)), earlierDays(PeriodAction.END, today, listOf(today.minusDays(2))))
    }

    // hormones
    @Test fun patternIsAnchoredOnOvulation() {
        for ((o, n) in listOf(15 to 29, 26 to 40, 8 to 22)) {
            assertEquals(0f, patternPosition(1f, o, n), .001f); assertEquals(.5f, patternPosition(o.toFloat(), o, n), .001f); assertEquals(1f, patternPosition(n.toFloat(), o, n), .001f)
            assertEquals(11.5f.coerceAtMost(n.toFloat()), patternDay(patternPosition(11.5f, o, n), o, n), .01f)
        }
        val ts = (0..200).map { it / 200f }
        fun peak(h: Hormone) = ts.maxBy { hormoneLevel(h, it) }
        assertTrue(peak(Hormone.ESTROGEN) < peak(Hormone.LH)); assertTrue(peak(Hormone.LH) <= .5f); assertTrue(peak(Hormone.PROGESTERONE) > .65f)
        Hormone.entries.forEach { h -> ts.forEach { assertTrue(hormoneLevel(h, it) in 0f..1.05f) } }
    }

    // calendar
    @Test fun monthsSpanAYearEachWay() {
        val m = calendarMonths(nothing)
        assertEquals(YearMonth.of(2025, 12), m.first()); assertEquals(YearMonth.of(2027, 12), m.last()); assertEquals(25, m.size)
        val old = CycleEngine.snapshot(today, listOf(Period(LocalDate.of(2024, 3, 2), LocalDate.of(2024, 3, 5))))
        assertEquals(YearMonth.of(2024, 3), calendarMonths(old).first())
    }
    @Test fun gridAlignsToTheFirstWeekday() {
        for (first in listOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY)) {
            val w = monthWeeks(YearMonth.of(2026, 12), on(12), emptySet(), first, true)
            w.forEach { row -> row.cells.forEachIndexed { i, c -> if (c != null) assertEquals(first.plus(i.toLong()), c.date.dayOfWeek) }; assertEquals(7, row.cells.size) }
            assertEquals(31, w.sumOf { r -> r.cells.count { it != null } })
        }
    }
    @Test fun periodPillContinuesAcrossRows() {
        // Dec 5 is a Saturday, so this period spans two Sunday-first rows.
        val s = CycleEngine.snapshot(today, listOf(Period(LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 8))))
        val runs = monthWeeks(YearMonth.of(2026, 12), s, emptySet(), DayOfWeek.SUNDAY, true).flatMap { it.runs }.filter { it.band == Band.LOGGED }
        assertEquals(listOf(BandRun(5, 6, Band.LOGGED, false, true), BandRun(0, 2, Band.LOGGED, true, false)), runs)
    }
    @Test fun fertilityHiddenWhenAsked() {
        val s = on(12)
        fun cells(show: Boolean) = monthWeeks(YearMonth.of(2026, 12), s, emptySet(), DayOfWeek.MONDAY, show).flatMap { it.cells }.filterNotNull()
        assertTrue(cells(true).any { it.fertile } && cells(true).any { it.ovulation })
        assertTrue(cells(false).none { it.fertile || it.ovulation })
    }
    @Test fun sheetEditsFitTheDay() {
        val s = on(20)
        assertEquals(emptyList<SheetEdit>(), sheetEdits(today.plusDays(1), s))
        val start = s.current!!.start
        assertEquals(listOf(SheetEdit.END, SheetEdit.REMOVE), sheetEdits(start.plusDays(2), s))
        assertEquals(listOf(SheetEdit.REMOVE), sheetEdits(start.plusDays(4), s))
        assertEquals(listOf(SheetEdit.EXTEND), sheetEdits(start.plusDays(6), s))
        assertEquals(emptyList<SheetEdit>(), sheetEdits(start.plusDays(10), s))
        assertEquals(listOf(SheetEdit.START), sheetEdits(start.plusDays(16), s))
        assertEquals(listOf(SheetEdit.START), sheetEdits(today, nothing))
    }
    @Test fun summaryRespectsStageAndUnits() {
        val l = DailyLog(today, flow = Flow.SUPER_HEAVY, pain = 7, intimacy = true, bbtCenti = 3650)
        assertTrue("flow" to "super heavy" in logSummary(l, plain)); assertTrue("pain" to "7 of 10, strong" in logSummary(l, plain))
        assertTrue("temperature" to "97.70 °F" in logSummary(l, plain.copy(fahrenheit = true)))
        assertTrue(logSummary(l, plain.copy(stage = LifeStage.TEEN)).none { it.first in listOf("intimacy", "temperature") })
        assertFalse(DailyLog(today).hasContent())
    }
    @Test fun reasons() {
        assertNull(chosenReason(CycleRow(today), LifeStage.CYCLE))
        assertEquals("travel", chosenReason(CycleRow(today, atypical = true, atypicalReason = "travel"), LifeStage.CYCLE))
        assertEquals("other", chosenReason(CycleRow(today, atypical = true, atypicalReason = "moved house"), LifeStage.CYCLE))
    }
}
