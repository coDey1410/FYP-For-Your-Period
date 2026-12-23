// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.modes

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.fyp.core.AppGraph
import app.fyp.core.design.*
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Saves on the app's scope, in tap order, so leaving the screen can't cancel it. */
internal fun AppGraph.save(write: suspend app.fyp.core.data.FypRepository.() -> Unit) { scope.launch(start = CoroutineStart.UNDISPATCHED) { repo.write() } }

@Composable
internal fun Reveal(visible: Boolean, content: @Composable () -> Unit) {
    if (LocalReduceMotion.current) { if (visible) content() }
    else AnimatedVisibility(visible, enter = fadeIn(Motion.soft()) + expandVertically(Motion.soft()), exit = fadeOut(Motion.soft()) + shrinkVertically(Motion.soft())) { content() }
}

@Composable
internal fun NumberField(value: String, onChange: (String) -> Unit, hint: String, label: String, modifier: Modifier = Modifier, onSubmit: () -> Unit) {
    val c = Fyp.colors
    BasicTextField(value, { t -> onChange(t.filter { it.isDigit() || it == '.' || it == ',' }.take(6)) }, modifier.semantics { contentDescription = label },
        textStyle = Type.body.copy(color = c.text), singleLine = true, cursorBrush = SolidColor(c.phase.ink),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { onSubmit() },
        decorationBox = { inner -> Box(Modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(Radius.inner)).background(c.input).padding(horizontal = 16.dp), Alignment.CenterStart) {
            if (value.isEmpty()) Text(hint, color = c.textSoft); inner()
        } })
}

private fun LocalDate.utc() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

@Composable
internal fun PickDate(initial: LocalDate, range: ClosedRange<LocalDate>, onPick: (LocalDate) -> Unit, onClose: () -> Unit) {
    val c = Fyp.colors
    val state = rememberDatePickerState(initial.coerceIn(range).utc(), yearRange = range.start.year..range.endInclusive.year, selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis in range.start.utc()..range.endInclusive.utc()
    })
    val colors = DatePickerDefaults.colors(containerColor = c.canvas, selectedDayContainerColor = c.phase.ink, selectedDayContentColor = c.onInk, todayDateBorderColor = c.phase.accent, todayContentColor = c.phase.ink)
    DatePickerDialog(onClose, confirmButton = {
        PillButton("choose", { state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }; onClose() }, Modifier.padding(end = 12.dp, bottom = 8.dp))
    }, dismissButton = { PillButton("cancel", onClose, kind = ButtonKind.QUIET) }, shape = CardShape, colors = colors) { DatePicker(state, Modifier.padding(top = 12.dp), title = null, headline = null, colors = colors, showModeToggle = false) }
}
