// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import android.content.Context
import android.os.SystemClock
import app.fyp.core.AppGraph
import app.fyp.core.data.SettingRow
import app.fyp.core.data.Settings
import app.fyp.core.data.WorkoutSession
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.time.Instant

/** Speaks and taps. A seam, because neither exists in unit tests. */
interface Coach {
    fun cue(cue: Cue, routine: Routine, settings: Settings)
    fun hush()
    fun release()
}

/**
 * Owns the one live session. It outlives screens; [SessionService] keeps the process alive around it.
 * The state is saved in the encrypted database (never plain preferences: a routine id says something about your body).
 */
class SessionControl internal constructor(
    private val graph: AppGraph,
    private val scope: CoroutineScope = graph.scope,
    private val now: () -> Long = SystemClock::elapsedRealtime,
    private val coach: Coach? = null,
    private val health: HealthLink? = null,
    private val host: () -> Unit = {},
) {
    private val live = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = live.asStateFlow()
    private val ready = MutableStateFlow(false)
    /** False until a saved session, if any, has been read back. */
    val loaded: StateFlow<Boolean> = ready.asStateFlow()

    private val saves = Channel<Session?>(Channel.CONFLATED)
    private val rows = Mutex()
    @Volatile private var settings = Settings()
    private var lastSave = 0L

    init {
        scope.launch { graph.repo.settings.collect { settings = it } }
        scope.launch {
            val saved = runCatching { graph.repo.dao.settingsNow().find { it.key == KEY }?.value }.getOrNull()
            decode(saved)?.let { s ->
                // Finished, or abandoned long ago: put it on record and move on. Otherwise offer to pick it up.
                if (s.stage == Stage.DONE || graph.repo.clock.millis() - s.startedAtMillis > STALE_MS) { runCatching { insert(s) }; saves.trySend(null) }
                else live.compareAndSet(null, s.restored())
            }
            ready.value = true
            for (s in saves) runCatching { graph.repo.dao.putSettings(listOf(SettingRow(KEY, s?.let { json.encodeToString(Session.serializer(), it) } ?: ""))) }
        }
        scope.launch {
            live.map { it?.running == true }.distinctUntilChanged().collectLatest { running ->
                while (running) {
                    val s = live.value?.takeIf { it.running } ?: break
                    // Wake at the next whole second. Being late is harmless.
                    delay((s.leftMs - (now() - s.since!!) - 1).mod(1000L) + 1)
                    change { x, t -> x.advance(t) }
                }
            }
        }
    }

    fun start(routine: Routine, painBefore: Int?) {
        val old = live.value
        val fresh = Session(routine.id, graph.repo.clock.millis(), routine.beats(), painBefore).resume(now())
        synchronized(this) { live.value = fresh; save(fresh) }
        // Something unfinished from before still counts for what it was.
        if (old != null && old.recordedId == null) scope.launch { insert(old) }
        coach?.cue(Cue.Next(0), routine, settings)
        host()
    }

    fun pause() { change { s, t -> s.pause(t) }; coach?.hush() }
    fun resume() { change { s, t -> s.resume(t) }; host() }
    fun skip() = change { s, t -> s.skip(t) }
    fun previous() = change { s, t -> s.previous(t) }
    fun finish() = change { s, t -> s.finish(t) }

    /** Null means the person skipped the question. */
    fun painAfter(value: Int?) {
        val s = live.value ?: return
        if (value == null) return
        change { x, _ -> x.copy(painAfter = value) }
        scope.launch {
            val id = record(s) ?: return@launch
            rows.withLock { graph.repo.dao.workoutsNow().find { it.id == id }?.let { graph.repo.dao.putWorkouts(listOf(it.copy(painAfter = value))) } }
        }
    }

    /** Leaves the summary. */
    fun close() { synchronized(this) { live.value = null; save(null) }; coach?.release() }

    private fun change(f: (Session, Long) -> Session) {
        val (a, b) = synchronized(this) {
            val a = live.value ?: return
            val b = f(a, now())
            live.value = b
            // Every second would wear the disk for nothing; at worst a crash loses a few seconds.
            if (a.stage != b.stage || a.index != b.index || a.running != b.running || a.painAfter != b.painAfter || now() - lastSave > 5_000) save(b)
            a to b
        }
        val routine = Catalog.routine(b.routineId)
        if (routine != null) cueBetween(a, b)?.let { coach?.cue(it, routine, settings) }
        if (b.stage == Stage.DONE && a.stage != Stage.DONE) scope.launch { record(b) }
    }

    private fun save(s: Session?) { lastSave = now(); saves.trySend(s) }

    private suspend fun record(s: Session): Long? {
        val id = insert(s) ?: return null
        synchronized(this) { live.value?.takeIf { it.startedAtMillis == s.startedAtMillis && it.recordedId == null }?.let { val r = it.copy(recordedId = id); live.value = r; save(r) } }
        return id
    }

    private suspend fun insert(s: Session): Long? = rows.withLock {
        if (!s.worthSaving) return null
        val routine = Catalog.routine(s.routineId) ?: return null
        val dao = graph.repo.dao
        dao.workoutsNow().find { it.startedAtMillis == s.startedAtMillis && it.routineId == s.routineId }?.let { return it.id }
        // Usually today, but a session rescued after a crash belongs to the day it happened.
        val date = Instant.ofEpochMilli(s.startedAtMillis).atZone(graph.repo.clock.zone).toLocalDate()
        val day = graph.repo.snapshotNow().day(date)
        val row = WorkoutSession(0, date, s.startedAtMillis, routine.id, routine.title, (s.activeMs / 1000).toInt(), s.completed, day.cycleDay, day.phase, s.painBefore, s.painAfter)
        val id = dao.addWorkout(row)
        if (graph.repo.settingsNow().healthConnectEnabled) health?.let { h -> scope.launch { runCatching { h.write(row, routine.activity) } } }
        id
    }

    companion object {
        internal const val KEY = "move.session"
        private const val STALE_MS = 12 * 3_600_000L
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        internal fun decode(text: String?): Session? = text?.takeIf { it.isNotEmpty() }
            ?.let { runCatching { json.decodeFromString(Session.serializer(), it) }.getOrNull() }
            // An update may have changed the routine; a plan that no longer fits is dropped.
            ?.takeIf { s -> Catalog.routine(s.routineId)?.steps?.size == s.beats.size && s.index in s.beats.indices }

        @Volatile private var held: Pair<AppGraph, SessionControl>? = null
        /** The one control for this process. */
        fun of(graph: AppGraph): SessionControl = held?.takeIf { it.first === graph }?.second ?: synchronized(this) {
            held?.takeIf { it.first === graph }?.second ?: run {
                val app: Context = graph.context.applicationContext
                SessionControl(graph, coach = VoiceCoach(app), health = HealthLink.of(app), host = { SessionService.start(app) }).also { held = graph to it }
            }
        }
        internal fun current(): SessionControl? = held?.second
        internal fun use(graph: AppGraph, control: SessionControl) { held = graph to control }
    }
}
