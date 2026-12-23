// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import app.fyp.core.data.Reminder
import app.fyp.core.data.ReminderKind
import app.fyp.core.data.ReminderKind.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class ReminderScheduleTest {
    private val ny = ZoneId.of("America/New_York")
    private fun at(text: String, zone: ZoneId = ny) = LocalDateTime.parse(text).atZone(zone).toInstant()
    private fun d(text: String) = LocalDate.parse(text)
    private fun r(kind: ReminderKind = PILL, minute: Int = 21 * 60, every: Int = 1, start: String = "2026-01-01", fire: Long? = null) = Reminder(1, kind, "x", true, minute, every, d(start), fire)
    private fun next(r: Reminder, now: String, done: Set<LocalDate> = emptySet(), last: String? = null, starts: List<LocalDate> = emptyList()) =
        nextFire(r, FireContext(at(now), ny, starts), done, last?.let { at(it) })

    @Test fun laterTodayThenTomorrow() {
        assertEquals(at("2026-05-01T21:00"), next(r(), "2026-05-01T08:00"))
        assertEquals(at("2026-05-02T21:00"), next(r(), "2026-05-01T21:00"))
    }
    @Test fun disabledAndFutureStart() {
        assertNull(next(r().copy(enabled = false), "2026-05-01T08:00"))
        assertEquals(at("2026-06-01T21:00"), next(r(start = "2026-06-01"), "2026-05-01T08:00"))
    }
    @Test fun takenEarlySkipsToday() = assertEquals(at("2026-05-02T21:00"), next(r(), "2026-05-01T08:00", setOf(d("2026-05-01"))))

    @Test fun springForwardMovesASkippedTime() {
        // 02:30 does not exist on 8 March 2026 in New York.
        assertEquals(at("2026-03-08T03:30"), next(r(minute = 150), "2026-03-08T00:10"))
        assertEquals(at("2026-03-09T02:30"), next(r(minute = 150), "2026-03-08T12:00"))
    }
    @Test fun fallBackFiresOnce() {
        val first = next(r(minute = 90), "2026-11-01T00:10")!!
        assertEquals(ZoneOffset.ofHours(-4), first.atZone(ny).offset)
        assertEquals(at("2026-11-02T01:30"), nextFire(r(minute = 90), FireContext(first.plusSeconds(3600), ny), lastDelivered = first))
    }
    @Test fun wallClockTimeHoldsAcrossDst() = assertEquals(9, next(r(PATCH, 540, 7, "2026-03-04"), "2026-03-05T00:00")!!.atZone(ny).hour)

    @Test fun intervalAfterYearsAway() {
        val n = next(r(PATCH, 540, 7, "2016-01-04"), "2026-05-06T12:00")!!.atZone(ny).toLocalDate()
        assertEquals(0L, java.time.temporal.ChronoUnit.DAYS.between(d("2016-01-04"), n) % 7); assertEquals(d("2026-05-11"), n)
    }
    @Test fun catchesUpOnlyOnRecentMisses() {
        assertEquals(at("2026-05-01T21:00"), next(r(), "2026-05-01T22:00", last = "2026-04-30T21:00"))
        assertEquals(at("2026-05-02T21:00"), next(r(), "2026-05-02T09:00", last = "2026-04-30T21:00"))
        assertEquals("no record means nothing is owed", at("2026-05-02T21:00"), next(r(), "2026-05-01T22:00"))
    }
    @Test fun clockMovedBackStillFires() = assertEquals(at("2026-05-01T21:00"), next(r(), "2026-05-01T08:00", last = "2026-09-01T21:00"))

    @Test fun oneOffStaysDueUntilDeliveredOrDone() {
        val iud = r(IUD_RENEWAL, 600, 0, "2026-05-01")
        assertEquals(at("2026-05-01T10:00"), next(iud, "2026-05-20T08:00"))
        assertNull(next(iud, "2026-05-20T08:00", setOf(d("2026-05-01"))))
    }
    @Test fun forecastKinds() {
        val starts = listOf(d("2026-05-10"), d("2026-06-07")); val soon = r(PERIOD_SOON, 540, 2)
        assertEquals(at("2026-05-08T09:00"), next(soon, "2026-05-01T08:00", starts = starts))
        assertEquals(at("2026-06-05T09:00"), next(soon, "2026-05-08T10:00", starts = starts))
        assertNull(next(soon, "2026-05-01T08:00"))
    }
    @Test fun timersAreCappedAndCatchUp() {
        val now = at("2026-05-01T08:00")
        assertEquals(now.toEpochMilli() + 8 * 3_600_000L, startTimer(r(TAMPON), 20, now.toEpochMilli()).fireAtMillis)
        assertEquals(now.toEpochMilli() + 12 * 3_600_000L, startTimer(r(CUP), 20, now.toEpochMilli()).fireAtMillis)
        val t = r(TAMPON, fire = now.toEpochMilli())
        assertEquals(now, next(t, "2026-05-01T11:00")); assertNull(next(t, "2026-05-03T11:00"))
        assertEquals(now.minusSeconds(1200), nextFire(t, FireContext(now.minusSeconds(7200), ny, timerLead = Duration.ofMinutes(20))))
    }
    @Test fun aLateDoseBelongsToLastNight() {
        fun day(now: String, done: Set<LocalDate> = emptySet(), minute: Int = 23 * 60) = doseDate(r(minute = minute), LocalDateTime.parse(now).atZone(ny), done)
        assertEquals(d("2026-05-01"), day("2026-05-02T00:30")); assertEquals(d("2026-05-02"), day("2026-05-02T00:30", setOf(d("2026-05-01"))))
        assertEquals(d("2026-05-02"), day("2026-05-02T09:00")); assertEquals(d("2026-05-02"), day("2026-05-02T00:30", minute = 480))
    }
    @Test fun discreetCopyNamesNothing() {
        val telling = Regex("period|pill|tampon|cup|cycle|blood|iud|ring|patch|implant|medic|contracept|pregnan|dose", RegexOption.IGNORE_CASE)
        ReminderKind.entries.forEach { assertFalse(discreetCopy(r(it)), telling.containsMatchIn(discreetCopy(r(it)))) }
    }
}
