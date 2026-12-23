// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.design

import app.fyp.core.engine.Phase
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val Phase.label: String get() = when (this) {
    Phase.MENSTRUAL -> "Menstrual"; Phase.FOLLICULAR -> "Follicular"; Phase.OVULATORY -> "Ovulatory"; Phase.LUTEAL -> "Luteal"
}

private val short get() = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
fun LocalDate.pretty(): String = format(short)
/** "Jan 2–5", or "Jan 30 – Feb 3" across months. */
fun prettyRange(a: LocalDate, b: LocalDate): String = when {
    a == b -> a.pretty()
    a.month == b.month && a.year == b.year -> "${a.pretty()}–${b.dayOfMonth}"
    else -> "${a.pretty()} – ${b.pretty()}"
}
fun Int.days(): String = if (this == 1) "1 day" else "$this days"
/** 95 -> "1:35". */
fun clockText(seconds: Int): String = "%d:%02d".format(seconds / 60, seconds % 60)
