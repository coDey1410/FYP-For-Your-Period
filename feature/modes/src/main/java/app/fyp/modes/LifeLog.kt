// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.modes

import app.fyp.core.data.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Kick and contraction events. Every tap is written straight away, and an event without an end is the one
 * running now, so closing the app mid-way loses nothing.
 */
class LifeLog(private val dao: FypDao, private val now: () -> Long) {
    private suspend fun open(type: LifeEventType) = dao.lifeEventsNow().lastOrNull { it.type == type && it.endMillis == null }

    /** Counts one movement, opening a session on the first. */
    suspend fun kick() = lock.withLock {
        val running = open(LifeEventType.KICK_SESSION)
        if (running == null) dao.addLifeEvent(LifeEvent(type = LifeEventType.KICK_SESSION, startMillis = now(), count = 1))
        else dao.putLifeEvents(listOf(running.copy(count = running.count + 1)))
        Unit
    }
    /** Takes back a mistaken tap; removing the only one drops the session. */
    suspend fun unkick() = lock.withLock {
        open(LifeEventType.KICK_SESSION)?.let { if (it.count <= 1) dao.deleteLifeEvent(it) else dao.putLifeEvents(listOf(it.copy(count = it.count - 1))) }
        Unit
    }
    suspend fun finishKicks() = lock.withLock { open(LifeEventType.KICK_SESSION)?.let { dao.putLifeEvents(listOf(it.copy(endMillis = now()))) }; Unit }

    suspend fun startContraction() = lock.withLock {
        if (open(LifeEventType.CONTRACTION) == null) dao.addLifeEvent(LifeEvent(type = LifeEventType.CONTRACTION, startMillis = now()))
        Unit
    }
    suspend fun stopContraction() = lock.withLock { open(LifeEventType.CONTRACTION)?.let { dao.putLifeEvents(listOf(it.copy(endMillis = now()))) }; Unit }
    suspend fun delete(event: LifeEvent) = lock.withLock { dao.deleteLifeEvent(event) }

    private companion object { val lock = Mutex() }
}

data class ContractionSummary(val count: Int, /** Start to start. */ val everySeconds: Int?, val lastingSeconds: Int?) {
    companion object {
        private const val WINDOW = 2 * 60 * 60 * 1000L
        /** Longer than this and "stop" was probably forgotten. */
        const val FORGOTTEN = 5 * 60 * 1000L

        /** Averages over the latest six contractions of the past two hours. */
        fun of(events: List<LifeEvent>, now: Long): ContractionSummary {
            val recent = events.filter { it.type == LifeEventType.CONTRACTION && it.startMillis > now - WINDOW }.sortedBy { it.startMillis }
            val last = recent.takeLast(6)
            val gaps = last.zipWithNext { a, b -> b.startMillis - a.startMillis }
            val lengths = last.mapNotNull { e -> e.endMillis?.minus(e.startMillis)?.takeIf { it in 0..FORGOTTEN } }
            return ContractionSummary(recent.size, gaps.averageSeconds(), lengths.averageSeconds())
        }
        private fun List<Long>.averageSeconds() = if (isEmpty()) null else (average() / 1000).toInt()
    }
}

/** Weights are stored in grams. */
object Weight {
    private const val POUND = 453.59237
    fun parse(text: String, pounds: Boolean): Int? =
        text.trim().replace(',', '.').toDoubleOrNull()?.let { (it * if (pounds) POUND else 1000.0).toInt() }?.takeIf { it in 25_000..350_000 }
    fun format(grams: Int, pounds: Boolean) = if (pounds) "%.1f lb".format(grams / POUND) else "%.1f kg".format(grams / 1000.0)
}
