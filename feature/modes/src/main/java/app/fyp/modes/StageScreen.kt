// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.modes

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.data.LifeStage
import app.fyp.core.data.Settings
import app.fyp.core.design.*
import java.time.LocalDate

private class StageCopy(val name: String, val line: String, val changes: List<String>)
private fun copy(s: LifeStage) = when (s) {
    LifeStage.CYCLE -> StageCopy("cycle and wellness", "periods, moods, energy, comfort", listOf("period and phase estimates", "food, movement and relief that follow your phase"))
    LifeStage.TTC -> StageCopy("trying to conceive", "fertile days and the wait after", listOf("today shows your estimated fertile days", "a gentle two-week-wait tracker", "temperature and strip results on one chart", "bleeding logs are switched on"))
    LifeStage.FAM -> StageCopy("fertility awareness", "reading your body's signs", listOf("a symptothermal chart of temperature, strips and fluid", "today's signs at a glance", "for body literacy only. this app is not a contraceptive", "bleeding logs are switched on"))
    LifeStage.PREGNANCY -> StageCopy("pregnancy", "week by week, at your pace", listOf("period estimates and bleeding logs pause", "a week-by-week timeline and due date", "a movement counter, contraction timer and weight notes"))
    LifeStage.MENOPAUSE -> StageCopy("perimenopause and menopause", "for cycles that keep their own time", listOf("one-tap hot flashes, night sweats and broken sleep", "days since your last period, counted towards twelve months", "period estimates stay, with wide margins when cycles vary"))
    LifeStage.TEEN -> StageCopy("first periods", "simple, friendly, no awkwardness", listOf("what's going on in your body, in plain words", "a first-period kit list", "fertility and intimacy are left out"))
}

@Composable
fun StageScreen() {
    val graph = LocalGraph.current; val nav = LocalNavigator.current
    val settings = graph.repo.settings.collectAsStateWithLifecycle(null).value
    val snapshot = graph.repo.snapshot.collectAsStateWithLifecycle(null).value
    var open by rememberSaveable { mutableStateOf<LifeStage?>(null) }
    Page("life stage", "the app rearranges itself around you", onBack = nav::back) {
        if (settings == null || snapshot == null) return@Page
        val now = copy(settings.stage)
        Column(Modifier.fillMaxWidth().clip(CardShape).background(Fyp.colors.phase.aura).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("you're in", style = Type.small, color = Fyp.colors.phase.ink)
            Text(now.name, Modifier.semantics { heading() }, style = Type.title)
            Changes(now.changes)
            if (settings.stage == LifeStage.PREGNANCY) {
                var editing by rememberSaveable { mutableStateOf(settings.pregnancyLmp == null) }
                if (editing) PregnancyDates(settings.pregnancyLmp, snapshot.current?.start, snapshot.today, "save dates") { lmp -> graph.save { updateSettings { it.copy(pregnancyLmp = lmp) } }; editing = false }
                else PillButton("change dates", { editing = true }, kind = ButtonKind.QUIET)
            }
        }
        Text("switch any time. everything you've logged stays.", Modifier.padding(top = 8.dp), style = Type.body, color = Fyp.colors.textSoft)
        Column {
            LifeStage.entries.filter { it != settings.stage }.forEach { s ->
                StageRow(copy(s), open == s, { open = if (open == s) null else s }) {
                    if (s == LifeStage.PREGNANCY) PregnancyDates(settings.pregnancyLmp?.takeIf { Pregnancy.problem(it, snapshot.today) == null }, snapshot.current?.start, snapshot.today, "switch to pregnancy") { lmp ->
                        graph.save { updateSettings { it.switchTo(s, lmp) } }; open = null
                    } else PillButton("switch to this", { graph.save { updateSettings { it.switchTo(s) } }; open = null }, Modifier.fillMaxWidth())
                }
            }
        }
        if (settings.offersNoBleeding) SettingToggle("i don't bleed right now", "for a hormonal IUD, continuous pill, postpartum or any other reason. period estimates and bleeding logs pause, and everything else keeps working.",
            settings.noBleeding) { v -> graph.save { updateSettings { it.copy(noBleeding = v) } } }
    }
}

private val Settings.offersNoBleeding get() = stage == LifeStage.CYCLE || stage == LifeStage.MENOPAUSE || stage == LifeStage.TEEN

@Composable
private fun Changes(lines: List<String>) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    lines.forEach { Row { Box(Modifier.padding(top = 8.dp, end = 12.dp).size(6.dp).clip(CircleShape).background(Fyp.colors.phase.accent)); Text(it, style = Type.body) } }
}

@Composable
private fun StageRow(copy: StageCopy, open: Boolean, onToggle: () -> Unit, action: @Composable () -> Unit) {
    val c = Fyp.colors
    val turn by animateFloatAsState(if (open) 180f else 0f, Motion.soft(), label = "chevron")
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(role = Role.Button, onClick = onToggle).semantics { stateDescription = if (open) "open" else "closed" }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(copy.name, style = Type.heading); Soft(copy.line) }
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(24.dp).rotate(turn), tint = c.textSoft)
        }
        Reveal(open) { Column(Modifier.padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { Changes(copy.changes); action() } }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
    }
}

/** Last period or due date, whichever someone knows. Reports the equivalent last-period date. */
@Composable
internal fun PregnancyDates(current: LocalDate?, lastPeriod: LocalDate?, today: LocalDate, action: String, onSave: (LocalDate) -> Unit) {
    var byDue by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf((current ?: lastPeriod?.takeIf { Pregnancy.problem(it, today) == null })?.toString()) }
    var picking by remember { mutableStateOf(false) }
    val lmp = chosen?.let(LocalDate::parse)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Segmented(listOf(false, true), byDue, { if (it) "due date" else "last period" }, { byDue = it })
        val shown = lmp?.let { if (byDue) Pregnancy.dueFrom(it) else it }
        PillButton(shown?.let { "${it.pretty()}, ${it.year}" } ?: "choose a date", { picking = true }, Modifier.fillMaxWidth(), ButtonKind.SOFT, Icons.Rounded.CalendarMonth)
        Soft(when {
            lmp == null -> if (byDue) "from a scan or your care team" else "the first day of your last period"
            else -> Pregnancy(lmp, today).let { p -> "that makes you about ${p.week} weeks${if (p.day > 0) " and ${p.day.days()}" else ""}" + if (byDue) "." else ", due around ${p.due.pretty()}. a scan date is more exact, if you have one." }
        })
        PillButton(action, { lmp?.let(onSave) }, Modifier.fillMaxWidth(), enabled = lmp != null && Pregnancy.problem(lmp, today) == null)
    }
    if (picking) {
        val earliest = today.minusDays(43 * 7L)
        val range = if (byDue) Pregnancy.dueFrom(earliest)..Pregnancy.dueFrom(today) else earliest..today
        PickDate(shownOr(lmp, byDue, today), range, { chosen = (if (byDue) Pregnancy.lmpFrom(it) else it).toString() }) { picking = false }
    }
}
private fun shownOr(lmp: LocalDate?, byDue: Boolean, today: LocalDate) = (lmp ?: today.minusDays(42)).let { if (byDue) Pregnancy.dueFrom(it) else it }
