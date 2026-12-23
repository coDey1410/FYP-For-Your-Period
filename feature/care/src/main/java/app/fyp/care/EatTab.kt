// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.*
import app.fyp.core.data.*
import app.fyp.core.design.*
import app.fyp.core.engine.Phase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.sin
import kotlin.random.Random

private data class EatUi(val today: LocalDate, val phase: Phase?, val settings: Settings, val food: NutritionLog, val diet: Diet)

@Volatile private var cachedBook: FoodBook? = null
internal suspend fun foodBook(context: Context): FoodBook = cachedBook ?: withContext(Dispatchers.IO) {
    FoodBook.parse(context.assets.open("care_foods.json").bufferedReader().use { it.readText() }).also { cachedBook = it }
}

/** Tab body, placed inside a scrolling column with 16dp spacing. */
@Composable fun EatTab() {
    val graph = LocalGraph.current; val repo = graph.repo; val nav = LocalNavigator.current; val context = LocalContext.current
    val book by produceState(cachedBook) { value = foodBook(context) }
    val ui by remember(repo) {
        repo.snapshot.flatMapLatest { s ->
            combine(repo.settings, repo.nutrition(s.today), CareStore(repo).row(CareStore.DIET)) { settings, food, diet ->
                EatUi(s.today, s.phase, settings, food, Diet.entries.find { it.name == diet } ?: Diet.EVERYTHING)
            }
        }
    }.collectAsStateWithLifecycle(null)
    val b = book ?: return; val u = ui ?: return
    val stage = u.settings.stage; val pregnant = stage == LifeStage.PREGNANCY
    val set = b.setFor(u.phase, stage)
    fun edit(change: (NutritionLog) -> NutritionLog) { graph.scope.launch { repo.updateNutrition(u.today, change) } }

    Ideas(set, u.phase.takeIf { !pregnant }, foodsFor(set, u.diet, u.today), u.diet) { d -> graph.scope.launch { CareStore(repo).put(CareStore.DIET, d.name) } }
    if (pregnant) Notice("Cook meat, fish and eggs through. Leave out alcohol, unpasteurized milk and cheese, and high-mercury fish like swordfish. Keep caffeine to about 200 mg a day, roughly one or two cups of coffee.", title = "the basics in pregnancy")
    Water(u.food.water, u.settings.waterGoal) { by -> edit { it.copy(water = (it.water + by).coerceIn(0, 40)) } }
    TallyCard("got some of these?", "one tap each time. no targets, no totals to hit.", Tally.nutrients(), u.food, Fyp.colors.follicular) { t, by -> edit { t.set(it, (t.get(it) + by).coerceIn(0, Tally.MAX)) } }
    TallyCard("worth noticing", "just notes, so insights can look for patterns in how you feel.", Tally.triggers(stage), u.food, Fyp.colors.luteal) { t, by -> edit { t.set(it, (t.get(it) + by).coerceIn(0, Tally.MAX)) } }
    Teas(if (pregnant) emptyList() else rotate(b.teas, u.today, 2))
    SoftCard(onClick = { nav.go(Dest.MealLog) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Heading("meal log"); Soft("jot down what you ate, if you want to") }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Fyp.colors.phase.ink)
        }
    }
}

@Composable
private fun Ideas(set: FoodSet, phase: Phase?, foods: List<Food>, diet: Diet, onDiet: (Diet) -> Unit) {
    val c = Fyp.colors
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (phase != null) Text("${phase.label.lowercase()} phase, estimated", style = Type.label, color = c.phase.ink)
        Text(set.title, Modifier.semantics { heading() }, style = Type.title)
        Text(set.intro, style = Type.body, color = c.textSoft)
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { Diet.entries.forEach { d -> Pill(d.label, d == diet, { onDiet(d) }) } }
    val first = foods.firstOrNull() ?: return
    Column(Modifier.fillMaxWidth().clip(CardShape).background(c.phase.aura)) {
        Box(Modifier.fillMaxWidth().height(168.dp), Alignment.Center) { FoodArt(first, Modifier.size(240.dp, 160.dp)) }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(first.name, style = Type.title); Text(first.note, style = Type.body); Nutrients(first)
        }
    }

    // Runs to the screen edge, past the page gutter, so it reads as a shelf that continues.
    Row(Modifier.bleed(20.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
        foods.drop(1).forEach { f ->
            Column(Modifier.width(212.dp).fillMaxHeight().clip(CardShape).background(c.card).border(1.dp, c.hairline.copy(alpha = .7f), CardShape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FoodArt(f, Modifier.offset(x = (-18).dp).size(108.dp, 72.dp)); Text(f.name, style = Type.heading); Soft(f.note)
                Spacer(Modifier.weight(1f)); Nutrients(f)
            }
        }
    }
    Soft(if (phase != null) "Ideas, not rules. Eating by phase is a gentle framework, not settled science, so eat what suits you. New ones tomorrow." else "Ideas, not rules. New ones tomorrow.")
}

private fun Modifier.bleed(by: androidx.compose.ui.unit.Dp) = layout { m, c ->
    val p = m.measure(c.copy(minWidth = 0, maxWidth = c.maxWidth + 2 * by.roundToPx()))
    layout(c.maxWidth, p.height) { p.place(-by.roundToPx(), 0) }
}

@Composable
private fun Nutrients(f: Food) { if (f.nutrients.isNotEmpty()) Text("has ${f.nutrients.joinToString(", ")}", style = Type.small, color = Fyp.colors.phase.ink) }

@Composable
private fun Water(value: Int, goal: Int, onAdd: (Int) -> Unit) {
    val c = Fyp.colors; val tick = rememberSoftHaptic()
    val level by animateFloatAsState((value / goal.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f), if (LocalReduceMotion.current) androidx.compose.animation.core.snap() else Motion.soft(Motion.LONG), label = "water")
    Box(Modifier.fillMaxWidth().clip(CardShape).background(c.card).border(1.dp, c.hairline.copy(alpha = .7f), CardShape)) {
        // The card itself fills up.
        Canvas(Modifier.matchParentSize()) {
            if (level > 0f) {
                val top = size.height * (1f - .86f * level); val wave = 5.dp.toPx()
                fun surface(shift: Float) = Path().apply { moveTo(0f, size.height); var x = 0f; while (x <= size.width) { lineTo(x, top + wave * sin(x / size.width * 7f + shift)); x += 6f }; lineTo(size.width, size.height); close() }
                drawPath(surface(1.8f), c.follicular.accent.copy(alpha = .16f)); drawPath(surface(0f), c.follicular.accent.copy(alpha = .20f))
            }
        }
        Row(Modifier.padding(20.dp).semantics { contentDescription = "water: $value of $goal glasses" }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("water", style = Type.bodyStrong)
                Row(verticalAlignment = Alignment.Bottom) { Text("$value", style = Type.display); Text(" of $goal glasses", Modifier.padding(bottom = 12.dp), style = Type.body) }
            }
            if (value > 0) { RoundIcon(Icons.Rounded.Remove, "One glass less", { tick(); onAdd(-1) }); Spacer(Modifier.width(8.dp)) }
            Box(Modifier.size(64.dp).clip(CircleShape).background(c.follicular.ink).clickable(role = Role.Button, onClickLabel = "Add a glass") { tick(); onAdd(1) }, Alignment.Center) { Icon(Icons.Rounded.Add, "Add a glass", Modifier.size(28.dp), tint = c.onInk) }
        }
    }
}

@Composable
private fun TallyCard(title: String, detail: String, items: List<Tally>, food: NutritionLog, tone: PhaseColors, onAdd: (Tally, Int) -> Unit) = SoftCard {
    Heading(title); Soft(detail); Spacer(Modifier.height(2.dp))
    items.chunked(2).forEach { pair ->
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) { pair.forEach { t -> TallyTile(t, t.get(food), tone, Modifier.weight(1f)) { onAdd(t, it) } } }
    }
}

/** The whole tile adds one. The minus only appears once there is something to take back. */
@Composable
private fun TallyTile(t: Tally, value: Int, tone: PhaseColors, modifier: Modifier, onAdd: (Int) -> Unit) {
    val c = Fyp.colors; val tick = rememberSoftHaptic(); val shape = RoundedCornerShape(Radius.inner)
    Box(modifier.fillMaxHeight().heightIn(min = 92.dp).clip(shape).background(if (value > 0) tone.accent.copy(alpha = if (c.isDark) .24f else .22f) else c.input)
        .clickable(role = Role.Button, onClickLabel = "Add one") { tick(); onAdd(1) }.semantics { stateDescription = "$value today" }) {
        Column(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 14.dp)) {
            // Wraps under the label at large font sizes instead of running into the minus.
            FlowRow(Modifier.heightIn(min = 34.dp).padding(end = if (value > 0) 20.dp else 0.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(t.label, style = Type.bodyStrong, softWrap = false)
                if (value > 0) Text("$value", style = Type.heading, color = tone.ink)
            }
            Soft(t.hint)
        }
        if (value > 0) Box(Modifier.align(Alignment.TopEnd).size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Take one ${t.label} back") { tick(); onAdd(-1) }, Alignment.Center) {
            Icon(Icons.Rounded.Remove, "Less ${t.label}", Modifier.size(20.dp), tint = c.text)
        }
    }
}

@Composable
private fun Teas(teas: List<Tea>) {
    val c = Fyp.colors
    if (teas.isEmpty()) { Soft("Herbal teas vary a lot in pregnancy. Your midwife can tell you which are fine for you."); return }
    SoftCard(tint = c.ovulatory.aura) {
        Heading("put the kettle on")
        teas.forEachIndexed { i, t ->
            if (i > 0) Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(c.text.copy(alpha = .1f)))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(t.name, style = Type.bodyStrong); Text(t.note, style = Type.body)
                if (t.care.isNotEmpty()) Text(t.care, style = Type.small, color = c.ovulatory.ink)
            }
        }
        Soft("If you're pregnant, breastfeeding or on medication, check herbal teas with a pharmacist.")
    }
}

/** Small abstract dishes, each a little different: the food's name seeds the arrangement. */
@Composable
internal fun FoodArt(food: Food, modifier: Modifier) {
    val c = Fyp.colors
    Canvas(modifier) {
        val k = minOf(size.width / 120f, size.height / 80f); val rnd = Random(food.name.hashCode())
        val tones = listOf(c.menstrual.accent, c.follicular.accent, c.ovulatory.accent, c.luteal.accent).shuffled(rnd)
        val china = if (c.isDark) lerp(c.input, c.text, .12f) else lerp(c.canvas, Color.White, .6f); val rim = if (c.isDark) lerp(c.input, c.text, .28f) else lerp(c.hairline, c.text, .12f)
        withTransform({ translate((size.width - 120 * k) / 2, (size.height - 80 * k) / 2); scale(k, k, Offset.Zero) }) {
            fun leaf(x: Float, y: Float, a: Float, s: Float, color: Color) = withTransform({ translate(x, y); rotate(a, Offset.Zero) }) {
                drawPath(Path().apply { moveTo(0f, 0f); quadraticTo(s * .5f, -s * .42f, s, 0f); quadraticTo(s * .5f, s * .42f, 0f, 0f) }, color)
            }
            drawOval(c.text.copy(alpha = if (c.isDark) .0f else .07f), Offset(22f, 66f), Size(76f, 9f))
            when (food.art) {
                "plate", "snack" -> {
                    val r = if (food.art == "plate") 35f else 28f
                    drawCircle(china, r, Offset(60f, 38f)); drawCircle(rim, r, Offset(60f, 38f), style = Stroke(.9f)); drawCircle(rim.copy(alpha = .6f), r - 6f, Offset(60f, 38f), style = Stroke(.7f))
                    if (food.art == "plate") {
                        drawOval(tones[0], Offset(39f, 23f), Size(25f, 20f)); drawOval(lerp(tones[0], Color.White, .25f), Offset(43f, 26f), Size(13f, 6f))
                        repeat(7) { drawCircle(tones[1], 3.1f, Offset(66f + (it % 3) * 6.2f + rnd.nextFloat() * 2, 27f + (it / 3) * 6.2f + rnd.nextFloat() * 2)) }
                        repeat(4) { leaf(47f + it * 5.5f, 57f, -100f + it * 22f, 13f, tones[2]) }
                    } else repeat(13) { val a = it * 2.4f; val d = 4.6f * kotlin.math.sqrt(it.toFloat()); leaf(56f + d * kotlin.math.cos(a), 38f + d * sin(a), rnd.nextFloat() * 180, 8.5f, tones[it % 3]) }
                }
                "toast" -> {
                    drawRoundRect(rim, Offset(24f, 60f), Size(72f, 5f), CornerRadius(2.5f))
                    withTransform({ rotate(-6f, Offset(60f, 40f)) }) {
                        drawRoundRect(lerp(c.ovulatory.accent, c.text, .22f), Offset(33f, 16f), Size(54f, 42f), CornerRadius(12f)); drawRoundRect(lerp(c.ovulatory.accent, china, .55f), Offset(36f, 19f), Size(48f, 36f), CornerRadius(10f))
                        drawOval(tones.first { it != c.ovulatory.accent }, Offset(40f, 24f), Size(40f, 26f))
                        repeat(8) { drawCircle(china, 1.7f, Offset(46f + rnd.nextFloat() * 28, 29f + rnd.nextFloat() * 16)) }; leaf(58f, 38f, -30f, 15f, c.follicular.accent)
                    }
                }
                "glass" -> {
                    val glass = Path().apply { moveTo(44f, 10f); lineTo(76f, 10f); lineTo(71f, 68f); quadraticTo(60f, 71f, 49f, 68f); close() }
                    drawPath(glass, china)
                    clipPath(glass) { drawRect(tones[0], Offset(40f, 40f), Size(40f, 32f)); drawRect(lerp(tones[1], china, .3f), Offset(40f, 22f), Size(40f, 20f)); repeat(6) { drawCircle(tones[2], 1.8f, Offset(47f + rnd.nextFloat() * 26, 28f + rnd.nextFloat() * 34)) } }
                    drawPath(glass, rim, style = Stroke(1f)); repeat(3) { leaf(60f, 20f, -130f + it * 38f, 14f, c.follicular.accent) }
                }
                else -> {
                    val bowl = Path().apply { moveTo(22f, 32f); cubicTo(24f, 58f, 40f, 70f, 60f, 70f); cubicTo(80f, 70f, 96f, 58f, 98f, 32f); close() }
                    drawPath(bowl, lerp(tones[3], china, .45f))
                    drawOval(china, Offset(22f, 21f), Size(76f, 22f)); drawOval(lerp(tones[0], china, .12f), Offset(26f, 23.5f), Size(68f, 17f))
                    repeat(7) { drawOval(tones[1], Offset(34f + it * 6.4f + rnd.nextFloat() * 3, 27f + rnd.nextFloat() * 6), Size(6.5f, 4.2f)) }
                    leaf(66f, 33f, -48f, 16f, tones[2]); leaf(68f, 33f, -12f, 14f, tones[2])
                    // Steam, for warmth.
                    listOf(48f, 58f).forEach { x -> drawPath(Path().apply { moveTo(x, 17f); cubicTo(x - 4, 12f, x + 4, 8f, x, 2f) }, rim, style = Stroke(1.2f, cap = StrokeCap.Round)) }
                }
            }
        }
    }
}
