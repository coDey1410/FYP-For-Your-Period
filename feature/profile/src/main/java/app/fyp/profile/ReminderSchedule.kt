// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import app.fyp.core.data.Reminder
import app.fyp.core.data.ReminderKind
import app.fyp.core.data.ReminderKind.*
import java.time.*
import java.time.temporal.ChronoUnit
import kotlin.math.max

/*
 * How each kind uses the Reminder row:
 *  - repeating: startDate + n * everyDays, at minuteOfDay in local time
 *  - one-off (everyDays = 0): startDate; switched off once delivered, so a missed one is still due
 *  - timers (TAMPON, CUP): fireAtMillis; switched off once delivered
 *  - forecast (SUPPLY_RESTOCK, PERIOD_SOON): everyDays is how many days before the estimated start
 */

val ReminderKind.isTimer get() = this == TAMPON || this == CUP
val ReminderKind.followsForecast get() = this == SUPPLY_RESTOCK || this == PERIOD_SOON
val ReminderKind.isDose get() = when (this) { PILL, PATCH, RING, INJECTION, SUPPLEMENT, MEDICATION -> true; else -> false }
val ReminderKind.isBirthControl get() = when (this) { PILL, PATCH, RING, INJECTION, IUD_RENEWAL, IMPLANT_RENEWAL -> true; else -> false }
/** The longest a timer may run. Leaflets give these as upper limits, so they are caps and not suggestions. */
val ReminderKind.maxHours get() = when (this) { TAMPON -> 8; CUP -> 12; else -> 0 }

data class FireContext(
    val now: Instant,
    val zone: ZoneId,
    /** Estimated period starts, soonest first. Empty when nothing is forecast. */
    val starts: List<LocalDate> = emptyList(),
    /** Timers aim this much early when Android will not promise to be on time. */
    val timerLead: Duration = Duration.ZERO,
)

/**
 * When [r] should next notify, or null for never. An instant at or before now means it is due and undelivered:
 * a phone that was off catches up on something recent, and skips what no longer makes sense.
 */
fun nextFire(r: Reminder, c: FireContext, done: Set<LocalDate> = emptySet(), lastDelivered: Instant? = null): Instant? {
    if (!r.enabled) return null
    if (r.kind.isTimer) return r.fireAtMillis?.let { Instant.ofEpochMilli(it) - c.timerLead }?.takeIf { it > c.now - Duration.ofHours(24) }
    val time = LocalTime.of(r.minuteOfDay.coerceIn(0, 1439) / 60, r.minuteOfDay.coerceIn(0, 1439) % 60)
    // A time skipped by daylight saving moves forward by the gap; a repeated one uses the first pass.
    fun at(d: LocalDate) = d.atTime(time).atZone(c.zone).toInstant()
    // With no record of delivery, nothing before now is owed. A clock that was moved back must not silence us either.
    fun floor(grace: Duration) = maxOf(c.now - grace, minOf(lastDelivered ?: c.now, c.now))

    if (r.kind.followsForecast) {
        val after = floor(Duration.ofHours(24))
        return c.starts.map { at(it.minusDays(max(0, r.everyDays).toLong())) }.filter { it > after }.minOrNull()
    }
    if (r.everyDays <= 0) return at(r.startDate).takeUnless { r.startDate in done }
    val after = floor(Duration.ofHours(if (r.everyDays == 1) 3 else 36))
    val gap = ChronoUnit.DAYS.between(r.startDate, after.atZone(c.zone).toLocalDate())
    var n = max(0L, Math.floorDiv(gap, r.everyDays.toLong()))
    while (true) {
        val d = r.startDate.plusDays(n * r.everyDays)
        if (at(d) > after && d !in done) return at(d)
        n++
    }
}

/**
 * The day a "done" tap belongs to. Taken at half past midnight, last night's 11pm pill is yesterday's:
 * filing it under today would silence tonight's reminder.
 */
fun doseDate(r: Reminder, now: ZonedDateTime, done: Set<LocalDate>): LocalDate {
    val today = now.toLocalDate(); val yesterday = today.minusDays(1)
    if (!r.kind.isDose || r.everyDays != 1 || yesterday in done || yesterday < r.startDate) return today
    val due = yesterday.atTime(LocalTime.of(r.minuteOfDay / 60, r.minuteOfDay % 60)).atZone(now.zone)
    return if (Duration.between(due, now) in Duration.ZERO..Duration.ofHours(6)) yesterday else today
}

/** Hours are capped here as well as in the UI, so no path can start a longer timer. */
fun startTimer(r: Reminder, hours: Int, nowMillis: Long): Reminder =
    r.copy(enabled = true, everyDays = 0, fireAtMillis = nowMillis + hours.coerceIn(1, r.kind.maxHours) * 3_600_000L)

/** Notification words that would mean nothing to someone looking over a shoulder. */
fun discreetCopy(r: Reminder): String = when (r.kind) {
    CHECK_IN -> if (r.minuteOfDay >= 17 * 60) "your evening check-in is ready" else "your check-in is ready"
    TAMPON, CUP -> "time for a little reset"
    PILL -> "your daily nudge is here"
    SUPPLEMENT, MEDICATION -> "a small thing for you today"
    PATCH, RING, INJECTION -> "something you planned is due today"
    IUD_RENEWAL, IMPLANT_RENEWAL -> "a date you saved has come around"
    SUPPLY_RESTOCK -> "a quick shop might be nice this week"
    PERIOD_SOON -> "a note from your calendar"
}
