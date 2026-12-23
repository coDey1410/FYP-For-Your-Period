// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.log

import androidx.compose.runtime.*
import app.fyp.core.AppGraph
import app.fyp.core.data.DailyLog
import app.fyp.core.data.FypRepository
import app.fyp.core.data.NutritionLog
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

/**
 * One day being edited. Taps show at once and are saved in order on a scope that outlives the screen,
 * so closing the sheet straight after a tap loses nothing.
 */
@Stable
class DayEditor(private val graph: AppGraph, val date: LocalDate) {
    /** Null until loaded. */
    var log by mutableStateOf<DailyLog?>(null); private set
    var food by mutableStateOf<NutritionLog?>(null); private set
    var saved by mutableStateOf(false); private set
    private val pending = AtomicInteger()

    fun edit(change: (DailyLog) -> DailyLog) {
        log = log?.let(change)
        save { updateLog(date, change) }
    }
    fun editFood(change: (NutritionLog) -> NutritionLog) {
        food = food?.let(change)
        save { updateNutrition(date, change) }
    }
    /** Undispatched, so writes join the repository's queue in the order they were tapped. */
    fun save(write: suspend FypRepository.() -> Unit) {
        pending.incrementAndGet(); saved = false
        graph.scope.launch(start = CoroutineStart.UNDISPATCHED) {
            graph.repo.write()
            if (pending.decrementAndGet() == 0) saved = true
        }
    }

    suspend fun followLog() = graph.repo.log(date).collect { if (pending.get() == 0 || log == null) log = it }
    suspend fun followFood() = graph.repo.nutrition(date).collect { if (pending.get() == 0 || food == null) food = it }
}

@Composable
fun rememberDayEditor(graph: AppGraph, date: LocalDate): DayEditor {
    val editor = remember(graph, date) { DayEditor(graph, date) }
    LaunchedEffect(editor) { launch { editor.followLog() }; launch { editor.followFood() } }
    return editor
}
