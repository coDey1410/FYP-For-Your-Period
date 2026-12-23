// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.modes

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.Dest
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.data.*
import app.fyp.core.design.*
import app.fyp.core.engine.*
import kotlinx.coroutines.flow.map

/** Cards for the active life stage, shown inside the Today column. Emits nothing in the default stage. */
@Composable
fun StageCards() {
    val graph = LocalGraph.current
    val settings = graph.repo.settings.collectAsStateWithLifecycle(null).value
    val s = graph.repo.snapshot.collectAsStateWithLifecycle(null).value
    val logs = graph.repo.logs.collectAsStateWithLifecycle(null).value
    if (settings == null || s == null || logs == null || settings.stage == LifeStage.CYCLE) return
    val log = logs.find { it.date == s.today } ?: DailyLog(s.today)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        when (settings.stage) {
            LifeStage.TTC -> TtcCard(TtcState.of(s), settings.noBleeding)
            LifeStage.FAM -> FamCard(log, settings.fahrenheit)
            LifeStage.PREGNANCY -> PregnancyCards(settings, s.today, logs)
            LifeStage.MENOPAUSE -> MenopauseCard(PeriodFreeCount.of(s, logs), log, settings.noBleeding)
            LifeStage.TEEN -> TeenCards(s)
            LifeStage.CYCLE -> Unit
        }
    }
}

@Composable
private fun TtcCard(t: TtcState?, noBleeding: Boolean) {
    val nav = LocalNavigator.current; val c = Fyp.colors
    SoftCard {
        if (t == null) {
            Heading("your fertile days")
            Text(if (noBleeding) "estimates are paused while bleeding logs are off. you can turn them on in life stage." else "log the first day of a period, and an estimate of your fertile days appears here.")
            if (noBleeding) PillButton("open life stage", { nav.go(Dest.Stage) }, kind = ButtonKind.SOFT) else PillButton("log a period", { nav.go(Dest.QuickLog()) }, kind = ButtonKind.SOFT)
            return@SoftCard
        }
        Heading(t.headline)
        if (t.late > 0) Text("ovulation may simply have come later than estimated. if you'd like to test, the leaflet says how.")
        else if (t.waiting) {
            WaitDots(t)
            Text("a home test is usually more reliable from the day your period is due, around ${t.periodDue.pretty()}.")
        } else {
            ChanceDays(t)
            Text("chance of conceiving today: ${t.chance.label}", style = Type.bodyStrong)
        }
        if (t.waiting) t.nextWindow?.let { Soft("next fertile days, if your period comes: from about ${it.pretty()}") }
        Soft(if (t.confirmed) "ovulation is placed from the signs you logged. still an estimate." else "estimated from your dates alone, so it can be off by several days. a test strip or temperature narrows it down.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("see chart", { nav.go(Dest.FertilityChart) }, kind = ButtonKind.SOFT)
            PillButton("log a sign", { nav.go(Dest.DetailedLog()) }, kind = ButtonKind.QUIET)
        }
    }
}

/** The days around estimated ovulation, taller where conceiving is more likely. Three heights only. */
@Composable
private fun ChanceDays(t: TtcState) {
    val c = Fyp.colors
    val days = (-6L..2L).map { t.ovulation.plusDays(it) }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).clearAndSetSemantics { contentDescription = "fertile days about ${prettyRange(t.windowStart, t.ovulation)}, most likely ${prettyRange(t.ovulation.minusDays(2), t.ovulation)}" },
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        days.forEach { d ->
            val level = Chance.on(d, t.ovulation).level; val today = d == t.today
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height((listOf(10, 32, 60)[level - 1]).dp).clip(RoundedCornerShape(10.dp))
                    .background(if (level == 1) c.input else c.ovulatory.accent.copy(alpha = if (level == 3) 1f else .5f)))
                Text("${d.dayOfMonth}", Modifier.clip(CircleShape).background(if (today) c.phase.ink else Color.Transparent).padding(horizontal = 6.dp, vertical = 2.dp), style = Type.small, color = if (today) c.onInk else c.textSoft)
            }
        }
    }
}

@Composable
private fun WaitDots(t: TtcState) {
    val c = Fyp.colors; val total = java.time.temporal.ChronoUnit.DAYS.between(t.ovulation, t.periodDue).toInt().coerceIn(1, 18)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).clearAndSetSemantics { contentDescription = "day ${t.daysPast} of about $total" }, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        (1..total).forEach { i ->
            Box(Modifier.weight(1f).aspectRatio(1f).padding(if (i == t.daysPast) 0.dp else 3.dp).clip(CircleShape).background(when { i < t.daysPast -> c.luteal.accent.copy(alpha = .55f); i == t.daysPast -> c.luteal.accent; else -> c.input }))
        }
    }
}

const val NOT_CONTRACEPTION = "this chart helps you learn your body's signs. it is not a contraceptive and must not be used to prevent pregnancy. for that, talk to a trained fertility awareness teacher or your doctor."

@Composable
private fun FamCard(log: DailyLog, fahrenheit: Boolean) {
    val nav = LocalNavigator.current
    SoftCard {
        Heading("today's signs")
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Sign("temperature", log.bbtCenti?.let { temperature(it, fahrenheit) }, Modifier.weight(1.1f))
            Sign("LH strip", log.lhRatio?.let { "%.2f".format(it) }, Modifier.weight(.8f))
            Sign("fluid", log.fluid?.let(::fluidLabel), Modifier.weight(.9f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("see chart", { nav.go(Dest.FertilityChart) }, kind = ButtonKind.SOFT)
            PillButton("log today", { nav.go(Dest.DetailedLog()) }, kind = ButtonKind.QUIET)
        }
        Notice(NOT_CONTRACEPTION, title = "not a contraceptive")
    }
}
@Composable
private fun Sign(name: String, value: String?, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) {}) {
    Soft(name); Text(value ?: "not yet", style = if (value == null) Type.body else Type.heading, color = if (value == null) Fyp.colors.textSoft else Fyp.colors.text)
}

private val oneTap = listOf("hot_flash" to "hot flashes", "night_sweats" to "night sweats", "sleep_disruption" to "broken sleep")

@Composable
private fun MenopauseCard(count: PeriodFreeCount?, log: DailyLog, noBleeding: Boolean) {
    val graph = LocalGraph.current; val c = Fyp.colors; val haptic = rememberSoftHaptic()
    SoftCard {
        Heading("how was it today?")
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            oneTap.forEach { (id, label) ->
                val v = log.symptoms[id] ?: 0
                Column(Modifier.weight(1f).fillMaxHeight().heightIn(min = 104.dp).clip(RoundedCornerShape(Radius.inner)).background(if (v == 0) c.input else c.alert.copy(alpha = .1f + .1f * v))
                    .clickable(role = Role.Button, onClickLabel = "change how strong") { haptic(); graph.save { updateLog(log.date) { l -> val n = ((l.symptoms[id] ?: 0) + 1) % 4; l.copy(symptoms = if (n == 0) l.symptoms - id else l.symptoms + (id to n)) } } }
                    .semantics(mergeDescendants = true) {}.padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Text(label, style = Type.label)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(listOf("tap to log", "mild", "moderate", "strong")[v], style = Type.small, color = if (v == 0) c.textSoft else c.text)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(3) { i -> Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(if (i < v) c.alert else c.hairline)) } }
                    }
                }
            }
        }
    }
    SoftCard {
        if (count == null) { Heading("days since your last period"); Text("log your last period, even roughly, and the count starts here."); return@SoftCard }
        if (count.reached) {
            Heading("twelve months without a period")
            Text("that's how menopause is usually defined, when nothing else is stopping your periods. any bleeding from here on is worth mentioning to your doctor soon.")
        } else {
            Row(verticalAlignment = Alignment.Bottom) { Text("${count.days}", style = Type.display); Text(if (count.days == 1) "day since your last bleed" else "days since your last bleed", Modifier.padding(start = 12.dp, bottom = 12.dp), color = c.textSoft) }
            Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(c.input)) { Box(Modifier.fillMaxWidth(count.progress).fillMaxHeight().clip(CircleShape).background(c.phase.accent)) }
            Soft("${count.daysToGo.days()} to twelve months, around ${count.goal.pretty()}, ${count.goal.year}. the count starts again with any bleeding, and that's normal along the way.")
        }
        if (noBleeding) Soft("if hormones or a procedure stopped your periods, this count can't tell you about menopause. your doctor can.")
    }
}

private val teenPhase = mapOf(
    Phase.MENSTRUAL to ("period days" to "your body is letting go of a lining it didn't need. feeling tired or crampy is common, and warmth and rest are allowed."),
    Phase.FOLLICULAR to ("the fresh start" to "your body is getting ready for a new cycle. lots of people feel lighter and have more energy now."),
    Phase.OVULATORY to ("the middle bit" to "somewhere around now an ovary may release a tiny egg. clear, slippery fluid in your underwear is normal."),
    Phase.LUTEAL to ("the slow-down" to "your next period may be on its way. spots, cravings or big feelings can turn up, and they pass."),
)
private val kit = listOf("two or three pads", "spare underwear", "a small bag to keep it all in", "tissues or wipes", "a snack you love")
private val questions = listOf(
    "is mine normal?" to "in the first couple of years, periods often skip, come early or turn up late. most last between two and seven days.",
    "how much blood is there?" to "usually a few spoonfuls over the whole period. it can look like more than it is.",
    "when should i tell someone?" to "talk to an adult you trust or a doctor if you fill a pad every hour or two, bleed for more than seven days, have pain that keeps you home, or haven't had a period by 15.",
)
private const val KIT_KEY = "teen_kit"

@Composable
private fun TeenCards(s: CycleSnapshot) {
    val graph = LocalGraph.current; val c = Fyp.colors; val haptic = rememberSoftHaptic()
    val phase = s.phase
    SoftCard {
        val (title, body) = if (s.periods.isEmpty()) "no period yet?" to "totally fine. everyone's first one comes in its own time. when it does, tap the plus button and we'll keep track together." else teenPhase[phase] ?: ("your cycle" to "you're logging how you feel, and that's plenty.")
        Heading(title); Text(body)
    }
    val packed = remember(graph) { graph.repo.dao.settings().map { rows -> rows.find { it.key == KIT_KEY }?.value.orEmpty().split('|').filter { it in kit }.toSet() } }.collectAsStateWithLifecycle(emptySet()).value
    SoftCard {
        Heading("a little kit for your bag")
        Column {
            kit.forEach { item ->
                val on = item in packed
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Checkbox) { haptic(); val next = if (on) packed - item else packed + item; graph.save { dao.putSettings(listOf(SettingRow(KIT_KEY, next.joinToString("|")))) } }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(if (on) c.phase.ink else Color.Transparent).border(1.5.dp, if (on) c.phase.ink else c.textSoft, CircleShape), Alignment.Center) { if (on) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = c.onInk) }
                    Text(item, Modifier.padding(start = 14.dp), color = if (on) c.textSoft else c.text)
                }
            }
        }
        if (packed.size == kit.size) Soft("all packed. future you says thanks.")
    }
    var asked by rememberSaveable { mutableIntStateOf(0) }
    SoftCard(tint = c.phase.aura) {
        Heading(questions[asked].first); Text(questions[asked].second)
        PillButton("another question", { asked = (asked + 1) % questions.size }, kind = ButtonKind.QUIET)
    }
}
