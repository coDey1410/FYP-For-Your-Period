// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import app.fyp.core.engine.CycleSnapshot
import app.fyp.core.engine.Phase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** A stretch of ring days sharing a look. [phase] is null for days past the expected date. */
data class RingArc(val first: Int, val last: Int, val phase: Phase?)

fun ringArcs(s: CycleSnapshot): List<RingArc> {
    val start = s.current?.start ?: return emptyList()
    val out = mutableListOf<RingArc>()
    for (day in 1..s.ringLength) {
        val phase = if (isPastPlan(s, day)) null else s.day(start.plusDays(day - 1L)).phase
        val prev = out.lastOrNull()
        if (prev != null && prev.phase == phase) out[out.lastIndex] = prev.copy(last = day) else out += RingArc(day, day, phase)
    }
    return out
}

/** Day 1 begins at twelve o'clock and days run clockwise. Angles are canvas degrees: 0 is three o'clock. */
object RingGeometry {
    fun startAngle(day: Int, days: Int): Float = -90f + 360f * (day - 1) / days
    fun midAngle(day: Int, days: Int): Float = -90f + 360f * (day - .5f) / days
    fun sweep(first: Int, last: Int, days: Int): Float = 360f * (last - first + 1) / days

    /** Day under a point given relative to the ring's centre. */
    fun dayAt(dx: Float, dy: Float, days: Int): Int {
        val fromTop = (Math.toDegrees(atan2(dy, dx).toDouble()) + 90 + 360) % 360
        return (fromTop / 360 * days).toInt().coerceIn(0, days - 1) + 1
    }

    fun onBand(dx: Float, dy: Float, radius: Float, slack: Float): Boolean = abs(hypot(dx, dy) - radius) <= slack

    /**
     * Whether a movement follows the ring rather than crossing it. Crossing movements are left to the page,
     * so a scroll that happens to begin on the ring still scrolls.
     */
    fun follows(dx: Float, dy: Float, moveX: Float, moveY: Float): Boolean {
        val r = hypot(dx, dy); val m = hypot(moveX, moveY)
        if (r == 0f || m == 0f) return false
        val along = abs(-dy * moveX + dx * moveY) / (r * m)
        return along >= .707f
    }

    fun radians(degrees: Float): Float = (degrees * PI / 180).toFloat()
}
