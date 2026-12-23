// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import android.Manifest
import android.os.Build
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.*
import app.fyp.core.data.LifeStage
import app.fyp.core.data.ReliefType
import app.fyp.core.design.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date

@Composable
private fun rememberStage(): LifeStage? {
    val repo = LocalGraph.current.repo
    return remember(repo) { repo.settings }.collectAsStateWithLifecycle(null).value?.stage
}

@Composable
private fun rateSession(s: CareSession): (Int?) -> Unit {
    val graph = LocalGraph.current
    return { v -> val id = s.reliefId; if (v != null && id != null) graph.scope.launch { graph.repo.setReliefPainAfter(id, v) }; s.rate(v) }
}

// ---- Breathing ----

@Composable fun BreathingScreen() {
    val graph = LocalGraph.current; val nav = LocalNavigator.current
    val s = rememberCareSession("breathing")
    var length by rememberSaveable { mutableStateOf(BreathLength.MEDIUM) }
    val log = todayLog()
    RunSession(s, ReliefType.BREATHING, length.seconds)
    val leave = { if (!s.active || !s.end()) nav.back() }
    BackHandler(s.active) { leave() }

    val breath = breathAt(s.elapsedMs)
    val firm = rememberFirmHaptic(); val soft = rememberSoftHaptic()
    // Firm to start moving air, light to pause, so it can be followed with eyes closed.
    LaunchedEffect(breath.step, breath.round, s.stage) { if (s.stage == Stage.RUNNING) if (breath.step == BreathStep.HOLD) soft() else firm() }

    Screen {
        when (s.stage) {
            Stage.READY -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).safeDrawingPadding().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp)) { RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", leave) }
                BreathOrb(.5f, 310.dp) { Text("4 · 4 · 6", style = Type.title) }
                Text("belly breathing", Modifier.padding(top = 4.dp).semantics { heading() }, style = Type.title)
                Soft("Rest a hand low on your belly and let it rise as you breathe in. If holding feels like too much, skip it.", Modifier.padding(top = 8.dp, start = 16.dp, end = 16.dp), TextAlign.Center)
                Spacer(Modifier.height(24.dp))
                Segmented(BreathLength.entries, length, { it.label }, { length = it })
                Spacer(Modifier.height(16.dp))
                PainBefore(log, s.asked) { s.asked = it }
                Spacer(Modifier.height(16.dp))
                PillButton("begin", { s.start(graph.repo.clock.millis(), log?.pain) }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(24.dp))
            }
            Stage.RUNNING, Stage.PAUSED -> BreathingRun(breath, length.seconds - (s.elapsedMs / 1000).toInt(), s.stage == Stage.PAUSED, { s.togglePause() }) { leave() }
            else -> EndColumn { if (s.reliefId != null) SessionEnd((s.elapsedMs / 1000).toInt(), s.before, s.after, s.stage == Stage.RATED, rateSession(s), nav::back) }
        }
    }
}

@Composable
private fun EndColumn(content: @Composable () -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).safeDrawingPadding().padding(20.dp), Arrangement.Center, content = { content() })

@Composable
internal fun BreathingRun(breath: Breath, secondsLeft: Int, paused: Boolean, onPause: () -> Unit, onEnd: () -> Unit) {
    val reduce = LocalReduceMotion.current
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (paused) "paused" else "${clockText(secondsLeft)} left", Modifier.padding(top = 20.dp), style = Type.label, color = Fyp.colors.textSoft)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            BreathOrb(if (reduce) .55f else breath.fullness, minOf(maxWidth, maxHeight)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (paused) "resting" else breath.step.cue, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.title, textAlign = TextAlign.Center)
                    // Counted in text, so nothing depends on seeing the circle move.
                    if (!paused) Text("${breath.count}", Modifier.clearAndSetSemantics { }, style = if (reduce) Type.display else Type.heading)
                    if (reduce && !paused) Soft("of ${breath.step.seconds}")
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(if (paused) "carry on" else "pause", onPause, Modifier.weight(1f), ButtonKind.SOFT)
            PillButton("end here", onEnd, Modifier.weight(1f), ButtonKind.QUIET)
        }
    }
}

/** Soft rings that swell with [fullness], inside a [size] square. */
@Composable
internal fun BreathOrb(fullness: Float, size: Dp, content: @Composable () -> Unit) {
    val c = Fyp.colors
    Box(Modifier.size(size), Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val max = this.size.minDimension / 2; val r = max * (.46f + .34f * fullness)
            drawCircle(Brush.radialGradient(listOf(c.phase.accent.copy(alpha = .30f), c.phase.accent.copy(alpha = 0f)), center, max), max)
            listOf(1.22f to .10f, 1.1f to .16f).forEach { (m, a) -> drawCircle(c.phase.accent.copy(alpha = a), (r * m).coerceAtMost(max)) }
            drawCircle(Brush.radialGradient(listOf(c.phase.aura, androidx.compose.ui.graphics.lerp(c.phase.aura, c.phase.accent, if (c.isDark) .30f else .42f)), Offset(center.x, center.y - r * .25f), r * 1.35f), r)
        }
        content()
    }
}

// ---- Heat timer ----

/** Seconds left, refreshed while on screen. */
@Composable
internal fun rememberHeatLeft(run: HeatRun?): State<Int> {
    val context = LocalContext.current
    fun left() = run?.remainingSeconds(SystemClock.elapsedRealtime(), HeatTimer.boot(context)) ?: 0
    val state = remember(run) { mutableIntStateOf(left()) }
    LaunchedEffect(run) { while (run != null && state.intValue > 0) { delay(250); state.intValue = left() } }
    // The loop's delay does not count deep sleep, so correct it the moment we are back.
    LifecycleResumeEffect(run) { state.intValue = left(); onPauseOrDispose { } }
    return state
}

private data class Loaded(val run: HeatRun?)

@Composable fun HeatTimerScreen() {
    val graph = LocalGraph.current; val nav = LocalNavigator.current; val context = LocalContext.current.applicationContext
    val loaded = remember(graph) { CareStore(graph.repo).heat }.let { flow -> produceState<Loaded?>(null, flow) { flow.collect { value = Loaded(it) } } }.value
    val run = loaded?.run
    val stage = rememberStage(); val log = todayLog()
    val left by rememberHeatLeft(run)
    var minutes by rememberSaveable { mutableIntStateOf(20) }
    var asked by rememberSaveable { mutableStateOf<Int?>(null) }
    var end by rememberSaveable { mutableStateOf<List<Int?>?>(null) } // seconds, before, after
    val start = { graph.scope.launch { HeatTimer.start(context, graph.repo, minutes, log?.pain ?: asked) }; Unit }
    // Starts whatever the answer is: the timer does not depend on the permission.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { start() }
    // Covers a timer that ran out while the process was gone.
    LaunchedEffect(run, left == 0) { if (run != null && run.reliefId == null && left == 0) HeatTimer.finish(context, graph.repo) }

    Page("heat", "warm, not hot, and not for too long", nav::back) {
        val closed = end
        when {
            loaded == null || stage == null -> {}
            closed != null -> SessionEnd(closed[0]!!, closed[1], closed[2], true, {}, nav::back)
            run?.reliefId != null -> {
                val spent = produceState<Int?>(null, run) { value = graph.repo.dao.reliefNow().find { it.id == run.reliefId }?.durationSeconds ?: run.plannedSeconds }.value
                // Only once someone has really seen this. A composition stays alive behind a locked phone, and clearing the
                // alert from there would silence it the instant it is posted. The pause lets sound and vibration finish.
                val owner = LocalLifecycleOwner.current
                LaunchedEffect(run.reliefId, owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { delay(4_000); HeatTimer.cancelDone(context) } }
                if (spent != null) {
                    Notice("Take the pad off now and let your skin cool before using it again.")
                    SessionEnd(spent, run.painBefore, null, false, { v -> end = listOf(spent, run.painBefore, v); graph.scope.launch { HeatTimer.clear(context, graph.repo, v) } }, nav::back)
                }
            }
            run != null -> HeatRunning(run, left) { graph.scope.launch { HeatTimer.stop(context, graph.repo) } }
            else -> {
                HeatDial(1f, minutes / 30f) { Text("$minutes", style = Type.display); Soft("minutes") }
                Segmented(HEAT_MINUTES, minutes, { "$it min" }, { minutes = it })
                PainBefore(log, asked) { asked = it }
                PillButton("start", { if (Build.VERSION.SDK_INT >= 33 && !HeatTimer.canNotify(context)) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else start() }, Modifier.fillMaxWidth())
                Soft("We'll send a quiet \"your timer is done\", even with your screen off.", Modifier.fillMaxWidth(), TextAlign.Center)
                if (stage == LifeStage.PREGNANCY) Notice("Ask your midwife or doctor before using heat, keep it off your bump, and stop if you feel hot or unwell.", title = "while you're pregnant")
                SkinNotes()
            }
        }
    }
}

@Composable
private fun SkinNotes() = SoftCard {
    Heading("be kind to your skin")
    listOf(
        "Keep a layer of cloth between the pad and you.",
        "Warm is enough. If it stings or your skin goes blotchy, take it off.",
        "Don't lie on top of it, and don't fall asleep with it on.",
        "Skip heat on broken or numb skin, or over medicine patches.",
    ).forEach { Row { Box(Modifier.padding(top = 8.dp, end = 12.dp).size(6.dp).clip(CircleShape).background(Fyp.colors.menstrual.accent)); Text(it, style = Type.body) } }
}

@Composable
private fun HeatRunning(run: HeatRun, left: Int, onStop: () -> Unit) {
    val context = LocalContext.current
    val until = remember(run) { DateFormat.getTimeFormat(context).format(Date(run.startWall + run.plannedSeconds * 1000L)) }
    HeatDial(left / run.plannedSeconds.coerceAtLeast(1).toFloat(), 1f) {
        Text(clockText(left), Modifier.semantics { contentDescription = if (left < 60) "less than a minute left" else "about ${(left + 30) / 60} minutes left" }, style = Type.timer)
        Soft("until $until")
    }
    PillButton("stop", onStop, Modifier.fillMaxWidth(), ButtonKind.SOFT)
    Soft(if (HeatTimer.canNotify(context)) "You can lock your phone. We'll tell you when it's time."
        else "Notifications are off, so you'll only feel a short buzz at the end. Keep your phone close.", Modifier.fillMaxWidth(), TextAlign.Center)
    Notice("Cloth between the pad and your skin. If it stings, take it off.")
}

/** A warm disc with an arc for the time left. [warmth] deepens the glow with longer sessions. */
@Composable
private fun HeatDial(fraction: Float, warmth: Float, content: @Composable ColumnScope.() -> Unit) {
    val c = Fyp.colors
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
        Box(Modifier.size(272.dp), Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val w = 10.dp.toPx(); val r = size.minDimension / 2 - w
                drawCircle(Brush.radialGradient(listOf(c.menstrual.accent.copy(alpha = .18f + .3f * warmth), c.ovulatory.accent.copy(alpha = .10f)), center, r), r - w * 1.4f)
                drawCircle(c.input, r, style = Stroke(w))
                drawArc(c.menstrual.accent, -90f, 360f * fraction, false, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), style = Stroke(w, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
        }
    }
}

// ---- Guides ----

@Composable fun ReliefGuideScreen(id: String) {
    val guide = Guides.find(id)
    val graph = LocalGraph.current; val nav = LocalNavigator.current
    if (guide == null) {
        Page("we lost that one", onBack = nav::back) {
            Text("This guide isn't here any more. The rest of the toolkit is.", style = Type.body)
            PillButton("see the toolkit", { nav.go(Dest.Care(CareTab.RELIEF)) }, Modifier.fillMaxWidth())
        }
        return
    }
    val s = rememberCareSession(id); val log = todayLog(); val stage = rememberStage()
    RunSession(s, guide.type, guide.seconds)
    val leave = { if (!s.active || !s.end()) nav.back() }
    BackHandler(s.active) { leave() }
    val (index, left) = guide.at(s.elapsedMs)
    val tick = rememberFirmHaptic()
    LaunchedEffect(index, s.stage) { if (s.stage == Stage.RUNNING) tick() }

    Page(guide.title, if (s.active) null else guide.blurb, leave) {
        when (s.stage) {
            Stage.READY -> {
                ArtStage(guide.id, null)
                val caution = if (stage == LifeStage.PREGNANCY) when (guide.type) {
                    ReliefType.MASSAGE -> "Belly massage in pregnancy is best left to someone trained in it. Ask your midwife what's right for you."
                    else -> "Later in pregnancy, rest on your side instead of flat on your back, with a pillow between your knees."
                } else null
                if (caution != null) Notice(caution, title = "while you're pregnant")
                if (stage != null && !(stage == LifeStage.PREGNANCY && guide.type == ReliefType.MASSAGE)) {
                    PainBefore(log, s.asked) { s.asked = it }
                    PillButton("start · ${guide.seconds} seconds", { s.start(graph.repo.clock.millis(), log?.pain) }, Modifier.fillMaxWidth())
                    SoftCard {
                        Soft("you'll need"); Text(guide.need, style = Type.body)
                        Spacer(Modifier.height(2.dp)); Soft("how it goes")
                        guide.steps.forEachIndexed { i, st -> Row { Text("${i + 1}", Modifier.width(26.dp), style = Type.heading, color = Fyp.colors.phase.ink); Text(st.title, Modifier.padding(top = 2.dp), style = Type.body) } }
                        if (guide.type == ReliefType.MASSAGE) Soft("Stop if it hurts. Skip it if you've recently had surgery or have an unexplained lump or pain.")
                    }
                }
            }
            Stage.RUNNING, Stage.PAUSED -> GuideRun(guide, index, left, s.elapsedMs, s.stage == Stage.PAUSED, { s.togglePause() }, leave)
            else -> if (s.reliefId != null) SessionEnd((s.elapsedMs / 1000).toInt(), s.before, s.after, s.stage == Stage.RATED, rateSession(s), nav::back)
        }
    }
}

@Composable
private fun ArtStage(id: String, step: Int?) = Box(Modifier.fillMaxWidth().clip(CardShape).background(Fyp.colors.phase.aura).padding(vertical = 14.dp)) { GuideArt(id, step, Modifier.fillMaxWidth()) }

@Composable
private fun GuideRun(g: Guide, index: Int, left: Int, elapsedMs: Long, paused: Boolean, onPause: () -> Unit, onEnd: () -> Unit) {
    val c = Fyp.colors
    if (LocalReduceMotion.current) ArtStage(g.id, index) else Crossfade(index, animationSpec = Motion.soft(Motion.LONG), label = "step") { ArtStage(g.id, it) }
    // One segment per step, as wide as the step is long.
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "step ${index + 1} of ${g.steps.size}" }, Arrangement.spacedBy(6.dp)) {
        var before = 0L
        g.steps.forEach { st ->
            val done = ((elapsedMs - before) / (st.seconds * 1000f)).coerceIn(0f, 1f); before += st.seconds * 1000L
            Box(Modifier.weight(st.seconds.toFloat()).height(6.dp).clip(CircleShape).background(c.hairline)) { Box(Modifier.fillMaxHeight().fillMaxWidth(done).background(c.phase.accent)) }
        }
    }
    val step = g.steps[index]
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).heightIn(min = 132.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp)) {
            Text(step.title, style = Type.title); Text(step.text, style = Type.body)
        }
        Text("$left", Modifier.padding(start = 16.dp).clearAndSetSemantics { }, style = Type.timer, color = c.phase.ink)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PillButton(if (paused) "carry on" else "pause", onPause, Modifier.weight(1f), ButtonKind.SOFT)
        PillButton("end here", onEnd, Modifier.weight(1f), ButtonKind.QUIET)
    }
}
