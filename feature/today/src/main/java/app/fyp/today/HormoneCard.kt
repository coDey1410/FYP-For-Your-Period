// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.fyp.core.design.*

/**
 * Four labelled lines over one cycle. [day] is null when today lies beyond the pattern.
 * Lines differ by dash as well as colour.
 */
@Composable
fun HormoneCurve(length: Int, ovulationDay: Int, day: Int?, isPreview: Boolean, modifier: Modifier = Modifier) {
    val c = Fyp.colors
    val measurer = rememberTextMeasurer()
    val where = if (day == null) "you're past the end of this pattern" else "you're on day $day of about $length"
    Canvas(modifier.fillMaxWidth().height(198.dp).semantics {
        contentDescription = "Typical hormone pattern, not a measurement; $where. Estrogen climbs to a peak just before ovulation, LH and FSH spike with it, then progesterone rises and falls before the next period."
    }) {
        val top = 38.dp.toPx(); val bottom = size.height - 26.dp.toPx()
        fun x(d: Float) = (d - 1f) / (length - 1f) * size.width
        fun y(level: Float) = bottom - (bottom - top) * level
        drawLine(c.hairline, Offset(0f, bottom), Offset(size.width, bottom), 1.dp.toPx())

        val ovX = x(ovulationDay.toFloat())
        val style = Type.small
        label(measurer, "day 1", 0f, bottom + 6.dp.toPx(), c.textSoft, style)
        label(measurer, "ovulation", ovX, bottom + 6.dp.toPx(), c.textSoft, style, .5f)
        label(measurer, "day $length", size.width, bottom + 6.dp.toPx(), c.textSoft, style, 1f)

        if (day != null) {
            val dx = x(day.toFloat())
            drawLine(c.text.copy(alpha = .55f), Offset(dx, 25.dp.toPx()), Offset(dx, bottom), 1.5.dp.toPx())
            drawCircle(c.text, 3.5.dp.toPx(), Offset(dx, bottom))
            label(measurer, if (isPreview) "day $day" else "today", dx, 0f, c.text, Type.label, .5f)
        }

        // Labels sit under the curves, so their backing never cuts a line.
        Hormone.entries.forEach { h ->
            val (t, level, anchor) = when (h) {
                Hormone.ESTROGEN -> Triple(.34f, .88f, 1f)
                Hormone.LH -> Triple(.525f, 1.1f, 0f)
                Hormone.PROGESTERONE -> Triple(.8f, .93f, .5f)
                Hormone.FSH -> Triple(.0f, .56f, 0f)
            }
            label(measurer, h.label, x(patternDay(t, ovulationDay, length)), y(level), c.lineOf(h).second, Type.label, anchor, c.card.compositeOver(c.canvas))
        }
        Hormone.entries.forEach { h ->
            val (line, _) = c.lineOf(h)
            val path = Path()
            val steps = 160
            for (i in 0..steps) {
                val d = 1f + (length - 1f) * i / steps
                val py = y(hormoneLevel(h, patternPosition(d, ovulationDay, length)))
                if (i == 0) path.moveTo(x(d), py) else path.lineTo(x(d), py)
            }
            drawPath(path, line, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash(h)))
            if (day != null) {
                val p = Offset(x(day.toFloat()), y(hormoneLevel(h, patternPosition(day.toFloat(), ovulationDay, length))))
                drawCircle(c.canvas, 5.dp.toPx(), p); drawCircle(line, 3.5.dp.toPx(), p)
            }
        }
    }
}

private fun FypColors.lineOf(h: Hormone) = when (h) {
    Hormone.ESTROGEN -> menstrual; Hormone.PROGESTERONE -> luteal; Hormone.LH -> ovulatory; Hormone.FSH -> follicular
}.let { it.accent to it.ink }

private fun DrawScope.dash(h: Hormone): PathEffect? = when (h) {
    Hormone.ESTROGEN -> null
    Hormone.PROGESTERONE -> PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 5.dp.toPx()))
    Hormone.LH -> PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx()))
    Hormone.FSH -> PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 4.dp.toPx(), 1.dp.toPx(), 4.dp.toPx()))
}

/** [anchor] 0 starts at [x], .5 centres on it, 1 ends there. Kept inside the canvas. */
private fun DrawScope.label(m: TextMeasurer, text: String, x: Float, y: Float, color: Color, style: androidx.compose.ui.text.TextStyle, anchor: Float = 0f, behind: Color = Color.Transparent) {
    val l = m.measure(text, style, maxLines = 1)
    val at = Offset((x - l.size.width * anchor).coerceIn(0f, size.width - l.size.width), y)
    if (behind.alpha > 0f) drawRect(behind, at - Offset(3.dp.toPx(), 0f), androidx.compose.ui.geometry.Size(l.size.width + 6.dp.toPx(), l.size.height.toFloat()))
    drawText(l, color, at)
}

