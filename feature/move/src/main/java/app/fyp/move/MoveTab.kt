// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.*
import app.fyp.core.data.LifeStage
import app.fyp.core.data.WorkoutSession
import app.fyp.core.design.*
import app.fyp.core.engine.Phase
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest

internal data class MoveState(val stage: LifeStage, val phase: Phase?, val pain: Int?, val recent: List<WorkoutSession>)

/** Tab body, placed inside a scrolling column with 16dp spacing. */
@Composable fun MoveTab() {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val control = remember(graph) { SessionControl.of(graph) }
    val session by control.session.collectAsStateWithLifecycle()
    val state by remember(graph) {
        val pain = graph.repo.todayFlow.flatMapLatest { graph.repo.log(it) }
        combine(graph.repo.settings, graph.repo.snapshot, pain, graph.repo.dao.workouts()) { s, snap, log, rows -> MoveState(s.stage, snap.phase, log.pain, rows) }
    }.collectAsStateWithLifecycle(null)
    state?.let { MoveContent(it, session?.takeIf { s -> s.stage != Stage.DONE }) { r -> nav.go(Dest.Player(r)) } }
    HealthConnectSetting()
}

@Composable
internal fun MoveContent(state: MoveState, live: Session?, open: (String) -> Unit) {
    val c = Fyp.colors
    live?.let { s ->
        val routine = Catalog.routine(s.routineId) ?: return@let
        SoftCard(onClick = { open(routine.id) }, tint = c.phase.aura) {
            Text(if (s.running) "still going" else "waiting for you", style = Type.label, color = c.phase.ink)
            Heading(routine.title)
            Soft("exercise ${s.index + 1} of ${s.beats.size} · tap to ${if (s.running) "return" else "pick it up again"}")
        }
    }
    val suggestion = suggest(state.phase, state.pain, state.stage)
    if (suggestion == null) {
        Notice("Bodies change a lot in pregnancy, so we don't suggest routines here. Your midwife or doctor can tell you which movement is right for you. Slow breathing and an easy walk are below, if they've said that's fine.", title = "moving while pregnant")
        Catalog.library(state.stage).forEach { RoutineRow(it) { open(it.id) } }
    } else {
        Lead(suggestion, live == null) { open(suggestion.lead.id) }
        // Side by side and equally tall, however long the titles are.
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            suggestion.others.forEach { r ->
                SoftCard(Modifier.weight(1f).fillMaxHeight(), { open(r.id) }, padding = 0.dp) {
                    Stage(r, Modifier.fillMaxWidth().height(104.dp))
                    Column(Modifier.padding(start = 16.dp, end = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(r.title, style = Type.bodyStrong); Soft("${r.minutes} min")
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Heading("all sessions")
        var goal by rememberSaveable { mutableStateOf<Goal?>(suggestion.lead.goal) }
        PillGroup(Goal.entries, goal, { it.label }, { goal = it })
        Column { Catalog.library(state.stage).filter { goal == null || it.goal == goal }.forEachIndexed { i, r ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 100.dp), color = c.hairline)
            RoutineRow(r) { open(r.id) }
        } }
    }
    Spacer(Modifier.height(8.dp))
    Heading("lately")
    if (state.recent.isEmpty()) Soft("finish a session and it will appear here, with how it changed your pain if you tell us.")
    else SoftCard { state.recent.take(4).forEach { RecentRow(it) } }
}

@Composable
private fun Lead(s: Suggestion, primary: Boolean, open: () -> Unit) {
    SoftCard(onClick = open, padding = 0.dp) {
        Stage(s.lead, Modifier.fillMaxWidth().height(210.dp), still = false)
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("for today · ${s.lead.minutes} min", style = Type.label, color = Fyp.colors.phase.ink)
            Text(s.lead.title, style = Type.title)
            Text(s.why, style = Type.body, color = Fyp.colors.textSoft)
            PillButton("take a look", open, Modifier.fillMaxWidth().padding(top = 4.dp), if (primary) ButtonKind.PRIMARY else ButtonKind.SOFT)
        }
    }
}

/** The routine's cover shape on a stage in [phase]'s colours, or today's. */
@Composable
private fun Stage(r: Routine, modifier: Modifier, still: Boolean = true, phase: Phase? = null) {
    val c = Fyp.colors
    val own = remember(c, phase) { if (phase == null) c else c.copy(phase = c.of(phase)) }
    CompositionLocalProvider(LocalFypColors provides own) {
        Box(modifier.background(own.phase.aura)) { Avatar(r.cover, Modifier.fillMaxSize().padding(if (still) 5.dp else 12.dp), still = still) }
    }
}

@Composable
private fun RoutineRow(r: Routine, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.inner)).clickable(role = Role.Button, onClick = open).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Stage(r, Modifier.size(width = 84.dp, height = 72.dp).clip(RoundedCornerShape(Radius.inner)), phase = r.phases.firstOrNull())
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) { Text(r.title, style = Type.bodyStrong); Soft(r.line) }
        Text("${r.minutes} min", style = Type.label, color = Fyp.colors.textSoft)
    }
}

internal fun painChange(before: Int?, after: Int?): String? = when {
    before == null || after == null -> null
    before == after -> "pain stayed at $after"
    else -> "pain $before → $after"
}

@Composable
private fun RecentRow(w: WorkoutSession) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(w.routineTitle, style = Type.bodyStrong)
            Soft(listOfNotNull(w.date.pretty(), painChange(w.painBefore, w.painAfter)).joinToString(" · "))
        }
        Text(clockText(w.totalDurationSeconds), style = Type.label, color = Fyp.colors.textSoft)
    }
}
