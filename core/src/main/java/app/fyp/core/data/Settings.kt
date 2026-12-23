// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate

enum class LifeStage(val label: String) {
    CYCLE("Cycle & wellness"), TTC("Trying to conceive"), FAM("Fertility awareness"),
    PREGNANCY("Pregnancy"), MENOPAUSE("Perimenopause & menopause"), TEEN("First periods");
    /** Whether period forecasts make sense in this stage. */
    val predicts: Boolean get() = this != PREGNANCY
    /** Teens never see fertility or intimacy content. */
    val showsFertility: Boolean get() = this != TEEN
}
enum class ThemeId(val label: String) { BOTANICAL("Botanical Warm"), MATCHA("Matcha & Cloud"), LAVENDER("Dusk Lavender"), MONO("Minimal Monochrome") }
enum class DarkMode { SYSTEM, LIGHT, DARK }
enum class DiscreetIdentity(val label: String) { FYP("For Your Period"), LINEN("Linen"), AURA("Aura"), DAILY("Daily") }

/** Stored as one JSON row inside the encrypted database, because even the life stage is sensitive. */
@Serializable
data class Settings(
    val onboarded: Boolean = false,
    val typicalCycleLength: Int = 28,
    val typicalPeriodLength: Int = 5,
    val stage: LifeStage = LifeStage.CYCLE,
    /** Hormonal IUD, continuous pill, postpartum, amenorrhea: symptom tracking without bleeding logs. */
    val noBleeding: Boolean = false,
    val theme: ThemeId = ThemeId.BOTANICAL,
    val darkMode: DarkMode = DarkMode.SYSTEM,
    val identity: DiscreetIdentity = DiscreetIdentity.FYP,
    val lockEnabled: Boolean = false,
    val biometricUnlock: Boolean = false,
    /** Salted slow hash, never the PIN. Owned by the profile module. */
    val pinHash: String? = null,
    val fahrenheit: Boolean = false,
    val waterGoal: Int = 8,
    val conditions: Set<ConditionPack> = emptySet(),
    val customTags: List<String> = emptyList(),
    /** Off until the user turns it on; the only feature that uses the network. */
    val foodLookupEnabled: Boolean = false,
    val healthConnectEnabled: Boolean = false,
    /** Pregnancy: first day of last period, or the equivalent derived from a due date. */
    val pregnancyLmp: @Serializable(DateSerializer::class) LocalDate? = null,
    val voiceCues: Boolean = true,
    val haptics: Boolean = true,
    val widgetShowsCycle: Boolean = false,
) {
    val predicts: Boolean get() = stage.predicts && !noBleeding
    companion object {
        const val KEY = "settings"
        internal val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }
        fun decode(text: String?): Settings = text?.let { runCatching { json.decodeFromString<Settings>(it) }.getOrNull() } ?: Settings()
    }
}
