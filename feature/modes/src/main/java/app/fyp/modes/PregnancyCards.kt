// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.modes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.LocalGraph
import app.fyp.core.data.*
import app.fyp.core.design.*
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private enum class Tool(val label: String) { MOVES("movement"), CONTRACTIONS("contractions"), WEIGHT("weight") }

@Composable
internal fun PregnancyCards(settings: Settings, today: LocalDate, logs: List<DailyLog>) {
    val graph = LocalGraph.current; val c = Fyp.colors
    val lmp = settings.pregnancyLmp
    if (lmp == null) {
        SoftCard { Heading("how far along are you?"); PregnancyDates(null, null, today, "start the timeline") { d -> graph.save { updateSettings { it.copy(pregnancyLmp = d) } } } }
    } else {
        val p = Pregnancy(lmp, today)
        SoftCard(padding = 24.dp) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${p.week}", style = Type.display)
                Text("weeks" + if (p.day > 0) "\nand ${p.day.days()}" else "", Modifier.padding(start = 12.dp, bottom = 10.dp), color = c.textSoft)
            }
            Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(c.input)) { Box(Modifier.fillMaxWidth(p.progress).fillMaxHeight().clip(CircleShape).background(c.phase.accent)) }
            Text(when { p.daysToGo > 0 -> "due around ${p.due.pretty()}, ${p.daysToGo.days()} to go"; p.daysToGo == 0 -> "today is your estimated due date"; else -> "${(-p.daysToGo).days()} past the estimated due date" }, style = Type.bodyStrong)
            Timeline(p.week)
        }
        if (Pregnancy.problem(lmp, today) != null) Notice("your dates put you past 43 weeks. you can update them, or close this chapter below.")
    }
    Tools(lmp?.let { Pregnancy(it, today).week }, today, logs, settings.fahrenheit)
    Handoff()
}

@Composable
private fun Timeline(current: Int) {
    val here = current.coerceIn(WeekNotes.weeks)
    var week by rememberSaveable(current) { mutableIntStateOf(here) }
    val note = WeekNotes.at(week) ?: return
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Heading(if (week == current) "this week" else "week $week", Modifier.weight(1f))
        RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Week before", { if (week > WeekNotes.weeks.first) week-- }, filled = false)
        RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Week after", { if (week < WeekNotes.weeks.last) week++ }, filled = false)
    }
    if (current < WeekNotes.weeks.first && week == here) Soft("notes begin at week 4.")
    Text(note.baby); Text(note.you, color = Fyp.colors.textSoft)
    if (week != here) PillButton("back to this week", { week = here }, kind = ButtonKind.QUIET)
}

@Composable
private fun Tools(week: Int?, today: LocalDate, logs: List<DailyLog>, pounds: Boolean) {
    var tool by rememberSaveable { mutableStateOf(Tool.MOVES) }
    val graph = LocalGraph.current
    val events = graph.repo.dao.let { dao -> remember(dao) { dao.lifeEvents() } }.collectAsStateWithLifecycle(null).value ?: return
    val life = remember(graph) { LifeLog(graph.repo.dao) { graph.repo.clock.millis() } }
    val act: (suspend LifeLog.() -> Unit) -> Unit = { f -> graph.scope.launch(start = CoroutineStart.UNDISPATCHED) { life.f() } }
    SoftCard {
        Segmented(Tool.entries, tool, { it.label }, { tool = it })
        when (tool) {
            Tool.MOVES -> Moves(events.filter { it.type == LifeEventType.KICK_SESSION }, act)
            Tool.CONTRACTIONS -> Contractions(week, events.filter { it.type == LifeEventType.CONTRACTION }, act)
            Tool.WEIGHT -> WeightLog(today, logs, pounds)
        }
    }
}

/** Current time in millis, ticking each second while [running]. */
@Composable
private fun rememberNow(running: Boolean): Long {
    val clock = LocalGraph.current.repo.clock
    var now by remember { mutableLongStateOf(clock.millis()) }
    LaunchedEffect(running) { do { now = clock.millis(); delay(1000) } while (running) }
    return now
}
private val clockFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
private fun at(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).let { "${it.toLocalDate().pretty()}, ${it.format(clockFormat)}" }
private fun span(ms: Long): String = (ms / 60_000).let { if (it < 1) "under a minute" else if (it < 60) "$it min" else "${it / 60} h ${it % 60} min" }

@Composable
private fun Moves(sessions: List<LifeEvent>, act: (suspend LifeLog.() -> Unit) -> Unit) {
    val open = sessions.firstOrNull { it.endMillis == null }; val now = rememberNow(open != null); val haptic = rememberSoftHaptic()
    if (open != null) Row(verticalAlignment = Alignment.CenterVertically) {
        Text("${open.count}", style = Type.display)
        Text("${if (open.count == 1) "movement" else "movements"} in\n${span(now - open.startMillis)}", Modifier.padding(start = 12.dp).weight(1f), color = Fyp.colors.textSoft)
    } else Text("tap each time you feel a kick, roll or swish. it's a way to get to know your baby's own pattern.")
    PillButton(if (open == null) "felt the first one" else "felt another", { haptic(); act { kick() } }, Modifier.fillMaxWidth())
    if (open != null) Row { PillButton("finish", { act { finishKicks() } }, Modifier.weight(1f), ButtonKind.QUIET); PillButton("undo one", { act { unkick() } }, Modifier.weight(1f), ButtonKind.QUIET) }
    Notice("there's no set number that's right for everyone. if movements slow down, change or stop, call your maternity unit straight away, day or night. please don't wait, and don't rely on a counter.")
    sessions.filter { it.endMillis != null }.take(3).forEach { Entry("${it.count} in ${span(it.endMillis!! - it.startMillis)}", at(it.startMillis)) { act { delete(it) } } }
}

@Composable
private fun Contractions(week: Int?, all: List<LifeEvent>, act: (suspend LifeLog.() -> Unit) -> Unit) {
    val open = all.firstOrNull { it.endMillis == null }; val now = rememberNow(open != null); val haptic = rememberSoftHaptic()
    val sum = ContractionSummary.of(all, now)
    val elapsed = open?.let { now - it.startMillis } ?: 0
    if (open != null) Text(clockText((elapsed / 1000).toInt()), Modifier.fillMaxWidth(), style = Type.timer, textAlign = TextAlign.Center)
    else if (sum.count == 0) Text("tap when one starts and again when it eases. we'll work out how far apart they are.")
    if (elapsed > ContractionSummary.FORGOTTEN) Soft("that's longer than most. if you forgot to stop the timer, you can remove this one below.")
    if (sum.count > 0) Row(Modifier.fillMaxWidth()) {
        Figure("apart", sum.everySeconds, Modifier.weight(1f)); Figure("lasting", sum.lastingSeconds, Modifier.weight(1f))
        Column(Modifier.weight(1f)) { Text("${sum.count}", style = Type.heading); Soft("in two hours") }
    }
    PillButton(if (open == null) "it's starting" else "it's easing", { haptic(); act { if (open == null) startContraction() else stopContraction() } }, Modifier.fillMaxWidth())
    Notice((if (week != null && week < 37) "you're not yet 37 weeks, so call your maternity unit now if you're having regular tightenings. " else "call your maternity unit when they come about every five minutes and last around a minute, or sooner if that's what you were told. ") +
        "call straight away if your waters break, you're bleeding, the baby moves less, or something feels wrong. you don't need numbers to call.")
    all.take(4).forEach { Entry(it.endMillis?.let { e -> "lasted ${clockText(((e - it.startMillis) / 1000).toInt())}" } ?: "running now", at(it.startMillis)) { act { delete(it) } } }
}
@Composable
private fun Figure(name: String, seconds: Int?, modifier: Modifier) = Column(modifier) { Text(seconds?.let(::clockText) ?: "–", style = Type.heading); Soft(name) }

@Composable
private fun Entry(text: String, detail: String, onDelete: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(text, style = Type.bodyStrong); Soft(detail) }
    RoundIcon(Icons.Rounded.Close, "Remove", onDelete, filled = false)
}

@Composable
private fun WeightLog(today: LocalDate, logs: List<DailyLog>, poundsFirst: Boolean) {
    val graph = LocalGraph.current
    var pounds by rememberSaveable { mutableStateOf(poundsFirst) }
    var text by rememberSaveable { mutableStateOf("") }
    val grams = Weight.parse(text, pounds)
    val submit = { if (grams != null) { graph.save { updateLog(today) { it.copy(weightGrams = grams) } }; text = "" } }
    Text("only if it's useful to you or your care team.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        NumberField(text, { text = it }, "today's weight", "weight in ${if (pounds) "pounds" else "kilograms"}", Modifier.weight(1f), submit)
        Segmented(listOf(false, true), pounds, { if (it) "lb" else "kg" }, { pounds = it }, Modifier.width(112.dp))
    }
    if (text.length >= 3 && grams == null) Soft("that number looks off for ${if (pounds) "pounds" else "kilograms"}. could you check it?")
    PillButton("add", submit, Modifier.fillMaxWidth(), enabled = grams != null)
    logs.filter { it.weightGrams != null }.sortedByDescending { it.date }.take(4).forEach { l -> Entry(Weight.format(l.weightGrams!!, pounds), if (l.date == today) "today" else l.date.pretty()) { graph.save { updateLog(l.date) { it.copy(weightGrams = null) } } } }
}

/** One calm way out of pregnancy mode, whatever the reason. */
@Composable
private fun Handoff() {
    val graph = LocalGraph.current
    var open by rememberSaveable { mutableStateOf(false) }
    if (!open) PillButton("my pregnancy has ended", { open = true }, Modifier.fillMaxWidth(), ButtonKind.QUIET)
    else SoftCard {
        Heading("whatever happened, take your time")
        Text("we'll put the timeline away and go back to simple daily check-ins. period estimates stay paused until you're ready: when your periods return, turn them on again in life stage. nothing you logged is deleted.")
        Soft("very heavy bleeding, a fever, bad pain, or feeling very low are reasons to call your maternity unit or doctor today.")
        PillButton("close pregnancy mode", { graph.save { updateSettings { it.afterPregnancy() } } }, Modifier.fillMaxWidth())
        PillButton("not yet", { open = false }, Modifier.fillMaxWidth(), ButtonKind.QUIET)
    }
}
