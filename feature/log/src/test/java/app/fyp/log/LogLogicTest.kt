// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.log

import app.fyp.core.data.*
import app.fyp.core.engine.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlin.math.abs

class LogLogicTest {
    private val today = LocalDate.of(2026, 12, 20)
    private fun snap(vararg p: Period) = CycleEngine.snapshot(today, p.toList())
    private fun ago(n: Long) = today.minusDays(n)

    @Test fun `spotting never asks about a period`() {
        assertNull(bleedQuestion(snap(), today, Flow.SPOTTING)); assertNull(bleedQuestion(snap(), today, null))
    }
    @Test fun `flow outside a period asks`() {
        assertEquals(BleedQuestion.Started, bleedQuestion(snap(), today, Flow.LIGHT))
        assertEquals(BleedQuestion.Started, bleedQuestion(snap(Period(ago(28), ago(24))), today, Flow.HEAVY))
    }
    @Test fun `flow inside a period does not ask`() {
        assertNull(bleedQuestion(snap(Period(ago(2))), today, Flow.HEAVY))
        assertNull(bleedQuestion(snap(Period(ago(8))), today, Flow.LIGHT)) // still open
    }
    @Test fun `mid-cycle bleeding is just flow`() = assertNull(bleedQuestion(snap(Period(ago(12), ago(8))), today, Flow.HEAVY))
    @Test fun `flow just after a closed period offers to extend, and doing so covers the day`() {
        val periods = listOf(Period(ago(7), ago(2)))
        assertEquals(BleedQuestion.StillGoing(ago(7)), bleedQuestion(snap(*periods.toTypedArray()), today, Flow.LIGHT))
        assertNull(bleedQuestion(snap(*PeriodEditor.end(periods, today).toTypedArray()), today, Flow.LIGHT))
    }
    @Test fun `flow a few days before a logged start offers to move it`() {
        val periods = listOf(Period(ago(5), ago(1)))
        assertEquals(BleedQuestion.StartedEarlier(ago(5)), bleedQuestion(snap(*periods.toTypedArray()), ago(7), Flow.MEDIUM))
        assertEquals(listOf(Period(ago(7), ago(1))), PeriodEditor.start(periods, ago(7)))
    }
    @Test fun `whatever is offered changes something`() {
        for (length in 0L..8L) for (since in length..40L) {
            val s = snap(Period(ago(since), ago(since - length)))
            when (bleedQuestion(s, today, Flow.MEDIUM)) {
                null -> {}
                is BleedQuestion.StillGoing -> assertNotEquals(s.periods, PeriodEditor.end(s.periods, today))
                else -> assertNotEquals("$since $length", s.periods, PeriodEditor.start(s.periods, today))
            }
        }
    }
    @Test fun `period buttons by day`() {
        assertEquals(PeriodDay(true, false, today, false), periodDay(snap(Period(today)), today))
        assertEquals(PeriodDay(false, true, ago(4), false), periodDay(snap(Period(ago(4), today)), today))
        assertEquals(PeriodDay(false, false, null, true), periodDay(snap(Period(ago(20))), today))
        // Closed a while ago but too soon for another: nothing to offer.
        assertEquals(PeriodDay(false, false, null, false), periodDay(snap(Period(ago(12), ago(8))), today))
    }
    @Test fun `future dates fall back to today`() {
        assertEquals(today, logDay(today.plusDays(1), today)); assertEquals(today, logDay(null, today)); assertEquals(ago(3), logDay(ago(3), today))
    }
    @Test fun `severity cycles and clears`() {
        var m = emptyMap<String, Int>()
        assertEquals(listOf(1, 2, 3, null), (1..4).map { m = m.cycleSeverity("acne"); m["acne"] })
    }
    @Test fun `sections by stage`() {
        val teen = LogSections.of(Settings(stage = LifeStage.TEEN))
        assertTrue(teen.bleeding); assertFalse(teen.fertilitySigns); assertFalse(teen.intimacy)
        assertFalse("painful_sex" in symptomIds(ConditionPack.ENDOMETRIOSIS.symptomIds, teen)); assertFalse("high_libido" in symptomIds(Symptom.Group.MIND, teen))
        assertFalse(LogSections.of(Settings(noBleeding = true)).bleeding); assertFalse(LogSections.of(Settings(stage = LifeStage.PREGNANCY)).bleeding)
        assertTrue(LogSections.of(Settings(stage = LifeStage.MENOPAUSE)).menopause)
    }
    @Test fun `tags are trimmed, unique and never empty`() {
        assertEquals("Long walk", newTag("  Long   walk ", emptyList())); assertNull(newTag("  ", emptyList())); assertNull(newTag("tea", listOf("Tea")))
        assertEquals(listOf("tea", "old"), shownTags(listOf("tea"), mapOf("custom:old" to 1, "acne" to 2, "custom:tea" to 1)))
    }

    private fun ok(t: String, f: Boolean) = (Bbt.parse(t, f) as Bbt.Entry.Ok).centi
    @Test fun `temperatures parse in both units`() {
        assertEquals(3655, ok("36.55", false)); assertEquals(3655, ok("36,55", false)); assertEquals(3655, ok("3655", false)); assertEquals(3650, ok("36.5", false))
        assertEquals(3650, ok("97.70", true)); assertEquals(3650, ok("9770", true)); assertEquals(3800, ok("1004", true))
        assertEquals(Bbt.Entry.Empty, Bbt.parse(" ", false))
    }
    @Test fun `out of range temperatures are refused, with a hint for the wrong unit`() {
        listOf("30", "45.0", "3", "..").forEach { assertTrue(it, Bbt.parse(it, false) is Bbt.Entry.Bad) }
        assertTrue((Bbt.parse("97.7", false) as Bbt.Entry.Bad).message.contains("°F")); assertTrue((Bbt.parse("36.5", true) as Bbt.Entry.Bad).message.contains("°C"))
    }
    @Test fun `every stored value survives a round trip in both units`() {
        for (c in 3500..3900) {
            assertEquals(c, ok(Bbt.format(c, false), false))
            assertTrue(abs(ok(Bbt.format(c, true), true) - c) <= 1)
        }
        // Every 0.02 °F step shows back exactly as typed.
        for (h in 9500..10100 step 2) { val t = "%d.%02d".format(h / 100, h % 100); assertEquals(t, Bbt.format(ok(t, true), true)) }
    }
    @Test fun `line descriptions never diagnose`() = listOf(0f, .2f, .5f, .9f, 1.1f, 2f).map(::lineLook).let { all ->
        assertEquals(6, all.distinct().size)
        assertTrue(all.none { "pregnan" in it || "ovulat" in it || "positive" in it || "negative" in it })
    }
}
