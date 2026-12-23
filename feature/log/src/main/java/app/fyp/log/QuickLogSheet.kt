// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.log

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.Dest
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.data.Mood
import app.fyp.core.data.NutritionLog
import app.fyp.core.design.*
import java.time.LocalDate

/** Contents of the bottom sheet. The app module supplies the sheet itself. */
@Composable
fun QuickLogSheet(date: LocalDate?, onDone: () -> Unit) {
    val graph = LocalGraph.current; val nav = LocalNavigator.current
    val snapshot = graph.repo.snapshot.collectAsStateWithLifecycle(null).value
    val settings = graph.repo.settings.collectAsStateWithLifecycle(null).value
    val rows by graph.repo.cycles.collectAsStateWithLifecycle(emptyList())
    val day = logDay(date, snapshot?.today ?: graph.repo.today())
    val editor = rememberDayEditor(graph, day)
    val log = editor.log; val food = editor.food
    // Holds the sheet's height for the moment it takes to load.
    if (snapshot == null || settings == null || log == null || food == null) { Box(Modifier.fillMaxWidth().height(560.dp)); return }
    val sections = LogSections.of(settings)

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (day == snapshot.today) "how's today?" else dayTitle(day, snapshot.today), Modifier.semantics { heading() }, style = Type.title)
                Soft("each tap saves itself")
            }
            SavedMark(editor.saved)
        }
        if (sections.bleeding) {
            PeriodSection(editor, snapshot, rows, log.flow)
            FlowScale(log.flow, { f -> editor.edit { it.copy(flow = f) } })
        }
        PainSlider(log.pain, { v -> editor.edit { it.copy(pain = v) } })
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Label("mood")
            PillGroup(Mood.entries, log.mood, { it.label }, { m -> editor.edit { it.copy(mood = m) } })
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Label("water and good things")
            Water(food.water, settings.waterGoal) { by -> editor.editFood { it.copy(water = (it.water + by).coerceIn(0, 30)) } }
            Wrap {
                TapCount("iron", food.iron) { v -> editor.bump(v - food.iron) { d -> copy(iron = (iron + d).coerceIn(0, 20)) } }
                TapCount("magnesium", food.magnesium) { v -> editor.bump(v - food.magnesium) { d -> copy(magnesium = (magnesium + d).coerceIn(0, 20)) } }
                TapCount("omega-3", food.omega3) { v -> editor.bump(v - food.omega3) { d -> copy(omega3 = (omega3 + d).coerceIn(0, 20)) } }
                TapCount("protein", food.protein) { v -> editor.bump(v - food.protein) { d -> copy(protein = (protein + d).coerceIn(0, 20)) } }
                TapCount("fibre", food.fiber) { v -> editor.bump(v - food.fiber) { d -> copy(fiber = (fiber + d).coerceIn(0, 20)) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("add more detail", { nav.go(Dest.DetailedLog(day)); onDone() }, Modifier.weight(1f), ButtonKind.SOFT)
            PillButton("done", onDone)
        }
    }
}

/** Counts are changed by difference, so a tap here never undoes one made on another screen. */
private fun DayEditor.bump(by: Int, change: NutritionLog.(Int) -> NutritionLog) = editFood { it.change(by) }

/** A row of glasses: tap anywhere to fill the next one. */
@Composable
private fun Water(value: Int, goal: Int, onChange: (Int) -> Unit) {
    val c = Fyp.colors; val haptic = rememberSoftHaptic()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(Radius.inner)).background(c.input).clickable(role = Role.Button, onClickLabel = "add a glass of water") { haptic(); onChange(1) }
            .semantics(mergeDescendants = true) { stateDescription = "$value of $goal glasses" }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(goal.coerceIn(1, 12)) { i ->
                    Box(Modifier.weight(1f, fill = false).widthIn(max = 18.dp).fillMaxWidth().height(26.dp).clip(RoundedCornerShape(3.dp, 3.dp, 7.dp, 7.dp))
                        .border(1.5.dp, c.follicular.accent, RoundedCornerShape(3.dp, 3.dp, 7.dp, 7.dp)), Alignment.BottomCenter) {
                        if (i < value) Box(Modifier.fillMaxWidth().fillMaxHeight(.78f).background(c.follicular.accent))
                    }
                }
            }
            Text("$value of $goal", Modifier.padding(start = 12.dp), style = Type.label)
        }
        if (value > 0) RoundIcon(Icons.Rounded.Remove, "one glass less", { haptic(); onChange(-1) })
    }
}
