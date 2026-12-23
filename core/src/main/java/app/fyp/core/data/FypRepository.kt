// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.data

import androidx.room.withTransaction
import app.fyp.core.engine.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.flow.Flow as KFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate

/**
 * Single door to the user's data. Reads are flows that re-emit on change; writes are suspend functions
 * that take a transform, so two screens editing different fields of one day cannot overwrite each other.
 */
class FypRepository(private val db: FypDatabase, private val scope: CoroutineScope, val clock: Clock = Clock.systemDefaultZone()) {
    val dao: FypDao = db.dao()
    private val writes = Mutex()

    fun today(): LocalDate = LocalDate.now(clock)

    /** Re-emits when the date rolls over while the app is open. */
    val todayFlow: KFlow<LocalDate> = flow { while (true) { emit(today()); delay(30_000) } }.distinctUntilChanged()

    val settings: KFlow<Settings> = dao.settings()
        .map { rows -> Settings.decode(rows.find { it.key == Settings.KEY }?.value) }.distinctUntilChanged()
    val cycles: KFlow<List<CycleRow>> = dao.cycles()
    val logs: KFlow<List<DailyLog>> = dao.logs()

    /** The computed cycle, shared by all screens. Emits first once data is loaded. */
    val snapshot: SharedFlow<CycleSnapshot> = combine(todayFlow, cycles, logs, settings, ::compute)
        .distinctUntilChanged { a, b -> a === b }
        .shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    suspend fun settingsNow(): Settings = Settings.decode(dao.settingsNow().find { it.key == Settings.KEY }?.value)
    suspend fun snapshotNow(): CycleSnapshot = compute(today(), dao.cyclesNow(), dao.logsNow(), settingsNow())

    private fun compute(today: LocalDate, cycles: List<CycleRow>, logs: List<DailyLog>, s: Settings): CycleSnapshot {
        val periods = cycles.map { it.toPeriod() }
        return CycleEngine.snapshot(
            today, periods, Fertility.ovulations(periods, logs.mapNotNull { it.toSign() }),
            EngineConfig(s.typicalCycleLength, s.typicalPeriodLength, s.predicts),
        )
    }

    suspend fun updateSettings(change: (Settings) -> Settings) = writes.withLock {
        val next = change(settingsNow())
        dao.putSettings(listOf(SettingRow(Settings.KEY, Settings.json.encodeToString(Settings.serializer(), next))))
    }

    fun log(date: LocalDate): KFlow<DailyLog> = dao.log(date).map { it ?: DailyLog(date) }
    suspend fun updateLog(date: LocalDate, change: (DailyLog) -> DailyLog) = writes.withLock {
        dao.putLogs(listOf(change(dao.logNow(date) ?: DailyLog(date)).copy(date = date)))
    }

    fun nutrition(date: LocalDate): KFlow<NutritionLog> = dao.nutrition().map { all -> all.find { it.date == date } ?: NutritionLog(date) }.distinctUntilChanged()
    suspend fun updateNutrition(date: LocalDate, change: (NutritionLog) -> NutritionLog) = writes.withLock {
        dao.putNutrition(listOf(change(dao.nutritionNow(date) ?: NutritionLog(date)).copy(date = date)))
    }

    suspend fun startPeriod(date: LocalDate) = editPeriods { PeriodEditor.start(it, date) }
    suspend fun endPeriod(date: LocalDate) = editPeriods { PeriodEditor.end(it, date) }
    suspend fun removePeriod(start: LocalDate) = editPeriods { PeriodEditor.remove(it, start) }
    suspend fun setAtypical(start: LocalDate, atypical: Boolean, reason: String? = null) = writes.withLock {
        dao.putCycles(dao.cyclesNow().filter { it.start == start }.map { it.copy(atypical = atypical, atypicalReason = reason.takeIf { atypical }) })
    }

    /** Undo support: puts [before] back, but only if the periods still equal [expected]. Returns whether it did. */
    suspend fun restoreCycles(before: List<CycleRow>, expected: List<CycleRow>): Boolean = writes.withLock {
        (dao.cyclesNow() == expected).also { if (it) dao.replaceCycles(before) }
    }

    private suspend fun editPeriods(edit: (List<Period>) -> List<Period>) = writes.withLock {
        val rows = dao.cyclesNow()
        val before = rows.map { it.toPeriod() }
        val after = edit(before)
        if (after != before) dao.replaceCycles(after.map { p ->
            // A moved start keeps the reason of the row it came from (matched by end when the start changed).
            val old = rows.find { it.start == p.start } ?: rows.find { r -> after.none { it.start == r.start } }
            CycleRow(p.start, p.end, p.atypical, old?.atypicalReason.takeIf { p.atypical })
        })
    }

    /** Records a finished relief session, stamping date, cycle day and phase. Returns its id for the later check-in. */
    suspend fun addRelief(type: ReliefType, startedAtMillis: Long, durationSeconds: Int, painBefore: Int?, painAfter: Int? = null): Long {
        val s = snapshotNow()
        return dao.addRelief(ReliefSession(0, s.today, startedAtMillis, type, durationSeconds, s.cycleDay, s.phase, painBefore, painAfter))
    }
    suspend fun setReliefPainAfter(id: Long, painAfter: Int) {
        dao.reliefNow().find { it.id == id }?.let { dao.putReliefs(listOf(it.copy(painAfter = painAfter))) }
    }

    suspend fun archive() = db.withTransaction {
        Archive(1, dao.cyclesNow(), dao.logsNow(), dao.nutritionNow(), dao.mealsNow(), dao.reliefNow(), dao.workoutsNow(),
            dao.remindersNow(), dao.reminderEventsNow(), dao.lifeEventsNow(), settingsNow())
    }

    /** Replaces everything with [a], atomically. */
    suspend fun restore(a: Archive) = writes.withLock {
        db.withTransaction {
            // Not clearAllTables(): that cannot run inside a transaction.
            listOf("cycles", "daily_logs", "nutrition_logs", "meals", "relief_sessions", "workout_sessions", "reminders", "reminder_events", "life_events", "settings")
                .forEach { db.openHelper.writableDatabase.execSQL("DELETE FROM $it") }
            dao.putCycles(a.cycles); dao.putLogs(a.dailyLogs); dao.putNutrition(a.nutrition); dao.putMeals(a.meals)
            dao.putReliefs(a.relief); dao.putWorkouts(a.workouts); dao.putReminders(a.reminders)
            dao.putReminderEvents(a.reminderEvents); dao.putLifeEvents(a.lifeEvents)
            dao.putSettings(listOf(SettingRow(Settings.KEY, Settings.json.encodeToString(Settings.serializer(), a.settings))))
        }
    }

    fun close() = db.close()
}

fun CycleRow.toPeriod() = Period(start, end, atypical)
fun DailyLog.toSign(): FertilitySign? =
    if (bbtCenti == null && lhRatio == null && fluid == null && !manualOvulation) null
    else FertilitySign(date, bbtCenti, lhRatio, fluid, manualOvulation)
