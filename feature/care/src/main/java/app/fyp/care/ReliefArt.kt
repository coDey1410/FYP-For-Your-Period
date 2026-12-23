// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import app.fyp.core.design.Fyp
import app.fyp.core.design.FypColors

/* Original line-and-shape drawings on a 100 x 60 grid. [step] moves the glow (and the hands) to where attention goes; null is the resting cover image. */

@Composable
internal fun GuideArt(id: String, step: Int?, modifier: Modifier = Modifier) {
    val c = Fyp.colors
    Canvas(modifier.aspectRatio(100f / 60f)) {
        val k = size.width / 100f
        withTransform({ scale(k, k, Offset.Zero) }) {
            when (id) { Guides.MASSAGE -> massage(c, step); Guides.SAVASANA -> savasana(c, step); else -> legsUp(c, step) }
        }
    }
}

private fun DrawScope.glow(c: FypColors, x: Float, y: Float, r: Float) =
    drawCircle(Brush.radialGradient(listOf(c.ovulatory.accent.copy(alpha = .6f), c.ovulatory.accent.copy(alpha = 0f)), Offset(x, y), r), r, Offset(x, y))

private fun DrawScope.limb(color: Color, w: Float, vararg p: Float) = drawPath(Path().apply {
    moveTo(p[0], p[1]); for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
}, color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))

private fun DrawScope.cushion(color: Color, x: Float, y: Float, w: Float, h: Float) = drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(h / 2.2f))
private fun DrawScope.floor(c: FypColors) = limb(c.textSoft.copy(alpha = .3f), .7f, 4f, 51f, 96f, 51f)

private fun skin(c: FypColors) = if (c.isDark) lerp(c.menstrual.accent, c.canvas, .12f) else lerp(c.menstrual.accent, c.canvas, .22f)
private fun cloth(c: FypColors) = if (c.isDark) lerp(c.luteal.accent, c.canvas, .2f) else c.luteal.accent
private fun prop(c: FypColors) = if (c.isDark) lerp(c.follicular.accent, c.canvas, .35f) else lerp(c.follicular.accent, c.canvas, .3f)
private fun hair(c: FypColors) = if (c.isDark) lerp(c.menstrual.accent, Color.Black, .62f) else lerp(c.text, c.menstrual.accent, .25f)

private fun DrawScope.head(c: FypColors, x: Float, y: Float) {
    drawCircle(hair(c), 5.6f, Offset(x - .9f, y + .5f)); drawCircle(hair(c), 2.6f, Offset(x - 6f, y + 1.5f))
    drawCircle(skin(c), 4.7f, Offset(x + .5f, y - .2f))
    // A closed eye.
    drawArc(hair(c), 20f, 140f, false, Offset(x + .2f, y - 3.4f), Size(2f, 1.6f), style = Stroke(.5f, cap = StrokeCap.Round))
}

private fun DrawScope.savasana(c: FypColors, step: Int?) {
    floor(c)
    cushion(prop(c), 7f, 45f, 19f, 6f)
    drawOval(prop(c), Offset(55f, 38f), Size(17f, 13f))
    when (step) { 0 -> { glow(c, 16f, 47f, 12f); glow(c, 63f, 45f, 14f) }; 1 -> glow(c, 44f, 45f, 15f); 2 -> glow(c, 70f, 40f, 18f); 3 -> glow(c, 17f, 38f, 13f); 4 -> glow(c, 34f, 40f, 17f) }
    limb(skin(c), 3.2f, 22f, 42.5f, 27f, 43.5f)
    head(c, 16f, 39.5f)
    limb(cloth(c), 6.4f, 50f, 45f, 63f, 34.5f, 79f, 46f)
    limb(skin(c), 3.4f, 79.5f, 46f, 83f, 47.4f, 84.5f, 43f)
    limb(cloth(c), 9f, 29.5f, 45f, 50f, 45f)
    limb(lerp(skin(c), c.canvas, .16f), 3.2f, 31f, 44.5f, 39f, 48.8f, 49f, 49.2f)
}

private fun DrawScope.legsUp(c: FypColors, step: Int?) {
    floor(c)
    drawRoundRect(prop(c), Offset(64f, 28f), Size(31f, 21f), CornerRadius(5f))
    drawRoundRect(prop(c), Offset(86f, 12f), Size(9f, 34f), CornerRadius(4.5f))
    limb(c.canvas.copy(alpha = .5f), .8f, 68f, 38f, 84f, 38f)
    cushion(lerp(prop(c), c.canvas, .3f), 5f, 46.5f, 17f, 4.5f)
    when (step) { 0 -> glow(c, 52f, 46f, 14f); 1 -> glow(c, 72f, 24f, 17f); 2 -> glow(c, 42f, 45f, 17f); 3 -> glow(c, 36f, 42f, 15f); 4 -> glow(c, 58f, 30f, 16f) }
    limb(skin(c), 3.2f, 20f, 44f, 26f, 45.5f)
    head(c, 14f, 41.5f)
    limb(cloth(c), 6.4f, 49f, 45.5f, 60.5f, 25f, 78f, 25f)
    limb(skin(c), 3.4f, 78.5f, 25f, 82f, 25f, 82.5f, 20f)
    limb(cloth(c), 9f, 28f, 46f, 49f, 46f)
    limb(lerp(skin(c), c.canvas, .16f), 3.2f, 30f, 45f, 37f, 41f, 44f, 40.2f)
}

private fun DrawScope.massage(c: FypColors, step: Int?) {
    val torso = Path().apply {
        moveTo(26f, 0f); cubicTo(28f, 10f, 30.5f, 16f, 30f, 24f); cubicTo(29.5f, 34f, 23f, 44f, 22f, 60f)
        lineTo(78f, 60f); cubicTo(77f, 44f, 70.5f, 34f, 70f, 24f); cubicTo(69.5f, 16f, 72f, 10f, 74f, 0f); close()
    }
    drawPath(torso, skin(c))
    clipPath(torso) {
        drawRect(cloth(c), Offset(18f, 52f), Size(64f, 10f))
        drawRect(cloth(c), Offset(20f, 0f), Size(60f, 5f))
    }
    when (step) { 0, null -> glow(c, 50f, 40f, 19f); 1 -> glow(c, 50f, 29f, 19f); 2 -> glow(c, 50f, 41f, 14f); 3 -> glow(c, 50f, 38f, 17f); 4 -> glow(c, 50f, 38f, 21f) }
    drawOval(hair(c).copy(alpha = .55f), Offset(49.2f, 27.6f), Size(1.6f, 2.8f))
    val line = if (c.isDark) c.text else c.canvas
    fun circleArrow(cx: Float, cy: Float, r: Float) {
        drawArc(line, -60f, 290f, false, Offset(cx - r, cy - r), Size(2 * r, 2 * r), style = Stroke(1.1f, cap = StrokeCap.Round))
        val a = Math.toRadians(230.0); val x = cx + r * kotlin.math.cos(a).toFloat(); val y = cy + r * kotlin.math.sin(a).toFloat()
        limb(line, 1.1f, x - 3.1f, y + .1f, x, y, x - .2f, y + 3.2f)
    }
    when (step) {
        1 -> { circleArrow(50f, 29f, 9.5f); hand(c, 61.5f, 34f, 25f, false) }
        2 -> { circleArrow(50f, 41f, 6f); hand(c, 59.5f, 45f, 25f, false) }
        3 -> { for (x in listOf(45f, 55f)) { limb(line, 1.1f, x, 34f, x, 47f); limb(line, 1.1f, x - 2.2f, 44.8f, x, 47f, x + 2.2f, 44.8f) }; hand(c, 57.5f, 31f, 8f, false) }
        else -> { hand(c, 41.5f, 40f, -14f, true); hand(c, 58.5f, 40f, 14f, false) }
    }
}

/** A resting hand reaching in from one side; fingers point to the middle. */
private fun DrawScope.hand(c: FypColors, x: Float, y: Float, tilt: Float, left: Boolean) {
    val tone = if (c.isDark) lerp(skin(c), Color.White, .22f) else lerp(skin(c), c.text, .2f)
    withTransform({ translate(x, y); rotate(tilt, Offset.Zero); if (left) scale(-1f, 1f, Offset.Zero) }) {
        limb(tone, 5.4f, 6f, 2f, 30f, 15f)
        drawOval(tone, Offset(-2.5f, -3.6f), Size(10f, 8f))
        listOf(-2.7f to -5.6f, -.9f to -7.2f, 1f to -7f, 2.8f to -5.4f).forEach { (fy, fx) -> limb(tone, 1.75f, 0f, fy, fx, fy + .3f) }
        limb(tone, 1.9f, 3f, -2.6f, -.6f, -5.6f)
    }
}
