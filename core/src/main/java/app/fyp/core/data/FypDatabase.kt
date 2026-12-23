// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow as KFlow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.time.LocalDate

@Dao
interface FypDao {
    @Query("SELECT * FROM cycles ORDER BY start") fun cycles(): KFlow<List<CycleRow>>
    @Query("SELECT * FROM cycles ORDER BY start") suspend fun cyclesNow(): List<CycleRow>
    @Upsert suspend fun putCycles(rows: List<CycleRow>)
    @Query("DELETE FROM cycles") suspend fun clearCycles()
    @Transaction suspend fun replaceCycles(rows: List<CycleRow>) { clearCycles(); putCycles(rows) }

    @Query("SELECT * FROM daily_logs ORDER BY date") fun logs(): KFlow<List<DailyLog>>
    @Query("SELECT * FROM daily_logs ORDER BY date") suspend fun logsNow(): List<DailyLog>
    @Query("SELECT * FROM daily_logs WHERE date = :date") fun log(date: LocalDate): KFlow<DailyLog?>
    @Query("SELECT * FROM daily_logs WHERE date = :date") suspend fun logNow(date: LocalDate): DailyLog?
    @Upsert suspend fun putLogs(rows: List<DailyLog>)

    @Query("SELECT * FROM nutrition_logs ORDER BY date") fun nutrition(): KFlow<List<NutritionLog>>
    @Query("SELECT * FROM nutrition_logs ORDER BY date") suspend fun nutritionNow(): List<NutritionLog>
    @Query("SELECT * FROM nutrition_logs WHERE date = :date") suspend fun nutritionNow(date: LocalDate): NutritionLog?
    @Upsert suspend fun putNutrition(rows: List<NutritionLog>)

    @Query("SELECT * FROM meals ORDER BY atMillis DESC") fun meals(): KFlow<List<Meal>>
    @Query("SELECT * FROM meals ORDER BY atMillis") suspend fun mealsNow(): List<Meal>
    @Upsert suspend fun putMeals(rows: List<Meal>)
    @Delete suspend fun deleteMeal(row: Meal)

    @Query("SELECT * FROM relief_sessions ORDER BY startedAtMillis DESC") fun relief(): KFlow<List<ReliefSession>>
    @Query("SELECT * FROM relief_sessions ORDER BY startedAtMillis") suspend fun reliefNow(): List<ReliefSession>
    @Upsert suspend fun putReliefs(rows: List<ReliefSession>)
    @Insert suspend fun addRelief(row: ReliefSession): Long

    @Query("SELECT * FROM workout_sessions ORDER BY startedAtMillis DESC") fun workouts(): KFlow<List<WorkoutSession>>
    @Query("SELECT * FROM workout_sessions ORDER BY startedAtMillis") suspend fun workoutsNow(): List<WorkoutSession>
    @Upsert suspend fun putWorkouts(rows: List<WorkoutSession>)
    @Insert suspend fun addWorkout(row: WorkoutSession): Long

    @Query("SELECT * FROM reminders ORDER BY id") fun reminders(): KFlow<List<Reminder>>
    @Query("SELECT * FROM reminders ORDER BY id") suspend fun remindersNow(): List<Reminder>
    @Upsert suspend fun putReminders(rows: List<Reminder>)
    @Insert suspend fun addReminder(row: Reminder): Long
    @Delete suspend fun deleteReminder(row: Reminder)
    @Query("SELECT * FROM reminder_events ORDER BY atMillis DESC") fun reminderEvents(): KFlow<List<ReminderEvent>>
    @Query("SELECT * FROM reminder_events ORDER BY atMillis") suspend fun reminderEventsNow(): List<ReminderEvent>
    @Upsert suspend fun putReminderEvents(rows: List<ReminderEvent>)

    @Query("SELECT * FROM life_events ORDER BY startMillis DESC") fun lifeEvents(): KFlow<List<LifeEvent>>
    @Query("SELECT * FROM life_events ORDER BY startMillis") suspend fun lifeEventsNow(): List<LifeEvent>
    @Upsert suspend fun putLifeEvents(rows: List<LifeEvent>)
    @Insert suspend fun addLifeEvent(row: LifeEvent): Long
    @Delete suspend fun deleteLifeEvent(row: LifeEvent)

    @Query("SELECT * FROM settings") fun settings(): KFlow<List<SettingRow>>
    @Query("SELECT * FROM settings") suspend fun settingsNow(): List<SettingRow>
    @Upsert suspend fun putSettings(rows: List<SettingRow>)
}

@Database(
    entities = [CycleRow::class, DailyLog::class, NutritionLog::class, Meal::class, ReliefSession::class, WorkoutSession::class,
        Reminder::class, ReminderEvent::class, LifeEvent::class, SettingRow::class],
    version = 1,
)
@TypeConverters(Converters::class)
abstract class FypDatabase : RoomDatabase() {
    abstract fun dao(): FypDao

    companion object {
        const val FILE = "fyp.db"

        /** The only way the app opens its data: SQLCipher, with a random key wrapped by the Android Keystore. */
        fun encrypted(context: Context): FypDatabase {
            System.loadLibrary("sqlcipher")
            val key = DatabaseKey.loadOrCreate(context)
            return Room.databaseBuilder(context, FypDatabase::class.java, FILE)
                .openHelperFactory(SupportOpenHelperFactory(key))
                .build()
        }

        /** Unencrypted and in memory. For tests and previews only. */
        fun inMemory(context: Context): FypDatabase =
            Room.inMemoryDatabaseBuilder(context, FypDatabase::class.java).allowMainThreadQueries().build()
    }
}
