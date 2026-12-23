// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min

enum class Stage { REST, ACTIVE, DONE }

@Serializable
data class Beat(val restMs: Long, val activeMs: Long)

/**
 * One guided session as an immutable value. Every function takes [now] from a monotonic clock (elapsedRealtime) and returns the
 * next state, so nothing depends on ticks arriving on time: a tick an hour late lands on exactly the right step.
 *
 * [leftMs] and [activeMs] are true as of [since]; while paused [since] is null and they stand still.
 */
@Serializable
data class Session(
    val routineId: String,
    /** Wall clock, only for the record. */
    val startedAtMillis: Long,
    val beats: List<Beat>,
    val painBefore: Int? = null,
    val index: Int = 0,
    val stage: Stage = Stage.REST,
    val leftMs: Long = beats.first().restMs,
    /** Real time spent in active steps. Rests and pauses do not count. */
    val activeMs: Long = 0,
    val done: Set<Int> = emptySet(),
    val since: Long? = null,
    /** Row id once saved, so a session is never recorded twice. */
    val recordedId: Long? = null,
    val painAfter: Int? = null,
) {
    val running get() = since != null && stage != Stage.DONE
    val paused get() = since == null && stage != Stage.DONE
    val completed get() = done.size
    val worthSaving get() = activeMs > MIN_SAVED_MS
    val stepMs get() = if (stage == Stage.REST) beats[index].restMs else beats[index].activeMs

    /** Moves the session to [now], through as many steps as have really passed. */
    fun advance(now: Long): Session {
        val from = since ?: return this
        if (stage == Stage.DONE) return copy(since = null)
        var dt = max(0L, now - from)
        var s = this
        while (dt > 0 && s.stage != Stage.DONE) {
            val step = min(dt, s.leftMs)
            dt -= step
            s = s.copy(leftMs = s.leftMs - step, activeMs = s.activeMs + if (s.stage == Stage.ACTIVE) step else 0)
            if (s.leftMs == 0L) s = s.next()
        }
        return s.copy(since = if (s.stage == Stage.DONE) null else max(now, from))
    }

    /** The current step ran out. */
    private fun next(): Session = when {
        stage == Stage.REST -> copy(stage = Stage.ACTIVE, leftMs = beats[index].activeMs)
        else -> copy(done = done + index).leave()
    }
    private fun leave(): Session =
        if (index == beats.lastIndex) copy(stage = Stage.DONE, leftMs = 0, since = null)
        else enter(index + 1)
    private fun enter(i: Int): Session = copy(index = i, stage = Stage.REST, leftMs = beats[i].restMs).let { if (it.leftMs == 0L) it.next() else it }

    fun resume(now: Long): Session = if (paused) copy(since = now) else this
    fun pause(now: Long): Session = advance(now).copy(since = null)

    /** During a rest: start the exercise now. During an exercise: leave it unfinished and move on. */
    fun skip(now: Long): Session = advance(now).let { s ->
        when (s.stage) { Stage.DONE -> s; Stage.REST -> s.next(); Stage.ACTIVE -> s.leave() }
    }

    /** Restarts the exercise, or goes back one if it has barely begun. */
    fun previous(now: Long): Session = advance(now).let { s ->
        when {
            s.stage == Stage.DONE -> s
            s.stage == Stage.ACTIVE && s.stepMs - s.leftMs > BARELY_MS -> s.copy(leftMs = s.stepMs)
            else -> s.enter(max(0, s.index - 1))
        }
    }

    /** Ends early, keeping what was really done. */
    fun finish(now: Long): Session = advance(now).copy(stage = Stage.DONE, leftMs = 0, since = null)

    /** After process death the monotonic clock means nothing (the phone may even have rebooted), so we wait, paused, at the last known moment. */
    fun restored(): Session = copy(since = null)

    /** 0..1 over all exercise time, by position in the plan rather than time spent. */
    val progress: Float get() {
        if (stage == Stage.DONE) return 1f
        val before = beats.take(index).sumOf { it.activeMs } + if (stage == Stage.ACTIVE) beats[index].activeMs - leftMs else 0
        return before.toFloat() / beats.sumOf { it.activeMs }.coerceAtLeast(1)
    }
    /** Time until the plan ends if nothing is paused or skipped. */
    val remainingMs: Long get() = if (stage == Stage.DONE) 0 else leftMs + (if (stage == Stage.REST) beats[index].activeMs else 0) +
        beats.drop(index + 1).sumOf { it.restMs + it.activeMs }

    companion object {
        const val MIN_SAVED_MS = 30_000L
        const val BARELY_MS = 3_000L
    }
}

/** What to say or tap out loud between two states. After a long gap only the latest matters. */
sealed interface Cue {
    data class Next(val index: Int) : Cue
    data class Begin(val index: Int) : Cue
    data object Half : Cue
    data class Count(val seconds: Int) : Cue
    data object Finished : Cue
}

fun wholeSeconds(ms: Long): Int = ((ms + 999) / 1000).toInt()

fun cueBetween(a: Session, b: Session): Cue? = when {
    b.stage == Stage.DONE -> if (a.stage != Stage.DONE) Cue.Finished else null
    a.index != b.index || a.stage != b.stage -> if (b.stage == Stage.REST) Cue.Next(b.index) else Cue.Begin(b.index)
    // Going backwards is a restart, not time passing.
    b.leftMs > a.leftMs -> if (b.stage == Stage.ACTIVE) Cue.Begin(b.index) else null
    wholeSeconds(b.leftMs) != wholeSeconds(a.leftMs) && wholeSeconds(b.leftMs) in 1..3 -> Cue.Count(wholeSeconds(b.leftMs))
    b.stage == Stage.ACTIVE && a.leftMs > b.stepMs / 2 && b.leftMs <= b.stepMs / 2 -> Cue.Half
    else -> null
}
