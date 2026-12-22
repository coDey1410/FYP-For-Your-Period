package app.fyp.today

import androidx.compose.runtime.Composable
import app.fyp.core.design.Page

/** [reliefCard] and [stageCards] are slots filled by the care and modes modules. */
@Composable fun TodayScreen(reliefCard: @Composable () -> Unit = {}, stageCards: @Composable () -> Unit = {}) { Page("today") { reliefCard(); stageCards() } }
