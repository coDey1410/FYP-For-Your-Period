// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.fyp.core.LocalGraph
import app.fyp.core.design.*
import kotlinx.coroutines.launch
import java.time.LocalDate

internal val CYCLE_LENGTHS = 15..60
internal val PERIOD_LENGTHS = 1..14

/** Shown until Settings.onboarded is true. Finishes by setting it. */
@Composable
fun OnboardingScreen() {
    val graph = LocalGraph.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    var restoring by rememberSaveable { mutableStateOf(false) }
    var lastStart by rememberSaveable { mutableStateOf<String?>(null) }
    var unsure by rememberSaveable { mutableStateOf(false) }
    var length by rememberSaveable { mutableIntStateOf(28) }
    var understood by rememberSaveable { mutableStateOf(false) }
    var settingPin by rememberSaveable { mutableStateOf(false) }
    // Restoring marks the app as onboarded, and the shell takes over from there.
    if (restoring) return RestoreView({ restoring = false }, {})
    if (settingPin) return SubPage("app lock", { settingPin = false }) { PinSetup { finish(graph, lastStart, length) } }
    BackHandler(step > 0) { step-- }

    val today = graph.repo.today()
    val reduce = LocalReduceMotion.current
    Screen {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp).clearAndSetSemantics { contentDescription = "Step ${step + 1} of 4" }, Arrangement.spacedBy(6.dp)) {
                repeat(4) { Box(Modifier.width(if (it == step) 28.dp else 8.dp).height(8.dp).clip(CircleShape).background(if (it <= step) Fyp.colors.phase.ink else Fyp.colors.hairline)) }
            }
            AnimatedContent(step, Modifier.weight(1f).fillMaxWidth(), transitionSpec = { (if (reduce) fadeIn(Motion.soft(1)) else fadeIn(Motion.soft(Motion.LONG))) togetherWith fadeOut(Motion.soft(if (reduce) 1 else 250)) }, label = "step") { at ->
                val scroll = rememberScrollState()
                // On short screens the second question starts below the fold: bring it up once the first is answered.
                if (at == 1) LaunchedEffect(lastStart, unsure) { if (lastStart != null || unsure) scroll.animateScrollTo(scroll.maxValue, Motion.soft(if (reduce) 1 else Motion.LONG)) }
                val more by animateFloatAsState(if (scroll.canScrollForward) 1f else 0f, Motion.soft(), label = "more")
                val canvas = Fyp.colors.canvas
                Column(Modifier.fillMaxSize().drawWithContent {
                    drawContent()
                    val h = 56.dp.toPx()
                    drawRect(Brush.verticalGradient(listOf(canvas.copy(alpha = 0f), canvas), size.height - h, size.height), Offset(0f, size.height - h), alpha = more)
                }.verticalScroll(scroll).padding(vertical = 24.dp), if (at == 0 || at == 3) Arrangement.Center else Arrangement.Top) {
                    when (at) {
                        0 -> Welcome()
                        1 -> Dates(today, lastStart?.let(LocalDate::parse), unsure, length, { lastStart = it.toString(); unsure = false }, { unsure = it; if (it) lastStart = null }, { length = it })
                        2 -> Medical(understood) { understood = it }
                        else -> LockOffer()
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(4.dp)) {
                when (step) {
                    0 -> { PillButton("let's begin", { step = 1 }, Modifier.fillMaxWidth()); PillButton("i have a backup", { restoring = true }, Modifier.fillMaxWidth(), ButtonKind.QUIET) }
                    1 -> PillButton("continue", { step = 2 }, Modifier.fillMaxWidth(), enabled = lastStart != null || unsure)
                    2 -> PillButton("continue", { step = 3 }, Modifier.fillMaxWidth(), enabled = understood)
                    else -> { PillButton("set a pin", { settingPin = true }, Modifier.fillMaxWidth()); PillButton("not now", { finish(graph, lastStart, length) }, Modifier.fillMaxWidth(), ButtonKind.QUIET) }
                }
            }
        }
    }
}

private fun finish(graph: app.fyp.core.AppGraph, lastStart: String?, length: Int) {
    // Outlives this screen, which disappears the moment onboarded turns true.
    graph.scope.launch {
        lastStart?.let { graph.repo.startPeriod(LocalDate.parse(it)) }
        graph.repo.updateSettings { it.copy(typicalCycleLength = length, onboarded = true) }
    }
}

@Composable
private fun Welcome() {
    Text("a quiet place\nfor your cycle", Modifier.semantics { heading() }, style = Type.display.copy(fontSize = Type.display.fontSize * .72f, lineHeight = Type.display.lineHeight * .76f))
    Spacer(Modifier.height(20.dp))
    Text("no account and no email. what you write is encrypted and stays on this phone.", style = Type.body.copy(fontSize = Type.body.fontSize * 1.13f, lineHeight = Type.body.lineHeight * 1.15f))
    Spacer(Modifier.height(12.dp))
    Text("two small questions, then it's yours.", style = Type.body, color = Fyp.colors.textSoft)
}

@Composable
private fun Dates(today: LocalDate, start: LocalDate?, unsure: Boolean, length: Int, onStart: (LocalDate) -> Unit, onUnsure: (Boolean) -> Unit, onLength: (Int) -> Unit) {
    Text("when did your last period start?", Modifier.semantics { heading() }, style = Type.title)
    Spacer(Modifier.height(16.dp))
    SoftCard(padding = 16.dp) { MonthPicker(start, today, today.minusYears(1)..today, onStart) }
    Spacer(Modifier.height(12.dp))
    Pill("i'm not sure", unsure, { onUnsure(!unsure) })
    if (unsure) { Spacer(Modifier.height(8.dp)); Soft("that's fine. estimates will appear once you log a first day.") }
    Spacer(Modifier.height(28.dp))
    Text("and how long is a usual cycle?", Modifier.semantics { heading() }, style = Type.heading)
    Soft("from the first day of one period to the first day of the next")
    Spacer(Modifier.height(12.dp))
    LengthStepper("cycle length", length, CYCLE_LENGTHS, onLength)
    Spacer(Modifier.height(12.dp))
    Soft("not sure? leave it at 28. it adjusts as you log.")
}

@Composable
internal fun LengthStepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(Icons.Rounded.Remove, "Shorter $label", { if (value > range.first) onChange(value - 1) })
        Text(value.days(), Modifier.weight(1f).semantics { contentDescription = "$label: ${value.days()}"; liveRegion = LiveRegionMode.Polite }, style = Type.title, textAlign = TextAlign.Center)
        RoundIcon(Icons.Rounded.Add, "Longer $label", { if (value < range.last) onChange(value + 1) })
    }
}

@Composable
private fun Medical(understood: Boolean, onChange: (Boolean) -> Unit) {
    Text("what this is, and isn't", Modifier.semantics { heading() }, style = Type.title)
    Spacer(Modifier.height(16.dp))
    Text("this is a wellness diary. it helps you notice patterns and gives estimates from what you log.", style = Type.body)
    Spacer(Modifier.height(12.dp))
    Text("it is not contraception, and it can't diagnose anything. dates can be wrong, so please don't rely on them to prevent or plan a pregnancy.", style = Type.body)
    Spacer(Modifier.height(12.dp))
    Text("if something worries you, or pain is hard to live with, it's worth talking to a doctor, whatever the app says.", style = Type.body)
    Spacer(Modifier.height(20.dp))
    SoftCard { CheckRow("i understand", understood, onChange) }
}

@Composable
private fun LockOffer() {
    Text("would you like\na lock?", Modifier.semantics { heading() }, style = Type.display.copy(fontSize = Type.display.fontSize * .72f, lineHeight = Type.display.lineHeight * .76f))
    Spacer(Modifier.height(20.dp))
    Text("a six-digit pin just for this app, separate from your phone's. you can add one later in privacy, with fingerprint too.", style = Type.body)
}
