// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.CareTab
import app.fyp.core.Dest
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.data.*
import app.fyp.core.design.*
import app.fyp.core.engine.CycleSnapshot
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class TodayData(val snapshot: CycleSnapshot, val settings: Settings, val logs: List<DailyLog>, val nutrition: NutritionLog)

/** [reliefCard] and [stageCards] are slots filled by the care and modes modules. */
@Composable
fun TodayScreen(reliefCard: @Composable () -> Unit = {}, stageCards: @Composable () -> Unit = {}) {
    val graph = LocalGraph.current
    val repo = graph.repo
    val nav = LocalNavigator.current
    val data by remember(repo) { 
        combine(repo.snapshot, repo.settings, repo.logs, repo.dao.nutrition()) { s, settings, logs, food ->
            TodayData(s, settings, logs, food.find { it.date == s.today } ?: NutritionLog(s.today))
        }
    }.collectAsStateWithLifecycle(null)
    val logger = rememberPeriodLogger()
    val scroll = rememberScrollState()
    Screen {
        val d = data ?: return@Screen
        TodayContent(
            d.snapshot, d.settings, d.logs, d.nutrition, LocalTime.now(repo.clock).hour, logger, reliefCard, stageCards, nav::go,
            scroll,
        ) { change -> graph.scope.launch { repo.updateNutrition(d.snapshot.today, change) } }
        StatusBarVeil { scroll.value > 0 }
    }
}

@Composable
private fun TodayContent(
    s: CycleSnapshot, settings: Settings, logs: List<DailyLog>, nutrition: NutritionLog, hour: Int, logger: PeriodLogger,
    reliefCard: @Composable () -> Unit, stageCards: @Composable () -> Unit, go: (Dest) -> Unit, scroll: ScrollState, onNutrition: ((NutritionLog) -> NutritionLog) -> Unit,
) {
    val mode = modeOf(s, settings)
    var preview by remember(s) { mutableStateOf<Int?>(null) }
    val gutter = Modifier.padding(horizontal = 24.dp)
    Column(Modifier.fillMaxSize().verticalScroll(scroll).safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(gutter.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Soft(s.today.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())).lowercase())
                Text(greeting(hour), Modifier.semantics { heading() }, style = Type.title)
            }
            RoundIcon(Icons.Rounded.PersonOutline, "Profile and privacy", { go(Dest.Profile) })
        }
        Hero(s, settings, logs, mode, preview) { preview = it }
        Spacer(Modifier.height(22.dp))
        PeriodRow(s, settings, mode, logger, go, gutter)
        Spacer(Modifier.height(32.dp))
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            reliefCard()
            insight(s, settings).let { InsightCard(it) { go(Dest.Library("phases")) } }
            if (showsHormones(mode, settings)) HormoneSection(s, settings, preview)
            stageCards()
            NourishCard(nutrition, settings.waterGoal, nutrientsFor(s.phase), onNutrition, { go(Dest.Care(CareTab.EAT)) }, Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(NavClearance))
    }
}

/** The typical curve only makes sense beside a natural cycle with a known day, and never for teens. */
internal fun showsHormones(mode: Mode, settings: Settings) = settings.stage != LifeStage.TEEN && (mode == Mode.CYCLE || mode == Mode.LATE)

@Composable
private fun Hero(s: CycleSnapshot, settings: Settings, logs: List<DailyLog>, mode: Mode, preview: Int?, onPreview: (Int?) -> Unit) {
    val ring = remember(s, settings, logs) { ringContent(s, settings, logs) }
    val look = outlook(s, settings)
    val phase = if (mode == Mode.CYCLE || mode == Mode.LATE) s.day(s.current!!.start.plusDays((preview ?: s.cycleDay!!) - 1L)).phase else null
    Box(contentAlignment = Alignment.Center) {
        CycleOrb(ring, orbText(s, settings, preview), phase, preview, onPreview, orbDescription(s, settings, look), Modifier.padding(horizontal = 24.dp, vertical = 10.dp))
        if (mode == Mode.EMPTY) Text("your cycle\nstarts here", style = Type.title, textAlign = TextAlign.Center)
    }
    Column(Modifier.padding(horizontal = 32.dp).widthIn(max = 360.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(look.headline, style = Type.title.copy(fontSize = Type.heading.fontSize * 1.14f, lineHeight = Type.heading.lineHeight * 1.14f), textAlign = TextAlign.Center)
        if (look.detail != null) Text(look.detail, style = Type.body, color = Fyp.colors.textSoft, textAlign = TextAlign.Center)
        if (ring is RingContent.Week) Soft("each dot is a day this past week, filled when you logged.", align = TextAlign.Center)
        if (isFirstGuess(s, settings)) Soft("a first guess. it sharpens with each period you log.", align = TextAlign.Center)
    }
}

internal fun ringContent(s: CycleSnapshot, settings: Settings, logs: List<DailyLog>): RingContent = when (modeOf(s, settings)) {
    Mode.EMPTY -> RingContent.Dormant(settings.typicalCycleLength)
    Mode.NO_BLEEDING -> RingContent.Week(lastWeek(s.today, logs))
    Mode.PREGNANCY -> gestation(settings.pregnancyLmp, s.today)?.let { (w, d) -> RingContent.Progress((w * 7 + d) / 280f) } ?: RingContent.Week(lastWeek(s.today, logs))
    Mode.CYCLE, Mode.LATE -> RingContent.Days(s.ringLength, s.cycleDay!!, ringArcs(s))
}

internal fun orbDescription(s: CycleSnapshot, settings: Settings, look: Outlook): String {
    val lead = when (modeOf(s, settings)) {
        Mode.CYCLE, Mode.LATE -> "Cycle day ${s.cycleDay} of about ${s.ringLength}. Adjust to look at another day."
        Mode.PREGNANCY -> gestation(settings.pregnancyLmp, s.today)?.let { (w, d) -> "Week $w and ${d.days()}." } ?: "Today."
        else -> "Today."
    }
    return listOfNotNull(lead, look.headline, look.detail).joinToString(" ")
}

@Composable
private fun PeriodRow(s: CycleSnapshot, settings: Settings, mode: Mode, logger: PeriodLogger, go: (Dest) -> Unit, modifier: Modifier) {
    val haptic = rememberSoftHaptic()
    val button = periodButton(s, settings)
    val wide = Modifier.widthIn(min = 232.dp)
    Column(modifier.widthIn(max = 380.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (button == null) PillButton("log how you feel", { go(Dest.QuickLog(s.today)) }, wide)
        else PillButton(button.action.label, {
            haptic()
            when (button.action) {
                PeriodAction.START -> logger.edit(Edit.START, s.today)
                PeriodAction.END -> logger.edit(Edit.END, s.today)
                PeriodAction.REOPEN -> logger.edit(Edit.REOPEN, s.today)
                PeriodAction.LOG_BLEEDING -> go(Dest.QuickLog(s.today))
            }
        }, wide, if (button.strong) ButtonKind.PRIMARY else ButtonKind.SOFT)
        if (mode == Mode.EMPTY) PillButton("it started earlier", { go(Dest.Calendar) }, kind = ButtonKind.QUIET)
        ReceiptStrip(logger, s.today, Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun InsightCard(i: Insight, onClick: () -> Unit) {
    val c = Fyp.colors
    SoftCard(onClick = onClick, tint = c.phase.aura.copy(alpha = if (c.isDark) .8f else .75f), padding = 24.dp) {
        Text(i.title, Modifier.semantics { heading() }, style = Type.title.copy(fontSize = Type.heading.fontSize * 1.2f, lineHeight = Type.heading.lineHeight * 1.2f), color = c.phase.ink)
        Text(i.body, style = Type.body)
        Text("read more", style = Type.label, color = c.phase.ink)
    }
}

@Composable
private fun HormoneSection(s: CycleSnapshot, settings: Settings, preview: Int?) {
    val span = s.current ?: return
    val length = s.forecast?.let { between(span.start, it.nextPeriod) }?.coerceAtLeast(8) ?: s.stats.roundedLength
    val day = (preview ?: s.cycleDay)?.takeIf { it <= length }
    SoftCard {
        Heading("what hormones often do")
        Soft("typical pattern, not a measurement")
        HormoneCurve(length, between(span.start, span.ovulation) + 1, day, preview != null && preview != s.cycleDay)
        when {
            settings.stage == LifeStage.MENOPAUSE -> Soft("in this stage real levels often swing more than this.")
            day == null -> Soft("this cycle has run past the usual pattern, so there's no marker for today.")
        }
    }
}
