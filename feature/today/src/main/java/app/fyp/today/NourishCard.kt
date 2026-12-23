// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import app.fyp.core.data.NutritionLog
import app.fyp.core.design.*
import kotlin.math.PI
import kotlin.math.sin

/** Water as a vessel that fills when tapped, and three nutrients that suit the phase. */
@Composable
fun NourishCard(log: NutritionLog, waterGoal: Int, nutrients: List<Nutrient>, onChange: ((NutritionLog) -> NutritionLog) -> Unit, onOpenEat: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading("water & a little fuel", Modifier.weight(1f))
            PillButton("food ideas", onOpenEat, Modifier.offset(x = 16.dp), ButtonKind.QUIET)
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WaterVessel(log.water, waterGoal, { by -> onChange { it.copy(water = (it.water + by).coerceIn(0, 30)) } }, Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                nutrients.forEach { n -> NutrientTap(n, n.get(log), { by -> onChange { n.add(it, by) } }) }
            }
        }
        Soft("tap to add. hold a nutrient to take one back.")
    }
}

@Composable
private fun WaterVessel(glasses: Int, goal: Int, onAdd: (Int) -> Unit, modifier: Modifier) {
    val c = Fyp.colors
    val haptic = rememberSoftHaptic()
    val fill by animateFloatAsState((glasses.toFloat() / goal.coerceAtLeast(1)).coerceIn(0f, 1f), Motion.soft(Motion.LONG), label = "water")
    val water = c.follicular.accent
    Box(
        modifier.heightIn(min = 168.dp).clip(CardShape).background(c.card).border(1.dp, c.hairline.copy(alpha = .7f), CardShape)
            .drawBehind {
                if (fill == 0f) return@drawBehind
                val level = size.height * (1f - .86f * fill - .04f)
                fun wave(shift: Float) = Path().apply {
                    moveTo(0f, size.height)
                    for (i in 0..40) lineTo(size.width * i / 40, level + 5.dp.toPx() * sin(i / 40f * 2 * PI.toFloat() + shift))
                    lineTo(size.width, size.height); close()
                }
                drawPath(wave(2.2f), water.copy(alpha = if (c.isDark) .16f else .18f))
                drawPath(wave(0f), water.copy(alpha = if (c.isDark) .26f else .26f))
            }
            .clickable(role = Role.Button, onClickLabel = "add a glass") { haptic(); onAdd(1) }
            .semantics(mergeDescendants = true) {
                contentDescription = "water, $glasses of $goal glasses"
            }.padding(18.dp),
    ) {
        Column(Modifier.align(Alignment.TopStart).clearAndSetSemantics {}) {
            Text("$glasses", style = Type.display.copy(fontSize = Type.display.fontSize * .8f, lineHeight = Type.display.lineHeight * .8f))
            Text("of $goal glasses", style = Type.small, color = c.text)
        }
        if (glasses > 0) RoundIcon(Icons.Rounded.Remove, "take a glass back", { haptic(); onAdd(-1) }, Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp))
    }
}

@Composable
private fun NutrientTap(n: Nutrient, count: Int, onAdd: (Int) -> Unit) {
    val c = Fyp.colors
    val haptic = rememberSoftHaptic()
    val shape = RoundedCornerShape(Radius.inner)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape)
            .background(if (count > 0) c.phase.accent.copy(alpha = if (c.isDark) .3f else .24f) else c.input)
            .combinedClickable(role = Role.Button, onClickLabel = "add one", onLongClickLabel = "take one back",
                onLongClick = { haptic(); onAdd(-1) }) { haptic(); onAdd(1) }
            .clearAndSetSemantics {
                contentDescription = "${n.label}, $count today"
                role = Role.Button
                onClick("add one") { onAdd(1); true }
                if (count > 0) customActions = listOf(CustomAccessibilityAction("take one back") { onAdd(-1); true })
            }.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(n.label, Modifier.weight(1f), style = Type.label)
        if (count == 0) Icon(Icons.Rounded.Add, null, Modifier.size(20.dp), tint = c.textSoft)
        else Text("$count", style = Type.heading, color = c.text)
    }
}
