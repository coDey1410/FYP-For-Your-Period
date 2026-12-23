// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.fyp.core.AppGraph
import app.fyp.core.LocalGraph
import app.fyp.core.data.CycleRow
import app.fyp.core.data.FypRepository
import app.fyp.core.design.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

enum class Edit { START, END, REOPEN, REMOVE }

/** What just happened, with enough to take it back. */
data class Receipt(val edit: Edit, val date: LocalDate, val before: List<CycleRow>, val after: List<CycleRow>)

fun receiptText(r: Receipt, today: LocalDate): String = when (r.edit) {
    Edit.START -> if (r.date == today) "started today. be kind to yourself." else "started ${relativeDay(r.date, today)}."
    Edit.END -> if (r.date == today) "today is saved as your last day." else "last day saved as ${relativeDay(r.date, today)}."
    Edit.REOPEN -> "still going, noted."
    Edit.REMOVE -> "that period is removed."
}

/** Period edits with one level of undo, shared by Today and the calendar. */
@Stable
class PeriodLogger(private val graph: AppGraph) {
    private val repo: FypRepository = graph.repo
    private val oneAtATime = Mutex()
    var receipt by mutableStateOf<Receipt?>(null)
        private set

    fun edit(edit: Edit, date: LocalDate) { graph.scope.launch { oneAtATime.withLock { apply(edit, date) } } }

    /** Same edit, different day: takes the first one back, then repeats it on [date]. */
    fun move(date: LocalDate) {
        val r = receipt ?: return
        graph.scope.launch { oneAtATime.withLock { if (revert(r)) apply(r.edit, date) } }
    }
    fun undo() {
        val r = receipt ?: return
        graph.scope.launch { oneAtATime.withLock { revert(r) } }
    }
    fun dismiss() { receipt = null }

    private suspend fun apply(edit: Edit, date: LocalDate) {
        val before = repo.dao.cyclesNow()
        when (edit) {
            Edit.START -> repo.startPeriod(date)
            Edit.END -> repo.endPeriod(date)
            Edit.REOPEN -> before.lastOrNull { it.start <= date }?.let { repo.dao.putCycles(listOf(it.copy(end = null))) }
            Edit.REMOVE -> before.lastOrNull { it.start <= date }?.let { repo.removePeriod(it.start) }
        }
        val after = repo.dao.cyclesNow()
        // A second tap that changed nothing must not replace the undo for the first.
        if (after != before) receipt = Receipt(edit, date, before, after)
    }

    /** Refuses when the periods changed somewhere else in the meantime, rather than losing that change. */
    private suspend fun revert(r: Receipt): Boolean {
        receipt = null
        return repo.restoreCycles(r.before, r.after)
    }
}

@Composable
fun rememberPeriodLogger(): PeriodLogger { val g = LocalGraph.current; return remember(g) { PeriodLogger(g) } }

/** Confirmation with undo and "it was earlier" shortcuts. Fades away on its own. */
@Composable
fun ReceiptStrip(logger: PeriodLogger, today: LocalDate, modifier: Modifier = Modifier) {
    val r = logger.receipt
    val a11y = LocalAccessibilityManager.current
    LaunchedEffect(r) {
        if (r != null) {
            delay(maxOf(12_000, a11y?.calculateRecommendedTimeoutMillis(12_000, containsText = true, containsControls = true) ?: 0))
            logger.dismiss()
        }
    }
    // Keeps the words in place while the strip fades out.
    var last by remember { mutableStateOf(r) }
    if (r != null) last = r
    AnimatedVisibility(r != null, modifier, enter = fadeIn(Motion.soft()) + expandVertically(Motion.soft()), exit = fadeOut(Motion.soft()) + shrinkVertically(Motion.soft())) {
        last?.let { ReceiptContent(it, today, logger::undo, logger::move) }
    }
}

@Composable
internal fun ReceiptContent(r: Receipt, today: LocalDate, onUndo: () -> Unit, onMove: (LocalDate) -> Unit) {
    val action = when (r.edit) { Edit.START -> PeriodAction.START; Edit.END -> PeriodAction.END; else -> PeriodAction.REOPEN }
    val earlier = remember(r) { if (r.date == today) earlierDays(action, r.date, r.before.map { it.start }) else emptyList() }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(receiptText(r, today), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.body)
            PillButton("undo", onUndo, kind = ButtonKind.QUIET)
        }
        if (earlier.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Soft("or was it")
            earlier.forEach { d -> Pill(relativeDay(d, today), false, { onMove(d) }) }
        }
    }
}
