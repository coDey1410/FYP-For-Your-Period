// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import org.junit.Assert.*
import org.junit.Test

class SessionTest {
    /** Three exercises of 45 s with 10 s before each. */
    private val fresh = Session("melt", 1_000, List(3) { Beat(10_000, 45_000) })
    private val s = fresh.resume(0)

    @Test fun startsInRestAndCountsNothing() { val a = s.advance(4_000); assertEquals(Stage.REST, a.stage); assertEquals(6_000, a.leftMs); assertEquals(0, a.activeMs) }
    @Test fun boundaryIsExact() {
        assertEquals(1, s.advance(9_999).leftMs)
        s.advance(10_000).let { assertEquals(Stage.ACTIVE, it.stage); assertEquals(45_000, it.leftMs) }
        s.advance(55_000).let { assertEquals(Stage.REST, it.stage); assertEquals(1, it.index); assertEquals(setOf(0), it.done); assertEquals(45_000, it.activeMs) }
    }
    @Test fun oneLateTickEqualsManySmallOnes() {
        var many = s; var t = 0L
        while (t < 130_000) { t += 137; many = many.advance(t) }
        assertEquals(many, s.advance(t))
    }
    @Test fun anHourAsleepFinishesWithTheRealTotal() = s.advance(3_600_000).let {
        assertEquals(Stage.DONE, it.stage); assertEquals(135_000, it.activeMs); assertEquals(3, it.completed); assertNull(it.since); assertEquals(1f, it.progress); assertEquals(0, it.remainingMs)
    }
    @Test fun pausedTimeNeverCounts() {
        val p = s.pause(20_000)
        assertEquals(10_000, p.activeMs); assertTrue(p.paused)
        assertEquals(p, p.advance(9_000_000))
        val r = p.resume(9_000_000).advance(9_005_000)
        assertEquals(15_000, r.activeMs); assertEquals(30_000, r.leftMs)
    }
    @Test fun pauseThatArrivesLateStillCrossesSteps() { val p = s.pause(60_000); assertEquals(1, p.index); assertEquals(Stage.REST, p.stage); assertEquals(5_000, p.leftMs); assertEquals(45_000, p.activeMs) }
    @Test fun pauseExactlyOnABoundary() { val p = s.pause(55_000).resume(100_000).advance(110_000); assertEquals(1, p.index); assertEquals(Stage.ACTIVE, p.stage); assertEquals(45_000, p.leftMs) }
    @Test fun pauseAndResumeTwiceAreHarmless() { val p = s.pause(20_000); assertEquals(p, p.pause(30_000)); val r = p.resume(40_000); assertEquals(r, r.resume(50_000)) }
    @Test fun skipInRestStartsNow() { val a = s.skip(3_000); assertEquals(Stage.ACTIVE, a.stage); assertEquals(45_000, a.leftMs); assertTrue(a.running) }
    @Test fun skippedExerciseKeepsItsTimeButIsNotCompleted() { val a = s.skip(30_000); assertEquals(1, a.index); assertEquals(20_000, a.activeMs); assertEquals(0, a.completed) }
    @Test fun skipWhilePausedStaysPaused() { val a = s.pause(20_000).skip(90_000); assertEquals(1, a.index); assertTrue(a.paused); assertEquals(10_000, a.activeMs) }
    @Test fun skippingTheLastFinishes() { var a = s; repeat(6) { a = a.skip(1_000) }; assertEquals(Stage.DONE, a.stage); assertEquals(0, a.completed); assertEquals(a, a.skip(5_000)) }
    @Test fun previousRestartsThenGoesBack() {
        val inSecond = s.advance(75_000)
        assertEquals(1, inSecond.index)
        val again = inSecond.previous(75_000); assertEquals(1, again.index); assertEquals(45_000, again.leftMs); assertEquals(55_000, again.activeMs)
        val back = again.previous(76_000); assertEquals(0, back.index); assertEquals(Stage.REST, back.stage)
        assertEquals(0, s.previous(1_000).index)
    }
    @Test fun redoingAnExerciseCountsItOnce() { val a = s.advance(56_000).previous(56_000).advance(56_000 + 55_000); assertEquals(1, a.completed); assertEquals(90_000, a.activeMs) }
    @Test fun finishKeepsWhatWasDone() {
        val a = s.finish(70_000); assertEquals(Stage.DONE, a.stage); assertEquals(50_000, a.activeMs); assertEquals(1, a.completed); assertTrue(a.worthSaving)
        assertEquals(a, a.advance(500_000)); assertEquals(a, a.pause(500_000)); assertEquals(a, a.resume(500_000))
    }
    @Test fun underThirtySecondsIsNotSaved() { assertFalse(s.finish(40_000).worthSaving); assertTrue(s.finish(40_001).worthSaving) }
    @Test fun aClockThatStepsBackIsIgnored() { val a = s.advance(20_000); val b = a.advance(5_000); assertEquals(a.activeMs, b.activeMs); assertEquals(a.leftMs, b.leftMs); assertEquals(20_000L, b.since) }
    @Test fun restoredWaitsInsteadOfGuessing() { val a = s.advance(20_000).restored(); assertTrue(a.paused); assertEquals(15_000, a.resume(3).advance(5_003).activeMs) }
    @Test fun zeroRestsRunStraightOn() {
        val w = Session("walk", 0, listOf(Beat(5_000, 60_000), Beat(0, 60_000), Beat(0, 60_000))).resume(0)
        w.advance(65_000).let { assertEquals(1, it.index); assertEquals(Stage.ACTIVE, it.stage); assertEquals(60_000, it.leftMs) }
        assertEquals(180_000, w.advance(999_999).activeMs)
        assertEquals(Stage.ACTIVE, w.skip(6_000).stage)
    }
    @Test fun progressAndRemainingAgree() {
        assertEquals(0f, s.progress); assertEquals(165_000, s.remainingMs)
        val a = s.advance(32_500); assertEquals(1f / 6, a.progress, .001f); assertEquals(132_500, a.remainingMs)
    }
    @Test fun cues() {
        assertEquals(Cue.Begin(0), cueBetween(s, s.advance(10_000)))
        assertEquals(Cue.Next(1), cueBetween(s.advance(54_900), s.advance(55_000)))
        assertEquals(Cue.Count(3), cueBetween(s.advance(6_900), s.advance(7_000)))
        assertEquals(Cue.Half, cueBetween(s.advance(32_000), s.advance(33_000)))
        assertNull(cueBetween(s.advance(20_000), s.advance(21_000)))
        // After a long sleep only where we are now matters.
        assertEquals(Cue.Begin(2), cueBetween(s, s.advance(125_000))); assertEquals(Cue.Finished, cueBetween(s, s.advance(900_000)))
        val a = s.advance(30_000); assertEquals(Cue.Begin(0), cueBetween(a, a.previous(30_000)))
        assertEquals(Cue.Finished, cueBetween(a, a.finish(30_000)))
    }
}
