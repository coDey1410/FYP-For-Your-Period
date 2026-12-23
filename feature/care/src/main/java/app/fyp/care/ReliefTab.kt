// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.*
import app.fyp.core.data.*
import app.fyp.core.design.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import java.time.LocalDate

internal data class ReliefUi(
    val today: LocalDate, val log: DailyLog, val stage: LifeStage, val helped: List<Helped>, val ratedCount: Int, val dismissed: Boolean, val heat: HeatRun?,
) { val pain: Int get() = log.pain ?: 0 }

internal fun reliefUi(repo: FypRepository): Flow<ReliefUi> {
    val store = CareStore(repo)
    val history = combine(repo.dao.relief(), repo.dao.workouts(), ::rated)
    return repo.todayFlow.flatMapLatest { today ->
        combine(repo.log(today), repo.settings, history, store.row(CareStore.PROMPT_DISMISSED), store.heat) { log, s, rated, gone, heat ->
            ReliefUi(today, log, s.stage, effectiveness(rated), rated.size, gone == today.toString(), heat)
        }
    }
}

@Composable
private fun rememberReliefUi(): ReliefUi? {
    val repo = LocalGraph.current.repo
    return remember(repo) { reliefUi(repo) }.collectAsStateWithLifecycle(null).value
}

internal fun ReliefType.dest(): Dest = when (this) {
    ReliefType.BREATHING -> Dest.Breathing; ReliefType.HEAT -> Dest.HeatTimer
    ReliefType.MASSAGE -> Dest.ReliefGuide(Guides.MASSAGE); ReliefType.REST -> Dest.ReliefGuide(Guides.SAVASANA)
    ReliefType.STRETCH -> Dest.Care(CareTab.MOVE)
}
private val ReliefType.action get() = when (this) {
    ReliefType.BREATHING -> "breathe with me"; ReliefType.HEAT -> "start a heat timer"; ReliefType.MASSAGE -> "try a belly massage"
    ReliefType.REST -> "lie back and rest"; ReliefType.STRETCH -> "find a gentle stretch"
}
private val ReliefType.short get() = when (this) {
    ReliefType.BREATHING -> "breathe"; ReliefType.HEAT -> "heat"; ReliefType.MASSAGE -> "massage"; ReliefType.REST -> "rest"; ReliefType.STRETCH -> "stretch"
}
private val ReliefType.opening get() = when (this) {
    ReliefType.BREATHING -> "Slow breathing"; ReliefType.HEAT -> "Heat"; ReliefType.MASSAGE -> "Massage"; ReliefType.REST -> "Resting"; ReliefType.STRETCH -> "Stretching"
}
internal val ReliefType.icon: ImageVector get() = when (this) {
    ReliefType.BREATHING -> Icons.Rounded.Air; ReliefType.HEAT -> Icons.Rounded.LocalFireDepartment; ReliefType.MASSAGE -> Icons.Rounded.BackHand
    ReliefType.REST -> Icons.Rounded.SelfImprovement; ReliefType.STRETCH -> Icons.Rounded.AccessibilityNew
}

/** "Need relief right now?" card for Today. Emits nothing unless today's pain is 4 or more. */
@Composable fun ReliefPrompt() {
    val ui = rememberReliefUi() ?: return
    val graph = LocalGraph.current; val nav = LocalNavigator.current
    AnimatedVisibility(ui.pain >= RELIEF_THRESHOLD && !ui.dismissed, enter = fadeIn(Motion.soft()), exit = fadeOut(Motion.soft()) + shrinkVertically(Motion.soft())) {
        ReliefPromptCard(ui, { nav.go(it.dest()) }) { graph.scope.launch { CareStore(graph.repo).put(CareStore.PROMPT_DISMISSED, ui.today.toString()) } }
    }
}

@Composable
private fun ReliefPromptCard(ui: ReliefUi, onPick: (ReliefType) -> Unit, onDismiss: () -> Unit) {
    val c = Fyp.colors
    val picks = suggestions(ui.helped, ui.log.painAreas, ui.pain, ui.stage)
    val first = picks.first()
    SoftCard(tint = c.menstrual.aura) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Heading("Need relief right now?")
                Text(first.helped?.let { "${it.type.opening} has eased things by about ${oneDecimal(it.drop)} ${if (oneDecimal(it.drop) == "1") "point" else "points"} for you before." }
                    ?: "You logged ${ui.pain}/10. Here's something soft to start with.", style = Type.body)
            }
            RoundIcon(Icons.Rounded.Close, "Hide for today", onDismiss, filled = false)
        }
        SafetyLine(ui)
        PillButton(first.type.action, { onPick(first.type) }, Modifier.fillMaxWidth(), icon = first.type.icon)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            picks.drop(1).forEach { s ->
                Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).background(c.canvas.copy(alpha = if (c.isDark) .4f else .7f))
                    .clickable(role = Role.Button, onClickLabel = s.type.action) { onPick(s.type) }.padding(horizontal = 12.dp),
                    Arrangement.Center, Alignment.CenterVertically) {
                    Icon(s.type.icon, null, Modifier.size(18.dp), tint = c.text); Spacer(Modifier.width(8.dp))
                    Text(s.type.short, style = Type.label)
                }
            }
        }
    }
}

/** Strong pain, and any notable pain in pregnancy, deserves more than a breathing exercise. */
@Composable
private fun SafetyLine(ui: ReliefUi) {
    val text = when {
        ui.pain < RELIEF_THRESHOLD -> return
        ui.stage == LifeStage.PREGNANCY -> "In pregnancy, new or strong pain is worth a call to your midwife or doctor today."
        ui.pain >= 8 -> "If this is sudden, new, or stronger than your usual, please get medical help rather than waiting it out."
        else -> return
    }
    Text(text, style = Type.small, color = Fyp.colors.text)
}

/** Tab body, placed inside a scrolling column with 16dp spacing. */
@Composable fun ReliefTab() {
    val ui = rememberReliefUi() ?: return
    val nav = LocalNavigator.current; val c = Fyp.colors
    val pregnant = ui.stage == LifeStage.PREGNANCY
    val best = ui.helped.firstOrNull { it.drop >= .5 }?.type
    if (ui.heat != null) HeatStatus(ui.heat) { nav.go(Dest.HeatTimer) }
    if (pregnant) Notice("Heat on your bump, belly massage and lying flat later on are best checked with your midwife or doctor first. Breathing is a gentle place to start.", title = "while you're pregnant")
    SafetyLine(ui)
    BreatheHero(best == ReliefType.BREATHING) { nav.go(Dest.Breathing) }
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile("heat timer", "15 to 30 minutes, with a nudge to stop", ReliefType.HEAT.icon, c.menstrual.aura, c.menstrual.ink, best == ReliefType.HEAT, Modifier.weight(1f)) { nav.go(Dest.HeatTimer) }
        Tile("stretch", "slow moves for hips and lower back", ReliefType.STRETCH.icon, c.follicular.aura, c.follicular.ink, best == ReliefType.STRETCH, Modifier.weight(1f)) { nav.go(Dest.Care(CareTab.MOVE)) }
    }
    val guides = Guides.all.filter { !pregnant || it.type != ReliefType.MASSAGE }
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { Heading("a minute of rest"); Soft("short guides, nothing to learn first") }
    guides.forEach { g -> GuideCard(g) { nav.go(Dest.ReliefGuide(g.id)) } }
    WhatWorks(ui.helped, ui.ratedCount)
}

@Composable
private fun BestTag() = Text("helps you most", Modifier.clip(CircleShape).background(Fyp.colors.canvas.copy(alpha = .75f)).padding(horizontal = 10.dp, vertical = 4.dp), style = Type.small)

@Composable
private fun BreatheHero(best: Boolean, onClick: () -> Unit) {
    val c = Fyp.colors; val breath by rememberBreath(9000)
    Box(Modifier.fillMaxWidth().heightIn(min = 172.dp).clip(CardShape).background(c.phase.aura).clickable(role = Role.Button, onClick = onClick)) {
        Canvas(Modifier.matchParentSize()) {
            val center = Offset(size.width * .82f, size.height * .46f); val r = size.height * (.40f + .05f * breath)
            listOf(1.55f to .14f, 1.2f to .2f, .85f to .34f).forEach { (m, a) -> drawCircle(Brush.radialGradient(listOf(c.phase.accent.copy(alpha = a), c.phase.accent.copy(alpha = a * .45f)), center, r * m), r * m, center) }
        }
        Column(Modifier.fillMaxWidth(.68f).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (best) BestTag()
            Text("breathe with me", style = Type.title)
            Text("four in, four held, six out. slow enough to unclench.", style = Type.body)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("from 1 minute", style = Type.label, color = c.phase.ink); Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(18.dp), tint = c.phase.ink)
            }
        }
    }
}

@Composable
private fun Tile(title: String, detail: String, icon: ImageVector, tint: androidx.compose.ui.graphics.Color, ink: androidx.compose.ui.graphics.Color, best: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.fillMaxHeight().clip(CardShape).background(tint).clickable(role = Role.Button, onClick = onClick).padding(18.dp)) {
        Icon(icon, null, Modifier.size(28.dp), tint = ink)
        Spacer(Modifier.weight(1f).heightIn(min = 22.dp))
        if (best) { BestTag(); Spacer(Modifier.height(6.dp)) }
        Text(title, style = Type.heading)
        Text(detail, style = Type.small, color = Fyp.colors.text.copy(alpha = .8f))
    }
}

@Composable
private fun GuideCard(g: Guide, onClick: () -> Unit) = SoftCard(onClick = onClick, padding = 14.dp) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.width(132.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(Radius.inner)).background(Fyp.colors.input)) { GuideArt(g.id, null) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(g.title, style = Type.heading); Soft(g.blurb); Soft("${g.seconds} seconds")
        }
    }
}

@Composable
private fun HeatStatus(run: HeatRun, onClick: () -> Unit) {
    val left by rememberHeatLeft(run)
    SoftCard(onClick = onClick, tint = Fyp.colors.menstrual.aura) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (left > 0) "heat timer running" else "your heat timer is done", style = Type.heading)
                Soft(if (left > 0) "tap to see or stop it" else "tap to say how it went")
            }
            if (left > 0) Text(clockText(left), style = Type.title)
        }
    }
}

@Composable
private fun WhatWorks(helped: List<Helped>, ratedCount: Int) {
    val c = Fyp.colors
    SoftCard {
        Heading("what works for you")
        if (helped.isEmpty()) {
            Text(if (ratedCount == 0) "After a session we ask how the pain is. Once you've rated the same thing twice, you'll see here how much it tends to help."
                else "$ratedCount rated so far. Try the same thing once more and a pattern can start to show.", style = Type.body, color = c.textSoft)
            return@SoftCard
        }
        Soft("average pain before and after")
        helped.forEach { h -> HelpedRow(h) }
        Soft("From your own check-ins. Pain also shifts by itself, so read this as a hint.")
    }
}

@Composable
private fun HelpedRow(h: Helped) {
    val c = Fyp.colors
    Column(Modifier.padding(vertical = 6.dp).semantics(mergeDescendants = true) { contentDescription = "${h.type.label}, ${h.sessions} sessions, average pain from ${oneDecimal(h.before)} to ${oneDecimal(h.after)}" }) {
        Row(Modifier.clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
            Text(h.type.label, style = Type.bodyStrong); Soft("  ${h.sessions} sessions", Modifier.weight(1f))
            Text("${oneDecimal(h.before)} → ${oneDecimal(h.after)}", style = Type.label)
        }
        Canvas(Modifier.fillMaxWidth().padding(top = 8.dp).height(16.dp)) {
            val y = size.height / 2; val pad = 7.dp.toPx(); fun x(v: Double) = pad + (size.width - 2 * pad) * (v / 10).toFloat()
            drawLine(c.input, Offset(pad, y), Offset(size.width - pad, y), 6.dp.toPx(), StrokeCap.Round)
            val tone = if (h.drop > 0) c.follicular.accent else c.textSoft
            drawLine(tone.copy(alpha = .55f), Offset(x(h.before), y), Offset(x(h.after), y), 6.dp.toPx(), StrokeCap.Round)
            // Hollow is before, solid is after.
            drawCircle(c.canvas, 6.dp.toPx(), Offset(x(h.before), y)); drawCircle(c.alert, 5.dp.toPx(), Offset(x(h.before), y), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            drawCircle(tone, 7.dp.toPx(), Offset(x(h.after), y))
        }
    }
}
