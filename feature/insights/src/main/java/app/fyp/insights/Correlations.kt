// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import app.fyp.core.data.*
import app.fyp.core.design.label
import app.fyp.core.engine.*
import java.time.LocalDate
import kotlin.math.abs
import kotlin.random.Random

/** Two values to draw side by side. Both share the scale 0..[max]. */
data class Compare(val labelA: String, val a: Double, val labelB: String, val b: Double, val max: Double, val percent: Boolean = false) {
    fun text(v: Double) = if (percent) "${(v * 100).toInt()}%" else one(v)
}

/** One plain-language observation. [score] ranks findings: effect size over the smallest one we would mention. */
data class Finding(val id: String, val title: String, val detail: String, val sample: String, val compare: Compare?, val score: Double)

internal fun one(v: Double): String = "%.1f".format(v).removeSuffix(".0").removeSuffix(",0")

/**
 * Looks for patterns in the user's own logs, and prefers saying nothing over saying something shaky.
 *
 * Day-level comparisons only ever compare days from the same cycle AND the same part of it, so neither the phase nor
 * one rough month can pose as an effect. Each needs enough days on both sides, a noticeable difference, the same
 * direction in most cycles, and a permutation test corrected for the number of questions asked. Only the direction
 * worth knowing is reported: people in pain also rest and drink more, and "water made it worse" would mislead.
 */
object Correlations {
    private const val MIN_SIDE = 8
    private const val MIN_CYCLES = 3
    private const val SHUFFLES = 4000
    private const val MIN_PAIN = 1.0
    private const val MIN_SHARE = 0.2
    /** Number of day-level questions below, for the correction. */
    private const val QUESTIONS = 10

    private enum class Part { FLOW_START, FLOW_REST, FOLLICULAR, OVULATORY, LUTEAL, PRE_PERIOD }
    private class Cell(val cycle: Int, val part: Part, val phase: Phase)
    internal class Obs(val stratum: Int, val cycle: Int, val exposed: Boolean, val y: Double)
    internal class Outcome(val exposed: Double, val other: Double, val nExposed: Int, val nOther: Int, val cycles: Int) { val effect get() = exposed - other }

    fun find(d: InsightData): List<Finding> {
        val cells = cells(d.snapshot)
        return (relief(d) + days(d, cells) + listOfNotNull(salt(d)) + moods(d, cells)).sortedByDescending { it.score }
    }

    private fun cells(s: CycleSnapshot): Map<LocalDate, Cell> {
        val out = HashMap<LocalDate, Cell>()
        s.spans.forEachIndexed { i, span ->
            if (span.atypical || !span.plausible || (span.next == null && (s.cycleDay ?: 0) > CycleEngine.PLAUSIBLE.last)) return@forEachIndexed
            val end = span.next ?: s.forecast?.nextPeriod ?: return@forEachIndexed
            span.dates(s.today).forEachIndexed { n, date ->
                val phase = s.day(date).phase ?: return@forEachIndexed
                val part = when (phase) {
                    Phase.MENSTRUAL -> if (n < 2) Part.FLOW_START else Part.FLOW_REST
                    Phase.FOLLICULAR -> Part.FOLLICULAR
                    Phase.OVULATORY -> Part.OVULATORY
                    Phase.LUTEAL -> if (between(date, end) <= 5) Part.PRE_PERIOD else Part.LUTEAL
                }
                out[date] = Cell(i, part, phase)
            }
        }
        return out
    }

    // --- before and after a session ---

    private fun relief(d: InsightData): List<Finding> {
        class S(val id: String, val name: String, val before: Int, val after: Int)
        val all = d.relief.mapNotNull { r -> r.painBefore?.let { b -> r.painAfter?.let { S("relief-${r.type}", "${r.type.label} sessions", b, it) } } } +
            d.workouts.mapNotNull { w -> w.painBefore?.let { b -> w.painAfter?.let { S("routine-${w.routineId}", "\"${w.routineTitle}\"", b, it) } } }
        return all.filter { it.before > 0 }.groupBy { it.id }.mapNotNull { (id, list) ->
            val drops = list.map { (it.before - it.after).toDouble() }
            val drop = drops.average()
            if (list.size < 5 || drop < 1.5 || drops.count { it > 0 } < list.size * .75 || signFlip(drops) > .035) return@mapNotNull null
            val before = list.map { it.before }.average(); val after = list.map { it.after }.average()
            Finding(id, "pain tended to ease after ${list.last().name}",
                "in your logs it went from ${one(before)} to ${one(after)} out of 10 on average. pain also fades on its own with time, so take this as a hint.",
                "${list.size} sessions with a check-in", Compare("before", before, "after", after, 10.0), drop / 1.5)
        }
    }

    /** Chance of an average drop this large if ups and downs were a coin toss. */
    internal fun signFlip(drops: List<Double>): Double {
        val observed = drops.sum()
        if (drops.size <= 12) {
            val n = 1 shl drops.size
            return (0 until n).count { mask -> drops.indices.sumOf { if (mask shr it and 1 == 1) -drops[it] else drops[it] } >= observed - 1e-9 } / n.toDouble()
        }
        val rnd = Random(7)
        return (1 + (0 until SHUFFLES).count { drops.sumOf { if (rnd.nextBoolean()) it else -it } >= observed - 1e-9 }) / (SHUFFLES + 1.0)
    }

    // --- day against day, inside the same part of the same cycle ---

    private fun days(d: InsightData, cells: Map<LocalDate, Cell>): List<Finding> {
        if (cells.isEmpty()) return emptyList()
        val food = d.nutrition.associateBy { it.date }
        val out = mutableListOf<Finding>()

        /** [lag] 1 compares the exposure with how the following day went. */
        fun ask(id: String, exposed: Map<LocalDate, Boolean>, symptom: String?, lag: Long, expect: Int, a: String, b: String, title: String, tail: String = "") {
            val obs = exposed.mapNotNull { (date, e) ->
                val on = date.plusDays(lag)
                val cell = cells[on] ?: return@mapNotNull null
                val log = d.byDate[on] ?: return@mapNotNull null
                val y = if (symptom == null) log.pain?.toDouble() ?: return@mapNotNull null
                    else if (log.checkedIn) (if ((log.symptoms[symptom] ?: 0) > 0) 1.0 else 0.0) else return@mapNotNull null
                Obs(cell.cycle * 10 + cell.part.ordinal, cell.cycle, e, y)
            }
            val min = if (symptom == null) MIN_PAIN else MIN_SHARE
            val r = compare(obs, min, .05 / QUESTIONS, skipQuiet = symptom == null) ?: return
            if (r.effect * expect <= 0) return
            val share = symptom != null
            val c = Compare(a, r.exposed, b, r.other, if (share) 1.0 else 10.0, share)
            val what = if (share) "${Symptoms.label(symptom!!)} was noted on about ${c.text(c.a)} of days $tail$a, and ${c.text(c.b)} of days $tail$b"
                else "pain averaged ${c.text(c.a)} out of 10 $tail$a, and ${c.text(c.b)} $tail$b"
            out += Finding(id, title, "in your logs, $what, comparing days from the same part of the same cycle${if (share) "" else ", where there was any pain at all"}. it may have another explanation." +
                if (share) " check-ins without it count as none." else "",
                "${r.nExposed + r.nOther} days over ${r.cycles} cycles", c, abs(r.effect) / min)
        }

        val slept = d.logs.mapNotNull { l -> l.sleepMinutes?.let { l.date to it } }.toMap()
        if (slept.isNotEmpty()) {
            val short = slept.mapValues { it.value < 420 }
            ask("sleep-pain", short, null, 1, 1, "under 7 h of sleep", "7 h or more", "pain tended to be higher after shorter nights", "the day after ")
            ask("sleep-energy", short, "fatigue", 1, 1, "under 7 h of sleep", "7 h or more", "fatigue tended to follow shorter nights", "after ")
        }
        fun counted(pick: (NutritionLog) -> Int, unit: String): Triple<Map<LocalDate, Boolean>, String, String>? {
            val v = food.mapValues { pick(it.value) }
            if (v.isEmpty()) return null
            // Cut where the days split most evenly, which gives the comparison the best chance either way.
            val cut = v.values.filter { it > 0 }.distinct().sorted().minByOrNull { c -> abs(v.values.count { it >= c } * 2 - v.size) } ?: return null
            return Triple(v.mapValues { it.value >= cut }, "with $cut or more $unit", if (cut == 1) "with none" else "with fewer")
        }
        counted({ it.caffeine }, "caffeine")?.let { (e, a, b) ->
            ask("caffeine-headache", e, "headache", 0, 1, a, b, "headaches tended to show up on higher-caffeine days")
            ask("caffeine-anxiety", e, "anxiety", 0, 1, a, b, "anxiety tended to show up on higher-caffeine days")
            ask("caffeine-sleep", e, "insomnia", 0, 1, a, b, "trouble sleeping tended to come with higher-caffeine days")
            ask("caffeine-pain", e, null, 0, 1, a, b, "pain tended to be higher on higher-caffeine days", "on days ")
        }
        counted({ it.magnesium }, "magnesium foods")?.let { (e, a, b) ->
            ask("magnesium-pain", e, null, 0, -1, a, b, "pain tended to be lower on days with magnesium foods", "on days ")
        }
        counted({ it.water }, "glasses of water")?.let { (e, a, b) ->
            ask("water-pain", e, null, 0, -1, a, b, "pain tended to be lower on days you drank more water", "on days ")
            ask("water-headache", e, "headache", 0, -1, a, b, "headaches tended to be rarer on days you drank more water")
        }
        counted({ it.alcohol }, "alcoholic drinks")?.let { (e, a, b) ->
            ask("alcohol-headache", e, "headache", 1, 1, a, b, "headaches tended to follow days with alcohol", "after a day ")
        }
        return out
    }

    /**
     * Stratified difference of means, or null when any honesty check fails. [skipQuiet] leaves out stretches where the
     * outcome was zero throughout: pain-free weeks would water down a pain average. Shares keep them, so that
     * "noted on 30% of days" is true of all the days compared.
     */
    internal fun compare(obs: List<Obs>, minEffect: Double, alpha: Double, skipQuiet: Boolean = false): Outcome? {
        val strata = obs.groupBy { it.stratum }.values.filter { g -> g.any { it.exposed } && g.any { !it.exposed } && (!skipQuiet || g.any { it.y != 0.0 }) }
        val used = strata.flatten()
        val nE = used.count { it.exposed }; val nO = used.size - nE
        val cycles = used.map { it.cycle }.distinct()
        if (nE < MIN_SIDE || nO < MIN_SIDE || cycles.size < MIN_CYCLES) return null

        class G(val y: DoubleArray, val k: Int) { val total = y.sum(); val w = k * (y.size - k) / y.size.toDouble() }
        fun diff(sum: Double, g: G) = sum / g.k - (g.total - sum) / (g.y.size - g.k)
        val groups = strata.map { s -> G(s.sortedByDescending { it.exposed }.map { it.y }.toDoubleArray(), s.count { it.exposed }) }
        val weight = groups.sumOf { it.w }
        val meanE = groups.sumOf { g -> g.w * g.y.take(g.k).average() } / weight
        val meanO = groups.sumOf { g -> g.w * g.y.drop(g.k).average() } / weight
        val effect = meanE - meanO
        if (abs(effect) < minEffect) return null

        val perCycle = cycles.map { c ->
            val gs = strata.filter { it[0].cycle == c }
            gs.sumOf { s -> val (e, o) = s.partition { it.exposed }; e.size * o.size / s.size.toDouble() * (e.map { it.y }.average() - o.map { it.y }.average()) }
        }
        if (perCycle.count { it * effect > 0 } < maxOf(MIN_CYCLES.toDouble(), perCycle.count { it != 0.0 } * .7)) return null

        val rnd = Random(11)
        var extreme = 0
        repeat(SHUFFLES) {
            var t = 0.0
            for (g in groups) {
                // Partial Fisher-Yates: pick k of the stratum's values at random.
                var sum = 0.0
                for (i in 0 until g.k) { val j = i + rnd.nextInt(g.y.size - i); val v = g.y[j]; g.y[j] = g.y[i]; g.y[i] = v; sum += v }
                t += g.w * diff(sum, g)
            }
            if (abs(t / weight) >= abs(effect) - 1e-9) extreme++
        }
        if ((extreme + 1.0) / (SHUFFLES + 1) > alpha) return null
        return Outcome(meanE, meanO, nE, nO, cycles.size)
    }

    // --- cycle against cycle ---

    /** Bloating in the week before a period, in cycles where more or fewer of those days were salty. */
    private fun salt(d: InsightData): Finding? {
        val food = d.nutrition.associateBy { it.date }
        class C(val salty: Double, val bloat: Double)
        val cycles = d.snapshot.spans.filter { it.next != null && it.plausible && !it.atypical }.takeLast(14).mapNotNull { span ->
            val week = (1L..7L).map { span.next!!.minusDays(it) }
            val eaten = week.mapNotNull { food[it] }; val felt = week.mapNotNull { d.byDate[it]?.takeIf { l -> l.checkedIn } }
            if (eaten.size < 3 || felt.size < 3) null
            else C(eaten.count { it.salt > 0 } / eaten.size.toDouble(), felt.map { (it.symptoms["bloating"] ?: 0).toDouble() }.average())
        }
        if (cycles.size < 6) return null
        val median = cycles.map { it.salty }.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }
        val (more, fewer) = cycles.partition { it.salty > median }
        if (more.size < 3 || fewer.size < 3 || more.map { it.salty }.average() - fewer.map { it.salty }.average() < .25) return null
        val a = more.map { it.bloat }.average(); val b = fewer.map { it.bloat }.average()
        if (a - b < .6) return null
        val all = cycles.map { it.bloat }
        var total = 0; var extreme = 0
        for (mask in 0 until (1 shl all.size)) if (Integer.bitCount(mask) == more.size) {
            total++
            if (all.indices.sumOf { if (mask shr it and 1 == 1) all[it] else 0.0 } >= more.sumOf { it.bloat } - 1e-9) extreme++
        }
        if (extreme / total.toDouble() > .05) return null
        return Finding("salt-bloating", "bloating tended to be milder in cycles with fewer salty days",
            "in the week before your period, bloating averaged ${one(b)} out of 3 when you logged fewer salty days and ${one(a)} when you logged more. other things may have differed between those cycles.",
            "${cycles.size} cycles", Compare("more salty days", a, "fewer", b, 3.0), (a - b) / .6)
    }

    // --- mood by phase ---

    private fun moods(d: InsightData, cells: Map<LocalDate, Cell>): List<Finding> {
        val byCycle = d.logs.sortedBy { it.date }.mapNotNull { l -> cells[l.date]?.let { c -> l.mood?.let { Triple(c.cycle, c.phase, it) } } }.groupBy { it.first }.values.toList()
        if (byCycle.size < MIN_CYCLES) return emptyList()
        return listOf(HARD_MOODS to "harder", setOf(Mood.HAPPY, Mood.ENERGISED) to "brighter").mapNotNull { (group, word) ->
            fun shares(shift: (Int) -> Int): Map<Phase, Pair<Double, Double>> {
                val hit = IntArray(4); val n = IntArray(4)
                for (c in byCycle) { val s = shift(c.size); c.forEachIndexed { i, (_, _, mood) -> val p = c[(i + s) % c.size].second.ordinal; n[p]++; if (mood in group) hit[p]++ } }
                val hits = hit.sum(); val all = n.sum()
                return Phase.entries.filter { n[it.ordinal] >= MIN_SIDE && all - n[it.ordinal] >= MIN_SIDE }
                    .associateWith { hit[it.ordinal] / n[it.ordinal].toDouble() to (hits - hit[it.ordinal]) / (all - n[it.ordinal]).toDouble() }
            }
            val (phase, s) = shares { 0 }.maxByOrNull { it.value.first - it.value.second } ?: return@mapNotNull null
            val gap = s.first - s.second
            if (gap < .3) return@mapNotNull null
            val agree = byCycle.count { c -> val (i, o) = c.partition { it.second == phase }
                i.isNotEmpty() && o.isNotEmpty() && i.count { it.third in group } / i.size.toDouble() > o.count { it.third in group } / o.size.toDouble() }
            if (agree < MIN_CYCLES || agree < byCycle.size * .7) return@mapNotNull null
            // Sliding each cycle's phases along keeps runs of similar days together, as in real life.
            val rnd = Random(13)
            val extreme = (0 until 1000).count { (shares { rnd.nextInt(it) }.values.maxOfOrNull { it.first - it.second } ?: 0.0) >= gap - 1e-9 }
            if ((extreme + 1) / 1001.0 > .01) return@mapNotNull null
            val top = byCycle.flatten().filter { it.second == phase && it.third in group }.groupingBy { it.third }.eachCount().maxBy { it.value }.key
            val name = phase.label.lowercase()
            val c = Compare("$name days", s.first, "other days", s.second, 1.0, true)
            Finding("mood-$word", "$word moods tended to gather in your $name phase",
                "in your logs that was about ${c.text(c.a)} of $name days, most often \"${top.label}\", against ${c.text(c.b)} of other days. phases are estimates.",
                "${byCycle.sumOf { it.size }} days over ${byCycle.size} cycles", c, gap / .3)
        }
    }
}
