// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import app.fyp.core.data.LifeStage
import app.fyp.core.data.WorkoutSession
import app.fyp.core.engine.Phase
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class CatalogTest {
    @Test fun routinesTakeFiveToTwentyMinutes() = Catalog.routines.forEach { assertTrue("${it.id} ${it.minutes}", it.minutes in 5..20) }
    @Test fun idsAreUnique() { assertEquals(Catalog.routines.size, Catalog.routines.map { it.id }.toSet().size); assertEquals(26, Catalog.exercises.size) }
    @Test fun everyExerciseIsUsedAndComplete() {
        val used = Catalog.routines.flatMap { r -> r.steps.map { it.exercise.id } }.toSet()
        Catalog.exercises.forEach { e -> assertTrue(e.id, e.id in used); assertTrue(listOf(e.name, e.setup, e.breath, e.easier).all { it.isNotBlank() }); assertFalse(e.id, listOf(e.setup, e.breath, e.easier, e.caution ?: "").any { "!" in it }) }
    }
    @Test fun everyPhaseHasSomethingShortAndSomethingLonger() = Phase.entries.forEach { p -> val m = Catalog.routines.filter { p in it.phases }.map { it.minutes }; assertTrue("$p $m", m.size >= 2 && m.min() <= 10) }
    @Test fun suggestionsFollowPainThenPhase() {
        assertEquals("melt", suggest(Phase.MENSTRUAL, null, LifeStage.CYCLE)!!.lead.id)
        assertEquals("energy", suggest(Phase.FOLLICULAR, 1, LifeStage.CYCLE)!!.lead.id)
        assertEquals("melt", suggest(Phase.OVULATORY, 5, LifeStage.CYCLE)!!.lead.id)
        assertEquals("melt-short", suggest(Phase.OVULATORY, 8, LifeStage.CYCLE)!!.lead.id)
        assertEquals("wind-down", suggest(Phase.LUTEAL, 0, LifeStage.TEEN)!!.lead.id)
        assertEquals("mobility", suggest(null, null, LifeStage.MENOPAUSE)!!.lead.id)
    }
    @Test fun pregnancyOnlyBreathesAndWalks() {
        assertNull(suggest(Phase.LUTEAL, 8, LifeStage.PREGNANCY))
        assertEquals(setOf("breathe", "stroll"), Catalog.library(LifeStage.PREGNANCY).map { it.id }.toSet())
        assertFalse(Catalog.allowed("melt", LifeStage.PREGNANCY)); assertTrue(Catalog.allowed("melt", LifeStage.TEEN))
    }
    @Test fun voiceSaysWhatTheScreenSays() {
        val r = Catalog.routine("melt")!!
        assertTrue(words(Cue.Begin(0), r)!!.startsWith("Cat-Cow. breathe in"))
        assertTrue(words(Cue.Next(1), r)!!.contains("Wide-Legged Child's Pose"))
        assertNull(words(Cue.Count(3), r))
        val w = Catalog.routine("wind-down")!!
        assertEquals("Halfway. Change sides.", words(Cue.Half, w, w.steps.indexOfFirst { it.exercise.id == "low-lunge" }))
    }
    @Test fun healthRecordCarriesOnlyTheExercise() {
        val row = WorkoutSession(3, LocalDate.of(2026, 12, 20), 1_766_000_000_000, "melt", "Cramp & Back Melt", 480, 8, 2, Phase.MENSTRUAL, 7, 3)
        val r = exerciseRecord(row, Activity.STRETCH, ZoneOffset.UTC)
        assertEquals("Stretching", r.title); assertNull(r.notes)
        assertEquals(480, Duration.between(r.startTime, r.endTime).seconds)
        assertEquals("session-1766000000000", r.metadata.clientRecordId)
        val said = Activity.entries.joinToString { it.plainTitle }.lowercase()
        listOf("cramp", "period", "pain", "melt", "cycle", "pelvic").forEach { assertFalse(it, it in said) }
    }
}
