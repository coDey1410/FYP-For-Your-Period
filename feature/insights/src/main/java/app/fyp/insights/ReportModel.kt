// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import app.fyp.core.data.*
import app.fyp.core.engine.CycleEngine
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Section(val label: String, val detail: String, val default: Boolean = true) {
    CYCLES("cycle table", "each cycle's length, bleeding, flow and worst pain"),
    FLOW("flow by day", "how heavy, day by day"),
    PAIN("pain by day", "a heatmap across your cycles"),
    BBT("temperature curves", "your morning readings, cycle by cycle"),
    SYMPTOMS("symptoms", "what you noted most"),
    MEDS("medication & contraception", "the reminders you have switched on"),
    FLAGS("patterns", "anything persistent we noticed"),
    RELIEF("relief you tried", "and how pain changed afterwards"),
    NOTES("your notes", "word for word, including reasons for unusual cycles", false),
    INTIMACY("intimacy", "days, protection, and symptoms such as painful sex", false);

    companion object {
        fun available(stage: LifeStage) = entries.filter { stage.showsFertility || (it != BBT && it != INTIMACY) }
    }
}

data class ReportOptions(val months: Int = 6, val sections: Set<Section> = Section.entries.filter { it.default }.toSet(), val name: String = "")

/** Shade 0..1 of a grid cell; [text] is printed in it. */
data class GridCell(val shade: Float, val text: String)
data class GridRow(val label: String, val cells: Map<Int, GridCell>, val length: Int)

sealed interface Block {
    data class Heading(val text: String, val note: String? = null) : Block
    data class Text(val text: String, val soft: Boolean = false) : Block
    data class Stats(val items: List<Pair<String, String>>) : Block
    /** [weights] are relative column widths. */
    data class Table(val head: List<String>, val weights: List<Float>, val rows: List<List<String>>) : Block
    data class Grid(val rows: List<GridRow>, val columns: Int, val key: List<Pair<GridCell, String>>) : Block
    data class Curves(val cycles: List<BbtCycle>, val fahrenheit: Boolean) : Block
}

data class ReportModel(val name: String, val range: String, val created: String, val blocks: List<Block>)

/** Turns logs into the content of the PDF. Pure, so what the doctor reads can be tested without drawing it. */
object ReportBuilder {
    const val FOOTER = "Self-reported in a tracking app. Not a diagnosis."
    private val full get() = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
    private val brief get() = DateTimeFormatter.ofPattern("d MMM yy", Locale.getDefault())
    private val MED_KINDS = mapOf(
        ReminderKind.PILL to "Pill", ReminderKind.PATCH to "Patch", ReminderKind.RING to "Ring", ReminderKind.INJECTION to "Injection",
        ReminderKind.IUD_RENEWAL to "IUD renewal", ReminderKind.IMPLANT_RENEWAL to "Implant renewal",
        ReminderKind.SUPPLEMENT to "Supplement", ReminderKind.MEDICATION to "Medication")

    fun build(d: InsightData, o: ReportOptions): ReportModel {
        val from = d.today.minusMonths(o.months.toLong())
        val on = o.sections intersect Section.available(d.settings.stage).toSet()
        val logs = d.logs.filter { it.date in from..d.today }
        val spans = d.snapshot.spans.filter { it.start >= from }
        val rows = d.cycles.associateBy { it.start }
        val periods = d.snapshot.periods.associateBy { it.start }
        fun bleed(start: LocalDate, next: LocalDate?) = periods[start]?.let { bleedDays(it, next, d.byDate) }
        val b = mutableListOf<Block>()

        // Summary
        val lengths = spans.filter { !it.atypical && it.plausible }.mapNotNull { it.length }
        val bleeds = spans.filter { !it.atypical && it.next != null }.mapNotNull { bleed(it.start, it.next) }
        b += Block.Heading("Summary")
        b += Block.Stats(listOf(
            "Average cycle" to if (lengths.isEmpty()) "not enough data" else "${one(lengths.average())} days",
            "Variation (SD)" to (CycleEngine.standardDeviation(lengths)?.let { "± ${one(it)} days" } ?: "not enough data"),
            "Range" to if (lengths.isEmpty()) "not enough data" else if (lengths.min() == lengths.max()) "${lengths.min()} days" else "${lengths.min()}–${lengths.max()} days",
            "Average period" to if (bleeds.isEmpty()) "not enough data" else "${one(bleeds.average())} days",
        ))
        b += Block.Text(buildList {
            add(if (lengths.isEmpty()) "No complete cycle falls in these months." else "Based on ${count(lengths.size, "complete cycle")} that started in these months; cycles marked atypical and gaps of over ${CycleEngine.PLAUSIBLE.last} days are left out of the averages.")
            add("Daily check-ins on ${logs.count { it != DailyLog(it.date) }} of ${between(from, d.today) + 1} days.")
            d.snapshot.current?.let { add("Last period started ${it.start.format(full)}.") }
            if (d.settings.stage != LifeStage.CYCLE) add("Tracking mode: ${d.settings.stage.label}.")
            if (d.settings.noBleeding) add("No-bleeding mode is on.")
            if (d.settings.conditions.isNotEmpty()) add("Symptom lists switched on by the user: ${d.settings.conditions.joinToString { it.label }} (their choice, not a diagnosis).")
        }.joinToString(" "))

        if (Section.FLAGS in on) {
            b += Block.Heading("Patterns noticed", "Simple rules applied to the most recent logs, for discussion only.")
            val flags = RedFlags.find(d)
            if (flags.isEmpty() && lengths.isEmpty() && logs.isEmpty()) b += Block.Text("Not enough was logged to look for patterns.")
            else if (flags.isEmpty()) b += Block.Text("None of the persistent patterns this app looks for (very short or long cycles, long or very heavy bleeding, repeated bleeding between periods, repeated severe pain).")
            else flags.forEach { f -> b += Block.Text("•  " + f.title.replaceFirstChar { it.uppercase() } + ".") }
        }

        if (Section.CYCLES in on) {
            b += Block.Heading("Cycles")
            if (spans.isEmpty()) b += Block.Text("No periods were logged in these months.")
            else b += Block.Table(listOf("Started", "Length", "Bleeding", "Heaviest flow", "Worst pain", "Remarks"), listOf(1.25f, 1f, 1f, 1.3f, 1f, 2.4f), spans.reversed().map { s ->
                val days = s.dates(d.today).mapNotNull { d.byDate[it] }
                listOf(
                    s.start.format(brief),
                    s.length?.let { "$it days" } ?: "day ${between(s.start, d.today) + 1}",
                    bleed(s.start, s.next)?.let { "$it ${if (it == 1) "day" else "days"}" } ?: "–",
                    days.mapNotNull { it.flow }.maxOrNull()?.let(::flowName) ?: "–",
                    days.mapNotNull { it.pain }.maxOrNull()?.let { "$it/10" } ?: "–",
                    listOfNotNull(
                        "current".takeIf { s.next == null },
                        "marked atypical".takeIf { s.atypical }?.let { t -> rows[s.start]?.atypicalReason?.takeIf { Section.NOTES in on && it.isNotBlank() }?.let { "$t: $it" } ?: t },
                        "gap, periods may be unlogged".takeIf { !s.plausible },
                        if (Section.BBT in on && s.ovulationConfirmed) "ovulation signs around day ${between(s.start, s.ovulation) + 1}" else null,
                    ).joinToString("; "),
                )
            })
        }

        val gridSpans = spans.filter { it.plausible }.reversed()
        val columns = gridSpans.maxOfOrNull { it.dates(d.today).size }?.coerceIn(28, History.MAX_DAYS) ?: 28
        fun grid(cell: (DailyLog) -> GridCell?) = gridSpans.map { s ->
            val dates = s.dates(d.today)
            GridRow(s.start.format(brief), dates.take(columns).mapIndexedNotNull { i, x -> d.byDate[x]?.let(cell)?.let { i + 1 to it } }.toMap(), minOf(dates.size, columns))
        }
        val cut = if (gridSpans.any { it.dates(d.today).size > columns }) " Longer cycles are cut off at day $columns." else ""

        if (Section.FLOW in on) {
            b += Block.Heading("Flow by cycle day", "One row per cycle, newest first; day 1 is the first day of the period. The thin line shows how long the cycle was.$cut")
            val g = grid { l -> l.flow?.let { GridCell((it.ordinal + 1) / 5f, FLOW_LETTER.getValue(it)) } }
            if (g.all { it.cells.isEmpty() }) b += Block.Text("No flow was logged in these months.")
            else {
                b += Block.Grid(g, columns, Flow.entries.map { GridCell((it.ordinal + 1) / 5f, FLOW_LETTER.getValue(it)) to flowName(it) })
                val products = logs.sumOf { it.padChanges + it.tamponChanges + it.cupChanges + it.discChanges }
                val clots = logs.count { it.clots != null && it.clots != ClotSize.NONE }; val large = logs.count { it.clots == ClotSize.LARGE }
                val extra = listOfNotNull(if (clots > 0) "Clots noted on ${count(clots, "day")}${if (large > 0) ", large on $large" else ""}." else null, if (products > 0) "${count(products, "pad, tampon, cup or disc change")} logged." else null)
                if (extra.isNotEmpty()) b += Block.Text(extra.joinToString(" "))
            }
        }

        if (Section.PAIN in on) {
            b += Block.Heading("Pain by cycle day", "0 is logged with no pain, 10 is the worst. Blank means not logged.$cut")
            val g = grid { l -> l.pain?.let { GridCell(it / 10f, "$it") } }
            val rated = logs.mapNotNull { it.pain }
            if (rated.isEmpty()) b += Block.Text("No pain was logged in these months.")
            else {
                if (g.any { it.cells.isNotEmpty() }) b += Block.Grid(g, columns, listOf(0, 3, 6, 10).map { GridCell(it / 10f, "$it") to painLabel(it) })
                val areas = logs.flatMap { it.painAreas }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
                b += Block.Text("Pain was rated on ${count(rated.size, "day")}: ${rated.count { it in 4..7 }} at 4–7 and ${rated.count { it >= 8 }} at 8 or more." +
                    if (areas.isEmpty()) "" else " Where: " + areas.joinToString { "${it.key.label} (${it.value})" } + ".")
            }
        }

        if (Section.BBT in on) {
            val starts = spans.map { it.start }.toSet()
            val curves = History.bbt(d).filter { it.start in starts }.reversed()
            b += Block.Heading("Basal body temperature", if (curves.isEmpty()) null else "Dashed line: coverline, drawn only when three higher readings follow six lower ones.")
            if (curves.isEmpty()) b += Block.Text("Fewer than five temperature readings in any cycle.") else b += Block.Curves(curves, d.settings.fahrenheit)
        }

        if (Section.SYMPTOMS in on) {
            b += Block.Heading("Symptoms noted most")
            val top = History.topSymptoms(logs, Section.INTIMACY !in on)
            if (top.isEmpty()) b += Block.Text("No symptoms were noted in these months.")
            else b += Block.Table(listOf("Symptom", "Days", "Cycles", "Average severity (1–3)"), listOf(2.4f, .8f, .8f, 1.6f), top.take(12).map { (id, n) ->
                val with = logs.filter { (it.symptoms[id] ?: 0) > 0 }
                listOf(Symptoms.label(id).replaceFirstChar { it.uppercase() }, "$n", "${with.mapNotNull { l -> d.snapshot.spans.lastOrNull { it.start <= l.date }?.start }.distinct().size}", one(with.map { it.symptoms.getValue(id) }.average()))
            })
            val moods = logs.mapNotNull { it.mood }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
            if (moods.isNotEmpty()) b += Block.Text("Moods: " + moods.joinToString { "${it.key.label} (${it.value})" } + ".")
        }

        if (Section.MEDS in on) {
            b += Block.Heading("Medication and contraception reminders", "Reminders switched on in the app. This is not a prescription record.")
            val meds = d.reminders.filter { it.enabled && it.kind in MED_KINDS }
            if (meds.isEmpty()) b += Block.Text("No medication or contraception reminders are switched on.")
            else b += Block.Table(listOf("Type", "Name", "Schedule", "Marked done"), listOf(1.1f, 2.2f, 1.5f, 1.4f), meds.map { r ->
                val done = d.reminderEvents.filter { it.reminderId == r.id && it.date in from..d.today }.map { it.date }.distinct().size
                listOf(MED_KINDS.getValue(r.kind), r.title.ifBlank { "–" }, when (r.everyDays) { 0 -> "once, ${r.startDate.format(brief)}"; 1 -> "every day"; else -> "every ${r.everyDays} days" }, if (r.everyDays == 0) "–" else "on ${count(done, "day")}")
            })
        }

        if (Section.RELIEF in on) {
            val relief = d.relief.filter { it.date in from..d.today }; val moves = d.workouts.filter { it.date in from..d.today }
            b += Block.Heading("Relief tried", "Pain before and after, where both were rated. Pain also changes on its own over time.")
            val r = History.relief(relief, moves)
            if (r.isEmpty()) b += Block.Text("No relief session with a before and after rating.")
            else b += Block.Table(listOf("What", "Sessions", "Before", "After"), listOf(2.4f, 1f, 1f, 1f), r.map { listOf(it.name.replaceFirstChar { c -> c.uppercase() }, "${it.sessions}", one(it.before), one(it.after)) })
        }

        if (Section.INTIMACY in on) {
            b += Block.Heading("Intimacy", "Included because it was chosen for this report.")
            val days = logs.filter { it.intimacy == true }
            val hurt = logs.count { (it.symptoms["painful_sex"] ?: 0) > 0 }
            b += Block.Text(if (days.isEmpty() && hurt == 0) "Nothing was logged." else
                "Logged on ${count(days.size, "day")}; marked protected on ${days.count { it.protectedIntimacy == true }}, unprotected on ${days.count { it.protectedIntimacy == false }}. Painful sex noted on ${count(hurt, "day")}.")
        }

        if (Section.NOTES in on) {
            b += Block.Heading("Notes")
            val notes = logs.filter { it.note.isNotBlank() }.sortedByDescending { it.date }
            if (notes.isEmpty()) b += Block.Text("No notes in these months.")
            notes.forEach { b += Block.Text("${it.date.format(full)}: ${it.note.trim()}") }
        }
        return ReportModel(o.name.trim(), "${from.format(full)} – ${d.today.format(full)}", d.today.format(full), b)
    }

    fun count(n: Int, unit: String) = if (n == 1) "1 $unit" else "$n ${unit}s"
    private val FLOW_LETTER = mapOf(Flow.SPOTTING to "s", Flow.LIGHT to "L", Flow.MEDIUM to "M", Flow.HEAVY to "H", Flow.SUPER_HEAVY to "V")
    private fun flowName(f: Flow) = when (f) { Flow.SPOTTING -> "spotting"; Flow.LIGHT -> "light"; Flow.MEDIUM -> "medium"; Flow.HEAVY -> "heavy"; Flow.SUPER_HEAVY -> "very heavy" }
    private fun painLabel(v: Int) = when (v) { 0 -> "none"; 3 -> "mild"; 6 -> "moderate"; else -> "worst" }
}
