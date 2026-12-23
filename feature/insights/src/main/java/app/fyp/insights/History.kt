// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import app.fyp.core.data.*
import app.fyp.core.engine.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Everything the insights module reads, as plain lists. */
data class InsightData(
    val snapshot: CycleSnapshot,
    val settings: Settings = Settings(),
    val logs: List<DailyLog> = emptyList(),
    val nutrition: List<NutritionLog> = emptyList(),
    val relief: List<ReliefSession> = emptyList(),
    val workouts: List<WorkoutSession> = emptyList(),
    val cycles: List<CycleRow> = emptyList(),
    val reminders: List<Reminder> = emptyList(),
    val reminderEvents: List<ReminderEvent> = emptyList(),
) {
    val today: LocalDate get() = snapshot.today
    val byDate: Map<LocalDate, DailyLog> by lazy { logs.associateBy { it.date } }
}

fun between(a: LocalDate, b: LocalDate): Int = ChronoUnit.DAYS.between(a, b).toInt()

/** Symptoms that say something about someone's sex life; hidden from teens and from reports that leave intimacy out. */
val INTIMATE_SYMPTOMS = setOf("painful_sex", "high_libido", "low_libido")

/** Whether the person told us how the day felt, so that a missing symptom can fairly be read as "not noted". */
val DailyLog.checkedIn: Boolean get() = pain != null || mood != null || symptoms.isNotEmpty()

val HARD_MOODS = setOf(Mood.TENDER, Mood.LOW, Mood.ANXIOUS, Mood.IRRITABLE, Mood.FOGGY)

fun CycleSpan.lastDay(today: LocalDate): LocalDate = next?.minusDays(1) ?: today
fun CycleSpan.dates(today: LocalDate): List<LocalDate> = generateSequence(start) { it.plusDays(1) }.takeWhile { it <= lastDay(today) }.toList()
/** A gap too long or short to be one cycle is a logging gap, not a length. */
val CycleSpan.plausible: Boolean get() = length?.let { it in CycleEngine.PLAUSIBLE } ?: true

/**
 * Days of bleeding in a period, or null when we cannot tell. An unclosed period is measured from its flow logs,
 * never from the engine's estimate; flow logged straight after the recorded end counts too.
 */
fun bleedDays(period: Period, next: LocalDate?, logs: Map<LocalDate, DailyLog>): Int? {
    fun flows(d: LocalDate) = (next == null || d < next) && logs[d]?.flow != null
    var last: LocalDate = period.end ?: period.start.takeIf(::flows) ?: return null
    while (true) {
        last = when { flows(last.plusDays(1)) -> last.plusDays(1); flows(last.plusDays(2)) -> last.plusDays(2); else -> break }
    }
    return between(period.start, last) + 1
}

enum class Track(val label: String) { PAIN("pain"), FLOW("flow"), MOOD("mood"), SYMPTOM("symptom") }

/** One day of an overlay row. [level] is 0..1; 0 means logged and none. */
data class OverlayDay(val day: Int, val level: Float)
data class OverlayRow(val start: LocalDate, val length: Int, val current: Boolean, val periodDays: Int, val days: List<OverlayDay>)

data class DayAverage(val day: Int, val average: Double, val cycles: Int)
data class BbtCycle(val start: LocalDate, val current: Boolean, val temps: List<Pair<Int, Int>>, val coverline: Int?, val shiftDay: Int?)
data class CycleBar(val start: LocalDate, val length: Int, val atypical: Boolean)
data class Relief(val name: String, val sessions: Int, val before: Double, val after: Double) { val drop get() = before - after }

object History {
    const val MAX_DAYS = 45

    fun lengths(s: CycleSnapshot, limit: Int = 12): List<CycleBar> =
        s.spans.filter { it.length != null && it.plausible }.map { CycleBar(it.start, it.length!!, it.atypical) }.takeLast(limit)

    fun level(log: DailyLog, track: Track, symptom: String?): Float? = when (track) {
        Track.PAIN -> log.pain?.let { it / 10f }
        Track.FLOW -> log.flow?.let { (it.ordinal + 1) / 5f }
        Track.MOOD -> log.mood?.let { if (it in HARD_MOODS) 1f else 0f }
        Track.SYMPTOM -> if (!log.checkedIn) null else (log.symptoms[symptom] ?: 0) / 3f
    }

    /** Newest first, aligned on day 1. */
    fun overlay(d: InsightData, track: Track, symptom: String? = null, count: Int = 6): List<OverlayRow> =
        d.snapshot.spans.filter { it.plausible }.takeLast(count).reversed().map { span ->
            val dates = span.dates(d.today)
            val days = dates.take(MAX_DAYS).mapIndexedNotNull { i, date -> d.byDate[date]?.let { level(it, track, symptom) }?.let { OverlayDay(i + 1, it) } }
            OverlayRow(span.start, dates.size, span.next == null, between(span.start, minOf(span.periodEnd, span.lastDay(d.today))) + 1, days)
        }

    fun painByDay(d: InsightData, count: Int = 12): List<DayAverage> {
        val values = mutableMapOf<Int, MutableList<Int>>()
        d.snapshot.spans.filter { it.plausible }.takeLast(count).forEach { span ->
            span.dates(d.today).take(MAX_DAYS).forEachIndexed { i, date -> d.byDate[date]?.pain?.let { values.getOrPut(i + 1) { mutableListOf() } += it } }
        }
        // Once there are a few cycles, a day only one of them reached says little.
        val enough = if ((values.values.maxOfOrNull { it.size } ?: 0) >= 3) 2 else 1
        return values.filterValues { it.size >= enough }.toSortedMap().map { (day, v) -> DayAverage(day, v.average(), v.size) }
    }

    fun bbt(d: InsightData, minReadings: Int = 5): List<BbtCycle> = d.snapshot.spans.mapNotNull { span ->
        val signs = span.dates(d.today).take(60).mapNotNull { d.byDate[it]?.takeIf { l -> l.bbtCenti != null }?.toSign() }
        if (signs.size < minReadings) return@mapNotNull null
        val shift = Fertility.bbtShift(signs)
        BbtCycle(span.start, span.next == null, signs.map { between(span.start, it.date) + 1 to it.bbtCenti!! },
            shift?.coverlineCenti, shift?.let { between(span.start, it.ovulation) + 2 })
    }

    /** Most often noted first. */
    fun topSymptoms(logs: List<DailyLog>, hideIntimate: Boolean): List<Pair<String, Int>> =
        logs.flatMap { it.symptoms.filterValues { v -> v > 0 }.keys }.filter { !hideIntimate || it !in INTIMATE_SYMPTOMS }
            .groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key to it.value }

    fun relief(relief: List<ReliefSession>, workouts: List<WorkoutSession>): List<Relief> {
        val rows = relief.mapNotNull { r -> if (r.painBefore != null && r.painAfter != null && r.painBefore!! > 0) Triple(r.type.label, r.painBefore!!, r.painAfter!!) else null } +
            workouts.mapNotNull { w -> if (w.painBefore != null && w.painAfter != null && w.painBefore!! > 0) Triple(w.routineTitle, w.painBefore!!, w.painAfter!!) else null }
        return rows.groupBy { it.first }.map { (name, v) -> Relief(name, v.size, v.map { it.second }.average(), v.map { it.third }.average()) }
            .sortedByDescending { it.drop }
    }
}
