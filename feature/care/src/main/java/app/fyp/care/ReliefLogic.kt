// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import app.fyp.core.data.LifeStage
import app.fyp.core.data.PainArea
import app.fyp.core.data.ReliefSession
import app.fyp.core.data.ReliefType
import app.fyp.core.data.WorkoutSession
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos

/* Pure logic for the relief toolkit. No Android imports. */

/** Pain level at which relief is offered. */
const val RELIEF_THRESHOLD = 4
/** Sessions shorter than this were a false start and are not recorded. */
const val MIN_RECORDED_SECONDS = 30
const val MIN_RATED_SESSIONS = 2

// ---- What has helped ----

data class Rated(val type: ReliefType, val before: Int, val after: Int)
data class Helped(val type: ReliefType, val sessions: Int, val before: Double, val after: Double) { val drop: Double get() = before - after }

/** Sessions that started with no pain say nothing about relief, so they are ignored. Workouts count as stretching. */
fun rated(relief: List<ReliefSession>, workouts: List<WorkoutSession>): List<Rated> {
    fun of(type: ReliefType, before: Int?, after: Int?) = if (before == null || after == null || before < 1) null else Rated(type, before, after)
    val seen = relief.map { it.startedAtMillis }.toSet()
    return relief.mapNotNull { of(it.type, it.painBefore, it.painAfter) } +
        workouts.filter { it.startedAtMillis !in seen }.mapNotNull { of(ReliefType.STRETCH, it.painBefore, it.painAfter) }
}

/** Average change per type, most helpful first. Types with fewer than [MIN_RATED_SESSIONS] are left out. */
fun effectiveness(sessions: List<Rated>): List<Helped> = sessions.groupBy { it.type }
    .filterValues { it.size >= MIN_RATED_SESSIONS }
    .map { (type, all) -> Helped(type, all.size, all.map { it.before }.average(), all.map { it.after }.average()) }
    .sortedWith(compareByDescending<Helped> { it.drop }.thenByDescending { it.sessions }.thenBy { it.type })

data class Suggestion(val type: ReliefType, val helped: Helped?)

/** An average drop smaller than this is not worth calling helpful. */
private const val MEANINGFUL_DROP = 0.5

fun suggestions(history: List<Helped>, areas: Set<PainArea>, pain: Int, stage: LifeStage, count: Int = 3): List<Suggestion> {
    val headOnly = areas == setOf(PainArea.HEAD)
    val defaults = when {
        headOnly -> listOf(ReliefType.REST, ReliefType.BREATHING)
        // Moving can feel like too much when pain is strong.
        pain >= 7 -> listOf(ReliefType.HEAT, ReliefType.BREATHING, ReliefType.REST, ReliefType.STRETCH, ReliefType.MASSAGE)
        else -> listOf(ReliefType.HEAT, ReliefType.STRETCH, ReliefType.BREATHING, ReliefType.MASSAGE, ReliefType.REST)
    }
    // Heat, belly massage and general stretching need individual advice in pregnancy, so they are never pushed there.
    val allowed = if (stage == LifeStage.PREGNANCY) setOf(ReliefType.BREATHING, ReliefType.REST) else ReliefType.entries.toSet()
    val by = history.associateBy { it.type }
    val proven = history.filter { it.drop >= MEANINGFUL_DROP }.map { it.type }
    val (unhelpful, open) = defaults.filter { it !in proven }.partition { it in by }
    return (proven + open + unhelpful).filter { it in allowed }.take(count).map { t -> Suggestion(t, by[t]?.takeIf { it.drop >= MEANINGFUL_DROP }) }
}

fun oneDecimal(v: Double): String {
    val tenths = Math.round(v * 10)
    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}

// ---- Breathing: 4 in, 4 hold, 6 out ----

enum class BreathStep(val seconds: Int, val cue: String) { IN(4, "breathe in"), HOLD(4, "hold softly"), OUT(6, "breathe out") }
data class Breath(val step: BreathStep, /** Counts 1, 2, 3 within the step. */ val count: Int, /** 0 empty to 1 full, eased. */ val fullness: Float, val round: Int)

val BREATH_SECONDS = BreathStep.entries.sumOf { it.seconds }

fun breathAt(elapsedMs: Long): Breath {
    val t = elapsedMs.coerceAtLeast(0)
    var into = t % (BREATH_SECONDS * 1000L)
    val round = (t / (BREATH_SECONDS * 1000L)).toInt()
    for (step in BreathStep.entries) {
        val length = step.seconds * 1000L
        if (into < length) {
            val eased = ((1 - cos(PI * into / length)) / 2).toFloat()
            return Breath(step, (into / 1000).toInt() + 1, when (step) { BreathStep.IN -> eased; BreathStep.HOLD -> 1f; BreathStep.OUT -> 1f - eased }, round)
        }
        into -= length
    }
    error("unreachable")
}

/** Whole rounds, so a session always finishes at the end of an out-breath. */
enum class BreathLength(val label: String, val rounds: Int) {
    SHORT("1 min", 4), MEDIUM("3 min", 13), LONG("5 min", 21);
    val seconds: Int get() = rounds * BREATH_SECONDS
}

// ---- Heat timer ----

val HEAT_MINUTES = listOf(15, 20, 30)

/**
 * A heat session as stored. Times use the elapsed-realtime clock, which keeps counting in deep sleep and ignores
 * clock or time zone changes. It restarts at boot, hence [boot].
 */
@Serializable
data class HeatRun(
    val startElapsed: Long, val endElapsed: Long, val startWall: Long, val boot: Int, val painBefore: Int?,
    /** Set once the session has been recorded and is waiting for its check-in. */
    val reliefId: Long? = null,
) {
    val plannedSeconds: Int get() = ((endElapsed - startElapsed) / 1000).toInt()
    /** Rounded up, so the display reads 0:00 only when it is really over. */
    fun remainingSeconds(now: Long, bootNow: Int): Int = if (boot != bootNow) 0 else ((endElapsed - now).coerceIn(0, endElapsed - startElapsed) + 999).toInt() / 1000
    fun isOver(now: Long, bootNow: Int): Boolean = boot != bootNow || now >= endElapsed
    /** Seconds actually spent, never more than planned. After a reboot only the wall clock can tell. */
    fun spentSeconds(now: Long, bootNow: Int, wallNow: Long): Int =
        ((if (boot == bootNow) now - startElapsed else wallNow - startWall) / 1000).coerceIn(0L, plannedSeconds.toLong()).toInt()
}

// ---- Step-by-step guides ----

data class GuideStep(val seconds: Int, val title: String, val text: String)
data class Guide(val id: String, val title: String, val blurb: String, val type: ReliefType, val need: String, val steps: List<GuideStep>) {
    val seconds: Int get() = steps.sumOf { it.seconds }
    /** Current step index and seconds left in it. */
    fun at(elapsedMs: Long): Pair<Int, Int> {
        var left = elapsedMs.coerceAtLeast(0)
        steps.forEachIndexed { i, s ->
            if (left < s.seconds * 1000L) return i to ((s.seconds * 1000L - left + 999) / 1000).toInt()
            left -= s.seconds * 1000L
        }
        return steps.lastIndex to 0
    }
}

object Guides {
    const val MASSAGE = "massage"; const val SAVASANA = "savasana"; const val LEGS = "legs-up"
    val all = listOf(
        Guide(MASSAGE, "belly massage", "slow circles, warm hands", ReliefType.MASSAGE, "somewhere to lie back, and a little oil if you like", listOf(
            GuideStep(12, "warm your hands", "Rub your palms together, then rest them low on your belly."),
            GuideStep(25, "slow circles", "Circle clockwise around your belly button. Light pressure, like smoothing a sheet."),
            GuideStep(20, "a little lower", "Bring smaller circles to the space between your belly button and your pelvis."),
            GuideStep(18, "stroke down", "One hand after the other, stroke softly from belly button to pelvis."),
            GuideStep(12, "rest", "Let both hands be still and warm. Breathe under them."),
        )),
        Guide(SAVASANA, "supported savasana", "lie back, held by pillows", ReliefType.REST, "two pillows and a flat, comfortable spot", listOf(
            GuideStep(15, "set your pillows", "One under your head, one fat one under your knees."),
            GuideStep(15, "lie back", "Let your lower back widen. Arms a little away from your sides, palms up."),
            GuideStep(20, "let the legs go", "Feet fall open. Your knees are held, so nothing has to work."),
            GuideStep(20, "soften your face", "Unclench your jaw. Let your tongue drop from the roof of your mouth."),
            GuideStep(15, "stay a moment", "Slow breath in, longer breath out."),
        )),
        Guide(LEGS, "legs up", "calves on a sofa, back on the floor", ReliefType.REST, "a sofa, bed or chair, and something soft for your head", listOf(
            GuideStep(15, "scoot in close", "Sit sideways to the sofa, then roll gently onto your back."),
            GuideStep(15, "lift your legs", "Rest your calves on the seat, knees softly bent."),
            GuideStep(25, "get heavy", "Let the floor hold your back and hips. Arms wherever they are happy."),
            GuideStep(20, "breathe low", "Send each breath down toward your belly."),
            GuideStep(10, "come out slowly", "Bend your knees, roll to one side, and pause before sitting up."),
        )),
    )
    fun find(id: String): Guide? = all.find { it.id == id }
}
