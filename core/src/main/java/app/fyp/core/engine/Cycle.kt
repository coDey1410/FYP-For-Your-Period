// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.engine

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class Phase { MENSTRUAL, FOLLICULAR, OVULATORY, LUTEAL }

/** One logged period. [end] is inclusive and null while bleeding is still open. */
data class Period(val start: LocalDate, val end: LocalDate? = null, val atypical: Boolean = false)

enum class OvulationSource { BBT, LH, CERVICAL_FLUID, MANUAL }
data class Ovulation(val date: LocalDate, val source: OvulationSource)

data class EngineConfig(
    /** The user's answer at onboarding; used until a real cycle length exists. */
    val typicalCycleLength: Int = 28,
    val typicalPeriodLength: Int = 5,
    /** False in no-bleeding, pregnancy and similar modes: history is kept but nothing is forecast. */
    val predict: Boolean = true,
)

enum class Basis { TYPICAL_LENGTH, HISTORY, CONFIRMED_OVULATION }

data class Forecast(
    val nextPeriod: LocalDate,
    val earliest: LocalDate,
    val latest: LocalDate,
    val basis: Basis,
) {
    fun daysUntil(today: LocalDate): Int = ChronoUnit.DAYS.between(today, nextPeriod).toInt()
}

data class CycleStats(
    /** Day 1 to Day 1 lengths, oldest first, excluding atypical cycles and logging gaps. */
    val lengths: List<Int>,
    val averageLength: Double,
    /** Sample standard deviation of the lengths used; null with fewer than two. */
    val variation: Double?,
    val averagePeriodLength: Int,
    val averageLutealLength: Int,
) {
    val roundedLength: Int get() = averageLength.roundToInt()
}

/** A cycle for display. [next] is the following logged start, or null for the current cycle. */
data class CycleSpan(
    val start: LocalDate,
    val periodEnd: LocalDate,
    val next: LocalDate?,
    val ovulation: LocalDate,
    val ovulationConfirmed: Boolean,
    val atypical: Boolean,
) {
    val length: Int? get() = next?.let { ChronoUnit.DAYS.between(start, it).toInt() }
}

data class DayInfo(
    val date: LocalDate,
    val cycleDay: Int?,
    val phase: Phase?,
    val loggedPeriod: Boolean,
    val predictedPeriod: Boolean,
    /** Inside the uncertainty range around a predicted start, but not a predicted bleeding day. */
    val inConfidenceWindow: Boolean,
    val fertile: Boolean,
    val ovulation: Boolean,
    val isFuture: Boolean,
)

/**
 * Everything the UI needs about the cycle, as of [today]. Immutable and Android-free.
 * Calendar-only fertility estimates are estimates; the UI must never present them as contraception.
 */
class CycleSnapshot internal constructor(
    val today: LocalDate,
    val periods: List<Period>,
    val config: EngineConfig,
    val stats: CycleStats,
    val spans: List<CycleSpan>,
    /** Null when nothing is logged or prediction is off. */
    val forecast: Forecast?,
    /** Forecast plus further projected starts, about a year ahead. */
    val upcoming: List<Forecast>,
) {
    val current: CycleSpan? = spans.lastOrNull()
    val cycleDay: Int? = current?.let { ChronoUnit.DAYS.between(it.start, today).toInt() + 1 }
    val phase: Phase? = day(today).phase
    val daysUntilNext: Int? get() = forecast?.daysUntil(today)
    /** Days past the end of the confidence window. 0 when not late. */
    val daysLate: Int get() = forecast?.let { max(0, ChronoUnit.DAYS.between(it.latest, today).toInt()) } ?: 0
    val isBleeding: Boolean get() = day(today).loggedPeriod
    /** Length to draw the current cycle's ring with. Grows if the cycle runs over. */
    val ringLength: Int get() {
        val start = current?.start ?: return config.typicalCycleLength
        val planned = forecast?.let { ChronoUnit.DAYS.between(start, it.nextPeriod).toInt() } ?: stats.roundedLength
        return max(planned, cycleDay ?: 1)
    }

    fun day(date: LocalDate): DayInfo {
        val future = date > today
        val span = spans.lastOrNull { it.start <= date }
        val projectedIndex = if (forecast == null || span == null || span.next != null) -1
            else upcoming.indexOfLast { it.nextPeriod <= date && it.nextPeriod > today }
        val predicted = upcoming.any {
            it.nextPeriod > today && date >= it.nextPeriod && date < it.nextPeriod.plusDays(stats.averagePeriodLength.toLong())
        }
        val window = !predicted && future && upcoming.any { date in it.earliest..it.latest }
        if (span == null) return DayInfo(date, null, null, false, false, false, false, false, future)

        val start: LocalDate; val periodEnd: LocalDate; val ovulation: LocalDate
        if (projectedIndex >= 0) {
            start = upcoming[projectedIndex].nextPeriod
            periodEnd = start.plusDays(stats.averagePeriodLength - 1L)
            val next = upcoming.getOrNull(projectedIndex + 1)?.nextPeriod ?: start.plusDays(stats.roundedLength.toLong())
            ovulation = CycleEngine.estimateOvulation(start, next, stats.averageLutealLength)
        } else { start = span.start; periodEnd = span.periodEnd; ovulation = span.ovulation }

        val logged = projectedIndex < 0 && !future && date <= periodEnd
        val day = ChronoUnit.DAYS.between(start, date).toInt() + 1
        val predicting = config.predict
        val phase = when {
            !predicting -> null
            date <= periodEnd -> Phase.MENSTRUAL
            date < ovulation.minusDays(1) -> Phase.FOLLICULAR
            date <= ovulation.plusDays(1) -> Phase.OVULATORY
            else -> Phase.LUTEAL
        }
        return DayInfo(
            date, day, phase,
            loggedPeriod = logged,
            // Days still expected in a period that is open right now read as predicted, not logged.
            predictedPeriod = predicted || (predicting && future && projectedIndex < 0 && date <= periodEnd),
            inConfidenceWindow = window,
            fertile = predicting && date in ovulation.minusDays(5)..ovulation.plusDays(1) && date > periodEnd,
            ovulation = predicting && date == ovulation,
            isFuture = future,
        )
    }
}

object CycleEngine {
    const val DEFAULT_LUTEAL = 14
    /** Outside this range a gap is treated as a missed log or a skipped stretch, not a cycle length. */
    val PLAUSIBLE = 15..90
    private const val MAX_CYCLES = 6
    /** An unclosed period stops being drawn after this many days. */
    private const val MAX_OPEN_DAYS = 10L

    fun snapshot(
        today: LocalDate,
        periods: List<Period>,
        ovulations: List<Ovulation> = emptyList(),
        config: EngineConfig = EngineConfig(),
    ): CycleSnapshot {
        val sorted = periods.filter { it.start <= today }.distinctBy { it.start }.sortedBy { it.start }
        val stats = stats(sorted, ovulations, config)
        val spans = sorted.mapIndexed { i, p ->
            val next = sorted.getOrNull(i + 1)?.start
            val confirmed = ovulations.map { it.date }.filter { it > p.start && (next == null || it < next) }.maxOrNull()
            val assumedNext = next ?: p.start.plusDays(stats.roundedLength.toLong())
            var end = p.end ?: p.start.plusDays(stats.averagePeriodLength - 1L)
            // Still open and running long: keep it going through today, up to a limit.
            if (p.end == null && next == null && today > end) end = minOf(today, p.start.plusDays(MAX_OPEN_DAYS - 1))
            if (next != null && end >= next) end = next.minusDays(1)
            CycleSpan(p.start, end, next, confirmed ?: estimateOvulation(p.start, assumedNext, stats.averageLutealLength), confirmed != null, p.atypical)
        }
        val forecast = if (config.predict) forecast(spans.lastOrNull(), stats) else null
        return CycleSnapshot(today, sorted, config, stats, spans, forecast, forecast?.let { project(it, stats, today) }.orEmpty())
    }

    internal fun stats(sorted: List<Period>, ovulations: List<Ovulation>, config: EngineConfig): CycleStats {
        val pairs = sorted.zipWithNext()
        val usable = pairs.filter { (a, b) -> !a.atypical && days(a.start, b.start) in PLAUSIBLE }
        val all = usable.map { (a, b) -> days(a.start, b.start) }
        val lengths = all.takeLast(MAX_CYCLES)
        val average = if (lengths.isEmpty()) config.typicalCycleLength.toDouble() else weightedAverage(lengths)
        val periodLengths = sorted.filter { !it.atypical }.mapNotNull { p -> p.end?.let { days(p.start, it) + 1 } }.filter { it in 1..14 }.takeLast(MAX_CYCLES)
        val luteal = usable.mapNotNull { (a, b) ->
            ovulations.map { it.date }.filter { it > a.start && it < b.start }.maxOrNull()?.let { days(it, b.start) }
        }.filter { it in 8..18 }.takeLast(MAX_CYCLES)
        return CycleStats(
            all, average, standardDeviation(lengths),
            if (periodLengths.isEmpty()) config.typicalPeriodLength else weightedAverage(periodLengths).roundToInt(),
            if (luteal.isEmpty()) DEFAULT_LUTEAL else weightedAverage(luteal).roundToInt(),
        )
    }

    /** Linear recency weights: the newest of n values counts n times as much as the oldest. */
    fun weightedAverage(values: List<Int>): Double {
        val weights = values.indices.sumOf { it + 1 }
        return values.withIndex().sumOf { (i, v) -> (i + 1.0) * v } / weights
    }

    fun standardDeviation(values: List<Int>): Double? {
        if (values.size < 2) return null
        val mean = values.average()
        return sqrt(values.sumOf { (it - mean) * (it - mean) } / (values.size - 1))
    }

    fun estimateOvulation(start: LocalDate, next: LocalDate, luteal: Int): LocalDate =
        maxOf(next.minusDays(luteal.toLong()), start.plusDays(5))

    private fun forecast(span: CycleSpan?, stats: CycleStats): Forecast? {
        span ?: return null
        if (span.ovulationConfirmed) {
            val next = span.ovulation.plusDays(stats.averageLutealLength.toLong())
            return Forecast(next, next.minusDays(2), next.plusDays(2), Basis.CONFIRMED_OVULATION)
        }
        val next = span.start.plusDays(stats.roundedLength.toLong())
        val spread = spread(stats)
        return Forecast(next, next.minusDays(spread), next.plusDays(spread), if (stats.lengths.isEmpty()) Basis.TYPICAL_LENGTH else Basis.HISTORY)
    }

    /** Half-width of the confidence window in days. Wide while there is little to go on. */
    private fun spread(stats: CycleStats): Long = when (stats.lengths.size) {
        0 -> 3
        1 -> 3
        2 -> max(2, stats.variation!!.roundToInt())
        else -> max(1, stats.variation!!.roundToInt())
    }.coerceAtMost(14).toLong()

    private fun project(first: Forecast, stats: CycleStats, today: LocalDate): List<Forecast> {
        val out = mutableListOf(first)
        // When the period is overdue, later projections count from today rather than from a date that has passed.
        var from = if (first.latest < today) today else first.nextPeriod
        val spread = spread(stats)
        repeat(13) { i ->
            from = from.plusDays(stats.roundedLength.toLong())
            // Uncertainty adds up across independent cycles, roughly with the square root.
            val s = (spread * sqrt(i + 2.0)).roundToInt().coerceAtMost(stats.roundedLength / 2 - 1).toLong()
            out += Forecast(from, from.minusDays(s), from.plusDays(s), first.basis)
        }
        return out
    }

    private fun days(a: LocalDate, b: LocalDate) = ChronoUnit.DAYS.between(a, b).toInt()
}
