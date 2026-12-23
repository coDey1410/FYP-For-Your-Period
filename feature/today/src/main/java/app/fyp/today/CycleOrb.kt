// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fyp.core.design.*
import app.fyp.core.engine.Phase
import kotlinx.coroutines.delay
import kotlin.math.*

/** What the ring around the orb shows. */
sealed interface RingContent {
    /** The current cycle. */
    data class Days(val count: Int, val today: Int, val arcs: List<RingArc>) : RingContent
    /** Before anything is logged: an unlit ring. */
    data class Dormant(val count: Int) : RingContent
    /** One bead per day for the past week, lit when something was logged. Last bead is today. */
    data class Week(val logged: List<Boolean>) : RingContent
    /** Plain progress, for pregnancy weeks. */
    data class Progress(val fraction: Float) : RingContent
}

private val RingInset = 26.dp
private const val RETURN_MS = 2600L

/**
 * The breathing orb. [preview] is the ring day being looked at, or null for today. Touching the ring reports
 * days through [onPreview]; a moment after letting go it returns to today.
 */
@Composable
fun CycleOrb(ring: RingContent, text: OrbText, phase: Phase?, preview: Int?, onPreview: (Int?) -> Unit, description: String, modifier: Modifier = Modifier) {
    val c = Fyp.colors
    val target = if (phase == null) c.phase else c.of(phase)
    val accent by animateColorAsState(target.accent, Motion.soft(Motion.LONG), label = "orbAccent")
    val aura by animateColorAsState(target.aura, Motion.soft(Motion.LONG), label = "orbAura")
    val ink by animateColorAsState(target.ink, Motion.soft(Motion.LONG), label = "orbInk")
    val breath = rememberBreath()
    val turn = if (LocalReduceMotion.current) remember { mutableFloatStateOf(.6f) }
        else rememberInfiniteTransition(label = "petals").animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(60_000, easing = LinearEasing)), label = "turn")
    val haptic = rememberSoftHaptic()
    var touching by remember { mutableStateOf(false) }
    val a11y = LocalAccessibilityManager.current
    LaunchedEffect(preview, touching) {
        if (preview != null && !touching) {
            delay(maxOf(RETURN_MS, a11y?.calculateRecommendedTimeoutMillis(RETURN_MS, containsText = true) ?: 0))
            onPreview(null)
        }
    }
    val shown by rememberUpdatedState(preview)
    val report by rememberUpdatedState(onPreview)
    val days = ring as? RingContent.Days

    fun look(day: Int) { if (day != (shown ?: days?.today)) { haptic(); report(day) } }

    Box(
        modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1f)
            .clearAndSetSemantics {
                contentDescription = description
                if (days != null) {
                    val at = shown ?: days.today
                    stateDescription = listOfNotNull("day ${text.big}", text.name, text.under).joinToString(", ")
                    progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 1f..max(days.count, 2).toFloat(), max(days.count - 2, 0))
                    setProgress { v -> look(v.roundToInt().coerceIn(1, days.count)); true }
                }
            }
            .pointerInput(days?.count, days?.today) {
                val count = days?.count ?: return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val centre = Offset(size.width / 2f, size.height / 2f)
                    val radius = size.width / 2f - RingInset.toPx()
                    val from = down.position - centre
                    if (!RingGeometry.onBand(from.x, from.y, radius, 28.dp.toPx())) return@awaitEachGesture
                    var moved = Offset.Zero
                    var claimed = false
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            val at = change.position - centre
                            if (!change.pressed) {
                                if (!claimed && !change.isConsumed) look(RingGeometry.dayAt(at.x, at.y, count))
                                break
                            }
                            if (change.isConsumed) break
                            moved += change.positionChange()
                            if (!claimed && moved.getDistance() > viewConfiguration.touchSlop / 2) {
                                if (!RingGeometry.follows(from.x, from.y, moved.x, moved.y)) break
                                claimed = true; touching = true
                            }
                            if (claimed) { change.consume(); look(RingGeometry.dayAt(at.x, at.y, count)) }
                        }
                    } finally { touching = false }
                }
            },
        Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.width / 2 - RingInset.toPx()
            glow(radius, accent, aura, breath.value, c.isDark)
            petals(radius - 24.dp.toPx(), accent, aura, breath.value, turn.value, c.isDark, c.canvas)
            when (ring) {
                is RingContent.Days -> cycleRing(ring, preview, radius, c, ink)
                is RingContent.Dormant -> beads(ring.count, radius, 2.6.dp.toPx()) { c.textSoft.copy(alpha = .45f) to true }
                is RingContent.Week -> {
                    drawCircle(c.hairline, radius, style = Stroke(1.5.dp.toPx()))
                    beads(ring.logged.size, radius, 8.dp.toPx(), c.canvas) { i -> accent to ring.logged[i] }
                }
                is RingContent.Progress -> {
                    drawCircle(accent.copy(alpha = .22f), radius, style = Stroke(9.dp.toPx()))
                    arc(-90f, 360f * ring.fraction.coerceIn(.004f, 1f), radius, accent, 9.dp.toPx())
                }
            }
        }
        OrbWords(text, ink)
    }
}

@Composable
private fun OrbWords(t: OrbText, ink: Color) {
    val c = Fyp.colors
    Column(Modifier.widthIn(max = 220.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (t.over != null) Text(t.over, style = Type.label, color = c.textSoft)
        if (t.big.isNotEmpty()) Text(t.big, style = Type.display.copy(fontSize = 92.sp, lineHeight = 92.sp, letterSpacing = (-3).sp))
        if (t.name != null) Text(t.name, Modifier.widthIn(max = 168.dp), style = Type.heading.copy(fontSize = 23.sp), color = ink, textAlign = TextAlign.Center)
        if (t.under != null) Text(t.under, style = Type.small, color = c.text.copy(alpha = .78f), textAlign = TextAlign.Center)
    }
}

private fun DrawScope.glow(radius: Float, accent: Color, aura: Color, breath: Float, dark: Boolean) {
    val reach = radius * (1.4f + .08f * breath)
    // Accent straight over linen turns grey, so the light glow leans on the aura tint.
    val color = if (dark) accent else lerp(aura, accent, .38f)
    val a = (if (dark) .24f else .78f) * (.88f + .24f * breath)
    drawCircle(Brush.radialGradient(0f to color.copy(alpha = a), .6f to color.copy(alpha = a * .72f), .8f to color.copy(alpha = a * .26f), 1f to color.copy(alpha = 0f), center = center, radius = reach), reach)
}

/** Soft, slightly uneven petals turning past each other, so the orb never looks like a flat disc. */
private fun DrawScope.petals(radius: Float, accent: Color, aura: Color, breath: Float, turn: Float, dark: Boolean, canvas: Color) {
    val r = radius * (.955f + .035f * breath)
    fun petal(scale: Float, spin: Float, lobes: Int, depth: Float): Path = Path().apply {
        val steps = 120
        for (i in 0..steps) {
            val a = (2 * PI * i / steps).toFloat()
            val d = r * scale * (1f - depth + depth * sin(lobes * a + spin))
            val x = center.x + d * cos(a); val y = center.y + d * sin(a)
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    val veil = accent.copy(alpha = if (dark) .16f else .17f)
    drawPath(petal(1.02f, turn, 3, .035f), veil)
    drawPath(petal(1.01f, turn + 2.4f, 4, .03f), veil)
    drawPath(petal(1f, 1f - turn, 5, .022f), veil)
    // The body is lit from the upper left: palest where the words sit, deepest at the lower rim.
    val lit = if (dark) lerp(aura, accent, .26f) else lerp(aura, Color.White, .72f)
    val mid = if (dark) lerp(aura, accent, .12f) else lerp(aura, canvas, .2f)
    val rim = if (dark) lerp(aura, accent, .42f) else lerp(aura, accent, .42f)
    drawCircle(Brush.radialGradient(0f to lit, .5f to mid, 1f to rim, center = center - Offset(r * .28f, r * .36f), radius = r * 1.42f), r * .94f)
}

private fun DrawScope.arc(start: Float, sweep: Float, radius: Float, color: Color, width: Float, cap: StrokeCap = StrokeCap.Round) =
    drawArc(color, start, sweep, false, center - Offset(radius, radius), Size(radius * 2, radius * 2), style = Stroke(width, cap = cap))

private fun DrawScope.on(degrees: Float, radius: Float) = RingGeometry.radians(degrees).let { center + Offset(cos(it), sin(it)) * radius }

private fun DrawScope.beads(count: Int, radius: Float, r: Float, hollow: Color = Color.Transparent, look: (Int) -> Pair<Color, Boolean>) {
    for (i in 0 until count) {
        val p = on(RingGeometry.midAngle(i + 1, count), radius)
        val (color, lit) = look(i)
        if (lit) drawCircle(color, r, p) else { drawCircle(hollow, r, p); drawCircle(color.copy(alpha = .7f), r, p, style = Stroke(1.5.dp.toPx())) }
    }
}

private fun DrawScope.cycleRing(ring: RingContent.Days, preview: Int?, radius: Float, c: FypColors, ink: Color) {
    val width = 9.dp.toPx()
    // Round caps stick out by half a stroke, so pull both ends in by that much plus a small gap.
    val pad = Math.toDegrees(((width / 2 + 1.5.dp.toPx()) / radius).toDouble()).toFloat()
    ring.arcs.forEach { a ->
        val from = RingGeometry.startAngle(a.first, ring.count)
        val sweep = RingGeometry.sweep(a.first, a.last, ring.count)
        if (a.phase == null) {
            // Past the expected date: open dots instead of a phase colour.
            for (d in a.first..a.last) drawCircle(c.textSoft.copy(alpha = .55f), min(2.5.dp.toPx(), radius * RingGeometry.radians(sweep) / (a.last - a.first + 1) / 3), on(RingGeometry.midAngle(d, ring.count), radius))
        } else {
            val color = c.of(a.phase).accent
            val inner = max(sweep - 2 * pad, .1f)
            arc(from + pad, inner, radius, color.copy(alpha = if (c.isDark) .30f else .32f), width)
            if (a.first <= ring.today) {
                val done = RingGeometry.sweep(a.first, min(a.last, ring.today), ring.count)
                arc(from + pad, (done - 2 * pad).coerceIn(.1f, inner), radius, color, width)
            }
        }
    }
    val today = on(RingGeometry.midAngle(ring.today, ring.count), radius)
    if (preview != null && preview != ring.today) {
        drawCircle(c.canvas, 7.dp.toPx(), today); drawCircle(c.text, 3.5.dp.toPx(), today)
    }
    val at = on(RingGeometry.midAngle(preview ?: ring.today, ring.count), radius)
    drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = .38f), ink.copy(alpha = 0f)), at, 26.dp.toPx()), 26.dp.toPx(), at)
    drawCircle(c.canvas, 14.dp.toPx(), at)
    drawCircle(ink, 14.dp.toPx(), at, style = Stroke(2.5.dp.toPx()))
    drawCircle(ink, 5.dp.toPx(), at)
}
