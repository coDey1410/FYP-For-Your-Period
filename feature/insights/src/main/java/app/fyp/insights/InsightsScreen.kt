// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.*
import app.fyp.core.data.*
import app.fyp.core.data.Flow
import app.fyp.core.design.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.flow.Flow as KFlow

/** Everything on the insights tab, worked out off the main thread. */
class InsightsUi(
    val data: InsightData,
    val findings: List<Finding>,
    val flags: List<RedFlag>,
    val lengths: List<CycleBar>,
    val pain: List<DayAverage>,
    val bbt: List<BbtCycle>,
    val relief: List<Relief>,
    val symptoms: List<Pair<String, Int>>,
) {
    val stage get() = data.settings.stage
    val finished = data.snapshot.spans.count { it.next != null && it.plausible }
    val empty get() = data.logs.none { it != DailyLog(it.date) } && data.snapshot.spans.isEmpty() && relief.isEmpty()

    companion object {
        fun of(d: InsightData): InsightsUi {
            val teen = !d.settings.stage.showsFertility
            return InsightsUi(d, Correlations.find(d), RedFlags.find(d), History.lengths(d.snapshot), History.painByDay(d),
                if (teen) emptyList() else History.bbt(d), History.relief(d.relief, d.workouts), History.topSymptoms(d.logs, teen))
        }
    }
}

/** All tables this module reads, re-emitted on any change. */
fun FypRepository.insightData(): KFlow<InsightData> = combine(
    combine(snapshot, settings, logs, dao.nutrition(), ::Base), combine(dao.relief(), dao.workouts(), ::Pair),
    combine(cycles, dao.reminders(), dao.reminderEvents(), ::Triple),
) { b, (relief, workouts), (cycles, reminders, events) -> InsightData(b.s, b.settings, b.logs, b.food, relief, workouts, cycles, reminders, events) }

private class Base(val s: app.fyp.core.engine.CycleSnapshot, val settings: Settings, val logs: List<DailyLog>, val food: List<NutritionLog>)

@Composable
fun InsightsScreen() {
    val repo = LocalGraph.current.repo
    val flow = remember(repo) { repo.insightData().conflate().map { InsightsUi.of(it) }.flowOn(Dispatchers.Default) }
    val ui by flow.collectAsStateWithLifecycle(null)
    InsightsContent(ui, LocalNavigator.current::go)
}

@Composable
fun InsightsContent(ui: InsightsUi?, go: (Dest) -> Unit) {
    Page("insights", bottomRoom = NavClearance) {
        if (ui == null) return@Page
        if (ui.empty) { Empty(go); return@Page }
        Lead(ui)
        if (ui.flags.isNotEmpty()) CheckIns(ui.flags, go)
        Lengths(ui)
        if (ui.data.snapshot.spans.isNotEmpty()) { Overlay(ui); PainByDay(ui) }
        Helps(ui, go)
        if (ui.bbt.isNotEmpty()) Temperature(ui)
        More(ui.findings.drop(1))
        Ending(go)
    }
}

@Composable private fun Rule() = Box(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp).height(1.dp).background(Fyp.colors.hairline))
@Composable private fun Title(text: String, note: String? = null) = Column { Rule(); Heading(text); if (note != null) Soft(note) }

@Composable
private fun Empty(go: (Dest) -> Unit) {
    Spacer(Modifier.height(56.dp))
    Text("your story starts\nwith one small log", style = Type.title.copy(fontSize = 36.sp, lineHeight = 42.sp))
    Text("this page turns your logs into patterns you can use, and a report you can take to a doctor.", color = Fyp.colors.textSoft)
    Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Step("5 days with a pain level", "shows which days are hardest")
        Step("2 period starts", "show your first real cycle length")
        Step("about 3 cycles", "are enough to look for patterns")
    }
    PillButton("log today", { go(Dest.QuickLog()) }, icon = Icons.Rounded.Add)
    LibraryLink(go)
}

@Composable
private fun Step(what: String, why: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.width(3.dp).height(38.dp).background(Fyp.colors.phase.accent, RoundedCornerShape(2.dp)))
    Column(Modifier.padding(start = 14.dp)) { Text(what, style = Type.bodyStrong); Soft(why) }
}

/** The one thing worth reading today: the strongest finding, or an honest description of what we have. */
@Composable
private fun Lead(ui: InsightsUi) {
    val top = ui.findings.firstOrNull()
    val big = Type.title.copy(fontSize = 34.sp, lineHeight = 41.sp)
    Column(Modifier.padding(top = 20.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (top != null) {
            Text(top.title, Modifier.semantics { heading() }, style = big)
            top.compare?.let { CompareBars(it, Fyp.colors.phase.ink, Modifier.padding(vertical = 4.dp)) }
            Text(top.detail, color = Fyp.colors.textSoft)
            Text(top.sample, style = Type.label, color = Fyp.colors.phase.ink)
        } else {
            val peak = ui.pain.filter { it.cycles >= 2 }.maxByOrNull { it.average }?.takeIf { it.average >= 2 }
            Text(when {
                peak != null -> "day ${peak.day} tends to be your hardest"
                ui.finished >= 2 -> "your rhythm is taking shape"
                else -> "still getting to know you"
            }, Modifier.semantics { heading() }, style = big)
            Text((if (peak != null) "pain averaged ${one(peak.average)} out of 10 that day, over ${peak.cycles} cycles in your logs. " else "") + patternsNeed(ui), color = Fyp.colors.textSoft)
        }
    }
}

internal fun patternsNeed(ui: InsightsUi): String = when {
    !ui.data.settings.predicts -> "cycle patterns are resting in this mode. relief check-ins still show what helps you."
    ui.finished < 3 -> "patterns need about 3 full cycles with check-ins on most days. you have ${if (ui.finished == 0) "none yet" else "${ui.finished}"}, so there is no rush."
    else -> "nothing else stands out enough to be sure of. logging food, water and sleep on ordinary days, not only hard ones, gives us more to compare."
}

@Composable
private fun CheckIns(flags: List<RedFlag>, go: (Dest) -> Unit) {
    val c = Fyp.colors
    Column(Modifier.fillMaxWidth().background(c.phase.aura, CardShape).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Heading("a gentle check-in")
        flags.forEach { f ->
            Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Read more", role = Role.Button) { go(Dest.Library(f.articleId)) }.padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(f.title, style = Type.bodyStrong)
                Text(f.body, style = Type.small, color = c.text)
                Text("read more", Modifier.padding(top = 6.dp), style = Type.label, color = c.phase.ink)
            }
        }
    }
}

@Composable
private fun Lengths(ui: InsightsUi) {
    val s = ui.data.snapshot.stats
    Title("your cycles")
    if (ui.lengths.size < 2) {
        Soft(if (ui.lengths.isEmpty()) "log ${if (ui.data.snapshot.spans.isEmpty()) "2 period starts" else "your next period start"} to see your first cycle length."
            else "your first full cycle was ${ui.lengths[0].length} days. one more and you will see how much it varies.")
        return
    }
    val used = ui.lengths.filter { !it.atypical }.ifEmpty { ui.lengths }
    if (s.lengths.isNotEmpty()) Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("${s.roundedLength}", style = Type.display)
        Column(Modifier.padding(bottom = 10.dp)) {
            Text("days on average", style = Type.bodyStrong)
            Soft("from ${used.minOf { it.length }} to ${used.maxOf { it.length }} days, over ${used.size} cycles")
        }
    }
    CycleLengthChart(ui.lengths, s)
}

@Composable
private fun Overlay(ui: InsightsUi) {
    val c = Fyp.colors
    var track by rememberSaveable { mutableStateOf(Track.PAIN) }
    var symptom by rememberSaveable { mutableStateOf<String?>(null) }
    val chosen = symptom?.takeIf { id -> ui.symptoms.any { it.first == id } } ?: ui.symptoms.firstOrNull()?.first
    val rows = remember(ui, track, chosen) { History.overlay(ui.data, track, chosen) }
    Title("cycle by cycle", if (rows.size == 1) "this cycle, day by day. later ones will line up under it" else "your last ${rows.size} cycles, lined up from day 1")
    // Four words do not fit one row in large text.
    if (LocalDensity.current.fontScale > 1.15f) PillGroup(Track.entries, track, { it.label }, { if (it != null) track = it })
    else Segmented(Track.entries, track, { it.label }, { track = it })
    if (track == Track.SYMPTOM && ui.symptoms.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ui.symptoms.take(6).forEach { (id, _) -> Pill(Symptoms.label(id), id == chosen, { symptom = id }) }
    }
    val what = if (track == Track.SYMPTOM) chosen?.let { Symptoms.label(it) } ?: "symptoms" else track.label
    if (rows.none { it.days.isNotEmpty() } || (track == Track.SYMPTOM && chosen == null)) {
        Soft(if (track == Track.SYMPTOM) "note a symptom when you check in, and it will show up here." else "log your $what on a few days, and it will show up here.")
        return
    }
    OverlayChart(rows, if (track == Track.PAIN || track == Track.FLOW) c.alert else c.phase.ink, what, { d ->
        when (track) {
            Track.PAIN -> "${(d.level * 10).toInt()}"
            Track.FLOW -> Flow.entries[(d.level * 5).toInt().coerceIn(1, 5) - 1].name.lowercase().replace('_', ' ')
            Track.MOOD -> if (d.level > 0) "harder" else "fine"
            Track.SYMPTOM -> listOf("none", "mild", "medium", "strong")[Math.round(d.level * 3)]
        }
    })
    if (track == Track.MOOD) Soft("bars mark tender, low, anxious, irritable or foggy days. dots are calm, happy or energised ones.")
}

@Composable
private fun PainByDay(ui: InsightsUi) {
    val logged = ui.pain.sumOf { it.cycles }
    Title("pain by cycle day")
    if (logged < 5) Soft("log a pain level on ${if (logged == 0) "5 days" else if (logged == 4) "1 more day" else "${5 - logged} more days"}, zero counts too, to see which days are hardest.")
    else PainByDayChart(ui.pain)
}

@Composable
private fun Helps(ui: InsightsUi, go: (Dest) -> Unit) {
    Title("what helps you", if (ui.relief.isEmpty()) null else "pain before and after, on average")
    if (ui.relief.isEmpty()) {
        Soft("after a breathing, heat or stretch session, tell us how the pain is. what works for you will collect here.")
        PillButton("see relief tools", { go(Dest.Care(CareTab.RELIEF)) }, kind = ButtonKind.SOFT)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { ui.relief.take(5).forEach { ReliefRow(it) } }
    Soft("open circle: before. filled: after. pain also fades on its own, and averages of one or two sessions can mislead.")
}

@Composable
private fun Temperature(ui: InsightsUi) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val list = ui.bbt.reversed(); val i = index.coerceIn(list.indices)
    val cycle = list[i]
    Rule()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Heading("temperature"); Soft(if (cycle.current) "this cycle" else "cycle from ${cycle.start.pretty()}") }
        if (list.size > 1) {
            if (i < list.lastIndex) RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Earlier cycle", { index = i + 1 }, filled = false)
            if (i > 0) RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Later cycle", { index = i - 1 }, filled = false)
        }
    }
    BbtChart(cycle, ui.data.settings.fahrenheit)
}

@Composable
private fun More(findings: List<Finding>) {
    if (findings.isEmpty()) return
    Title("also in your logs")
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        findings.take(4).forEach { f ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(f.title, style = Type.heading.copy(fontSize = 19.sp, lineHeight = 25.sp))
                Soft(f.detail)
                Text(f.sample, style = Type.label, color = Fyp.colors.phase.ink)
            }
        }
    }
}

@Composable
private fun Ending(go: (Dest) -> Unit) {
    Title("take it with you", "a few printable pages for your doctor, made on your phone. you choose what goes in.")
    PillButton("create a report", { go(Dest.Report) }, icon = Icons.Rounded.Description)
    LibraryLink(go)
}

@Composable
private fun LibraryLink(go: (Dest) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button) { go(Dest.Library()) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(24.dp), tint = Fyp.colors.phase.ink)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text("the library", style = Type.bodyStrong); Soft("short reads on cycles, pain and care, all offline") }
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Fyp.colors.textSoft)
}
