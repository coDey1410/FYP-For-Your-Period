// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import app.fyp.core.data.*
import app.fyp.core.engine.CycleSpan
import java.time.LocalDate

/** A gentle check-in. [title] is what the logs show, [body] what to do with it, [articleId] where to read more. */
data class RedFlag(val id: String, val title: String, val body: String, val articleId: String)

/**
 * Persistent patterns that are worth a doctor's time. One odd cycle never triggers anything; the only single events
 * that do are bleeding or severe pain in pregnancy and bleeding a year after periods stopped, where waiting is wrong.
 */
object RedFlags {
    private const val RECENT = 6

    fun find(d: InsightData): List<RedFlag> {
        val stage = d.settings.stage
        val teen = stage == LifeStage.TEEN
        val pregnant = stage == LifeStage.PREGNANCY
        if (pregnant) return listOfNotNull(pregnancy(d))
        val out = mutableListOf<RedFlag>()
        val spans = d.snapshot.spans.filter { !it.atypical && it.start >= d.today.minusMonths(15) }
        val bleeding = !d.settings.noBleeding

        if (bleeding) {
            val lengths = spans.filter { it.next != null && it.plausible }.mapNotNull { it.length }.takeLast(RECENT)
            fun repeated(n: Int) = n >= 3 && n * 2 >= lengths.size
            val short = lengths.count { it < 21 }
            val longLimit = if (teen) 45 else 35
            val long = lengths.count { it > longLimit }
            if (repeated(short)) out += RedFlag("short-cycles", "$short of your last ${lengths.size} cycles were under 21 days",
                "that is on the short side. it is worth mentioning to your doctor, who can look at why.", "irregular-cycles")
            if (repeated(long) && stage != LifeStage.MENOPAUSE) out += RedFlag("long-cycles", "$long of your last ${lengths.size} cycles were over $longLimit days",
                if (teen) "cycles of 21 to 45 days are common in the first years. yours run a little longer, so it is worth mentioning to a doctor or a grown-up you trust."
                else "plenty of ordinary things can stretch a cycle. when it keeps happening, it is worth mentioning to your doctor.", "irregular-cycles")

            val gap = d.snapshot.cycleDay
            if (gap != null && gap > 90 && stage != LifeStage.MENOPAUSE) out += RedFlag("no-period", "no period logged for ${gap - 1} days",
                "if you simply missed logging one, add it in the calendar. if not, it is worth mentioning to your doctor." +
                    (if (stage.showsFertility) " if pregnancy is possible, a test is a good first step." else ""), "irregular-cycles")

            val recent = spans.takeLast(RECENT)
            val long7 = recent.count { s -> (period(d, s)?.let { bleedDays(it, s.next, d.byDate) } ?: 0) > 7 }
            if (long7 >= 2) out += RedFlag("long-bleeding", "$long7 of your last ${recent.size} periods lasted more than 7 days",
                "longer bleeding can leave you low on iron. it is worth mentioning to your doctor.", "heavy-bleeding")

            val heavy = recent.count { heavy(d, it) }
            if (heavy >= 2) out += RedFlag("heavy-flow", "very heavy flow in $heavy of your last ${recent.size} periods",
                "there are good treatments for heavy periods, and it is worth mentioning to your doctor. if you soak through a pad or tampon every hour for a few hours, or feel faint, get care the same day.", "heavy-bleeding")

            val mid = recent.map { midCycle(d, it) }
            val some = mid.count { it != null }; val more = mid.count { it == true }
            // Light spotting around ovulation is common, so spotting alone has to happen more often.
            if (more >= 2 || some >= 3) out += RedFlag("mid-cycle", "bleeding between periods in $some of your last ${recent.size} cycles",
                "a little spotting can be harmless. because it has come back, it is worth mentioning to your doctor.", "see-a-doctor")

            if (stage == LifeStage.MENOPAUSE) late(d)?.let { out += it }
        }
        pain(d)?.let { out += it }
        return out
    }

    private fun period(d: InsightData, s: CycleSpan) = d.snapshot.periods.find { it.start == s.start }

    private fun heavy(d: InsightData, s: CycleSpan): Boolean {
        val end = minOf(s.periodEnd, s.lastDay(d.today))
        val days = s.dates(d.today).takeWhile { it <= end }.mapNotNull { d.byDate[it] }
        return days.count { it.flow == Flow.SUPER_HEAVY } >= 2 ||
            days.any { it.clots == ClotSize.LARGE && (it.flow == Flow.HEAVY || it.flow == Flow.SUPER_HEAVY) } ||
            days.any { it.padChanges + it.tamponChanges >= 12 }
    }

    /** Null: none. False: spotting only. True: light flow or more. Ignores days next to either period. */
    private fun midCycle(d: InsightData, s: CycleSpan): Boolean? {
        val length = period(d, s)?.let { bleedDays(it, s.next, d.byDate) } ?: return null
        val from = s.start.plusDays(length + 2L)
        val until = (s.next ?: d.snapshot.forecast?.earliest ?: return null).minusDays(3)
        val flows = s.dates(d.today).filter { it in from..until }.mapNotNull { d.byDate[it]?.flow }
        return if (flows.isEmpty()) null else flows.any { it > Flow.SPOTTING }
    }

    private fun pain(d: InsightData): RedFlag? {
        val since = d.today.minusMonths(6)
        val severe = d.logs.filter { it.date in since..d.today && (it.pain ?: 0) >= 8 }.map { it.date }
        // By cycle where there are cycles, by month otherwise.
        val spans = d.snapshot.spans.takeIf { !d.settings.noBleeding }.orEmpty()
        val spells = severe.map { date -> spans.lastOrNull { it.start <= date && it.plausible }?.start ?: date.withDayOfMonth(1) }.distinct().size
        class S(val date: LocalDate, val before: Int?, val after: Int?)
        val stuck = (d.relief.map { S(it.date, it.painBefore, it.painAfter) } + d.workouts.map { S(it.date, it.painBefore, it.painAfter) })
            .filter { it.date >= since && (it.before ?: 0) >= 8 && it.after != null && it.after >= 7 }.map { it.date }.distinct().size
        return when {
            stuck >= 2 -> RedFlag("stubborn-pain", "severe pain that relief did not ease, on $stuck days",
                "pain this strong deserves proper help, not just coping. it is worth mentioning to your doctor soon. sudden or unbearable pain needs care right away.", "cramps")
            spells >= 2 -> RedFlag("severe-pain", "pain of 8 or more in $spells ${if (spans.isEmpty()) "different months" else "cycles"}",
                "pain that stops your day is not something you have to put up with. it is worth mentioning to your doctor. sudden or unbearable pain needs care right away.", "cramps")
            else -> null
        }
    }

    private fun pregnancy(d: InsightData): RedFlag? {
        val recent = d.logs.filter { it.date > d.today.minusDays(7) && it.date <= d.today }
        val bled = recent.any { it.flow != null }; val hurt = recent.any { (it.pain ?: 0) >= 8 }
        if (!bled && !hurt) return null
        return RedFlag("pregnancy", if (bled) "bleeding logged this week" else "severe pain logged this week",
            "it is often nothing serious, but in pregnancy it is always worth a call to your midwife or doctor today. heavy bleeding or strong pain needs urgent care.", "see-a-doctor")
    }

    private fun late(d: InsightData): RedFlag? {
        val flows = d.logs.filter { it.flow != null }.map { it.date }
        val starts = (flows + d.snapshot.periods.map { it.start }).distinct().sorted()
        val back = starts.zipWithNext().lastOrNull { (a, b) -> between(a, b) >= 365 }?.second ?: return null
        if (back < d.today.minusMonths(6)) return null
        return RedFlag("late-bleeding", "bleeding after a year without",
            "it is usually nothing serious, but bleeding after menopause should always be checked. please book a visit with your doctor soon.", "perimenopause")
    }
}
