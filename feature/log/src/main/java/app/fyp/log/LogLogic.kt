// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.log

import app.fyp.core.data.*
import app.fyp.core.engine.CycleSnapshot
import app.fyp.core.engine.PeriodEditor
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** Which parts of the log make sense for someone's life stage. */
data class LogSections(val bleeding: Boolean, val fertilitySigns: Boolean, val intimacy: Boolean, val menopause: Boolean) {
    companion object {
        fun of(s: Settings) = LogSections(
            bleeding = !s.noBleeding && s.stage != LifeStage.PREGNANCY,
            fertilitySigns = s.stage.showsFertility && s.stage != LifeStage.PREGNANCY,
            intimacy = s.stage.showsFertility,
            menopause = s.stage == LifeStage.MENOPAUSE,
        )
    }
}

/** Symptoms that talk about sex, left out of the first-periods stage. */
private val intimateSymptoms = setOf("high_libido", "low_libido", "painful_sex", "vaginal_dryness")
fun symptomIds(ids: List<String>, sections: LogSections) = if (sections.intimacy) ids else ids - intimateSymptoms
fun symptomIds(group: Symptom.Group, sections: LogSections) = symptomIds(Symptoms.all.filter { it.group == group }.map { it.id }, sections)

/** Never a future day. */
fun logDay(asked: LocalDate?, today: LocalDate): LocalDate = asked?.takeIf { it <= today } ?: today

/** Same as PeriodEditor: bleeding that resumes this soon belongs to the period before it. */
private const val RESUME_DAYS = 2L

/** What the period buttons should offer on a given day. */
data class PeriodDay(
    val startsHere: Boolean,
    val endsHere: Boolean,
    /** The period this day falls in, or could still be the last day of. */
    val periodStart: LocalDate?,
    val canStart: Boolean,
)

fun periodDay(s: CycleSnapshot, date: LocalDate): PeriodDay {
    val last = s.periods.lastOrNull { it.start <= date }?.takeIf {
        // A closed period can still stretch by a day or two; after that, later bleeding is something else.
        ChronoUnit.DAYS.between(it.start, date) <= 14 && (it.end == null || date <= it.end!!.plusDays(RESUME_DAYS))
    }
    return PeriodDay(last?.start == date, last != null && last.end == date, last?.start, PeriodEditor.canStart(s.periods, date))
}

/** A question to ask after bleeding is logged outside any period. Nothing is ever started silently. */
sealed interface BleedQuestion {
    data object Started : BleedQuestion
    /** Bleeding resumed right after a period was closed. */
    data class StillGoing(val start: LocalDate) : BleedQuestion
    /** A period is logged as starting a few days later, so this would move its start. */
    data class StartedEarlier(val loggedStart: LocalDate) : BleedQuestion
}

fun bleedQuestion(s: CycleSnapshot, date: LocalDate, flow: Flow?): BleedQuestion? {
    if (flow == null || flow < Flow.LIGHT) return null
    val span = s.spans.lastOrNull { it.start <= date }
    if (span != null && date <= span.periodEnd) return null
    if (span != null && ChronoUnit.DAYS.between(span.periodEnd, date) <= RESUME_DAYS && ChronoUnit.DAYS.between(span.start, date) <= 14)
        return BleedQuestion.StillGoing(span.start)
    // Bleeding mid-cycle stays in the day's flow.
    if (!PeriodEditor.canStart(s.periods, date)) return null
    // PeriodEditor merges a start into a period that begins within the following week.
    s.periods.firstOrNull { it.start > date && it.start <= date.plusDays(7) }?.let { return BleedQuestion.StartedEarlier(it.start) }
    return BleedQuestion.Started
}

/** Tap: none, mild, moderate, strong, none. */
fun Map<String, Int>.cycleSeverity(id: String): Map<String, Int> = when (val now = this[id] ?: 0) {
    in 0..2 -> this + (id to now + 1)
    else -> this - id
}
fun severityWord(v: Int) = when (v) { 0 -> "not logged"; 1 -> "mild"; 2 -> "moderate"; else -> "strong" }

const val CUSTOM = "custom:"
/** Trimmed tag name, or null when it is empty or already there. */
fun newTag(raw: String, existing: List<String>): String? =
    raw.trim().replace(Regex("\\s+"), " ").take(40).trim().takeIf { t -> t.isNotEmpty() && existing.none { it.equals(t, ignoreCase = true) } }
/** The user's tags, plus any logged that day whose tag was removed since. */
fun shownTags(tags: List<String>, logged: Map<String, Int>): List<String> =
    (tags + logged.keys.filter { it.startsWith(CUSTOM) }.map { it.removePrefix(CUSTOM) }).distinct()

fun sleepText(minutes: Int): String = "${minutes / 60} h" + (minutes % 60).let { if (it == 0) "" else " %02d".format(it) }

/** Basal temperature, stored as hundredths of a degree Celsius. */
object Bbt {
    val SANE = 3400..4200

    sealed interface Entry {
        data object Empty : Entry
        data class Ok(val centi: Int) : Entry
        data class Bad(val message: String) : Entry
    }

    /** Accepts "36.55", "36,55" and "3655". */
    fun parse(text: String, fahrenheit: Boolean): Entry {
        val t = text.trim().replace(',', '.')
        if (t.isEmpty()) return Entry.Empty
        val whole = if (t.startsWith("1")) 3 else 2
        val value = (if ('.' !in t && t.length > whole) t.take(whole) + "." + t.drop(whole) else t).toDoubleOrNull()
            ?: return Entry.Bad("numbers only, like ${example(fahrenheit)}")
        val centi = toCenti(value, fahrenheit)
        if (centi in SANE) return Entry.Ok(centi)
        val other = toCenti(value, !fahrenheit)
        return Entry.Bad(when {
            other in SANE -> "that looks like ${if (fahrenheit) "°C" else "°F"}. switch the unit?"
            fahrenheit -> "expected something between 93 and 107 °F"
            else -> "expected something between 34 and 42 °C"
        })
    }
    private fun toCenti(v: Double, fahrenheit: Boolean) = ((if (fahrenheit) (v - 32) * 5 / 9 else v) * 100).roundToInt()

    /** 0.01 °C or 0.02 °F steps. */
    fun format(centi: Int, fahrenheit: Boolean): String =
        if (!fahrenheit) "%d.%02d".format(centi / 100, centi % 100)
        else ((centi * 1.8 + 3200) / 2).roundToInt().let { "%d.%02d".format(it * 2 / 100, it * 2 % 100) }
    fun unit(fahrenheit: Boolean) = if (fahrenheit) "°F" else "°C"
    fun example(fahrenheit: Boolean) = if (fahrenheit) "97.70" else "36.50"
}

/** How a test line looks next to the control line. Describes only what is on the strip. */
fun lineLook(ratio: Float): String = when {
    ratio < .05f -> "no test line seen"
    ratio < .4f -> "test line much lighter than the control"
    ratio < .8f -> "test line lighter than the control"
    ratio < 1f -> "test line nearly as dark as the control"
    ratio < 1.2f -> "test line about as dark as the control"
    else -> "test line darker than the control"
}
