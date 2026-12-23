// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp

import androidx.compose.ui.test.*
import app.fyp.testkit.SnapTest
import org.junit.Test

class ShellTest : SnapTest() {
    @Test fun today() = snap("today") { MainShell() }
    @Test fun todayDark() = snap("today", dark = true) { MainShell() }
    @Test fun tabsAndSheet() {
        show { MainShell() }
        listOf("Calendar", "Care", "Insights", "Today").forEach { rule.onNodeWithText(it).performClick(); settle(); capture("tab-${it.lowercase()}") }
        rule.onNodeWithContentDescription("Quick log").performClick(); settle()
    }
}
