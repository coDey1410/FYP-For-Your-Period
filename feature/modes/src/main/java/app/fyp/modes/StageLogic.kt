// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.modes

import app.fyp.core.data.*
import app.fyp.core.engine.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private fun between(a: LocalDate, b: LocalDate) = ChronoUnit.DAYS.between(a, b).toInt()

/** Changes stage without leaving settings that contradict it. */
fun Settings.switchTo(to: LifeStage, lmp: LocalDate? = null): Settings = copy(
    stage = to,
    // These two are built on a bleeding cycle.
    noBleeding = if (to == LifeStage.TTC || to == LifeStage.FAM) false else noBleeding,
    pregnancyLmp = if (to == LifeStage.PREGNANCY) lmp ?: pregnancyLmp else pregnancyLmp,
)
/** After a pregnancy, however it ended: no forecasts until periods return. */
fun Settings.afterPregnancy(): Settings = copy(stage = LifeStage.CYCLE, noBleeding = true, pregnancyLmp = null)

enum class Chance(val label: String, val level: Int) { LOW("low", 1), MEDIUM("medium", 2), HIGHER("higher", 3);
    companion object {
        /** Words instead of a percentage, because the inputs don't support one. */
        fun on(date: LocalDate, ovulation: LocalDate): Chance = Fertility.conceptionChance(between(ovulation, date)).let { if (it >= .25) HIGHER else if (it >= .1) MEDIUM else LOW }
    }
}

/** Where a cycle stands for someone trying to conceive. All dates are estimates unless [confirmed]. */
data class TtcState(
    val today: LocalDate, val ovulation: LocalDate, val confirmed: Boolean, val periodDue: LocalDate, val nextWindow: LocalDate?,
    val late: Int,
) {
    val chance get() = Chance.on(today, ovulation)
    val windowStart: LocalDate get() = ovulation.minusDays(5)
    /** 1 on the day after ovulation; zero or less before. */
    val daysPast get() = between(ovulation, today)
    val waiting get() = daysPast >= 1
    val headline: String get() = when {
        today < windowStart -> between(today, windowStart).let { if (it == 1) "fertile days may start tomorrow" else "fertile days may start in $it days" }
        today < ovulation -> between(today, ovulation).let { if (it == 1) "ovulation may be tomorrow" else "ovulation may be in $it days" }
        today == ovulation -> "ovulation may be today"
        late > 0 -> "your period is later than expected"
        else -> "the two-week wait, day $daysPast"
    }
    companion object {
        fun of(s: CycleSnapshot): TtcState? {
            val span = s.current ?: return null; val forecast = s.forecast ?: return null
            val next = s.upcoming.firstOrNull { it.nextPeriod >= s.today }; val after = s.upcoming.firstOrNull { next != null && it.nextPeriod > next.nextPeriod }
            val window = if (next == null || after == null) null else CycleEngine.estimateOvulation(next.nextPeriod, after.nextPeriod, s.stats.averageLutealLength).minusDays(5)
            return TtcState(s.today, span.ovulation, span.ovulationConfirmed, forecast.nextPeriod, window, s.daysLate)
        }
    }
}

/** Time since the last bleeding of any kind, counted towards twelve months. */
data class PeriodFreeCount(val lastBleed: LocalDate, val today: LocalDate) {
    val days get() = between(lastBleed, today)
    val goal: LocalDate get() = lastBleed.plusYears(1)
    val reached get() = today >= goal
    val daysToGo get() = between(today, goal).coerceAtLeast(0)
    val progress get() = (days / between(lastBleed, goal).toFloat()).coerceIn(0f, 1f)
    companion object {
        fun of(s: CycleSnapshot, logs: List<DailyLog>): PeriodFreeCount? {
            val period = s.spans.lastOrNull()?.periodEnd?.let { minOf(it, s.today) }
            val flow = logs.filter { it.flow != null && it.date <= s.today }.maxOfOrNull { it.date }
            return listOfNotNull(period, flow).maxOrNull()?.let { PeriodFreeCount(it, s.today) }
        }
    }
}

/** One cycle laid out by day for the symptothermal chart. */
data class ChartModel(val span: CycleSpan, val days: List<Day>, val shift: BbtShift?, val ovulation: Ovulation?) {
    data class Day(val number: Int, val date: LocalDate, val log: DailyLog?, val bleeding: Boolean)
    val temps get() = days.filter { it.log?.bbtCenti != null }
    val isEmpty get() = days.none { it.log?.toSign() != null }
    /** Hundredths of a degree, never less than 0.8 °C tall so small wobbles don't look dramatic. */
    val range: IntRange get() {
        val t = temps.map { it.log!!.bbtCenti!! }; if (t.isEmpty()) return 3600..3700
        val lo = t.min() - 10; val hi = t.max() + 10; val pad = ((80 - (hi - lo)) / 2).coerceAtLeast(0)
        return (lo - pad)..(hi + pad)
    }
    /** Readings joined by a line; a gap of more than two days breaks it. */
    val lines: List<List<Day>> get() = temps.fold(mutableListOf<MutableList<Day>>()) { out, d ->
        if (out.isEmpty() || d.number - out.last().last().number > 2) out += mutableListOf(d) else out.last() += d; out
    }

    companion object {
        private const val LONGEST = 90
        fun of(span: CycleSpan, logs: List<DailyLog>, today: LocalDate): ChartModel {
            val last = span.next?.minusDays(1) ?: today
            val count = (between(span.start, last) + 1).coerceIn(1, LONGEST)
            val byDate = logs.associateBy { it.date }
            val days = (0 until count).map { i -> val d = span.start.plusDays(i.toLong()); Day(i + 1, d, byDate[d], d <= span.periodEnd) }
            val signs = days.mapNotNull { it.log?.toSign() }
            return ChartModel(span, days, Fertility.bbtShift(signs), Fertility.ovulation(signs))
        }
    }
}

fun temperature(centi: Int, fahrenheit: Boolean) = if (fahrenheit) "%.2f °F".format(centi * .018 + 32) else "%.2f °C".format(centi / 100.0)
fun fluidLabel(f: CervicalFluid) = f.name.lowercase().replace('_', '-')
