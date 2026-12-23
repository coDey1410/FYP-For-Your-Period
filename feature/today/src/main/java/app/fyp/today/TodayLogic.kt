// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import app.fyp.core.data.DailyLog
import app.fyp.core.data.LifeStage
import app.fyp.core.data.NutritionLog
import app.fyp.core.data.Settings
import app.fyp.core.design.days
import app.fyp.core.design.pretty
import app.fyp.core.design.prettyRange
import app.fyp.core.engine.Basis
import app.fyp.core.engine.CycleSnapshot
import app.fyp.core.engine.Phase
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/* Every decision the Today screen makes, free of Android so it can be tested directly. */

internal fun between(a: LocalDate, b: LocalDate) = ChronoUnit.DAYS.between(a, b).toInt()

enum class Mode { EMPTY, CYCLE, LATE, PREGNANCY, NO_BLEEDING }

fun modeOf(s: CycleSnapshot, settings: Settings): Mode = when {
    settings.stage == LifeStage.PREGNANCY -> Mode.PREGNANCY
    // The second check covers the instant between a settings change and the recomputed snapshot.
    settings.noBleeding || !s.config.predict -> Mode.NO_BLEEDING
    s.current == null -> Mode.EMPTY
    s.daysLate > 0 -> Mode.LATE
    else -> Mode.CYCLE
}

fun greeting(hour: Int): String = when (hour) {
    in 5..11 -> "good morning"
    in 12..16 -> "good afternoon"
    in 17..21 -> "good evening"
    else -> "hello, night owl"
}

/** Teens get "mid-cycle" instead of a fertility word. */
fun phaseName(p: Phase, teen: Boolean): String = when (p) {
    Phase.MENSTRUAL -> if (teen) "period" else "menstrual"
    Phase.FOLLICULAR -> if (teen) "after your period" else "follicular"
    Phase.OVULATORY -> if (teen) "mid-cycle" else "ovulatory"
    Phase.LUTEAL -> if (teen) "before your period" else "luteal"
}

fun phaseMood(p: Phase): String = when (p) {
    Phase.MENSTRUAL -> "rest and warmth"
    Phase.FOLLICULAR -> "slowly brightening"
    Phase.OVULATORY -> "soft golden middle"
    Phase.LUTEAL -> "winding down"
}

/** The words inside the orb. */
data class OrbText(val over: String?, val big: String, val name: String?, val under: String?)

fun orbText(s: CycleSnapshot, settings: Settings, previewDay: Int? = null): OrbText {
    val mode = modeOf(s, settings)
    val teen = settings.stage == LifeStage.TEEN
    return when (mode) {
        Mode.EMPTY -> OrbText(null, "", null, null)
        Mode.NO_BLEEDING -> OrbText(s.today.dayOfWeek.name.lowercase(), "${s.today.dayOfMonth}", s.today.month.name.lowercase(), null)
        Mode.PREGNANCY -> gestation(settings.pregnancyLmp, s.today)
            ?.let { (w, d) -> OrbText("week", "$w", if (d == 0) "exactly" else "and ${d.days()}", null) }
            ?: OrbText(s.today.dayOfWeek.name.lowercase(), "${s.today.dayOfMonth}", s.today.month.name.lowercase(), null)
        Mode.CYCLE, Mode.LATE -> {
            val day = previewDay ?: s.cycleDay!!
            val date = s.current!!.start.plusDays(day - 1L)
            val phase = s.day(date).phase
            when {
                isPastPlan(s, day) -> OrbText("day", "$day", if (settings.stage == LifeStage.MENOPAUSE) "since your last period" else "running long",
                    if (previewDay != null) date.pretty() else null)
                previewDay != null && day != s.cycleDay -> OrbText("day", "$day", phase?.let { phaseName(it, teen) }, "${date.pretty()}${if (date > s.today) ", estimated" else ""}")
                else -> OrbText("day", "$day", phase?.let { phaseName(it, teen) }, phase?.let(::phaseMood))
            }
        }
    }
}

/** Completed weeks and extra days, or null when there is no usable date. */
fun gestation(lmp: LocalDate?, today: LocalDate): Pair<Int, Int>? =
    lmp?.let { between(it, today) }?.takeIf { it in 0..308 }?.let { it / 7 to it % 7 }

/** True for days after the date the next period was expected. They belong to no phase we can name. */
fun isPastPlan(s: CycleSnapshot, day: Int): Boolean =
    s.forecast != null && s.current!!.start.plusDays(day - 1L) >= s.forecast!!.nextPeriod

/** The sentence under the orb and its quieter second line. */
data class Outlook(val headline: String, val detail: String?)

fun outlook(s: CycleSnapshot, settings: Settings): Outlook {
    val f = s.forecast
    return when (modeOf(s, settings)) {
        Mode.EMPTY -> Outlook("let's find your rhythm", "log the first day of your last period and this ring fills in: your day, your phase, and roughly what comes next.")
        Mode.PREGNANCY -> Outlook("one day at a time", if (settings.pregnancyLmp == null) "add your dates to see which week you're in." else "period forecasts are paused.")
        Mode.NO_BLEEDING -> Outlook("how are you, today?", "no forecasts here, just space to notice.")
        Mode.LATE -> when {
            settings.stage == LifeStage.MENOPAUSE -> Outlook("skipped cycles are normal here", "last period began ${s.current!!.start.pretty()}. no countdown needed.")
            s.daysLate > 21 -> Outlook("it's been a little while", "last period we know of began ${s.current!!.start.pretty()}.")
            else -> Outlook("your period is taking its time", "we expected it around ${prettyRange(f!!.earliest, f.latest)}. it's an estimate, not a deadline.")
        }
        Mode.CYCLE -> {
            val n = f!!.daysUntil(s.today)
            val next = if (s.isBleeding) "next period" else "period"
            Outlook(
                when {
                    n > 1 -> "$next in about ${n.days()}"
                    n == 1 -> "period likely tomorrow"
                    n == 0 -> "period expected today"
                    else -> "period due any day now"
                },
                "expected ${f.nextPeriod.pretty()} · ${prettyRange(f.earliest, f.latest)}",
            )
        }
    }
}

/** Shown under the forecast while it rests on the onboarding answer alone. */
fun isFirstGuess(s: CycleSnapshot, settings: Settings) = modeOf(s, settings) == Mode.CYCLE && s.forecast?.basis == Basis.TYPICAL_LENGTH

// ---- the one-tap period button

enum class PeriodAction(val label: String) {
    START("my period started"),
    END("my period ended"),
    /** Bleeding came back within a couple of days: same period, not a new cycle. */
    REOPEN("it hasn't ended yet"),
    /** Too soon to be a new cycle: record the bleeding on the day instead. */
    LOG_BLEEDING("log bleeding today"),
}

/** [strong] is false when the action is available but unlikely to be what she came for. */
data class PeriodButton(val action: PeriodAction, val strong: Boolean)

/** A start sooner than this after the last one is treated as bleeding inside the same cycle. */
const val MIN_CYCLE = 15
private const val MAX_PERIOD = 14

fun periodButton(s: CycleSnapshot, settings: Settings): PeriodButton? {
    if (modeOf(s, settings).let { it == Mode.PREGNANCY || it == Mode.NO_BLEEDING }) return null
    val last = s.periods.lastOrNull() ?: return PeriodButton(PeriodAction.START, true)
    val since = between(last.start, s.today)
    val end = last.end
    return when {
        end == null && since <= MAX_PERIOD -> PeriodButton(PeriodAction.END, since >= 2)
        end != null && since < MAX_PERIOD && between(end, s.today) <= 2 -> PeriodButton(PeriodAction.REOPEN, false)
        since < MIN_CYCLE -> PeriodButton(PeriodAction.LOG_BLEEDING, false)
        else -> PeriodButton(PeriodAction.START, (s.daysUntilNext ?: 0) <= 5)
    }
}

/** Up to three earlier days offered right after tapping, for "it was actually yesterday". Newest first. */
fun earlierDays(action: PeriodAction, date: LocalDate, before: List<LocalDate>): List<LocalDate> {
    val last = before.filter { it <= date }.maxOrNull()
    return (1L..3L).map { date.minusDays(it) }.filter { d ->
        when (action) {
            PeriodAction.START -> last == null || between(last, d) >= MIN_CYCLE
            PeriodAction.END -> last != null && d >= last
            else -> false
        }
    }
}

fun relativeDay(d: LocalDate, today: LocalDate): String = when (between(d, today)) {
    0 -> "today"
    1 -> "yesterday"
    in 2..6 -> d.dayOfWeek.name.lowercase()
    else -> d.pretty()
}

// ---- phase insight

data class Insight(val title: String, val body: String)

fun insight(s: CycleSnapshot, settings: Settings): Insight {
    val stage = settings.stage
    val teen = stage == LifeStage.TEEN
    return when (modeOf(s, settings)) {
        Mode.EMPTY -> Insight("no need for perfect dates", "a rough guess is a fine place to begin. everything here gets closer as you log.")
        Mode.PREGNANCY -> Insight("your body is busy", "rest counts as doing something. note anything new, so it's easy to bring up at your next appointment.")
        Mode.NO_BLEEDING -> Insight("patterns without periods", "sleep, mood and aches can still come and go in waves. a few seconds of logging a day helps you see them.")
        Mode.LATE -> when {
            stage == LifeStage.MENOPAUSE -> Insight("cycles stretch and skip", "gaps of weeks or months are common in this stage. bleeding after twelve months without any is worth mentioning to your doctor.")
            s.cycleDay!! > 90 -> Insight("three months is worth a mention", "if you haven't simply missed a log, it's worth mentioning to your doctor. there are many ordinary reasons for a gap like this.")
            teen -> Insight("early cycles wander", "it can take a couple of years for periods to settle into a rhythm. if you're worried, talk to an adult you trust.")
            s.daysLate > 21 -> Insight("did one slip by?", "if a period came and went, you can add it in the calendar and the forecast will catch up.")
            else -> Insight("bodies aren't clocks", "stress, travel, illness and poor sleep can all shift a cycle. if pregnancy is possible, a test can give you a clearer answer.")
        }
        Mode.CYCLE -> when {
            isPastPlan(s, s.cycleDay!!) -> Insight("any day now", "today is inside the range we expected. a few days either way is ordinary.")
            s.phase == Phase.MENSTRUAL && s.cycleDay!! <= 2 ->
                Insight("slow it down today", if (teen) "cramps are often strongest at the start. warmth helps, and so does changing your pad every few hours." else "cramps are often strongest in the first days. warmth, water and an early night all count as plans.")
            s.phase == Phase.MENSTRUAL -> Insight("easing, bit by bit", "flow often lightens from here. low energy is still allowed.")
            stage == LifeStage.MENOPAUSE -> Insight("your own pace", "phases can be harder to pin down in this stage, so hold these estimates loosely.")
            s.phase == Phase.FOLLICULAR -> Insight("a little lighter each day", "estrogen is usually climbing now. some people notice more energy and a clearer head.")
            s.phase == Phase.OVULATORY && teen -> Insight("about halfway", "you're near the middle of your cycle. some clear, stretchy discharge around now is normal.")
            s.phase == Phase.OVULATORY -> s.current!!.let {
                val sure = it.ovulationConfirmed
                Insight("the golden middle", "${if (sure) "your logs point to ovulation" else "we estimate ovulation"} around ${it.ovulation.pretty()}. some people feel more social, some feel a small twinge.")
            }
            (s.daysUntilNext ?: 99) <= 7 -> Insight("soften the edges", "tender moods, bloating and cravings are common in the week before a period. going easier on salt and caffeine helps some people.")
            teen -> Insight("turning inward", "the second half of a cycle can feel quieter. being sleepier or hungrier than usual is common.")
            else -> Insight("turning inward", "progesterone usually rises after ovulation. feeling sleepier, hungrier or simply quieter is common.")
        }
    }
}

// ---- food and water

enum class Nutrient(val label: String, val get: (NutritionLog) -> Int, val set: (NutritionLog, Int) -> NutritionLog) {
    IRON("iron", { it.iron }, { l, v -> l.copy(iron = v) }),
    MAGNESIUM("magnesium", { it.magnesium }, { l, v -> l.copy(magnesium = v) }),
    OMEGA3("omega-3", { it.omega3 }, { l, v -> l.copy(omega3 = v) }),
    PROTEIN("protein", { it.protein }, { l, v -> l.copy(protein = v) }),
    FIBER("fiber", { it.fiber }, { l, v -> l.copy(fiber = v) });
    fun add(l: NutritionLog, by: Int) = set(l, (get(l) + by).coerceIn(0, 20))
}

/** The three that suit this phase, from the phase food cards in the brief. */
fun nutrientsFor(p: Phase?): List<Nutrient> = when (p) {
    Phase.MENSTRUAL -> listOf(Nutrient.IRON, Nutrient.MAGNESIUM, Nutrient.OMEGA3)
    Phase.FOLLICULAR -> listOf(Nutrient.PROTEIN, Nutrient.FIBER, Nutrient.IRON)
    Phase.OVULATORY -> listOf(Nutrient.FIBER, Nutrient.OMEGA3, Nutrient.PROTEIN)
    Phase.LUTEAL -> listOf(Nutrient.MAGNESIUM, Nutrient.FIBER, Nutrient.PROTEIN)
    null -> listOf(Nutrient.IRON, Nutrient.PROTEIN, Nutrient.FIBER)
}

/** A row can exist with everything cleared again; that is not a log. */
fun DailyLog.hasContent() = this != DailyLog(date)

/** The last seven days, oldest first: was anything logged? */
fun lastWeek(today: LocalDate, logs: List<DailyLog>): List<Boolean> {
    val logged = logs.filter { it.hasContent() }.mapTo(HashSet()) { it.date }
    return (6L downTo 0L).map { today.minusDays(it) in logged }
}
