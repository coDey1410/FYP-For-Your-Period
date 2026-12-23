// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.design

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** One-tap "How's the pain now?" shown after any relief or movement session. Saves the 0..10 value picked. */
@Composable
fun PainCheckIn(before: Int?, onPick: (Int) -> Unit, onSkip: () -> Unit, modifier: Modifier = Modifier) {
    SoftCard(modifier) {
        Heading("How's the pain now?")
        Soft(if (before != null) "it was $before/10 when you started" else "one tap, so we learn what works for you")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (0..10).forEach { v -> Pill("$v", false, { onPick(v) }) }
        }
        PillButton("skip", onSkip, kind = ButtonKind.QUIET)
    }
}
