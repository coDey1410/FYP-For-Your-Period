// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import app.fyp.core.data.*
import app.fyp.core.design.painWord
import app.fyp.core.design.pretty
import app.fyp.core.engine.CycleSnapshot
import app.fyp.core.engine.DayInfo
import app.fyp.core.engine.Period
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** The band drawn behind a day. Each has its own shape as well as its own shade. */
enum class Band { NONE, LOGGED, PREDICTED, WINDOW }

data class DayCell(val info: DayInfo, val band: Band, val fertile: Boolean, val ovulation: Boolean, val hasLog: Boolean, val isToday: Boolean) {
    val date: LocalDate get() = info.date
}

/** Consecutive days of one band inside a week row. An open side means the band carries on in another row. */
data class BandRun(val from: Int, val to: Int, val band: Band, val openStart: Boolean, val openEnd: Boolean)

data class Week(val cells: List<DayCell?>, val runs: List<BandRun>)

const val MONTHS_AROUND = 12L

/** From a year back, or the earliest logged period if older, to a year ahead. */
fun calendarMonths(s: CycleSnapshot): List<YearMonth> {
    val now = YearMonth.from(s.today)
    val first = minOf(now.minusMonths(MONTHS_AROUND), s.periods.firstOrNull()?.let { YearMonth.from(it.start) } ?: now)
    return generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= now.plusMonths(MONTHS_AROUND) }.toList()
}

fun bandOf(d: DayInfo): Band = when {
    d.loggedPeriod -> Band.LOGGED
    d.predictedPeriod -> Band.PREDICTED
    d.inConfidenceWindow -> Band.WINDOW
    else -> Band.NONE
}

fun monthWeeks(month: YearMonth, s: CycleSnapshot, logged: Set<LocalDate>, firstDay: DayOfWeek, showFertility: Boolean): List<Week> {
    val lead = (month.atDay(1).dayOfWeek.value - firstDay.value + 7) % 7
    val cells = List<DayCell?>(lead) { null } + (1..month.lengthOfMonth()).map { cell(s.day(month.atDay(it)), s, logged, showFertility) }
    return cells.chunked(7).map { row ->
        val week = row + List(7 - row.size) { null }
        Week(week, runs(week, s))
    }
}

private fun cell(i: DayInfo, s: CycleSnapshot, logged: Set<LocalDate>, fertility: Boolean) = DayCell(
    i, bandOf(i),
    fertile = fertility && i.fertile && !i.ovulation && bandOf(i) == Band.NONE, ovulation = fertility && i.ovulation,
    hasLog = i.date in logged, isToday = i.date == s.today,
)

private fun runs(week: List<DayCell?>, s: CycleSnapshot): List<BandRun> {
    val out = mutableListOf<BandRun>()
    week.forEachIndexed { i, c ->
        if (c == null || c.band == Band.NONE) return@forEachIndexed
        val prev = out.lastOrNull()
        if (prev != null && prev.to == i - 1 && prev.band == c.band) out[out.lastIndex] = prev.copy(to = i)
        else out += BandRun(i, i, c.band, false, false)
    }
    return out.map { r ->
        r.copy(
            openStart = bandOf(s.day(week[r.from]!!.date.minusDays(1))) == r.band,
            openEnd = bandOf(s.day(week[r.to]!!.date.plusDays(1))) == r.band,
        )
    }
}

/** What TalkBack reads for a day. Everything the shapes say, in words. */
fun describeDay(c: DayCell, teen: Boolean, date: String): String = listOfNotNull(
    if (c.isToday) "today, $date" else date,
    when (c.band) { Band.LOGGED -> "period day"; Band.PREDICTED -> "period expected"; Band.WINDOW -> "period could start"; Band.NONE -> null },
    c.info.cycleDay?.takeIf { c.info.phase != null && !c.info.isFuture }?.let { "cycle day $it" },
    c.info.phase?.takeIf { c.band == Band.NONE && !c.info.isFuture }?.let { "${phaseName(it, teen)} phase".takeIf { !teen } ?: phaseName(it, teen) },
    if (c.ovulation) "estimated ovulation" else if (c.fertile) "estimated fertile day" else null,
    if (c.hasLog) "has a log" else null,
).joinToString(", ")

// ---- the day sheet

enum class SheetEdit(val label: String, val edit: Edit) {
    START("period started this day", Edit.START),
    END("this was the last day", Edit.END),
    /** The period had been closed, and bleeding carried on to this day. */
    EXTEND("period lasted until this day", Edit.END),
    REMOVE("remove this period", Edit.REMOVE),
}

/** The period edits that make sense on [date], judged against what is stored rather than what is drawn. */
fun sheetEdits(date: LocalDate, s: CycleSnapshot): List<SheetEdit> {
    if (date > s.today || !s.config.predict) return emptyList()
    val p: Period? = s.periods.lastOrNull { it.start <= date }
    val drawn = s.day(date).loggedPeriod
    if (p != null && drawn) return buildList {
        if (p.end != date) add(SheetEdit.END)
        add(SheetEdit.REMOVE)
    }
    val since = p?.let { between(it.start, date) } ?: Int.MAX_VALUE
    val gap = p?.let { q -> s.spans.last { it.start == q.start }.periodEnd.let { between(it, date) } } ?: Int.MAX_VALUE
    return buildList {
        if (since <= 14 && gap <= 3) add(SheetEdit.EXTEND)
        if (since >= MIN_CYCLE) add(SheetEdit.START)
    }
}

fun daySubtitle(date: LocalDate, s: CycleSnapshot, settings: Settings): String? {
    val i = s.day(date)
    val teen = settings.stage == LifeStage.TEEN
    val phase = i.phase ?: return null
    if (!i.isFuture && s.current?.start?.let { date >= it } == true && isPastPlan(s, i.cycleDay!!)) return "cycle day ${i.cycleDay}"
    return "cycle day ${i.cycleDay} · ${phaseName(phase, teen)}"
}

/** Plain sentences about what is estimated for this day. */
fun dayNotes(date: LocalDate, s: CycleSnapshot, settings: Settings): List<String> {
    val i = s.day(date)
    return listOfNotNull(
        when {
            i.predictedPeriod -> "you may be on your period. this is an estimate."
            i.inConfidenceWindow -> "your period could start around now. this is the uncertain part of the estimate."
            else -> null
        },
        when {
            !settings.stage.showsFertility -> null
            i.ovulation && s.spans.any { it.ovulation == date && it.ovulationConfirmed } -> "ovulation is likely around this day, going by your logs."
            i.ovulation -> "estimated ovulation, counted from your cycle length."
            i.fertile -> "estimated fertile day. not a way to prevent pregnancy."
            else -> null
        },
    )
}

private fun words(e: Enum<*>) = e.name.lowercase().replace('_', ' ')

/** What was logged, as short label and value pairs. Intimacy stays out for teens. */
fun logSummary(l: DailyLog, settings: Settings): List<Pair<String, String>> = buildList {
    l.flow?.let { add("flow" to words(it)) }
    l.pain?.let { p -> add("pain" to if (p == 0) "none" else "$p of 10, ${painWord(p)}") }
    if (l.painAreas.isNotEmpty()) add("where" to l.painAreas.joinToString(", ") { it.label })
    l.mood?.let { add("mood" to it.label) }
    if (l.symptoms.isNotEmpty()) add("noticed" to l.symptoms.keys.joinToString(", ") { Symptoms.label(it) })
    l.bloodColor?.let { add("colour" to words(it)) }
    l.clots?.let { add("clots" to words(it)) }
    (l.padChanges + l.tamponChanges + l.cupChanges + l.discChanges).takeIf { it > 0 }?.let { add("changes" to "$it") }
    if (settings.stage.showsFertility) {
        l.bbtCenti?.let { add("temperature" to temperature(it, settings.fahrenheit)) }
        l.fluid?.let { add("fluid" to words(it).replace("egg white", "egg-white")) }
        l.lhRatio?.let { add("LH strip" to "%.2f".format(it)) }
        l.hcgRatio?.let { add("hCG strip" to "%.2f".format(it)) }
        if (l.manualOvulation) add("ovulation" to "marked by you")
        if (l.intimacy == true) add("intimacy" to if (l.protectedIntimacy == true) "protected" else "logged")
    }
    l.sleepMinutes?.let { add("sleep" to "${it / 60} h ${it % 60} min") }
    l.weightGrams?.let { add("weight" to "%.1f kg".format(it / 1000f)) }
    if (l.note.isNotBlank()) add("note" to l.note.trim())
}

fun temperature(centi: Int, fahrenheit: Boolean): String =
    if (fahrenheit) "%.2f °F".format(centi / 100.0 * 9 / 5 + 32) else "%.2f °C".format(centi / 100.0)

const val OTHER_REASON = "other"
fun atypicalReasons(stage: LifeStage): List<String> =
    listOfNotNull("stress", "travel", "illness", "emergency contraception".takeIf { stage != LifeStage.TEEN }, OTHER_REASON)

/** Reason to show as chosen. Anything stored outside the list reads as "other". */
fun chosenReason(row: CycleRow?, stage: LifeStage): String? = when {
    row == null || !row.atypical -> null
    row.atypicalReason in atypicalReasons(stage) -> row.atypicalReason
    else -> OTHER_REASON
}

/** The logged cycle [date] belongs to. Future days in a projected cycle belong to none. */
fun cycleOf(date: LocalDate, s: CycleSnapshot, rows: List<CycleRow>): CycleRow? =
    if (date > s.today) null else rows.filter { it.start <= date }.maxByOrNull { it.start }

fun cycleLabel(row: CycleRow): String = "the cycle that began ${row.start.pretty()}"
