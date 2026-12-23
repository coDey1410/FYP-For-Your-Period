// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.engine

import java.time.LocalDate

/** Pure edits to the list of periods, so "start", "end" and "undo" behave the same from every screen. */
object PeriodEditor {
    /** A start this close before an existing one extends that period instead of adding a second. */
    private const val MERGE_DAYS = 7L
    /** Starts closer together than this are not separate cycles. */
    const val MIN_CYCLE_DAYS = 15L
    /** Bleeding that resumes this soon after a period ended is the same period. */
    private const val RESUME_DAYS = 2L

    /** Whether [start] on [date] would begin a new period, for deciding if a screen should offer it. */
    fun canStart(periods: List<Period>, date: LocalDate): Boolean =
        periods.none { it.start <= date && date < it.start.plusDays(MIN_CYCLE_DAYS) }

    fun start(periods: List<Period>, date: LocalDate): List<Period> {
        val containing = periods.find { date >= it.start && date <= (it.end ?: it.start.plusDays(MERGE_DAYS)) }
        if (containing != null) return periods
        val recent = periods.filter { it.start < date && date < it.start.plusDays(MIN_CYCLE_DAYS) }.maxByOrNull { it.start }
        if (recent != null) {
            val end = recent.end ?: return periods
            // Resumed bleeding extends the period; anything later is mid-cycle bleeding, which belongs in the day's flow.
            return if (date <= end.plusDays(RESUME_DAYS)) periods.map { if (it == recent) it.copy(end = date) else it } else periods
        }
        val following = periods.filter { it.start > date && it.start <= date.plusDays(MERGE_DAYS) }.minByOrNull { it.start }
        if (following != null) return (periods - following + following.copy(start = date)).sortedBy { it.start }
        // Anything still open before this one was never closed; leave it for the engine to estimate.
        val hasLater = periods.any { it.start > date }
        val end = if (hasLater) date.plusDays(4) else null
        return (periods + Period(date, end)).sortedBy { it.start }
    }

    /** Closes the period that [date] belongs to. No-op when there is none within two weeks. */
    fun end(periods: List<Period>, date: LocalDate): List<Period> {
        val target = periods.filter { it.start <= date }.maxByOrNull { it.start } ?: return periods
        if (date > target.start.plusDays(14)) return periods
        return periods.map { if (it.start == target.start) it.copy(end = date) else it }
    }

    fun remove(periods: List<Period>, start: LocalDate): List<Period> = periods.filter { it.start != start }

    fun setAtypical(periods: List<Period>, start: LocalDate, atypical: Boolean): List<Period> =
        periods.map { if (it.start == start) it.copy(atypical = atypical) else it }
}
