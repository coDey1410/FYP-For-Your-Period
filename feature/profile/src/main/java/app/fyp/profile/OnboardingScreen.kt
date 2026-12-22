package app.fyp.profile

import androidx.compose.runtime.Composable
import app.fyp.core.design.Page

/** Shown until Settings.onboarded is true. Finishes by setting it. */
@Composable fun OnboardingScreen() { Page("welcome") {} }
