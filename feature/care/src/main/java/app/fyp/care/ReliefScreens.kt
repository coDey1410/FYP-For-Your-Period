package app.fyp.care

import androidx.compose.runtime.Composable
import app.fyp.core.design.Page

@Composable fun BreathingScreen() { Page("breathe") {} }
@Composable fun HeatTimerScreen() { Page("heat") {} }
@Composable fun ReliefGuideScreen(id: String) { Page("guide") {} }
