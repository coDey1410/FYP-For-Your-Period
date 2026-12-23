// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.*
import app.fyp.core.design.*
import app.fyp.core.engine.CycleStats
import kotlin.math.*

/*
 * One hue per chart. The phase colours look alike to many colour-blind people, so identity always comes from
 * position and words. Every chart has a spoken summary, and a tap or sideways drag reads out one value.
 */

private class Pen(val m: TextMeasurer, val style: TextStyle)
@Composable private fun pen(color: Color = Fyp.colors.textSoft) = Pen(rememberTextMeasurer(), Type.small.copy(color = color, fontSize = 12.sp))

/** Draws text around [x]: anchor 0 = starts there, .5 = centred, 1 = ends there. Always kept inside the canvas. */
private fun DrawScope.label(p: Pen, s: String, x: Float, top: Float, anchor: Float = .5f, color: Color? = null): Rect {
    val l = p.m.measure(s, p.style, maxLines = 1, softWrap = false)
    val at = Offset((x - l.size.width * anchor).coerceIn(0f, max(0f, size.width - l.size.width)), top)
    drawText(l, color ?: Color.Unspecified, at)
    return Rect(at, Size(l.size.width.toFloat(), l.size.height.toFloat()))
}

/** Tap or drag sideways to pick a slot; vertical scrolling is left alone. */
private fun Modifier.scrub(key: Any?, pick: (x: Float, width: Float) -> Unit) = this
    .pointerInput(key) { detectTapGestures { pick(it.x, size.width.toFloat()) } }
    .pointerInput(key) { detectHorizontalDragGestures { change, _ -> pick(change.position.x, size.width.toFloat()) } }

private fun Modifier.summary(text: String) = clearAndSetSemantics { contentDescription = text; role = Role.Image }

private val DASH = floatArrayOf(6f, 4f)
private fun DrawScope.dashed(color: Color, y: Float, from: Float, to: Float) =
    drawLine(color, Offset(from, y), Offset(to, y), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(FloatArray(2) { DASH[it].dp.toPx() }))

private fun DrawScope.column(color: Color, x: Float, base: Float, w: Float, h: Float) {
    val r = CornerRadius(min(w / 2, 4.dp.toPx()))
    drawPath(Path().apply { addRoundRect(RoundRect(Rect(x, base - h, x + w, base), topLeft = r, topRight = r)) }, color)
}

/** A line under a chart that says what is selected, or how to read it. */
@Composable
private fun Readout(selected: String?, hint: String) = Text(selected ?: hint, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    style = if (selected != null) Type.label else Type.small, color = if (selected != null) Fyp.colors.text else Fyp.colors.textSoft)

// --- cycle length ---

fun lengthSummary(bars: List<CycleBar>, average: Double): String {
    val used = bars.filter { !it.atypical }.ifEmpty { bars }
    return "Cycle lengths, oldest first: ${bars.joinToString { "${it.start.pretty()} ${it.length} days" + if (it.atypical) ", marked atypical" else "" }}. " +
        "Average ${one(average)}, from ${used.minOf { it.length }} to ${used.maxOf { it.length }} days."
}

@Composable
fun CycleLengthChart(bars: List<CycleBar>, stats: CycleStats, modifier: Modifier = Modifier) {
    val c = Fyp.colors; val pen = pen()
    var picked by remember(bars) { mutableStateOf<Int?>(null) }
    val used = bars.filter { !it.atypical }.ifEmpty { bars }
    val lo = bars.minOf { it.length } - 2; val hi = bars.maxOf { it.length } + 2
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(184.dp).summary(lengthSummary(bars, stats.averageLength)).scrub(bars) { x, w -> picked = (x / w * bars.size).toInt().coerceIn(bars.indices) }) {
            val top = 22.dp.toPx(); val bottom = size.height - 32.dp.toPx()
            fun y(v: Double) = (bottom - (v - lo) / (hi - lo) * (bottom - top)).toFloat()
            val slot = size.width / bars.size
            fun x(i: Int) = slot * (i + .5f)
            // The band is the range, the dashed line the average.
            val bandTop = y(used.maxOf { it.length }.toDouble()) - 9.dp.toPx(); val bandBottom = y(used.minOf { it.length }.toDouble()) + 9.dp.toPx()
            drawRoundRect(c.phase.accent.copy(alpha = if (c.isDark) .16f else .15f), Offset(0f, bandTop), Size(size.width, bandBottom - bandTop), CornerRadius(12.dp.toPx()))
            dashed(c.textSoft.copy(alpha = .7f), y(stats.averageLength), 0f, size.width)
            for (i in 1 until bars.size) drawLine(c.phase.ink.copy(alpha = .35f), Offset(x(i - 1), y(bars[i - 1].length.toDouble())), Offset(x(i), y(bars[i].length.toDouble())), 2.dp.toPx(), StrokeCap.Round)
            val longest = bars.indices.maxBy { bars[it].length }; val shortest = bars.indices.minBy { bars[it].length }
            bars.forEachIndexed { i, b ->
                val o = Offset(x(i), y(b.length.toDouble())); val r = (if (picked == i) 7.5.dp else 5.5.dp).toPx()
                drawCircle(c.canvas, r + 2.dp.toPx(), o)
                if (b.atypical) { drawCircle(c.phase.ink, r - 1.dp.toPx(), o, style = Stroke(2.dp.toPx())) } else drawCircle(c.phase.ink, r, o)
                if (bars.size <= 6 || i == longest || i == shortest || i == bars.lastIndex || i == picked) label(pen, "${b.length}", o.x, if (i == shortest && b.length < stats.averageLength) o.y + r + 1.dp.toPx() else o.y - r - 19.dp.toPx(), color = c.text)
            }
            label(pen, bars.first().start.pretty(), x(0), size.height - 16.dp.toPx(), if (bars.size > 3) .3f else .5f)
            label(pen, bars.last().start.pretty(), x(bars.lastIndex), size.height - 16.dp.toPx(), if (bars.size > 3) .7f else .5f)
        }
        Readout(picked?.let { i -> bars[i].let { "${it.start.pretty()} · ${it.length} days" + if (it.atypical) " · marked atypical, not averaged" else "" } },
            "dashed line: your average, recent cycles count more" + if (bars.any { it.atypical }) " · open circles were marked atypical" else "")
    }
}

// --- overlay ---

fun overlaySummary(rows: List<OverlayRow>, what: String): String = "$what by cycle day, newest cycle first. " + rows.joinToString(". ") { r ->
    val high = r.days.filter { it.level > 0 }
    "Cycle from ${r.start.pretty()}: " + when { r.days.isEmpty() -> "nothing logged"; high.isEmpty() -> "logged, none noted"
        else -> "on days ${ranges(high.map { it.day })}, highest on day ${high.maxBy { it.level }.day}" }
} + "."

/** 1,2,3,7 -> "1 to 3, 7". */
internal fun ranges(days: List<Int>): String {
    val out = mutableListOf<IntRange>()
    days.sorted().forEach { d -> if (out.isNotEmpty() && out.last().last == d - 1) out[out.lastIndex] = out.last().first..d else out += d..d }
    return out.joinToString { if (it.first == it.last) "${it.first}" else "${it.first} to ${it.last}" }
}

@Composable
fun OverlayChart(rows: List<OverlayRow>, color: Color, what: String, describe: (OverlayDay) -> String, modifier: Modifier = Modifier) {
    val c = Fyp.colors; val pen = pen()
    val columns = rows.maxOf { it.length }.coerceIn(28, History.MAX_DAYS)
    var day by remember(rows) { mutableStateOf<Int?>(null) }
    val rowH = 44.dp
    fun name(r: OverlayRow) = if (r.current) "now" else r.start.pretty()
    val gutter = rows.maxOf { pen.m.measure(name(it), pen.style).size.width } + with(LocalDensity.current) { 10.dp.toPx() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(rowH * rows.size + 20.dp).summary(overlaySummary(rows, what)).scrub(columns to gutter) { x, w -> day = ((x - gutter) / (w - gutter) * columns).toInt().coerceIn(0, columns - 1) + 1 }) {
            val w = (size.width - gutter) / columns; val h = rowH.toPx()
            day?.let { drawRoundRect(c.phase.accent.copy(alpha = .16f), Offset(gutter + (it - 1) * w - 1.dp.toPx(), 0f), Size(w + 2.dp.toPx(), h * rows.size), CornerRadius(4.dp.toPx())) }
            rows.forEachIndexed { i, r ->
                val base = h * (i + 1) - 6.dp.toPx()
                val length = min(r.length, columns)
                drawLine(c.hairline, Offset(gutter, base), Offset(gutter + length * w, base), 1.dp.toPx())
                drawLine(c.menstrual.accent, Offset(gutter + 1f, base + 3.dp.toPx()), Offset(gutter + min(r.periodDays, columns) * w - 2, base + 3.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
                val bar = min(w - 2.dp.toPx(), 12.dp.toPx())
                r.days.filter { it.day <= columns }.forEach { d ->
                    val x = gutter + (d.day - .5f) * w
                    if (d.level <= 0f) drawCircle(c.textSoft.copy(alpha = .45f), 1.2.dp.toPx(), Offset(x, base - 3.dp.toPx()))
                    else column(color, x - bar / 2, base, bar, max(3.dp.toPx(), d.level * (h - 14.dp.toPx())))
                }
                label(pen, name(r), 0f, base - 15.dp.toPx(), 0f)
            }
            (1..columns).filter { it == 1 || it % 7 == 0 }.forEach { label(pen, "$it", gutter + (it - .5f) * w, size.height - 16.dp.toPx()) }
        }
        Readout(day?.let { n -> "day $n · " + rows.joinToString(" · ") { r -> r.days.find { it.day == n }?.let(describe) ?: "–" } },
            "dots: logged, none. blank: not logged. underlined: period.")
    }
}

// --- pain by cycle day ---

@Composable
fun PainByDayChart(days: List<DayAverage>, modifier: Modifier = Modifier) {
    val c = Fyp.colors; val pen = pen()
    val columns = days.maxOf { it.day }.coerceIn(28, History.MAX_DAYS)
    var picked by remember(days) { mutableStateOf<Int?>(null) }
    val peak = days.maxBy { it.average }
    val summary = "Average pain by cycle day. " + if (peak.average == 0.0) "No pain logged." else
        "Highest on day ${peak.day}, ${one(peak.average)} out of 10. " + days.filter { it.average >= 1 }.joinToString { "day ${it.day}: ${one(it.average)}" } + "."
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(150.dp).summary(summary).scrub(columns) { x, w -> picked = (x / w * columns).toInt().coerceIn(0, columns - 1) + 1 }) {
            val top = 20.dp.toPx(); val base = size.height - 20.dp.toPx(); val w = size.width / columns
            listOf(5, 10).forEach { v -> val y = base - v / 10f * (base - top); drawLine(c.hairline, Offset(0f, y), Offset(size.width, y), 1.dp.toPx()); label(pen, "$v", size.width, y - 17.dp.toPx(), 1f) }
            drawLine(c.hairline, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
            val bar = min(w - 2.dp.toPx(), 14.dp.toPx())
            days.filter { it.day <= columns }.forEach { d ->
                val x = (d.day - .5f) * w
                val on = picked == null || picked == d.day
                if (d.average < .05) drawCircle(c.textSoft.copy(alpha = .45f), 1.2.dp.toPx(), Offset(x, base - 3.dp.toPx()))
                else column(c.alert.copy(alpha = if (on) 1f else .4f), x - bar / 2, base, bar, max(3.dp.toPx(), (d.average / 10).toFloat() * (base - top)))
            }
            if (picked == null && peak.average > 0) label(pen, one(peak.average), (peak.day - .5f) * w, base - (peak.average / 10).toFloat() * (base - top) - 18.dp.toPx(), color = c.text)
            (1..columns).filter { it == 1 || it % 7 == 0 }.forEach { label(pen, "$it", (it - .5f) * w, size.height - 16.dp.toPx()) }
        }
        Readout(picked?.let { n -> days.find { it.day == n }?.let { "day $n · ${one(it.average)} of 10 on average, over ${if (it.cycles == 1) "1 cycle" else "${it.cycles} cycles"}" } ?: "day $n · not logged yet" },
            "0 to 10, by cycle day. tap a day to read it.")
    }
}

// --- temperature ---

fun temperature(centi: Int, fahrenheit: Boolean): String = if (fahrenheit) "%.2f °F".format(centi / 100.0 * 9 / 5 + 32) else "%.2f °C".format(centi / 100.0)

@Composable
fun BbtChart(cycle: BbtCycle, fahrenheit: Boolean, modifier: Modifier = Modifier) {
    val c = Fyp.colors; val pen = pen()
    var picked by remember(cycle) { mutableStateOf<Pair<Int, Int>?>(null) }
    val days = cycle.temps.last().first.coerceAtLeast(28)
    val values = cycle.temps.map { it.second } + listOfNotNull(cycle.coverline)
    val lo = values.min() - 8; val hi = values.max() + 8
    val summary = "Temperature for the cycle from ${cycle.start.pretty()}, ${cycle.temps.size} readings, ${temperature(cycle.temps.minOf { it.second }, fahrenheit)} to ${temperature(cycle.temps.maxOf { it.second }, fahrenheit)}. " +
        if (cycle.coverline != null) "A lasting rise starts on day ${cycle.shiftDay}, above a coverline of ${temperature(cycle.coverline, fahrenheit)}." else "No clear rise yet, so no coverline."
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(190.dp).summary(summary).scrub(cycle) { x, w -> val day = x / w * days + 1; picked = cycle.temps.minBy { abs(it.first + .5f - day) } }) {
            val top = 18.dp.toPx(); val base = size.height - 24.dp.toPx(); val w = size.width / days
            fun x(day: Int) = (day - .5f) * w
            fun y(v: Int) = base - (v - lo) / (hi - lo).toFloat() * (base - top)
            drawLine(c.hairline, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
            val temps = cycle.temps.map { it.second }
            listOf(temps.max(), temps.min()).distinct().forEach { v ->
                drawLine(c.hairline, Offset(0f, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
                label(pen, temperature(v, fahrenheit), size.width, y(v) - 17.dp.toPx(), 1f)
            }
            cycle.coverline?.let { dashed(c.textSoft, y(it), 0f, size.width); label(pen, "coverline ${temperature(it, fahrenheit)}", 0f, y(it) - 19.dp.toPx(), 0f) }
            val line = Path(); var last: Int? = null
            cycle.temps.forEach { (d, v) -> if (last == null || d - last!! > 3) line.moveTo(x(d), y(v)) else line.lineTo(x(d), y(v)); last = d }
            drawPath(line, c.phase.ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (cycle.temps.size <= 8) cycle.temps.forEach { (d, v) -> drawCircle(c.phase.ink, 3.dp.toPx(), Offset(x(d), y(v))) }
            (picked ?: cycle.temps.last()).let { (d, v) -> drawCircle(c.canvas, 6.dp.toPx(), Offset(x(d), y(v))); drawCircle(c.phase.ink, 4.dp.toPx(), Offset(x(d), y(v))) }
            (1..days).filter { it == 1 || it % 7 == 0 }.forEach { label(pen, "$it", x(it), size.height - 16.dp.toPx()) }
        }
        Readout(picked?.let { (d, v) -> "day $d · ${temperature(v, fahrenheit)}" },
            if (cycle.coverline != null) "a lasting rise from day ${cycle.shiftDay} suggests ovulation just before it" else "no clear lasting rise yet, so no coverline")
    }
}

// --- comparisons ---

/** Two labelled bars on one scale. */
@Composable
fun CompareBars(v: Compare, color: Color, modifier: Modifier = Modifier) {
    val c = Fyp.colors
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "${v.labelA} ${v.text(v.a)}, ${v.labelB} ${v.text(v.b)}" }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(v.labelA to v.a, v.labelB to v.b).forEachIndexed { i, (name, value) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row { Text(name, Modifier.weight(1f), style = Type.small, color = c.textSoft); Text(v.text(value) + if (v.percent) "" else " of ${v.max.toInt()}", style = Type.label) }
                Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                    val r = CornerRadius(4.dp.toPx())
                    drawRoundRect(c.hairline.copy(alpha = .8f), cornerRadius = r)
                    val w = (value / v.max).toFloat().coerceIn(0f, 1f) * size.width
                    if (w > 0) drawRoundRect(if (i == 0) color else color.copy(alpha = .55f), size = Size(max(w, size.height), size.height), cornerRadius = r)
                }
            }
        }
    }
}

/** Pain before (open) and after (filled) on a 0 to 10 line. */
@Composable
fun ReliefRow(r: Relief, modifier: Modifier = Modifier) {
    val c = Fyp.colors
    val sessions = if (r.sessions == 1) "1 session" else "${r.sessions} sessions"
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "${r.name}, $sessions, pain ${one(r.before)} before and ${one(r.after)} after, on average" }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(r.name, Modifier.weight(1f).padding(end = 12.dp), style = Type.bodyStrong)
            Text("${one(r.before)} → ${one(r.after)}", style = Type.label)
        }
        Canvas(Modifier.fillMaxWidth().height(20.dp)) {
            val pad = 6.dp.toPx(); val y = size.height / 2
            fun x(v: Double) = pad + (v / 10).toFloat() * (size.width - 2 * pad)
            drawLine(c.hairline, Offset(pad, y), Offset(size.width - pad, y), 2.dp.toPx(), StrokeCap.Round)
            drawLine(c.phase.ink.copy(alpha = .5f), Offset(x(r.before), y), Offset(x(r.after), y), 3.dp.toPx())
            drawCircle(c.canvas, 6.dp.toPx(), Offset(x(r.before), y)); drawCircle(c.phase.ink, 5.dp.toPx(), Offset(x(r.before), y), style = Stroke(2.dp.toPx()))
            drawCircle(c.canvas, 7.dp.toPx(), Offset(x(r.after), y)); drawCircle(c.phase.ink, 5.5.dp.toPx(), Offset(x(r.after), y))
        }
        Soft(sessions)
    }
}
