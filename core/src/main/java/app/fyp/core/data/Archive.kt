// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A complete copy of the user's data: the format of JSON export and of the plaintext inside a backup. */
@Serializable
data class Archive(
    val format: Int = 1,
    val cycles: List<CycleRow> = emptyList(),
    val dailyLogs: List<DailyLog> = emptyList(),
    val nutrition: List<NutritionLog> = emptyList(),
    val meals: List<Meal> = emptyList(),
    val relief: List<ReliefSession> = emptyList(),
    val workouts: List<WorkoutSession> = emptyList(),
    val reminders: List<Reminder> = emptyList(),
    val reminderEvents: List<ReminderEvent> = emptyList(),
    val lifeEvents: List<LifeEvent> = emptyList(),
    val settings: Settings = Settings(),
) {
    fun toJson(): String = json.encodeToString(serializer(), this)
    companion object {
        private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
        fun fromJson(text: String): Archive = json.decodeFromString(serializer(), text)
    }
}
