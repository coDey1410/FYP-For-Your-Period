// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.log

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.fyp.core.data.*
import app.fyp.core.design.*
import app.fyp.core.engine.CycleSnapshot
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Quiet confirmation that a tap was stored. */
@Composable
fun SavedMark(saved: Boolean, modifier: Modifier = Modifier) {
    val alpha by animateFloatAsState(if (saved) 1f else 0f, Motion.soft(), label = "saved")
    Row(modifier.alpha(alpha).clearAndSetSemantics { if (saved) { contentDescription = "saved"; liveRegion = LiveRegionMode.Polite } }, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = Fyp.colors.phase.ink)
        Spacer(Modifier.width(4.dp))
        Text("saved", style = Type.small, color = Fyp.colors.phase.ink)
    }
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = Type.bodyStrong)

@Composable
fun Wrap(modifier: Modifier = Modifier, content: @Composable FlowRowScope.() -> Unit) =
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)

private val flowNames = mapOf(Flow.SPOTTING to "spotting", Flow.LIGHT to "light", Flow.MEDIUM to "medium", Flow.HEAVY to "heavy", Flow.SUPER_HEAVY to "very heavy")

/** Five drops that grow with the flow. Tapping the chosen one clears it. */
@Composable
fun FlowScale(value: Flow?, onChange: (Flow?) -> Unit, modifier: Modifier = Modifier) {
    val c = Fyp.colors; val haptic = rememberSoftHaptic()
    Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Flow.entries.forEachIndexed { i, f ->
            val on = f == value
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(Radius.inner))
                    .background(if (on) c.alert.copy(alpha = if (c.isDark) .28f else .18f) else Color.Transparent)
                    .border(1.5.dp, if (on) c.alert else Color.Transparent, RoundedCornerShape(Radius.inner))
                    .selectable(on, role = Role.RadioButton) { haptic(); onChange(if (on) null else f) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(40.dp), Alignment.BottomCenter) {
                    Canvas(Modifier.size((13 + i * 5.5f).dp, (17 + i * 5.5f).dp)) {
                        val w = size.width; val h = size.height
                        val drop = Path().apply {
                            moveTo(w / 2, 0f); cubicTo(w * .62f, h * .26f, w, h * .42f, w, h * .66f)
                            cubicTo(w, h * .87f, w * .78f, h, w / 2, h); cubicTo(w * .22f, h, 0f, h * .87f, 0f, h * .66f)
                            cubicTo(0f, h * .42f, w * .38f, h * .26f, w / 2, 0f); close()
                        }
                        drawPath(drop, c.alert.copy(alpha = if (on) 1f else .4f + i * .1f))
                    }
                }
                Text(flowNames.getValue(f), Modifier.padding(top = 6.dp), style = Type.small, color = if (on) c.text else c.textSoft, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Repeated taps step through mild, moderate, strong and off. */
@Composable
fun SeverityPill(label: String, value: Int, onTap: () -> Unit) {
    val c = Fyp.colors; val haptic = rememberSoftHaptic()
    Row(
        Modifier.heightIn(min = 48.dp).clip(CircleShape)
            .background(if (value > 0) c.phase.accent.copy(alpha = (if (c.isDark) .16f else .12f) + .08f * value) else c.input)
            .border(1.5.dp, if (value > 0) c.phase.accent else Color.Transparent, CircleShape)
            .clickable(role = Role.Button, onClickLabel = "change how strong") { haptic(); onTap() }
            .semantics { stateDescription = severityWord(value) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f, fill = false), style = Type.label)
        if (value > 0) Row(Modifier.padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(3) { i -> Box(Modifier.size(7.dp).clip(CircleShape).background(if (i < value) c.phase.ink else c.phase.ink.copy(alpha = .2f))) }
        }
    }
}

/** Adds one per tap; a minus appears once there is something to take back. */
@Composable
fun TapCount(label: String, value: Int, onChange: (Int) -> Unit) {
    val c = Fyp.colors; val haptic = rememberSoftHaptic()
    Row(Modifier.heightIn(min = 48.dp).clip(CircleShape).background(if (value > 0) c.phase.accent.copy(alpha = if (c.isDark) .3f else .24f) else c.input), verticalAlignment = Alignment.CenterVertically) {
        if (value > 0) Box(Modifier.size(48.dp).clickable(role = Role.Button) { haptic(); onChange(value - 1) }, Alignment.Center) { Icon(Icons.Rounded.Remove, "less $label", Modifier.size(18.dp)) }
        Row(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "add one") { haptic(); onChange(value + 1) }.semantics(mergeDescendants = true) { stateDescription = "$value" }
            .padding(start = if (value > 0) 2.dp else 16.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = Type.label)
            if (value > 0) Text("$value", Modifier.padding(start = 8.dp), style = Type.label, color = c.phase.ink)
        }
    }
}

/** Period start and end for one day, and the gentle question when bleeding shows up outside a period. */
@Composable
fun PeriodSection(editor: DayEditor, snapshot: CycleSnapshot, rows: List<CycleRow>, flow: Flow?) {
    val date = editor.date
    val day = periodDay(snapshot, date)
    val isToday = date == snapshot.today
    var removing by rememberSaveable(date) { mutableStateOf(false) }
    var dismissed by rememberSaveable(date) { mutableStateOf(false) }
    val question = bleedQuestion(snapshot, date, flow).takeIf { !dismissed }
    val last = remember(date) { arrayOfNulls<BleedQuestion>(1) }
    SideEffect { if (question != null) last[0] = question }
    // While the question is up it is the way to say "yes", so the button would only repeat it.
    val offersStart = day.startsHere || (day.canStart && question == null)
    val period = c().menstrual.accent
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (offersStart || day.periodStart != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (offersStart) Pill(if (day.startsHere) "period started" else if (isToday) "period started today" else "period started this day", day.startsHere,
                { if (day.startsHere) removing = !removing else editor.save { startPeriod(date) } }, Modifier.weight(1f), accent = period)
            if (day.periodStart != null) Pill(if (day.endsHere) "period ended" else if (isToday) "it ended today" else "it ended this day", day.endsHere, {
                if (!day.endsHere) editor.save { endPeriod(date) }
                else editor.save { restoreCycles(rows.map { if (it.start == day.periodStart) it.copy(end = null) else it }, rows) }
            }, Modifier.weight(1f), accent = period)
        }
        Reveal(removing && day.startsHere) {
            val end = snapshot.periods.find { it.start == date }?.end
            Ask("remove this period?", if (end != null) "it's logged as ${prettyRange(date, end)}. your daily notes stay." else "your daily notes stay.",
                "remove it", { removing = false; editor.save { removePeriod(date) } }, "keep it", { removing = false })
        }
        Reveal(question != null) {
            // Keeps its words while it fades out.
            when (val q = question ?: last[0]) {
                BleedQuestion.Started, null -> Ask("did your period start?", "if it's only a little bleeding between periods, leave it as it is.", "yes, it started", { editor.save { startPeriod(date) } }, "not a period", { dismissed = true })
                is BleedQuestion.StillGoing -> Ask("same period, still going?", "it began ${q.start.pretty()}. we can stretch it to this day.", "yes, include this day", { editor.save { endPeriod(date) } }, "no", { dismissed = true })
                is BleedQuestion.StartedEarlier -> Ask("did your period start here?", "you logged it from ${q.loggedStart.pretty()}. we can move the start to this day.", "yes, move it", { editor.save { startPeriod(date) } }, "no", { dismissed = true })
            }
        }
    }
}

@Composable private fun c() = Fyp.colors

@Composable
fun Reveal(visible: Boolean, content: @Composable () -> Unit) {
    if (LocalReduceMotion.current) { if (visible) content() }
    else AnimatedVisibility(visible, enter = fadeIn(Motion.soft()) + expandVertically(Motion.soft()), exit = fadeOut(Motion.soft()) + shrinkVertically(Motion.soft())) { content() }
}

@Composable
private fun Ask(title: String, detail: String, yes: String, onYes: () -> Unit, no: String, onNo: () -> Unit) {
    val haptic = rememberSoftHaptic()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.inner)).background(Fyp.colors.menstrual.aura).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Heading(title)
        Text(detail, style = Type.small)
        Wrap(Modifier.padding(top = 8.dp)) {
            PillButton(yes, { haptic(); onYes() }, kind = ButtonKind.SOFT)
            PillButton(no, onNo, kind = ButtonKind.QUIET)
        }
    }
}

private val long = DateTimeFormatter.ofPattern("EEEE, MMM d")
fun dayTitle(date: LocalDate, today: LocalDate) = when (date) { today -> "today"; today.minusDays(1) -> "yesterday"; else -> date.format(long).lowercase() }
