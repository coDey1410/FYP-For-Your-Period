// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.fyp.core.LocalGraph
import app.fyp.core.data.DailyLog
import app.fyp.core.data.FypRepository
import app.fyp.core.data.ReliefType
import app.fyp.core.design.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Stage { READY, RUNNING, PAUSED, ENDED, RATED }

/** State of an on-screen session (breathing or a guide). Survives rotation and process death, coming back paused. */
@Stable
class CareSession(stage: Stage = Stage.READY, elapsedMs: Long = 0, startedAt: Long = 0, asked: Int? = null, before: Int? = null, reliefId: Long? = null, after: Int? = null) {
    var stage by mutableStateOf(if (stage == Stage.RUNNING) Stage.PAUSED else stage); private set
    var elapsedMs by mutableLongStateOf(elapsedMs); private set
    var startedAt = startedAt; private set
    /** The answer given on this screen, used when today's log has no pain level. */
    var asked by mutableStateOf(asked)
    var before by mutableStateOf(before); private set
    var reliefId by mutableStateOf(reliefId); private set
    var after by mutableStateOf(after); private set
    val active get() = stage == Stage.RUNNING || stage == Stage.PAUSED

    fun start(nowMillis: Long, logged: Int?) { before = logged ?: asked; startedAt = nowMillis; elapsedMs = 0; reliefId = null; after = null; stage = Stage.RUNNING }
    fun togglePause() { stage = if (stage == Stage.RUNNING) Stage.PAUSED else Stage.RUNNING }
    /** True when this step reached [totalMs]. */
    fun advance(ms: Long, totalMs: Long): Boolean {
        if (stage != Stage.RUNNING) return false
        elapsedMs = (elapsedMs + ms).coerceAtMost(totalMs)
        return elapsedMs >= totalMs
    }
    /** Ends the session. False if it was too short to record, in which case it goes back to the start. */
    fun end(): Boolean {
        if (!active) return false
        val keep = elapsedMs >= MIN_RECORDED_SECONDS * 1000L
        stage = if (keep) Stage.ENDED else Stage.READY
        return keep
    }
    suspend fun save(repo: FypRepository, type: ReliefType) { if (reliefId == null) reliefId = repo.addRelief(type, startedAt, (elapsedMs / 1000).toInt(), before) }
    fun rate(value: Int?) { after = value; stage = Stage.RATED }

    companion object {
        val Saver = listSaver<CareSession, Any?>(
            { listOf(it.stage.name, it.elapsedMs, it.startedAt, it.asked, it.before, it.reliefId, it.after) },
            { CareSession(Stage.valueOf(it[0] as String), it[1] as Long, it[2] as Long, it[3] as Int?, it[4] as Int?, it[5] as Long?, it[6] as Int?) },
        )
    }
}

@Composable
internal fun rememberCareSession(key: String): CareSession = rememberSaveable(key, saver = CareSession.Saver) { CareSession() }

/** Drives the clock while running and in view, keeps the screen on, and records the session when it ends. */
@Composable
internal fun RunSession(s: CareSession, type: ReliefType, totalSeconds: Int) {
    val graph = LocalGraph.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val reduce = LocalReduceMotion.current
    val running = s.stage == Stage.RUNNING
    if (running) KeepScreenOn()
    LaunchedEffect(running, totalSeconds) {
        // Leaving the app stops the clock: nobody is following a guide they cannot see.
        if (running) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = SystemClock.elapsedRealtime()
            while (true) {
                if (reduce) delay(100) else withFrameMillis { }
                val now = SystemClock.elapsedRealtime()
                if (s.advance(now - last, totalSeconds * 1000L)) { s.end(); break }
                last = now
            }
        }
    }
    // In the graph's scope, so leaving at once cannot lose the record.
    LaunchedEffect(s.stage) { if (s.stage == Stage.ENDED) graph.scope.launch { s.save(graph.repo, type) } }
}

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
}

/** A tick firm enough to feel with eyes closed. */
@Composable
internal fun rememberFirmHaptic(): () -> Unit {
    val view = LocalView.current; val on = LocalHapticsEnabled.current
    return remember(view, on) { { if (on) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) } }
}

@Composable
internal fun todayLog(): DailyLog? {
    val repo = LocalGraph.current.repo
    return remember(repo) { repo.log(repo.today()) }.collectAsStateWithLifecycle(null).value
}

/** Asks for a starting pain level only when today's log has none. */
@Composable
internal fun PainBefore(log: DailyLog?, asked: Int?, onAsk: (Int) -> Unit) {
    when {
        log == null -> {}
        log.pain != null -> Soft("starting from ${log.pain}/10, from today's log")
        else -> SoftCard { PainSlider(asked, onAsk, label = "how's the pain right now?"); Soft("optional. it lets us see what helps you.") }
    }
}

/** Check-in, then a short close. */
@Composable
internal fun SessionEnd(seconds: Int, before: Int?, after: Int?, rated: Boolean, onRate: (Int?) -> Unit, onDone: () -> Unit) {
    if (!rated) { PainCheckIn(before, { onRate(it) }, { onRate(null) }); return }
    SoftCard(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Heading(when {
            after == null -> "that's done"
            before == null -> "noted, $after/10"
            after < before -> "from $before down to $after"
            else -> "noted, still $after/10"
        })
        Text(closing(before, after), style = Type.body)
        Soft("${duration(seconds)} saved to your history")
        Spacer(Modifier.height(4.dp))
        PillButton("done", onDone, Modifier.fillMaxWidth())
    }
}

internal fun closing(before: Int?, after: Int?): String = when {
    after != null && after >= 7 -> "That's a lot to sit with. If it's stronger than your usual, or new for you, please call a doctor."
    after == null || before == null -> "Take a slow minute before you get up."
    after < before -> "Good to know. We'll remember that this one helped."
    else -> "Not everything lands every time. Something else in the toolkit might."
}

internal fun duration(seconds: Int): String = when {
    seconds < 60 -> "$seconds sec"
    seconds % 60 == 0 || seconds >= 600 -> "${seconds / 60} min"
    else -> "${seconds / 60} min ${seconds % 60} sec"
}
