// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import kotlin.math.exp

/**
 * The textbook shape of four hormones across a cycle, each on its own 0..1 scale. This is an illustration
 * stretched to the user's cycle length. It is not derived from anything she measured.
 */
enum class Hormone(val label: String) { ESTROGEN("estrogen"), PROGESTERONE("progesterone"), LH("LH"), FSH("FSH") }

/** Position in the pattern: 0 is day 1, .5 is ovulation, 1 is the last day. */
fun patternPosition(day: Float, ovulationDay: Int, length: Int): Float {
    val o = ovulationDay.toFloat().coerceIn(2f, length - 1f)
    return if (day <= o) .5f * (day - 1f) / (o - 1f) else .5f + .5f * (day - o) / (length - o)
}

/** Inverse of [patternPosition]. */
fun patternDay(t: Float, ovulationDay: Int, length: Int): Float {
    val o = ovulationDay.toFloat().coerceIn(2f, length - 1f)
    return if (t <= .5f) 1f + t / .5f * (o - 1f) else o + (t - .5f) / .5f * (length - o)
}

fun hormoneLevel(h: Hormone, t: Float): Float {
    fun bump(at: Float, width: Float, height: Float) = height * exp(-((t - at) / width).let { it * it })
    return when (h) {
        Hormone.ESTROGEN -> .12f + bump(.44f, .11f, .74f) + bump(.75f, .14f, .4f)
        Hormone.PROGESTERONE -> .05f + bump(.76f, .15f, .7f)
        Hormone.LH -> .1f + bump(.48f, .035f, .86f)
        Hormone.FSH -> .2f + bump(.08f, .13f, .16f) + bump(.48f, .045f, .3f) - bump(.76f, .16f, .1f)
    }
}
