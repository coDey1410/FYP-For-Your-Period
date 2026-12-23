// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core

import androidx.compose.runtime.staticCompositionLocalOf
import java.time.LocalDate

/** Every destination a feature may open. The app module maps each one to a screen or sheet. */
sealed interface Dest {
    // Bottom tabs
    data object Today : Dest
    data object Calendar : Dest
    data class Care(val tab: CareTab = CareTab.RELIEF) : Dest
    data object Insights : Dest
    // Sheets
    data class QuickLog(val date: LocalDate? = null) : Dest
    // Full screens
    data class DetailedLog(val date: LocalDate? = null) : Dest
    data class StripScanner(val date: LocalDate? = null) : Dest
    data object Breathing : Dest
    data object HeatTimer : Dest
    data class ReliefGuide(val id: String) : Dest
    data object MealLog : Dest
    data class Player(val routineId: String) : Dest
    data object Stage : Dest
    data object FertilityChart : Dest
    data object Report : Dest
    data class Library(val articleId: String? = null) : Dest
    data object Profile : Dest
    data object Reminders : Dest
    data object Privacy : Dest
    data object Partner : Dest
}
enum class CareTab { RELIEF, EAT, MOVE }

interface Navigator {
    fun go(dest: Dest)
    fun back()
}
val LocalNavigator = staticCompositionLocalOf<Navigator> { object : Navigator { override fun go(dest: Dest) {}; override fun back() {} } }
