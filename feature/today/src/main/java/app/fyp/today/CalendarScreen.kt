// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.Dest
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.data.*
import app.fyp.core.design.*
import app.fyp.core.engine.CycleSnapshot
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.time.temporal.WeekFields
import java.util.Locale

internal data class CalendarData(val snapshot: CycleSnapshot, val settings: Settings, val logs: Map<LocalDate, DailyLog>, val rows: List<CycleRow>)

@Composable
fun CalendarScreen() {
    val graph = LocalGraph.current
    val repo = graph.repo
    val nav = LocalNavigator.current
    val data by remember(repo) {
        combine(repo.snapshot, repo.settings, repo.logs, repo.cycles) { s, settings, logs, rows ->
            CalendarData(s, settings, logs.filter { it.hasContent() }.associateBy { it.date }, rows)
        }
    }.collectAsStateWithLifecycle(null)
    val logger = rememberPeriodLogger()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Screen {
        val d = data ?: return@Screen
        CalendarContent(d) { open = it.toString() }
        if (open == null) Box(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(start = 20.dp, end = 20.dp, bottom = NavClearance - 16.dp)) {
            AnimatedVisibility(logger.receipt != null, enter = fadeIn(Motion.soft()), exit = fadeOut(Motion.soft())) {
                SoftCard(tint = Fyp.colors.card.compositeOver(Fyp.colors.canvas), padding = 14.dp) { ReceiptStrip(logger, d.snapshot.today) }
            }
        }
        open?.let(LocalDate::parse)?.let { date ->
            val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            val scope = rememberCoroutineScope()
            fun leave(then: () -> Unit = {}) { scope.launch { sheet.hide() }.invokeOnCompletion { open = null; then() } }
            ModalBottomSheet({ open = null }, sheetState = sheet, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                containerColor = Fyp.colors.canvas, contentColor = Fyp.colors.text) {
                SheetWindowFix()
                DaySheet(date, d, logger,
                    onAtypical = { start, reason -> graph.scope.launch { repo.setAtypical(start, reason != null, reason) } },
                    onQuick = { leave { nav.go(Dest.QuickLog(date)) } }, onDetails = { leave { nav.go(Dest.DetailedLog(date)) } })
            }
        }
    }
}

@Composable
private fun CalendarContent(d: CalendarData, onDay: (LocalDate) -> Unit) {
    val s = d.snapshot
    val months = remember(s) { calendarMonths(s) }
    val here = months.indexOf(YearMonth.from(s.today))
    val list = rememberLazyListState(here)
    val scope = rememberCoroutineScope()
    val reduce = LocalReduceMotion.current
    val firstDay = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    val logged = remember(d.logs) { d.logs.keys }
    val fertility = d.settings.stage.showsFertility && s.config.predict
    val away by remember(here) { derivedStateOf { list.firstVisibleItemIndex != here } }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, top = 12.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("calendar", Modifier.weight(1f).semantics { heading() }, style = Type.title)
            AnimatedVisibility(away, enter = fadeIn(Motion.soft()), exit = fadeOut(Motion.soft())) {
                PillButton("today", { scope.launch { if (reduce) list.scrollToItem(here) else list.animateScrollToItem(here) } }, kind = ButtonKind.SOFT)
            }
        }
        val under = Modifier.padding(start = 24.dp, end = 20.dp, top = 6.dp, bottom = 14.dp)
        if (s.periods.isEmpty() && s.config.predict) Text("tap the day your last period started. your days and estimates will fill in from there.", under, style = Type.body, color = Fyp.colors.textSoft)
        else Legend(s.config.predict, fertility, under)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp).clearAndSetSemantics {}) {
            (0L..6L).forEach { Text(firstDay.plus(it).getDisplayName(DayStyle.SHORT, Locale.getDefault()).lowercase(), Modifier.weight(1f), style = Type.small, color = Fyp.colors.textSoft, textAlign = TextAlign.Center, maxLines = 1) }
        }
        HorizontalDivider(color = Fyp.colors.hairline)
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = NavClearance + 40.dp)) {
            items(months, key = { it.toString() }) { m -> Month(m, s, logged, firstDay, fertility, d.settings.stage == LifeStage.TEEN, onDay) }
        }
    }
}

@Composable
private fun Month(m: YearMonth, s: CycleSnapshot, logged: Set<LocalDate>, firstDay: DayOfWeek, fertility: Boolean, teen: Boolean, onDay: (LocalDate) -> Unit) {
    val weeks = remember(m, s, logged, firstDay, fertility) { monthWeeks(m, s, logged, firstDay, fertility) }
    val c = Fyp.colors
    val spoken = remember { DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault()) }
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 26.dp)) {
        Row(Modifier.padding(start = 8.dp, bottom = 10.dp).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.Bottom) {
            Text(m.month.getDisplayName(DayStyle.FULL_STANDALONE, Locale.getDefault()).lowercase(), Modifier.alignByBaseline(), style = Type.title.copy(fontSize = Type.heading.fontSize * 1.25f))
            if (m.year != s.today.year) Text("  ${m.year}", Modifier.alignByBaseline(), style = Type.small, color = c.textSoft)
        }
        weeks.forEach { w ->
            Row(Modifier.fillMaxWidth().drawBehind { w.runs.forEach { band(it, c) } }) {
                w.cells.forEach { cell ->
                    if (cell == null) Spacer(Modifier.weight(1f)) else Day(cell, describeDay(cell, teen, cell.date.format(spoken)), Modifier.weight(1f)) { onDay(cell.date) }
                }
            }
        }
    }
}

private val PillHeight = 38.dp
private val PillTop = 4.dp

private val FypColors.period: Color get() = if (isDark) alert else lerp(alert, alertInk, .5f)

@Composable
private fun Day(d: DayCell, description: String, modifier: Modifier, onClick: () -> Unit) {
    val c = Fyp.colors
    val onPeriod = d.band == Band.LOGGED
    Column(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(Radius.inner)).clickable(role = Role.Button, onClickLabel = "open day", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }.padding(top = PillTop),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(PillHeight).then(if (d.isToday) Modifier.border(2.dp, if (onPeriod) c.onInk else c.text, androidx.compose.foundation.shape.CircleShape) else Modifier), Alignment.Center) {
            Text("${d.date.dayOfMonth}", Modifier.clearAndSetSemantics {},
                style = Type.body.copy(fontWeight = FontWeight(if (onPeriod || d.isToday) 700 else 500)),
                color = when { onPeriod -> c.onInk; d.info.isFuture && d.band == Band.NONE -> c.textSoft; else -> c.text }, maxLines = 1)
        }
        Canvas(Modifier.padding(top = 2.dp).size(30.dp, 10.dp)) { marks(d, c) }
    }
}

/** Fertile: filled sage dot. Ovulation: larger apricot ring with a centre. Log: a tiny dark dot. */
private fun DrawScope.marks(d: DayCell, c: FypColors) {
    val shapes = buildList<Pair<Float, DrawScope.(Offset) -> Unit>> {
        if (d.ovulation) add(9.dp.toPx() to { o -> ovulationMark(o, c) })
        else if (d.fertile) add(6.dp.toPx() to { o -> drawCircle(c.follicular.accent, 3.dp.toPx(), o) })
        if (d.hasLog) add(3.5.dp.toPx() to { o -> drawCircle(c.text.copy(alpha = .7f), 1.75.dp.toPx(), o) })
    }
    val gap = 4.dp.toPx()
    var x = center.x - (shapes.sumOf { it.first.toDouble() }.toFloat() + gap * (shapes.size - 1).coerceAtLeast(0)) / 2
    shapes.forEach { (w, draw) -> draw(Offset(x + w / 2, center.y)); x += w + gap }
}

private fun DrawScope.ovulationMark(o: Offset, c: FypColors) {
    drawCircle(c.ovulatory.accent, 3.9.dp.toPx(), o, style = Stroke(1.6.dp.toPx())); drawCircle(c.ovulatory.accent, 1.7.dp.toPx(), o)
}

private fun DrawScope.band(r: BandRun, c: FypColors) {
    val cell = size.width / 7
    val tall = PillHeight.toPx()
    val inset = (cell - tall) / 2
    // An open side runs to the edge of the row, where it fades.
    val left = r.from * cell + if (r.openStart) 0f else inset
    val right = (r.to + 1) * cell - if (r.openEnd) 0f else inset
    bandShape(r.band, left, right, PillTop.toPx(), tall, r.openStart, r.openEnd, c)
}

private fun DrawScope.bandShape(band: Band, left: Float, right: Float, top: Float, tall: Float, openStart: Boolean, openEnd: Boolean, c: FypColors) {
    fun path(trim: Float) = Path().apply {
        val round = CornerRadius((tall - 2 * trim) / 2); val flat = CornerRadius.Zero
        addRoundRect(RoundRect(Rect(left, top + trim, right, top + tall - trim),
            if (openStart) flat else round, if (openEnd) flat else round, if (openEnd) flat else round, if (openStart) flat else round))
    }
    // An open side dissolves toward the edge instead of ending in a hard cut.
    val fade = (16.dp.toPx() / (right - left)).coerceAtMost(.5f)
    fun ink(color: Color): Brush = Brush.horizontalGradient(
        0f to if (openStart) color.copy(alpha = 0f) else color, fade to color,
        1f - fade to color, 1f to if (openEnd) color.copy(alpha = 0f) else color, startX = left, endX = right)
    when (band) {
        Band.LOGGED -> drawPath(path(0f), ink(c.period))
        Band.PREDICTED -> {
            val p = path(.8.dp.toPx())
            drawPath(p, ink(c.alert.copy(alpha = if (c.isDark) .16f else .13f)))
            drawPath(p, ink(c.alert), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
        }
        // Lower than the pills on purpose, so it still differs without colour.
        Band.WINDOW -> drawPath(path(tall * .18f), ink(c.alert.copy(alpha = if (c.isDark) .15f else .12f)))
        Band.NONE -> Unit
    }
}

@Composable
private fun Legend(predicts: Boolean, fertility: Boolean, modifier: Modifier) {
    val c = Fyp.colors
    FlowRow(modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable fun swatch(b: Band, label: String) = Key(label) { bandShape(b, 0f, size.width, 0f, size.height, false, false, c) }
        swatch(Band.LOGGED, "period")
        if (predicts) { swatch(Band.PREDICTED, "expected"); swatch(Band.WINDOW, "might start") }
        if (fertility) {
            Key("fertile", 8) { drawCircle(c.follicular.accent, 3.dp.toPx()) }
            Key("ovulation", 10) { ovulationMark(center, c) }
        }
        Key("logged", 6) { drawCircle(c.text.copy(alpha = .7f), 1.75.dp.toPx()) }
    }
}

@Composable
private fun Key(label: String, width: Int = 24, draw: DrawScope.() -> Unit) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Canvas(Modifier.size(width.dp, 14.dp), draw)
    Soft(label)
}
