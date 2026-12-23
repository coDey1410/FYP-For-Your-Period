// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import app.fyp.core.data.*
import app.fyp.core.engine.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

private val DAY: LocalDate = LocalDate.of(2026, 12, 20)

/** Builds data from finished cycle [lengths] plus a current cycle on [currentDay]. Lambdas get (cycle index, day index from 0, date, cycle length). */
internal fun data(
    lengths: List<Int>, currentDay: Int = 10, settings: Settings = Settings(), periodLength: Int? = 5, atypical: Set<Int> = emptySet(),
    log: (Int, Int, LocalDate, Int) -> DailyLog? = { _, _, _, _ -> null }, food: (Int, Int, LocalDate, Int) -> NutritionLog? = { _, _, _, _ -> null },
    relief: List<ReliefSession> = emptyList(), workouts: List<WorkoutSession> = emptyList(),
): InsightData {
    var start = DAY.minusDays(currentDay - 1L + lengths.sum())
    val periods = mutableListOf<Period>(); val logs = mutableListOf<DailyLog>(); val foods = mutableListOf<NutritionLog>()
    (lengths + currentDay).forEachIndexed { i, len ->
        periods += Period(start, periodLength?.let { start.plusDays(it - 1L) }?.takeIf { it <= DAY }, i in atypical)
        for (n in 0 until len) { val d = start.plusDays(n.toLong()); log(i, n, d, len)?.let { logs += it }; food(i, n, d, len)?.let { foods += it } }
        start = start.plusDays(len.toLong())
    }
    val snap = CycleEngine.snapshot(DAY, periods, emptyList(), EngineConfig(settings.typicalCycleLength, settings.typicalPeriodLength, settings.predicts))
    return InsightData(snap, settings, logs, foods, relief, workouts, periods.map { CycleRow(it.start, it.end, it.atypical) })
}

internal fun session(i: Int, before: Int?, after: Int?, type: ReliefType = ReliefType.HEAT, ago: Long = i * 9L) =
    ReliefSession(i.toLong() + 1, DAY.minusDays(ago), 0, type, 900, painBefore = before, painAfter = after)

class CorrelationsTest {
    private fun ids(d: InsightData) = Correlations.find(d).map { it.id }
    private val eight = listOf(28, 29, 27, 30, 28, 26, 29, 28)

    @Test fun `random logs rarely produce a finding`() {
        val hits = (1..60).count { seed ->
            val r = Random(seed)
            Correlations.find(data(eight, 20,
                log = { _, n, d, _ -> DailyLog(d, pain = if (n < 5) r.nextInt(3, 9) else r.nextInt(0, 4), mood = Mood.entries.random(r), sleepMinutes = r.nextInt(330, 540),
                    symptoms = buildMap { listOf("headache", "anxiety", "insomnia", "fatigue", "bloating").forEach { if (r.nextInt(4) == 0) put(it, r.nextInt(1, 4)) } }) },
                food = { _, _, d, _ -> NutritionLog(d, water = r.nextInt(2, 10), magnesium = r.nextInt(3), caffeine = r.nextInt(4), salt = r.nextInt(3), alcohol = r.nextInt(2)) },
                relief = List(24) { val b = r.nextInt(2, 9); session(it, b, (b + r.nextInt(-3, 4)).coerceIn(0, 10), ReliefType.entries[it % 4]) },
            )).isNotEmpty()
        }
        println("random data with a finding: $hits of 60")
        assertTrue("$hits of 60 random histories gave a finding", hits <= 6)
    }

    @Test fun `phase alone does not look like an effect`() {
        // Coffee is only drunk in the luteal phase, where headaches live. Within any one phase it makes no difference.
        val r = Random(3)
        val d = data(eight, 20, log = { _, n, d, len -> DailyLog(d, pain = 0, symptoms = if (n > len - 13 && r.nextInt(2) == 0) mapOf("headache" to 2) else emptyMap()) },
            food = { _, n, d, len -> NutritionLog(d, caffeine = if (n > len - 13) 2 + r.nextInt(2) else 0) })
        assertFalse(ids(d).any { it.startsWith("caffeine") })
    }

    @Test fun `finds a planted caffeine effect and says how much data it rests on`() {
        val r = Random(5)
        val coffee = HashMap<LocalDate, Int>()
        val d = data(eight, 20, food = { _, _, d, _ -> NutritionLog(d, caffeine = r.nextInt(4).also { coffee[d] = it }) },
            log = { _, _, d, _ -> DailyLog(d, pain = 0) })
        val logs = d.logs.map { it.copy(symptoms = if (r.nextDouble() < (if (coffee.getValue(it.date) >= 2) .6 else .1)) mapOf("headache" to 1) else emptyMap()) }
        val f = Correlations.find(d.copy(logs = logs)).single()
        assertEquals("caffeine-headache", f.id)
        assertTrue(f.title.contains("tended to")); assertTrue(f.detail.contains("in your logs")); assertTrue(f.sample.matches(Regex("\\d+ days over \\d+ cycles")))
        assertEquals(.6, f.compare!!.a, .12); assertEquals(.1, f.compare!!.b, .1)
    }

    @Test fun `finds a planted sleep effect on the next day only`() {
        val r = Random(9); var short = false
        val d = data(eight, 20, log = { _, n, d, _ ->
            val pain = (if (n < 5) 4 else 1) + if (short) 3 else 0
            short = r.nextInt(2) == 0
            DailyLog(d, pain = pain + r.nextInt(2), sleepMinutes = if (short) 350 else 480)
        })
        val f = Correlations.find(d).single()
        assertEquals("sleep-pain", f.id); assertEquals(3.0, f.compare!!.a - f.compare!!.b, .4)
    }

    @Test fun `days without a food log are never treated as zero`() {
        // Food is only logged on coffee days, so there is nothing to compare with.
        val d = data(eight, 20, log = { _, n, d, _ -> DailyLog(d, pain = 1, symptoms = if (n % 2 == 0) mapOf("headache" to 2) else emptyMap()) },
            food = { _, n, d, _ -> if (n % 2 == 0) NutritionLog(d, caffeine = 3) else null })
        assertTrue(ids(d).isEmpty())
    }

    @Test fun `salty cycles and bloating`() {
        fun d(bloatFromSalt: Boolean, cycles: List<Int> = eight) = data(cycles, 5,
            log = { i, n, d, len -> DailyLog(d, pain = 0, symptoms = if (n >= len - 7) mapOf("bloating" to if (!bloatFromSalt || i % 2 == 0) 3 else 1) else emptyMap()) },
            food = { i, n, d, len -> if (n >= len - 7) NutritionLog(d, salt = if (i % 2 == 0) 2 else 0) else null })
        assertTrue("salt-bloating" in ids(d(true)))
        assertFalse("salt-bloating" in ids(d(false)))
        assertFalse("needs six cycles", "salt-bloating" in ids(d(true, eight.take(4))))
    }

    @Test fun `mood gathering in one phase`() {
        val d = data(eight, 20, log = { _, n, d, len -> DailyLog(d, mood = if (n >= len - 11) Mood.TENDER else Mood.CALM) })
        assertTrue(ids(d).toString(), "mood-harder" in ids(d))
        assertTrue(ids(data(eight, 20, log = { _, _, d, _ -> DailyLog(d, mood = Mood.TENDER) })).isEmpty())
    }

    @Test fun `relief needs enough sessions with both ratings and a real drop`() {
        fun r(n: Int, before: Int?, after: Int?) = data(eight, relief = List(n) { session(it, before, after) })
        val f = Correlations.find(r(6, 7, 3)).single()
        assertEquals("relief-HEAT", f.id); assertTrue(f.sample.startsWith("6 sessions")); assertTrue(f.detail.contains("7 to 3"))
        assertTrue(ids(r(4, 7, 3)).isEmpty()); assertTrue(ids(r(9, 7, 6)).isEmpty()); assertTrue(ids(r(9, 7, null)).isEmpty())
        // Works in stages without phases too.
        assertEquals(1, ids(data(eight, settings = Settings(noBleeding = true), relief = List(6) { session(it, 7, 3) })).size)
    }
}

class RedFlagsTest {
    private fun ids(d: InsightData) = RedFlags.find(d).map { it.id }.toSet()
    private val normal = List(6) { 28 }
    private fun stage(s: LifeStage) = Settings(stage = s)

    @Test fun `ordinary cycles raise nothing`() = assertEquals(emptySet<String>(), ids(data(normal)))

    @Test fun `repeated short or long cycles, not a single one`() {
        assertEquals(setOf("short-cycles"), ids(data(listOf(28, 19, 20, 28, 18, 19))))
        assertEquals(setOf("long-cycles"), ids(data(listOf(40, 28, 38, 41, 28, 44))))
        assertTrue(ids(data(listOf(28, 28, 44, 28, 28, 19))).isEmpty())
        assertTrue("atypical cycles do not count", ids(data(listOf(40, 28, 38, 41, 28, 28), atypical = setOf(0, 2))).isEmpty())
    }

    @Test fun `teens get wider limits`() {
        val c = listOf(40, 38, 41, 44, 39)
        assertTrue(ids(data(c, settings = stage(LifeStage.TEEN))).isEmpty())
        assertEquals(setOf("long-cycles"), ids(data(listOf(50, 48, 52, 30), settings = stage(LifeStage.TEEN))))
        assertTrue(RedFlags.find(data(listOf(28), currentDay = 95, settings = stage(LifeStage.TEEN))).single().body.contains("pregnancy").not())
    }

    @Test fun `ninety days without a period, only where that is unexpected`() {
        assertEquals(setOf("no-period"), ids(data(normal, currentDay = 95)))
        assertTrue(ids(data(normal, currentDay = 80)).isEmpty())
        listOf(stage(LifeStage.PREGNANCY), stage(LifeStage.MENOPAUSE), Settings(noBleeding = true)).forEach { assertTrue(ids(data(normal, currentDay = 95, settings = it)).isEmpty()) }
    }

    @Test fun `long bleeding, but not a period someone forgot to close`() {
        assertEquals(setOf("long-bleeding"), ids(data(normal, periodLength = 9)))
        assertTrue(ids(data(normal, periodLength = null)).isEmpty())
        assertTrue("long-bleeding" in ids(data(normal, periodLength = null, log = { _, n, d, _ -> if (n < 10) DailyLog(d, flow = Flow.LIGHT) else null })))
    }

    @Test fun `heavy flow and mid-cycle bleeding must repeat`() {
        fun heavy(cycles: Set<Int>) = data(normal, log = { i, n, d, _ -> if (i in cycles && n < 2) DailyLog(d, flow = Flow.SUPER_HEAVY) else null })
        assertEquals(setOf("heavy-flow"), ids(heavy(setOf(2, 4)))); assertTrue(ids(heavy(setOf(4))).isEmpty())
        fun mid(cycles: Set<Int>, f: Flow) = data(normal, log = { i, n, d, _ -> if (i in cycles && n == 14) DailyLog(d, flow = f) else null })
        assertEquals(setOf("mid-cycle"), ids(mid(setOf(2, 4), Flow.LIGHT))); assertTrue(ids(mid(setOf(2, 4), Flow.SPOTTING)).isEmpty())
        assertEquals(setOf("mid-cycle"), ids(mid(setOf(2, 3, 4), Flow.SPOTTING)))
    }

    @Test fun `severe pain that repeats or does not ease`() {
        fun pain(cycles: Set<Int>) = data(normal, log = { i, n, d, _ -> if (i in cycles && n == 0) DailyLog(d, pain = 8) else null })
        assertEquals(setOf("severe-pain"), ids(pain(setOf(3, 5)))); assertTrue(ids(pain(setOf(5))).isEmpty())
        assertEquals(setOf("stubborn-pain"), ids(data(normal, relief = listOf(session(1, 9, 8), session(3, 8, 8)))))
        assertTrue(ids(data(normal, relief = listOf(session(1, 9, 3), session(3, 8, 2)))).isEmpty())
    }

    @Test fun `bleeding in pregnancy and after menopause counts the first time`() {
        val p = data(normal, settings = stage(LifeStage.PREGNANCY)); assertEquals(setOf("pregnancy"), ids(p.copy(logs = listOf(DailyLog(DAY.minusDays(1), flow = Flow.SPOTTING)))))
        val m = data(listOf(400), currentDay = 10, settings = stage(LifeStage.MENOPAUSE)); assertEquals(setOf("late-bleeding"), ids(m))
    }

    @Test fun `wording never diagnoses`() {
        val d = data(listOf(19, 19, 18, 19, 20, 19), periodLength = 9, log = { _, n, d, _ -> DailyLog(d, pain = if (n < 2) 9 else 0, flow = if (n < 2) Flow.SUPER_HEAVY else if (n == 14) Flow.LIGHT else null) })
        RedFlags.find(d).also { assertTrue(it.size >= 4) }.forEach { assertTrue(it.body, "worth mentioning to your doctor" in it.body); assertFalse(Regex("you (may |might |probably )?have (a|an|pcos|endo|fibroid)").containsMatchIn(it.body)) }
    }
}
