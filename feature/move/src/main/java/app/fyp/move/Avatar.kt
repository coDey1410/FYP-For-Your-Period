// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import app.fyp.core.design.*
import app.fyp.move.figure.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/** Everything is mixed from the theme, so the figure follows the phase, dark mode and the monochrome theme by itself. */
@Immutable
internal class AvatarColors(c: FypColors) {
    private val warm = c.ovulatory
    private val skin = lerp(warm.accent, if (c.isDark) c.text else c.canvas, if (c.isDark) .22f else .36f)
    private val legs = if (c.isDark) lerp(c.phase.accent, c.canvas, .26f) else c.phase.ink
    private val deep = if (c.isDark) c.canvas else c.text
    private val mat = lerp(c.phase.aura, c.phase.accent, if (c.isDark) .24f else .42f)
    val glow = if (c.isDark) lerp(c.phase.aura, c.phase.accent, .22f) else lerp(c.phase.aura, c.canvas, .75f)
    private val map = mapOf(
        Tone.WALL to if (c.isDark) lerp(c.phase.aura, c.text, .1f) else lerp(c.canvas, c.phase.aura, .3f),
        Tone.WALL_EDGE to lerp(c.phase.aura, c.phase.accent, .3f),
        Tone.MAT to mat, Tone.MAT_EDGE to lerp(mat, legs, .5f), Tone.SHADOW to deep.copy(alpha = if (c.isDark) .13f else .055f),
        Tone.CUSHION to lerp(c.phase.aura, c.phase.accent, if (c.isDark) .5f else .24f),
        Tone.SKIN to skin, Tone.FACE to skin, Tone.SKIN_FAR to lerp(skin, legs, .24f), Tone.SEAM_SKIN to lerp(skin, legs, .45f),
        Tone.TOP to if (c.isDark) c.phase.ink else c.phase.accent, Tone.LEGS to legs, Tone.LEGS_FAR to lerp(legs, deep, .24f), Tone.SEAM_LEGS to lerp(legs, deep, .34f),
        Tone.HAIR to if (c.isDark) lerp(c.canvas, warm.accent, .3f) else lerp(c.text, c.phase.ink, .12f),
    )
    operator fun get(t: Tone): Color = map.getValue(t)
}

private class View(val cam: Camera, val box: FloatArray)
private val views = ConcurrentHashMap<Motion3, View>()
private fun view(m: Motion3) = views.getOrPut(m) { Camera(m.yaw, m.tilt).let { View(it, bounds(m, it)) } }

/**
 * The guide: a soft faceless figure showing [exercise] in a seamless loop. Freezes in place while not [playing].
 * With reduced motion, or when [still], it holds the most telling pose.
 */
@Composable
fun Avatar(exercise: Exercise, modifier: Modifier = Modifier, playing: Boolean = true, still: Boolean = false) =
    Avatar(exercise, modifier, playing, still, null)

/** [at] pins one moment of the loop, for contact sheets. */
@Composable
internal fun Avatar(exercise: Exercise, modifier: Modifier, playing: Boolean = true, still: Boolean = false, at: Float?) {
    val motion = exercise.motion
    val colors = Fyp.colors.let { c -> remember(c) { AvatarColors(c) } }
    val hold = at != null || still || LocalReduceMotion.current
    val clock = remember(motion) { mutableFloatStateOf(motion.still) }
    if (!hold && playing) LaunchedEffect(motion) {
        var last = withFrameNanos { it }
        while (true) withFrameNanos { t -> clock.floatValue = (clock.floatValue + (t - last) / 1e9f / motion.seconds) % 1f; last = t }
    }
    // Framing samples the whole loop, so it is worked out once, off the main thread.
    val view by produceState(views[motion], motion) { if (value == null || views[motion] !== value) value = withContext(Dispatchers.Default) { view(motion) } }
    Box(modifier.semantics { contentDescription = "Figure showing ${exercise.name}"; role = Role.Image }) {
        Canvas(Modifier.fillMaxSize()) { view?.let { figure(motion, it, at ?: if (hold) motion.still else clock.floatValue, colors) } }
    }
}

private fun DrawScope.figure(m: Motion3, view: View, t: Float, colors: AvatarColors) {
    val (l, tp, r, b) = view.box
    val scale = minOf(size.width * .93f / (r - l), size.height * .92f / (b - tp), min(size.width, size.height) / 128f)
    drawCircle(Brush.radialGradient(listOf(colors.glow, colors.glow.copy(alpha = 0f)), center, size.minDimension * .62f), size.minDimension * .62f)
    val s = m.at(t)
    withTransform({
        translate(center.x, center.y); scale(scale, scale, Offset.Zero); translate(-(l + r) / 2, -(tp + b) / 2)
    }) {
        for (shape in stage(s, m, view.cam) + sculpt(s, m, view.cam)) {
            val path = Path().apply { fillType = PathFillType.NonZero }
            for (p in shape.polys) { path.moveTo(p[0], p[1]); for (i in 2 until p.size step 2) path.lineTo(p[i], p[i + 1]); path.close() }
            drawPath(path, colors[shape.tone])
        }
    }
}
