// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.fyp.core.design.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** A step inside a screen. System back returns to the screen, not out of it. */
@Composable
internal fun SubPage(title: String, onBack: () -> Unit, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onBack)
    key(title) { Page(title, subtitle, onBack, content = content) }
}

@Composable
internal fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, secret: Boolean = false, singleLine: Boolean = true, hint: String? = null) {
    val c = Fyp.colors
    var shown by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = Type.label)
        BasicTextField(
            value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label },
            singleLine = singleLine, minLines = if (singleLine) 1 else 3, maxLines = if (singleLine) 1 else 5,
            textStyle = Type.body.copy(color = c.text), cursorBrush = SolidColor(c.phase.ink),
            visualTransformation = if (secret && !shown) PasswordVisualTransformation() else VisualTransformation.None,
            // Password mode also asks the keyboard not to learn what is typed.
            keyboardOptions = if (secret) KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password) else KeyboardOptions(capitalization = KeyboardCapitalization.None),
            decorationBox = { inner ->
                Row(Modifier.clip(RoundedCornerShape(Radius.inner)).background(c.input).border(1.dp, c.hairline, RoundedCornerShape(Radius.inner))
                    .heightIn(min = 54.dp).padding(start = 16.dp, end = if (secret) 4.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).padding(vertical = 12.dp)) { inner() }
                    if (secret) RoundIcon(if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (shown) "Hide" else "Show", { shown = !shown }, filled = false)
                }
            },
        )
        if (hint != null) Soft(hint)
    }
}

/** A quiet row that leads somewhere, for use inside a card. */
@Composable
internal fun LinkRow(title: String, detail: String?, onClick: () -> Unit, icon: ImageVector? = null, color: Color = Fyp.colors.text) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.inner)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, Modifier.size(22.dp), tint = Fyp.colors.phase.ink); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) { Text(title, style = Type.bodyStrong, color = color); if (detail != null) Soft(detail) }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Fyp.colors.textSoft)
    }
}

@Composable
internal fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(Fyp.colors.hairline))

@Composable
internal fun CheckRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = Fyp.colors
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).heightIn(min = 52.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(if (checked) c.phase.ink else Color.Transparent).border(1.5.dp, if (checked) c.phase.ink else c.textSoft, CircleShape), Alignment.Center) {
            if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = c.onInk)
        }
        Spacer(Modifier.width(14.dp)); Text(text, Modifier.weight(1f), style = Type.body)
    }
}

/** One month at a time, in the user's own week order. */
@Composable
internal fun MonthPicker(selected: LocalDate?, today: LocalDate, range: ClosedRange<LocalDate>, onPick: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val c = Fyp.colors
    val haptic = rememberSoftHaptic()
    var month by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver({ it.toString() }, { YearMonth.parse(it) })) { mutableStateOf(YearMonth.from(selected ?: today)) }
    val locale = Locale.getDefault()
    val first = WeekFields.of(locale).firstDayOfWeek
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(month.format(DateTimeFormatter.ofPattern(if (month.year == today.year) "MMMM" else "MMMM yyyy", locale)).lowercase(), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.heading)
            MonthArrow(false, month.atDay(1) > range.start) { month = month.minusMonths(1) }
            MonthArrow(true, month.atEndOfMonth() < range.endInclusive) { month = month.plusMonths(1) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics {}) {
            repeat(7) { Text(first.plus(it.toLong()).getDisplayName(TextStyle.NARROW, locale).lowercase(), Modifier.weight(1f), style = Type.small, color = c.textSoft, textAlign = TextAlign.Center) }
        }
        val lead = (month.atDay(1).dayOfWeek.value - first.value + 7) % 7
        val full = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", locale)
        // Five rows for nearly every month, so the page below rarely jumps.
        repeat(maxOf(5, (lead + month.lengthOfMonth() + 6) / 7)) { week ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { i ->
                    val n = week * 7 + i - lead + 1
                    if (n !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f).height(48.dp)) else {
                        val d = month.atDay(n); val on = d == selected; val ok = d in range
                        Box(Modifier.weight(1f).height(48.dp).selectable(on, ok, Role.RadioButton) { haptic(); onPick(d) }.semantics { contentDescription = d.format(full) }, Alignment.Center) {
                            Box(Modifier.size(42.dp).clip(CircleShape).background(if (on) c.phase.ink else Color.Transparent)
                                .then(if (d == today && !on) Modifier.border(1.5.dp, c.phase.accent, CircleShape) else Modifier), Alignment.Center) {
                                Text("$n", Modifier.clearAndSetSemantics {}, style = Type.body, color = if (on) c.onInk else if (ok) c.text else c.textSoft.copy(alpha = .45f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthArrow(next: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val label = if (next) "Next month" else "Previous month"
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(enabled, label, Role.Button, onClick = onClick), Alignment.Center) {
        Icon(if (next) Icons.AutoMirrored.Rounded.KeyboardArrowRight else Icons.AutoMirrored.Rounded.KeyboardArrowLeft, label, tint = Fyp.colors.text.copy(alpha = if (enabled) 1f else .25f))
    }
}

@Composable
internal fun timeText(minute: Int): String {
    val pattern = if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
    return LocalTime.of(minute / 60, minute % 60).format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault())).lowercase()
}

/** Common times in one tap, any quarter hour by sliding, any five minutes with the buttons. */
@Composable
internal fun TimeChooser(minute: Int, onChange: (Int) -> Unit) {
    val c = Fyp.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(Icons.Rounded.Remove, "Five minutes earlier", { onChange((minute - 5 + 1440) % 1440) })
        Text(timeText(minute), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.title, textAlign = TextAlign.Center)
        RoundIcon(Icons.Rounded.Add, "Five minutes later", { onChange((minute + 5) % 1440) })
    }
    val spoken = timeText(minute)
    Slider(minute / 15f, { onChange((it.toInt() * 15).coerceIn(0, 1425)) }, valueRange = 0f..95f,
        modifier = Modifier.semantics { contentDescription = "Time of day"; stateDescription = spoken },
        colors = SliderDefaults.colors(thumbColor = c.phase.ink, activeTrackColor = c.phase.accent, inactiveTrackColor = c.input))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("morning" to 8 * 60, "midday" to 12 * 60 + 30, "evening" to 20 * 60, "bedtime" to 22 * 60 + 30).forEach { (l, m) -> Pill(l, minute == m, { onChange(m) }) }
    }
}

/** A result line that screen readers announce. */
@Composable
internal fun Status(text: String?) { if (text != null) Notice(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }

@Composable
internal fun Working(text: String) = Row(Modifier.fillMaxWidth().padding(vertical = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.Center, Alignment.CenterVertically) {
    CircularProgressIndicator(Modifier.size(22.dp), color = Fyp.colors.phase.ink, trackColor = Fyp.colors.input, strokeWidth = 2.5.dp)
    Spacer(Modifier.width(12.dp)); Soft(text)
}
