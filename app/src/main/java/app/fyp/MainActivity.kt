// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.AppGraph
import app.fyp.core.Dest
import app.fyp.core.LocalGraph
import app.fyp.core.data.Settings
import app.fyp.core.design.FypTheme
import app.fyp.core.design.Notice
import app.fyp.core.design.Page
import app.fyp.core.design.Screen
import app.fyp.core.engine.Phase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** FragmentActivity because BiometricPrompt needs one. */
class MainActivity : FragmentActivity() {
    /** Where a widget or notification asked to go; cleared once the shell has navigated. */
    private var pending by mutableStateOf<Dest?>(null)

    private fun readTarget(intent: Intent?) {
        pending = when (intent?.getStringExtra("app.fyp.extra.OPEN")) {
            "quick_log" -> Dest.QuickLog(); "reminders" -> Dest.Reminders; else -> pending
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); readTarget(intent) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // On recreation the old intent is delivered again and must not navigate twice.
        if (savedInstanceState == null) readTarget(intent)
        enableEdgeToEdge()
        // Otherwise 3-button navigation gets an opaque white strip under the canvas.
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        // Keeps cycle data out of the recent-apps thumbnail.
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        setContent {
            // Opening SQLCipher and the Keystore takes a moment, so it must not block the first frame.
            val open by produceState<Result<Pair<AppGraph, Settings>>?>(null) {
                value = withContext(Dispatchers.IO) {
                    try { AppGraph.get(applicationContext).let { Result.success(it to it.repo.settingsNow()) } }
                    catch (e: CancellationException) { throw e }
                    catch (e: Throwable) { Result.failure(e) }
                }
            }
            val ready = open?.getOrNull()
            when {
                open == null -> FypTheme { Screen {} }
                ready == null -> FypTheme { Page("we can't open your data") {
                    Notice("The key that unlocks it is no longer available on this phone. Nothing has been deleted. Restarting your phone sometimes helps; otherwise, reinstall the app and restore an encrypted backup.")
                } }
                else -> {
                    val (graph, first) = ready
                    val settings by graph.repo.settings.collectAsStateWithLifecycle(first)
                    val phase by remember { phaseFlow(graph) }.collectAsStateWithLifecycle(null as Phase?)
                    FypTheme(settings.theme, settings.darkMode, phase, settings.haptics) {
                        CompositionLocalProvider(LocalGraph provides graph) { AppRoot(settings, pending) { pending = null } }
                    }
                }
            }
        }
    }
}
