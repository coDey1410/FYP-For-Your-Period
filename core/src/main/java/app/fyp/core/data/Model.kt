// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.fyp.core.engine.CervicalFluid
import app.fyp.core.engine.Phase
import kotlinx.serialization.Serializable
import java.time.LocalDate

/*
 * Every table is @Serializable so export and encrypted backup cover it automatically (see Archive).
 * Enum constants are stored by name: rename none of them without a migration.
 */

enum class Flow { SPOTTING, LIGHT, MEDIUM, HEAVY, SUPER_HEAVY }
enum class BloodColor { PINK, BRIGHT_RED, DARK_RED, BROWN, BLACK, ORANGE_GREY }
enum class ClotSize { NONE, SMALL, MEDIUM, LARGE }
enum class PainArea(val label: String) {
    PELVIS("pelvis"), LOWER_BACK("lower back"), HEAD("head / migraine"), BREASTS("breasts"),
    GI("tummy / bloating"), JOINTS("joints"), LEGS("legs")
}
enum class Mood(val label: String) {
    CALM("calm"), HAPPY("happy"), ENERGISED("energised"), TENDER("tender"), LOW("low"),
    ANXIOUS("anxious"), IRRITABLE("irritable"), FOGGY("foggy")
}

@Entity(tableName = "cycles")
@Serializable
data class CycleRow(
    @PrimaryKey val start: @Serializable(DateSerializer::class) LocalDate,
    val end: @Serializable(DateSerializer::class) LocalDate? = null,
    val atypical: Boolean = false,
    /** stress, travel, illness, emergency contraception, or free text. */
    val atypicalReason: String? = null,
)

/** One row per calendar day. A null field was not logged, which is different from zero. */
@Entity(tableName = "daily_logs")
@Serializable
data class DailyLog(
    @PrimaryKey val date: @Serializable(DateSerializer::class) LocalDate,
    val flow: Flow? = null,
    /** 0..10; 0 means "logged, no pain". */
    val pain: Int? = null,
    val mood: Mood? = null,
    val painAreas: Set<PainArea> = emptySet(),
    // Tier 2: bleeding
    val bloodColor: BloodColor? = null,
    val clots: ClotSize? = null,
    val padChanges: Int = 0,
    val tamponChanges: Int = 0,
    val cupChanges: Int = 0,
    val discChanges: Int = 0,
    /** Symptom id to severity 1..3. Ids live in [Symptoms], plus "custom:<name>" for the user's own tags. */
    val symptoms: Map<String, Int> = emptyMap(),
    // Tier 2: fertility
    /** Hundredths of a degree Celsius, whatever unit is displayed. */
    val bbtCenti: Int? = null,
    val fluid: CervicalFluid? = null,
    val lhRatio: Float? = null,
    val hcgRatio: Float? = null,
    val manualOvulation: Boolean = false,
    val intimacy: Boolean? = null,
    val protectedIntimacy: Boolean? = null,
    val sleepMinutes: Int? = null,
    val weightGrams: Int? = null,
    val note: String = "",
)

@Entity(tableName = "nutrition_logs")
@Serializable
data class NutritionLog(
    @PrimaryKey val date: @Serializable(DateSerializer::class) LocalDate,
    val water: Int = 0,
    val iron: Int = 0,
    val magnesium: Int = 0,
    val omega3: Int = 0,
    val protein: Int = 0,
    val fiber: Int = 0,
    val caffeine: Int = 0,
    val salt: Int = 0,
    val sugar: Int = 0,
    val alcohol: Int = 0,
)

/** Deliberately has no calorie field. */
@Entity(tableName = "meals", indices = [Index("date")])
@Serializable
data class Meal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: @Serializable(DateSerializer::class) LocalDate,
    val atMillis: Long,
    val name: String,
    val barcode: String? = null,
    val tags: Set<String> = emptySet(),
)

enum class ReliefType(val label: String) { BREATHING("breathing"), HEAT("heating pad"), MASSAGE("self-massage"), REST("restorative rest"), STRETCH("stretch") }

@Entity(tableName = "relief_sessions", indices = [Index("date")])
@Serializable
data class ReliefSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: @Serializable(DateSerializer::class) LocalDate,
    val startedAtMillis: Long,
    val type: ReliefType,
    val durationSeconds: Int,
    val cycleDay: Int? = null,
    val cyclePhase: Phase? = null,
    val painBefore: Int? = null,
    val painAfter: Int? = null,
)

@Entity(tableName = "workout_sessions", indices = [Index("date")])
@Serializable
data class WorkoutSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: @Serializable(DateSerializer::class) LocalDate,
    val startedAtMillis: Long,
    val routineId: String,
    val routineTitle: String,
    @ColumnInfo(name = "total_duration_seconds") val totalDurationSeconds: Int,
    @ColumnInfo(name = "exercises_completed") val exercisesCompleted: Int,
    @ColumnInfo(name = "cycle_day") val cycleDay: Int? = null,
    @ColumnInfo(name = "cycle_phase") val cyclePhase: Phase? = null,
    @ColumnInfo(name = "pain_before") val painBefore: Int? = null,
    @ColumnInfo(name = "pain_after") val painAfter: Int? = null,
)

enum class ReminderKind { PILL, PATCH, RING, INJECTION, IUD_RENEWAL, IMPLANT_RENEWAL, TAMPON, CUP, SUPPLEMENT, MEDICATION, SUPPLY_RESTOCK, CHECK_IN, PERIOD_SOON }

@Entity(tableName = "reminders")
@Serializable
data class Reminder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: ReminderKind,
    val title: String,
    val enabled: Boolean = true,
    /** Minutes after midnight for daily and date-based reminders. */
    val minuteOfDay: Int = 20 * 60,
    /** Repeat every n days; 0 for one-off. */
    val everyDays: Int = 1,
    val startDate: @Serializable(DateSerializer::class) LocalDate,
    /** For change timers (tampon, cup): the exact moment to fire. */
    val fireAtMillis: Long? = null,
)

/** A dose or change marked as done. */
@Entity(tableName = "reminder_events", indices = [Index("reminderId")])
@Serializable
data class ReminderEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val reminderId: Long,
    val date: @Serializable(DateSerializer::class) LocalDate,
    val atMillis: Long,
)

enum class LifeEventType { KICK_SESSION, CONTRACTION }

/** Timed pregnancy-mode events. */
@Entity(tableName = "life_events", indices = [Index("startMillis")])
@Serializable
data class LifeEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: LifeEventType,
    val startMillis: Long,
    val endMillis: Long? = null,
    val count: Int = 0,
)

@Entity(tableName = "settings")
@Serializable
data class SettingRow(@PrimaryKey val key: String, val value: String)

/** Built-in symptom ids. Shown lower-case; ids are stable storage keys. */
data class Symptom(val id: String, val label: String, val group: Group) {
    enum class Group { BODY, MIND, MENOPAUSE, CONDITION }
}

enum class ConditionPack(val label: String, val symptomIds: List<String>) {
    PCOS("PCOS", listOf("acne", "hair_growth", "hair_thinning", "sugar_cravings", "fatigue", "weight_change")),
    ENDOMETRIOSIS("Endometriosis", listOf("deep_pelvic_pain", "painful_sex", "painful_bowel", "painful_urination", "leg_pain", "nausea", "fatigue")),
    PMDD("PMDD", listOf("hopelessness", "rage", "overwhelm", "rejection_sensitivity", "anxiety", "insomnia")),
    ADENOMYOSIS("Adenomyosis", listOf("heavy_pressure", "deep_pelvic_pain", "bloating", "painful_sex", "fatigue")),
    FIBROIDS("Fibroids", listOf("heavy_pressure", "frequent_urination", "constipation", "leg_pain", "bloating")),
}

object Symptoms {
    private fun g(group: Symptom.Group, vararg p: Pair<String, String>) = p.map { Symptom(it.first, it.second, group) }
    val all: List<Symptom> =
        g(Symptom.Group.BODY, "bloating" to "bloating", "acne" to "breakouts", "fatigue" to "fatigue", "nausea" to "nausea",
            "tender_breasts" to "tender breasts", "headache" to "headache", "constipation" to "constipation", "diarrhea" to "loose tummy",
            "cravings" to "cravings", "insomnia" to "trouble sleeping") +
        g(Symptom.Group.MIND, "anxiety" to "anxiety", "irritability" to "irritability", "brain_fog" to "brain fog", "sensitivity" to "sensitivity",
            "good_focus" to "good focus", "motivated" to "motivated", "high_energy" to "high energy", "low_energy" to "low energy",
            "high_libido" to "high libido", "low_libido" to "low libido") +
        g(Symptom.Group.MENOPAUSE, "hot_flash" to "hot flashes", "night_sweats" to "night sweats", "sleep_disruption" to "broken sleep",
            "vaginal_dryness" to "dryness", "palpitations" to "palpitations") +
        g(Symptom.Group.CONDITION, "hair_growth" to "new hair growth", "hair_thinning" to "hair thinning", "sugar_cravings" to "sugar cravings",
            "weight_change" to "weight change", "deep_pelvic_pain" to "deep pelvic pain", "painful_sex" to "painful sex",
            "painful_bowel" to "painful bowel movements", "painful_urination" to "painful urination", "leg_pain" to "leg pain",
            "hopelessness" to "hopelessness", "rage" to "sudden anger", "overwhelm" to "overwhelm", "rejection_sensitivity" to "rejection sensitivity",
            "heavy_pressure" to "heavy pelvic pressure", "frequent_urination" to "frequent urination")
    private val byId = all.associateBy { it.id }
    fun label(id: String): String = byId[id]?.label ?: id.removePrefix("custom:")
}
