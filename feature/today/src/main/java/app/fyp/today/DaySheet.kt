// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.fyp.core.design.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One day, up close: where it falls, what was logged, and the edits that make sense there. */
@Composable
internal fun DaySheet(date: LocalDate, d: CalendarData, logger: PeriodLogger, onAtypical: (LocalDate, String?) -> Unit, onQuick: () -> Unit, onDetails: () -> Unit) {
    val s = d.snapshot
    val c = Fyp.colors
    val future = date > s.today
    val log = d.logs[date]
    val haptic = rememberSoftHaptic()
    val phase = s.day(date).phase
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(date.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())).lowercase(), Modifier.semantics { heading() }, style = Type.title)
            daySubtitle(date, s, d.settings)?.let { Text(it + if (future) ", estimated" else "", style = Type.bodyStrong, color = c.of(phase).ink) }
        }
        dayNotes(date, s, d.settings).forEach { Text(it, style = Type.body, color = c.textSoft) }

        if (future) Soft("this day hasn't happened yet, so there's nothing to log.")
        else {
            if (log == null) Text("nothing logged for this day.", style = Type.body, color = c.textSoft)
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                logSummary(log, d.settings).forEach { (k, v) ->
                    Row(Modifier.semantics(mergeDescendants = true) {}) {
                        Text(k, Modifier.width(112.dp), style = Type.body, color = c.textSoft)
                        Text(v, Modifier.weight(1f), style = Type.bodyStrong)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(if (log == null) "log this day" else "edit log", onQuick, Modifier.weight(1f))
                PillButton("all details", onDetails, Modifier.weight(1f), ButtonKind.SOFT)
            }
            val edits = sheetEdits(date, s)
            if (edits.isNotEmpty() || logger.receipt != null) {
                HorizontalDivider(color = c.hairline)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Heading("period")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        edits.forEach { e -> PillButton(e.label, { haptic(); logger.edit(e.edit, date) }, kind = ButtonKind.SOFT) }
                    }
                    ReceiptStrip(logger, s.today)
                }
            }
            cycleOf(date, s, d.rows)?.takeIf { s.config.predict }?.let { row ->
                HorizontalDivider(color = c.hairline)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.Start) {
                    Heading("an unusual cycle?")
                    Soft("pick a reason and ${cycleLabel(row)} stays out of your averages.")
                    PillGroup(atypicalReasons(d.settings.stage), chosenReason(row, d.settings.stage), { it }, { onAtypical(row.start, it) })
                }
            }
        }
    }
}
