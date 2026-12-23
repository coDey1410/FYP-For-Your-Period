// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.data.Meal
import app.fyp.core.design.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable fun MealLogScreen() {
    val graph = LocalGraph.current; val repo = graph.repo; val nav = LocalNavigator.current
    val meals = remember(repo) { repo.dao.meals() }.collectAsStateWithLifecycle(null).value
    val enabled = remember(repo) { repo.settings }.collectAsStateWithLifecycle(null).value?.foodLookupEnabled
    var name by rememberSaveable { mutableStateOf("") }
    var tags by rememberSaveable { mutableStateOf(listOf<String>()) }
    var barcode by rememberSaveable { mutableStateOf<String?>(null) }
    var deleted by remember { mutableStateOf<Meal?>(null) }
    val focus = LocalFocusManager.current; val tick = rememberSoftHaptic()
    val save = {
        if (name.isNotBlank()) {
            val meal = Meal(0, repo.today(), repo.clock.millis(), name.trim(), barcode, tags.toSet())
            graph.scope.launch { repo.dao.putMeals(listOf(meal)) }
            name = ""; tags = emptyList(); barcode = null; tick(); focus.clearFocus()
        }
    }
    Box(Modifier.fillMaxSize()) {
        Page("meals", "a loose diary, just for you", nav::back, bottomRoom = 96.dp) {
            SoftCard {
                Heading("what did you have?")
                Field(name, { name = it.take(120); if (it.isBlank()) barcode = null }, "dal and rice, a big sandwich…", "meal name", KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), save)
                Soft("add a tag or two, if you like")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MEAL_TAGS.forEach { t -> Pill(t, t in tags, { tags = if (t in tags) tags - t else tags + t }) }
                }
                Spacer(Modifier.height(4.dp))
                PillButton("save", save, Modifier.fillMaxWidth(), enabled = name.isNotBlank())
            }
            if (enabled != null) LookupCard(enabled, { on -> graph.scope.launch { repo.updateSettings { it.copy(foodLookupEnabled = on) } } }) { f ->
                name = f.name; barcode = f.barcode; tags = f.tags.toList()
            }
            if (meals != null) MealList(meals, repo.today()) { m -> graph.scope.launch { repo.dao.deleteMeal(m) }; deleted = m }
        }
        UndoBar(deleted, Modifier.align(Alignment.BottomCenter), { deleted = null }) { m -> graph.scope.launch { repo.dao.putMeals(listOf(m)) }; deleted = null }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, placeholder: String, label: String, options: KeyboardOptions, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val c = Fyp.colors
    BasicTextField(value, onChange, modifier.fillMaxWidth().semantics { contentDescription = label }, textStyle = Type.body.copy(color = c.text), singleLine = true,
        keyboardOptions = options, keyboardActions = KeyboardActions(onDone = { onDone() }, onSearch = { onDone() }), cursorBrush = SolidColor(c.phase.ink)) { inner ->
        Box(Modifier.heightIn(min = 54.dp).clip(RoundedCornerShape(Radius.inner)).background(c.input).padding(horizontal = 16.dp, vertical = 14.dp), Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, style = Type.body, color = c.textSoft)
            inner()
        }
    }
}

internal fun lookupMessage(r: Lookup): String? = when (r) {
    is Lookup.Found -> if (r.tags.isEmpty()) "Found it, and filled in above. Check it, then save." else "Found it. We filled in the name and suggested ${r.tags.joinToString(" and ")}. Change anything you like, then save."
    Lookup.NotFound -> "That one isn't in Open Food Facts yet. You can type the name above instead."
    Lookup.Offline -> "We couldn't connect. Your log works fine offline, so just type the name above."
    Lookup.Timeout -> "That's taking too long. Try again in a bit, or type the name above."
    Lookup.Unavailable -> "Open Food Facts didn't give us a usable answer. Try again later, or type the name above."
    Lookup.BadBarcode -> "That doesn't look like a full barcode. Check the digits under the lines."
    Lookup.Disabled -> null
}

@Composable
private fun LookupCard(enabled: Boolean, onEnable: (Boolean) -> Unit, onFound: (Lookup.Found) -> Unit) {
    val repo = LocalGraph.current.repo; val context = LocalContext.current; val scope = rememberCoroutineScope()
    val lookup = remember(repo) { FoodLookup(repo) }
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var scanning by remember { mutableStateOf(false) }
    if (!enabled) {
        SoftCard {
            Heading("look up packaged foods?")
            Text("Scan or type a barcode and we'll fill in the name. This is off unless you turn it on.", style = Type.body)
            Soft("When you look something up, that barcode is sent to Open Food Facts, a free public food database. Like any website, it also sees your internet address. Nothing about you, your cycle or your log is sent.")
            PillButton("turn on lookup", { onEnable(true) }, kind = ButtonKind.SOFT)
        }
        return
    }
    fun search(input: String) {
        if (busy) return
        busy = true; message = null
        scope.launch {
            try { val r = lookup.find(input); message = lookupMessage(r); if (r is Lookup.Found) { onFound(r); code = "" } } finally { busy = false }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) scanning = true else message = "No camera access, and that's fine. You can type the digits instead."
    }
    SoftCard {
        Heading("packaged food")
        if (scanning) {
            BarcodeCamera({ scanning = false; code = it; search(it) }, { scanning = false; message = "The camera isn't available right now. You can type the digits instead." },
                Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(Radius.inner)))
            Soft("Hold the barcode level, about a hand's length away. No picture is saved.")
            PillButton("stop scanning", { scanning = false }, kind = ButtonKind.QUIET)
        } else PillButton("scan a barcode", {
            message = null
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) scanning = true else permission.launch(Manifest.permission.CAMERA)
        }, Modifier.fillMaxWidth(), ButtonKind.SOFT, Icons.Rounded.QrCodeScanner, enabled = !busy)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(code, { v -> code = v.filter { it.isDigit() }.take(14); message = null }, "or type the digits", "barcode digits", KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search), { search(code) }, Modifier.weight(1f))
            PillButton(if (busy) "looking…" else "look up", { search(code) }, kind = ButtonKind.QUIET, enabled = code.isNotEmpty() && !busy)
        }
        message?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.body) }
        SettingToggle("lookup is on", "each barcode you look up goes to Open Food Facts", true) { scanning = false; onEnable(false) }
    }
}

@Composable
private fun MealList(meals: List<Meal>, today: LocalDate, onDelete: (Meal) -> Unit) {
    val c = Fyp.colors
    if (meals.isEmpty()) { SoftCard(tint = c.phase.aura) { Heading("nothing here yet"); Text("Meals you save will gather here by day. Log one, log none, both are fine.", style = Type.body) }; return }
    // The newest month or so; older meals stay in the export.
    meals.filter { it.date > today.minusDays(31) }.groupBy { it.date }.forEach { (date, day) ->
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(when (date) { today -> "today"; today.minusDays(1) -> "yesterday"; else -> date.pretty() })
            SoftCard(padding = 8.dp) {
                day.forEachIndexed { i, m ->
                    if (i > 0) Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(c.hairline))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(start = 12.dp, top = 6.dp, bottom = 6.dp)) { Text(m.name, style = Type.bodyStrong); if (m.tags.isNotEmpty()) Soft(m.tags.joinToString(" · ")) }
                        RoundIcon(Icons.Rounded.Close, "Delete ${m.name}", { onDelete(m) }, filled = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun UndoBar(meal: Meal?, modifier: Modifier, onTimeout: () -> Unit, onUndo: (Meal) -> Unit) {
    val c = Fyp.colors; val access = LocalAccessibilityManager.current
    LaunchedEffect(meal) { if (meal != null) { delay(access?.calculateRecommendedTimeoutMillis(6_000, containsText = true, containsControls = true) ?: 6_000); onTimeout() } }
    // Keeps its text while fading out.
    var last by remember { mutableStateOf(meal) }; if (meal != null) last = meal
    AnimatedVisibility(meal != null, modifier.safeDrawingPadding().padding(16.dp), enter = fadeIn(Motion.soft()), exit = fadeOut(Motion.soft())) {
        Row(Modifier.fillMaxWidth().clip(CircleShape).background(c.text).padding(start = 22.dp, end = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
            Text("removed ${last?.name.orEmpty()}", Modifier.weight(1f), style = Type.label, color = c.canvas, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Box(Modifier.clip(CircleShape).clickable(role = Role.Button) { last?.let(onUndo) }.heightIn(min = 52.dp).padding(horizontal = 18.dp), Alignment.Center) { Text("undo", style = Type.label, color = c.canvas) }
        }
    }
}
