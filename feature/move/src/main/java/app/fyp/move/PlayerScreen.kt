// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.data.LifeStage
import app.fyp.core.data.Settings
import app.fyp.core.design.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Before, during and after one session. Which of the three depends only on the shared [SessionControl]. */
@Composable fun PlayerScreen(routineId: String) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val control = remember(graph) { SessionControl.of(graph) }
    val loaded by control.loaded.collectAsStateWithLifecycle()
    val session by control.session.collectAsStateWithLifecycle()
    val today by remember(graph) { combine(graph.repo.settings, graph.repo.log(graph.repo.today())) { s, l -> s to l.pain } }.collectAsStateWithLifecycle(null)
    val (settings, pain) = today ?: return Screen {}
    if (!loaded) return Screen {}
    val routine = Catalog.routine(routineId)
    val mine = session?.takeIf { it.routineId == routineId }
    when {
        routine == null -> Page("not here", "we couldn't find that session. it may have moved.", nav::back) {}
        mine != null && mine.stage == Stage.DONE -> {
            val leave = { control.close(); nav.back() }
            BackHandler(onBack = leave)
            Summary(routine, mine, control::painAfter, leave)
        }
        mine != null -> {
            LivePlayer(routine, mine, settings, control, onVoice = { graph.scope.launch { graph.repo.updateSettings { it.copy(voiceCues = !it.voiceCues) } } }, onEnd = control::finish)
        }
        !Catalog.allowed(routineId, settings.stage) -> Page(routine.title, onBack = nav::back) {
            Notice("While you're pregnant we'd rather not guess which movement suits you. Ask your midwife or doctor first. Slow breathing and an easy walk are in Move, if they've said that's fine.", title = "let's check first")
        }
        else -> {
            val context = LocalContext.current
            var before by rememberSaveable { mutableStateOf(pain) }
            fun go() = control.start(routine, before)
            // The timer runs either way; permission only decides whether its notification is visible.
            val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { go() }
            var asked by rememberSaveable { mutableStateOf(false) }
            PreStart(routine, settings.stage, before, { before = it }, session?.takeIf { it.stage != Stage.DONE } != null, nav::back) {
                val needs = Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                if (needs && !asked) { asked = true; ask.launch(Manifest.permission.POST_NOTIFICATIONS) } else go()
            }
        }
    }
}

// ---- before ----

@Composable
internal fun PreStart(routine: Routine, stage: LifeStage, pain: Int?, onPain: (Int) -> Unit, replaces: Boolean, onBack: () -> Unit, onStart: () -> Unit) {
    val c = Fyp.colors
    Box(Modifier.fillMaxSize()) {
        Page(routine.title, routine.line, onBack, bottomRoom = 112.dp) {
            Box(Modifier.fillMaxWidth().height(230.dp).clip(CardShape).background(c.phase.aura)) {
                Avatar(routine.steps.first().exercise, Modifier.fillMaxSize().padding(12.dp))
            }
            val names = routine.steps.map { it.name }
            Text("${routine.minutes} min  ·  ${names.size} exercises", style = Type.bodyStrong)
            routine.caution?.let { Soft(it) }
            if (stage != LifeStage.PREGNANCY) SoftCard {
                PainSlider(pain, onPain, label = "any pain right now?")
                Soft("optional. it helps us see what works for you.")
            }
            Heading("what you'll do", Modifier.padding(top = 8.dp))
            Column { routine.steps.forEachIndexed { i, s -> if (i > 0) HorizontalDivider(Modifier.padding(start = 88.dp), color = c.hairline); StepRow(s) } }
            Soft("move only in ways that feel good. stop if you feel sharp pain, dizzy or unwell.")
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(0f to c.canvas.copy(alpha = 0f), .35f to c.canvas))
            .safeDrawingPadding().padding(horizontal = 20.dp).padding(top = 28.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (replaces) Soft("this will end the session you have open", Modifier.padding(bottom = 8.dp))
            PillButton("begin", onStart, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun StepRow(s: RoutineStep) {
    var open by rememberSaveable { mutableStateOf(false) }
    val c = Fyp.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.inner))
        .clickable(role = Role.Button, onClickLabel = if (open) "hide details" else "show details") { open = !open }.semantics { stateDescription = if (open) "expanded" else "collapsed" }.padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 76.dp, height = 60.dp).clip(RoundedCornerShape(Radius.inner)).background(c.phase.aura)) { Avatar(s.exercise, Modifier.fillMaxSize().padding(5.dp), still = true) }
            Text(s.name, Modifier.weight(1f).padding(horizontal = 14.dp), style = Type.bodyStrong)
            Text(clockText(s.seconds), style = Type.label, color = c.textSoft)
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.padding(start = 6.dp).size(20.dp), tint = c.textSoft)
        }
        if (open) Column(Modifier.padding(start = 90.dp, top = 6.dp, end = 8.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s.exercise.setup, style = Type.body)
            Detail("breathe", s.breath); Detail("easier", s.exercise.easier); s.exercise.caution?.let { Detail("take care", it) }
        }
    }
}
@Composable private fun Detail(label: String, text: String) = Column { Text(label, style = Type.small, color = Fyp.colors.phase.ink); Soft(text) }

// ---- during ----

@Composable
private fun LivePlayer(routine: Routine, s: Session, settings: Settings, control: SessionControl, onVoice: () -> Unit, onEnd: () -> Unit) {
    var leaving by rememberSaveable { mutableStateOf(false) }
    var wasRunning by rememberSaveable { mutableStateOf(false) }
    // The clock waits while we ask.
    val ask = { wasRunning = s.running; control.pause(); leaving = true }
    val stay = { leaving = false; if (wasRunning) control.resume() }
    BackHandler(onBack = ask)
    val view = LocalView.current
    DisposableEffect(view, s.running) { view.keepScreenOn = s.running; onDispose { view.keepScreenOn = false } }
    PlayerContent(routine, s, settings.voiceCues, onVoice, ask, control::previous, { if (s.running) control.pause() else control.resume() }, control::skip)
    if (leaving) ModalBottomSheet(stay, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), containerColor = Fyp.colors.canvas, contentColor = Fyp.colors.text) {
        SheetWindowFix()
        LeaveSheet(s, stay) { leaving = false; onEnd() }
    }
}

@Composable
internal fun LeaveSheet(s: Session, onStay: () -> Unit, onEnd: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("end here?", style = Type.title, modifier = Modifier.semantics { heading() })
        Text(if (s.worthSaving) "you've moved for ${clockText((s.activeMs / 1000).toInt())}. that counts, and we'll save it." else "you've only just started, so there's nothing to save yet.", style = Type.body, color = Fyp.colors.textSoft)
        PillButton("keep going", onStay, Modifier.fillMaxWidth().padding(top = 8.dp))
        PillButton("end session", onEnd, Modifier.fillMaxWidth(), ButtonKind.QUIET)
    }
}

@Composable
internal fun PlayerContent(routine: Routine, s: Session, voice: Boolean, onVoice: () -> Unit, onClose: () -> Unit, onPrevious: () -> Unit, onToggle: () -> Unit, onSkip: () -> Unit) {
    val c = Fyp.colors
    val step = routine.steps[s.index]
    val figure: @Composable (Modifier) -> Unit = { m ->
        AnimatedContent(step.exercise, m, transitionSpec = { fadeIn(Motion.soft(Motion.LONG)) togetherWith fadeOut(Motion.soft()) }, label = "exercise") {
            Avatar(it, Modifier.fillMaxSize().padding(horizontal = 8.dp), playing = !s.paused)
        }
    }
    val top: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(Icons.Rounded.Close, "End session", onClose)
            Text("${s.index + 1} of ${routine.steps.size}", Modifier.weight(1f), style = Type.label, color = c.textSoft, textAlign = TextAlign.Center)
            RoundIcon(if (voice) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff, if (voice) "Turn voice off" else "Turn voice on", onVoice)
        }
    }
    val panel: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(when { s.paused -> "paused"; s.stage == Stage.REST -> if (s.index == 0) "get ready" else "rest, then"; else -> "now" }, style = Type.label, color = c.phase.ink)
            Text(step.name, Modifier.padding(top = 2.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite }, style = Type.title, textAlign = TextAlign.Center)
            // Room for two lines always, so the timer never jumps between exercises.
            Text(if (s.stage == Stage.REST) step.exercise.setup else step.breath, Modifier.padding(top = 6.dp).heightIn(min = 66.dp), style = Type.body, color = c.textSoft, textAlign = TextAlign.Center, minLines = 2)
            val left = wholeSeconds(s.leftMs)
            Text(clockText(left), Modifier.semantics { contentDescription = "$left seconds left" }, style = Type.timer.copy(fontSize = Type.timer.fontSize * 1.28f, lineHeight = Type.timer.lineHeight * 1.28f),
                color = if (s.stage == Stage.REST) c.textSoft else c.text)
            Soft("${clockText((s.activeMs / 1000).toInt())} moving  ·  ${clockText(wholeSeconds(s.remainingMs))} to go")
            Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Rounded.SkipPrevious, "Previous", onPrevious, Modifier.size(56.dp))
                Box(Modifier.size(80.dp).clip(CircleShape).background(c.phase.ink).clickable(role = Role.Button, onClick = onToggle), Alignment.Center) {
                    Icon(if (s.running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (s.running) "Pause" else "Resume", Modifier.size(36.dp), tint = c.onInk)
                }
                RoundIcon(Icons.Rounded.SkipNext, if (s.stage == Stage.REST) "Start now" else "Skip", onSkip, Modifier.size(56.dp))
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to c.phase.aura, .5f to c.phase.aura, .68f to c.canvas))) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
            if (maxWidth > maxHeight) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { top(); Progress(s); figure(Modifier.fillMaxWidth().weight(1f)) }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), Arrangement.Center) { panel() }
            } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                top(); Progress(s)
                figure(Modifier.fillMaxWidth().weight(1f))
                panel()
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

/** One segment per exercise, as wide as it is long. */
@Composable
private fun Progress(s: Session) {
    val c = Fyp.colors
    Row(Modifier.fillMaxWidth().padding(top = 14.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(s.progress, 0f..1f) }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        s.beats.forEachIndexed { i, b ->
            val fill = when { i < s.index -> 1f; i > s.index || s.stage == Stage.REST -> 0f; else -> 1f - s.leftMs.toFloat() / b.activeMs }
            val shown by animateFloatAsState(fill, Motion.soft(), label = "part")
            Box(Modifier.weight(b.activeMs.toFloat()).height(5.dp).clip(CircleShape).background(c.phase.accent.copy(alpha = .28f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(shown).background(c.phase.ink))
            }
        }
    }
}

// ---- after ----

@Composable
internal fun Summary(routine: Routine, s: Session, onPain: (Int?) -> Unit, onLeave: () -> Unit) {
    val c = Fyp.colors
    var skipped by rememberSaveable { mutableStateOf(false) }
    val answered = s.painAfter != null || skipped || !s.worthSaving
    val all = s.completed == s.beats.size
    Page(if (!s.worthSaving) "another time" else if (all) "nicely done" else "that counts", routine.title) {
        Box(Modifier.fillMaxWidth().height(220.dp).clip(CardShape).background(c.phase.aura)) { Avatar(Catalog.exercise("seated-breath"), Modifier.fillMaxSize().padding(10.dp)) }
        if (!s.worthSaving) Text("that was under half a minute, so we didn't save it. come back whenever you feel like it.", style = Type.body, color = c.textSoft)
        else Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Stat(clockText((s.activeMs / 1000).toInt()), "moving", Modifier.weight(1f))
            Stat("${s.completed} of ${s.beats.size}", "finished", Modifier.weight(1f))
        }
        if (!answered) PainCheckIn(s.painBefore, { onPain(it) }, { skipped = true })
        else {
            s.painAfter?.let { after ->
                val before = s.painBefore
                Notice(when {
                    before == null -> "$after out of 10, saved. next time we can compare."
                    after < before -> "from $before to $after. glad it eased."
                    after == before -> "still $after. rest is a fine next step."
                    else -> "from $before to $after. be gentle with yourself, and maybe try warmth or rest instead."
                } + if (after >= 7) " if pain like this keeps coming back, it's worth mentioning to your doctor." else "", title = "thank you")
            }
            PillButton("done", onLeave, Modifier.fillMaxWidth())
        }
    }
}

@Composable private fun Stat(value: String, label: String, modifier: Modifier) = Column(modifier) {
    Text(value, style = Type.title.copy(fontFeatureSettings = "tnum")); Soft(label)
}
