// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.modes

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.Dest
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.design.*
import app.fyp.core.engine.*
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun FertilityChartScreen() {
    val graph = LocalGraph.current; val nav = LocalNavigator.current
    val settings = graph.repo.settings.collectAsStateWithLifecycle(null).value
    val s = graph.repo.snapshot.collectAsStateWithLifecycle(null).value
    val logs = graph.repo.logs.collectAsStateWithLifecycle(null).value
    // Counted back from the newest cycle, so a new one doesn't shift what is on screen by surprise.
    var back by rememberSaveable { mutableIntStateOf(0) }
    Page("your chart", onBack = nav::back) {
        if (settings == null || s == null || logs == null) return@Page
        if (!settings.stage.showsFertility) { Soft("this isn't part of the first periods stage."); return@Page }
        Notice(NOT_CONTRACEPTION, title = "for learning, not for contraception")
        if (s.spans.isEmpty()) {
            Heading("nothing to chart yet"); Text("log the first day of a period, then add a morning temperature, a test strip or cervical fluid. each cycle draws itself here.")
            PillButton("log a period", { nav.go(Dest.QuickLog()) }); return@Page
        }
        val index = (s.spans.lastIndex - back).coerceAtLeast(0); val span = s.spans[index]
        val model = remember(span, logs, s.today) { ChartModel.of(span, logs, s.today) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (index > 0) RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Cycle before", { back = s.spans.lastIndex - index + 1 }) else Spacer(Modifier.size(48.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Heading(if (span.next == null) "this cycle" else prettyRange(span.start, span.next!!.minusDays(1)))
                Soft(if (span.next == null) "since ${span.start.pretty()}, day ${s.cycleDay}" else span.length!!.days())
            }
            if (back > 0) RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Cycle after", { back-- }) else Spacer(Modifier.size(48.dp))
        }
        if (model.isEmpty) {
            SoftCard { Heading("no signs logged in this cycle"); Text("a morning temperature, a test strip or cervical fluid will show up here, day by day."); if (span.next == null) PillButton("log today's signs", { nav.go(Dest.DetailedLog()) }, kind = ButtonKind.SOFT) }
            return@Page
        }
        var picked by rememberSaveable(span.start.toString()) { mutableIntStateOf(model.days.last { it.log?.let { l -> l.bbtCenti != null || l.lhRatio != null || l.fluid != null || l.manualOvulation } == true }.number) }
        SoftCard(padding = 16.dp) {
            DayDetail(model.days[(picked - 1).coerceIn(model.days.indices)], settings.fahrenheit)
            Chart(model, max(model.days.size, if (span.next == null) s.ringLength else 0), picked, settings.fahrenheit) { picked = it }
        }
        Reading(model, settings.fahrenheit)
    }
}

@Composable
private fun DayDetail(d: ChartModel.Day, fahrenheit: Boolean) = Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
    Text("day ${d.number} · ${d.date.pretty()}", style = Type.bodyStrong)
    val l = d.log
    Soft(listOfNotNull(l?.bbtCenti?.let { temperature(it, fahrenheit) }, l?.lhRatio?.let { "LH %.2f".format(it) }, l?.fluid?.let { "${fluidLabel(it)} fluid" }, "marked as ovulation".takeIf { l?.manualOvulation == true }, "period".takeIf { d.bleeding })
        .joinToString(" · ").ifEmpty { "nothing logged" })
}

@Composable
private fun Reading(m: ChartModel, fahrenheit: Boolean) {
    val o = m.ovulation; val shift = m.shift
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading(if (o == null) "no clear pattern yet" else "ovulation was likely around ${o.date.pretty()}")
        Text(when (o?.source) {
            null -> "that's common, especially part-way through a cycle or with a few days missing."
            OvulationSource.MANUAL -> "that's the day you marked yourself. it comes before any other sign."
            OvulationSource.BBT -> "three temperatures in a row sit above the six before them, which often follows ovulation."
            OvulationSource.LH -> "placed the day after your first strip with a test line as dark as the control."
            OvulationSource.CERVICAL_FLUID -> "placed on the last day of slippery fluid before drier days."
        })
        if (shift != null) Soft("the dashed coverline is at ${temperature(shift.coverlineCenti, fahrenheit)}. illness, alcohol, travel and short nights can all move a temperature.")
    }
}

private val gutter = 46.dp
private val tempH = 220.dp; private val lhH = 44.dp; private val fluidH = 52.dp; private val axisH = 26.dp; private val gap = 14.dp

@Composable
private fun Chart(m: ChartModel, slots: Int, picked: Int, fahrenheit: Boolean, onPick: (Int) -> Unit) {
    val c = Fyp.colors; val measure = rememberTextMeasurer()
    // Labels shrink back to their set size at large font scales, where they would collide.
    val d = LocalDensity.current; val small = Type.small.copy(fontSize = Type.small.fontSize * (.85f / d.fontScale.coerceAtLeast(1f)), color = c.textSoft)
    val range = m.range
    val ticks = remember(range, fahrenheit) { tempTicks(range, fahrenheit) }
    val summary = "temperature, LH strips and cervical fluid by cycle day. ${m.temps.size} temperatures" + (m.ovulation?.let { ", ovulation likely around ${it.date.pretty()}" } ?: "") + ". use the buttons below for each day."
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val plot = maxOf(maxWidth - gutter, 9.dp * slots)
        val height = tempH + lhH + fluidH + axisH + gap * 2
        val scroll = rememberScrollState()
        LaunchedEffect(m.span.start, scroll.maxValue) { if (m.span.next == null && scroll.maxValue in 1 until Int.MAX_VALUE) scroll.scrollTo(scroll.maxValue) }
        Row {
            Canvas(Modifier.width(gutter).height(height)) {
                ticks.forEach { (centi, label) -> val t = measure.measure(label, small); drawText(t, topLeft = Offset(0f, yOf(centi, range) - t.size.height / 2)) }
                fun side(text: String, top: Float, h: Float) { val t = measure.measure(text, small); drawText(t, topLeft = Offset(0f, top + (h - t.size.height) / 2)) }
                side("LH", (tempH + gap).toPx(), lhH.toPx()); side("fluid", (tempH + lhH + gap * 2).toPx(), fluidH.toPx()); side("day", (height - axisH).toPx(), axisH.toPx())
            }
            Canvas(Modifier.weight(1f).horizontalScroll(scroll).width(plot).height(height)
                .pointerInput(m, slots) { detectTapGestures { p -> onPick((p.x / size.width * slots).toInt().plus(1).coerceIn(1, m.days.size)) } }
                .semantics { contentDescription = summary }) {
                val w = size.width / slots
                fun x(day: Int) = (day - .5f) * w
                val temp = tempH.toPx(); val lhTop = (tempH + gap).toPx(); val fluidTop = (tempH + lhH + gap * 2).toPx(); val base = fluidTop + fluidH.toPx()
                // Period days sit behind everything as one soft band.
                m.days.count { it.bleeding }.takeIf { it > 0 }?.let { drawRoundRect(c.menstrual.aura.copy(alpha = if (c.isDark) .9f else .7f), Offset.Zero, Size(it * w, base), CornerRadius(8.dp.toPx())) }
                drawRoundRect(c.input, Offset((picked - 1) * w, 0f), Size(w, base), CornerRadius(4.dp.toPx()))
                ticks.forEach { (centi, _) -> val y = yOf(centi, range); drawLine(c.hairline, Offset(0f, y), Offset(size.width, y), 1.dp.toPx()) }
                m.ovulation?.let { o ->
                    val day = m.days.firstOrNull { it.date == o.date } ?: return@let
                    drawLine(c.ovulatory.ink, Offset(x(day.number), 18.dp.toPx()), Offset(x(day.number), base), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx())), cap = StrokeCap.Round)
                    val t = measure.measure("likely ovulation", small.copy(color = c.text)); drawText(t, topLeft = Offset((x(day.number) - t.size.width / 2).coerceIn(0f, max(0f, size.width - t.size.width)), 0f))
                }
                m.shift?.let { val y = yOf(it.coverlineCenti, range); drawLine(c.textSoft, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))) }
                m.lines.forEach { run ->
                    val path = Path(); run.forEachIndexed { i, p -> val o = Offset(x(p.number), yOf(p.log!!.bbtCenti!!, range)); if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
                    drawPath(path, c.phase.ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                m.temps.forEach { p -> val o = Offset(x(p.number), yOf(p.log!!.bbtCenti!!, range)); val r = if (p.number == picked) 5.dp.toPx() else 3.dp.toPx(); drawCircle(c.canvas, r + 1.5.dp.toPx(), o); drawCircle(c.phase.ink, r, o) }
                // Strips: how full the bar is shows how dark the test line was; the line across is "as dark as the control".
                val lh = lhH.toPx(); val full = 1.5f
                val even = lhTop + lh * (1 - Fertility.LH_SURGE / full)
                drawLine(c.hairline, Offset(0f, lhTop + lh), Offset(size.width, lhTop + lh), 1.dp.toPx())
                drawLine(c.textSoft.copy(alpha = .6f), Offset(0f, even), Offset(size.width, even), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx())))
                fun bar(day: Int, top: Float, h: Float, share: Float, color: Color) { val bh = max(3.dp.toPx(), h * share); drawRoundRect(color, Offset(x(day) - w * .36f, top + h - bh), Size(w * .72f, bh), CornerRadius(3.dp.toPx())) }
                m.days.forEach { p -> p.log?.lhRatio?.let { r -> bar(p.number, lhTop, lh, (r / full).coerceIn(0f, 1f), if (r >= Fertility.LH_SURGE) c.ovulatory.ink else c.ovulatory.accent.copy(alpha = .6f)) } }
                drawLine(c.hairline, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
                m.days.forEach { p -> p.log?.fluid?.let { f -> bar(p.number, fluidTop, fluidH.toPx(), (f.ordinal + 1) / 5f, c.follicular.accent.copy(alpha = if (f >= CervicalFluid.WATERY) 1f else .5f)) } }
                (1..slots).filter { it == 1 || it % 5 == 0 }.forEach { n -> val t = measure.measure("$n", if (n == picked) small.copy(color = c.text) else small); drawText(t, topLeft = Offset(x(n) - t.size.width / 2, base + 6.dp.toPx())) }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Soft("fluid runs from dry to egg-white. tap a day to read it.", Modifier.weight(1f))
        RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Day before", { onPick((picked - 1).coerceAtLeast(1)) }, filled = false)
        RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Day after", { onPick((picked + 1).coerceAtMost(m.days.size)) }, filled = false)
    }
}

/** Vertical place in the temperature panel, leaving a strip on top for the ovulation label. */
private fun DrawScope.yOf(centi: Int, range: IntRange): Float {
    val top = 24.dp.toPx(); val h = tempH.toPx() - top
    return top + h * (1 - (centi - range.first) / (range.last - range.first).toFloat())
}

/** Round steps in whichever unit is shown, as stored hundredths of °C with a label. */
internal fun tempTicks(range: IntRange, fahrenheit: Boolean): List<Pair<Int, String>> {
    fun shown(centi: Int) = if (fahrenheit) centi * 1.8 + 3200 else centi.toDouble()
    val lo = shown(range.first); val hi = shown(range.last)
    val step = listOf(20, 50, 100, 200).first { (hi - lo) / it <= 6 || it == 200 }
    return generateSequence((lo / step).toInt().let { if (it * step < lo) it + 1 else it } * step) { it + step }.takeWhile { it <= hi }
        .map { v -> (if (fahrenheit) ((v - 3200) / 1.8).roundToInt() else v) to "%.1f".format(v / 100.0) }.toList()
}
