// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.log

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.Dest
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.data.*
import app.fyp.core.design.*
import app.fyp.core.engine.CervicalFluid
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

@Composable
fun DetailedLogScreen(date: LocalDate?) {
    val graph = LocalGraph.current; val nav = LocalNavigator.current
    val snapshot = graph.repo.snapshot.collectAsStateWithLifecycle(null).value
    val settings = graph.repo.settings.collectAsStateWithLifecycle(null).value
    val rows by graph.repo.cycles.collectAsStateWithLifecycle(emptyList())
    val logged by remember(graph) { graph.repo.logs.map { all -> all.filter { it != DailyLog(it.date) }.map { it.date }.toSet() } }.collectAsStateWithLifecycle(emptySet())
    val today = snapshot?.today ?: graph.repo.today()
    var chosen by rememberSaveable { mutableStateOf(date?.toString()) }
    val day = logDay(chosen?.let(LocalDate::parse), today)
    val editor = rememberDayEditor(graph, day)
    val open = rememberSaveable(saver = listSaverOf()) { mutableStateListOf<String>() }
    var opened by rememberSaveable { mutableStateOf(false) }

    Page(dayTitle(day, today), onBack = nav::back, trailing = { SavedMark(editor.saved) }) {
        WeekStrip(day, today, logged) { chosen = it.toString() }
        val log = editor.log
        if (snapshot == null || settings == null || log == null) return@Page
        val sections = LogSections.of(settings)
        if (!opened) SideEffect { opened = true; open += if (sections.bleeding && snapshot.day(day).loggedPeriod) "bleeding" else "pain" }
        val edit = editor::edit

        @Composable fun drawer(id: String, title: String, summary: String?, content: @Composable ColumnScope.() -> Unit) =
            Drawer(title, summary, id in open, { if (id in open) open -= id else open += id }, content)
        fun summary(ids: List<String>) = log.symptoms.keys.filter { it in ids }.map(Symptoms::label).brief()
        @Composable fun severities(ids: List<String>) = Wrap { ids.forEach { id -> SeverityPill(Symptoms.label(id), log.symptoms[id] ?: 0) { edit { it.copy(symptoms = it.symptoms.cycleSeverity(id)) } } } }

        Column(Modifier.fillMaxWidth()) {
            if (sections.bleeding) drawer("bleeding", "bleeding", listOfNotNull(log.flow?.name?.lowercase()?.replace("super_", "very "), log.bloodColor?.let { colorName(it) },
                log.clots?.takeIf { it != ClotSize.NONE }?.let { "${it.name.lowercase()} clots" }).brief()) {
                PeriodSection(editor, snapshot, rows, log.flow)
                FlowScale(log.flow, { f -> edit { it.copy(flow = f) } })
                Label("colour")
                BloodColors(log.bloodColor) { v -> edit { it.copy(bloodColor = v) } }
                Label("clots")
                PillGroup(ClotSize.entries, log.clots, { it.name.lowercase() }, { v -> edit { it.copy(clots = v) } }, accent = Fyp.colors.alert)
                Label("changes")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Counter("pads", log.padChanges, { v -> edit { it.copy(padChanges = v) } })
                    Counter("tampons", log.tamponChanges, { v -> edit { it.copy(tamponChanges = v) } })
                    Counter("cup", log.cupChanges, { v -> edit { it.copy(cupChanges = v) } })
                    Counter("disc", log.discChanges, { v -> edit { it.copy(discChanges = v) } })
                }
            }
            drawer("pain", "pain", listOfNotNull(log.pain?.let { "$it/10" }, log.painAreas.map { it.label }.brief()).brief()) {
                PainSlider(log.pain, { v -> edit { it.copy(pain = v) } }, label = "how much")
                Label("where")
                Wrap { PainArea.entries.forEach { a -> Pill(a.label, a in log.painAreas, { edit { it.copy(painAreas = if (a in it.painAreas) it.painAreas - a else it.painAreas + a) } }, accent = Fyp.colors.alert) } }
            }
            val body = symptomIds(Symptom.Group.BODY, sections)
            drawer("body", "body", summary(body)) { Soft("tap again for stronger"); severities(body) }
            val mind = symptomIds(Symptom.Group.MIND, sections)
            drawer("mind", "mood and mind", listOfNotNull(log.mood?.label, summary(mind)).brief()) {
                PillGroup(Mood.entries, log.mood, { it.label }, { v -> edit { it.copy(mood = v) } })
                Soft("tap again for stronger"); severities(mind)
            }
            if (sections.menopause) { val ids = symptomIds(Symptom.Group.MENOPAUSE, sections); drawer("menopause", "changes", summary(ids)) { Soft("tap again for stronger"); severities(ids) } }
            if (sections.intimacy) drawer("fertility", if (sections.fertilitySigns) "fertility and intimacy" else "intimacy", listOfNotNull(
                log.bbtCenti?.takeIf { sections.fertilitySigns }?.let { "${Bbt.format(it, settings.fahrenheit)} ${Bbt.unit(settings.fahrenheit)}" }, log.fluid?.takeIf { sections.fertilitySigns }?.let { fluidName(it) },
                log.lhRatio?.takeIf { sections.fertilitySigns }?.let { "LH %.2f".format(it) }, log.hcgRatio?.let { "hCG strip" }, "intimacy".takeIf { log.intimacy == true }).brief()) {
                if (sections.fertilitySigns) {
                    Temperature(day, log.bbtCenti, settings.fahrenheit, { f -> editor.save { updateSettings { it.copy(fahrenheit = f) } } }) { v -> edit { it.copy(bbtCenti = v) } }
                    Label("cervical fluid")
                    PillGroup(CervicalFluid.entries, log.fluid, ::fluidName, { v -> edit { it.copy(fluid = v) } })
                }
                Label("test strips")
                log.lhRatio?.let { r -> StripRow("LH", r) { edit { it.copy(lhRatio = null) } } }
                log.hcgRatio?.let { r -> StripRow("hCG", r) { edit { it.copy(hcgRatio = null) } } }
                PillButton("read a test strip", { nav.go(Dest.StripScanner(day)) }, kind = ButtonKind.SOFT, icon = Icons.Rounded.CropFree)
                if (sections.fertilitySigns) SettingToggle("i think i ovulated", "overrides every other sign for this cycle", log.manualOvulation) { v -> edit { it.copy(manualOvulation = v) } }
                Label("intimacy")
                val choice = when { log.intimacy == null -> null; log.intimacy == false -> 0; log.protectedIntimacy == true -> 1; else -> 2 }
                PillGroup(listOf(0, 1, 2), choice, { listOf("none", "protected", "unprotected")[it] }, { v ->
                    edit { it.copy(intimacy = v?.let { n -> n > 0 }, protectedIntimacy = if (v == null || v == 0) null else v == 1) } })
            }
            drawer("sleep", "sleep", log.sleepMinutes?.let(::sleepText)) { Sleep(log.sleepMinutes) { v -> edit { it.copy(sleepMinutes = v) } } }
            val packIds = symptomIds(settings.conditions.sortedBy { it.ordinal }.flatMap { it.symptomIds }.distinct(), sections)
            drawer("conditions", "conditions", summary(packIds - body.toSet() - mind.toSet()) ?: settings.conditions.sortedBy { it.ordinal }.map { it.label }.brief()) {
                Soft("pick what you live with, and its symptoms join your log")
                Wrap { ConditionPack.entries.forEach { p -> Pill(p.label, p in settings.conditions, { editor.save { updateSettings { it.copy(conditions = if (p in it.conditions) it.conditions - p else it.conditions + p) } } }) } }
                if (packIds.isNotEmpty()) { Soft("tap again for stronger"); severities(packIds) }
            }
            drawer("tags", "your own tags", log.symptoms.keys.filter { it.startsWith(CUSTOM) }.map(Symptoms::label).brief()) {
                Tags(settings.customTags, log.symptoms, { id -> edit { it.copy(symptoms = it.symptoms.cycleSeverity(id)) } },
                    add = { t -> editor.save { updateSettings { s -> if (newTag(t, s.customTags) == null) s else s.copy(customTags = s.customTags + t) } }
                        edit { it.copy(symptoms = it.symptoms + ("$CUSTOM$t" to 1)) } },
                    remove = { t -> editor.save { updateSettings { it.copy(customTags = it.customTags - t) } } })
            }
        }
        key(day) { Note(log.note) { text -> edit { it.copy(note = text) } } }
    }
}

private fun List<String>.brief(): String? = when { isEmpty() -> null; size <= 3 -> joinToString(", "); else -> take(2).joinToString(", ") + " and ${size - 2} more" }
private fun fluidName(f: CervicalFluid) = f.name.lowercase().replace('_', '-')
private fun colorName(b: BloodColor) = when (b) {
    BloodColor.PINK -> "pink"; BloodColor.BRIGHT_RED -> "bright red"; BloodColor.DARK_RED -> "dark red"
    BloodColor.BROWN -> "brown"; BloodColor.BLACK -> "nearly black"; BloodColor.ORANGE_GREY -> "orange or grey"
}
private fun listSaverOf() = androidx.compose.runtime.saveable.listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<String>, String>({ it.toList() }, { it.toMutableStateList() })

@Composable
private fun WeekStrip(day: LocalDate, today: LocalDate, logged: Set<LocalDate>, onPick: (LocalDate) -> Unit) {
    val c = Fyp.colors
    val back = ChronoUnit.DAYS.between(day, today) / 7
    val last = today.minusDays(back * 7); val first = last.minusDays(6)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(prettyRange(first, last), Modifier.weight(1f), style = Type.label, color = c.textSoft)
            RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Week before", { onPick(day.minusDays(7)) }, filled = false)
            if (back > 0) RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Week after", { onPick(day.plusDays(7)) }, filled = false)
            else Spacer(Modifier.size(48.dp))
        }
        Row(Modifier.fillMaxWidth()) {
            (0L..6L).forEach { i ->
                val d = first.plusDays(i); val on = d == day
                Column(Modifier.weight(1f).clip(RoundedCornerShape(Radius.inner)).background(if (on) c.phase.ink else Color.Transparent)
                    .selectable(on, role = Role.Tab) { onPick(d) }.semantics(mergeDescendants = true) { contentDescription = dayTitle(d, today) + if (d in logged) ", logged" else "" }
                    .padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2).lowercase(), style = Type.small, color = if (on) c.onInk else c.textSoft)
                    Text("${d.dayOfMonth}", style = Type.bodyStrong, color = if (on) c.onInk else c.text)
                    Box(Modifier.size(5.dp).clip(CircleShape).background(if (d !in logged) Color.Transparent else if (on) c.onInk else c.phase.accent))
                }
            }
        }
    }
}

@Composable
private fun Drawer(title: String, summary: String?, open: Boolean, onToggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = Fyp.colors
    val turn by animateFloatAsState(if (open) 180f else 0f, Motion.soft(), label = "chevron")
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onToggle).semantics { stateDescription = if (open) "open" else "closed" }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.semantics { heading() }, style = Type.heading)
            Text(if (open) "" else summary.orEmpty(), Modifier.weight(1f).padding(horizontal = 12.dp), style = Type.small, color = c.phase.ink, textAlign = TextAlign.End, maxLines = 2)
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(24.dp).rotate(turn), tint = c.textSoft)
        }
        Reveal(open) { Column(Modifier.fillMaxWidth().padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content) }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
    }
}

@Composable
private fun BloodColors(value: BloodColor?, onChange: (BloodColor?) -> Unit) {
    // Real-world colours, so they come from the light palette in both modes.
    val p = remember { fypColors(ThemeId.BOTANICAL, false) }
    fun swatch(b: BloodColor) = when (b) {
        BloodColor.PINK -> lerp(p.alert, p.canvas, .5f); BloodColor.BRIGHT_RED -> lerp(p.alert, Color.Red, .3f); BloodColor.DARK_RED -> lerp(p.alertInk, Color.Black, .3f)
        BloodColor.BROWN -> lerp(p.ovulatory.ink, Color.Black, .3f); BloodColor.BLACK -> p.text; BloodColor.ORANGE_GREY -> lerp(p.ovulatory.accent, p.textSoft, .4f)
    }
    val c = Fyp.colors; val haptic = rememberSoftHaptic()
    Row(Modifier.fillMaxWidth()) {
        BloodColor.entries.forEach { b ->
            val on = b == value
            Column(Modifier.weight(1f).clip(RoundedCornerShape(Radius.inner)).selectable(on, role = Role.RadioButton) { haptic(); onChange(if (on) null else b) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(44.dp).border(2.dp, if (on) c.text else Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape).background(swatch(b)).border(1.dp, c.hairline, CircleShape), Alignment.Center) {
                    if (on) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = if (b == BloodColor.PINK) p.text else p.canvas)
                }
                Text(colorName(b), Modifier.padding(top = 4.dp), style = Type.small, color = if (on) c.text else c.textSoft, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, options: KeyboardOptions = KeyboardOptions.Default,
                  actions: KeyboardActions = KeyboardActions.Default, single: Boolean = true, minLines: Int = 1, style: androidx.compose.ui.text.TextStyle = Type.body, label: String = hint) {
    val c = Fyp.colors
    BasicTextField(value, onChange, modifier.semantics { contentDescription = label }, textStyle = style.copy(color = c.text), singleLine = single, minLines = minLines,
        keyboardOptions = options, keyboardActions = actions, cursorBrush = SolidColor(c.phase.ink), decorationBox = { inner ->
            Box(Modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(Radius.inner)).background(c.input).padding(horizontal = 16.dp, vertical = 12.dp), if (single) Alignment.CenterStart else Alignment.TopStart) {
                if (value.isEmpty()) Text(hint, style = style, color = c.textSoft)
                inner()
            }
        })
}

@Composable
private fun Temperature(day: LocalDate, centi: Int?, fahrenheit: Boolean, onUnit: (Boolean) -> Unit, onChange: (Int?) -> Unit) {
    var text by rememberSaveable(day, fahrenheit) { mutableStateOf(centi?.let { Bbt.format(it, fahrenheit) }.orEmpty()) }
    // Follows a value changed elsewhere, without fighting what is being typed.
    LaunchedEffect(centi) { if (centi != null && Bbt.parse(text, fahrenheit) != Bbt.Entry.Ok(centi)) text = Bbt.format(centi, fahrenheit) }
    val entry = Bbt.parse(text, fahrenheit)
    Label("waking temperature")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Field(text, { raw ->
            text = raw.filter { it.isDigit() || it == '.' || it == ',' }.take(6)
            onChange((Bbt.parse(text, fahrenheit) as? Bbt.Entry.Ok)?.centi)
        }, Bbt.example(fahrenheit), Modifier.weight(1f), KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), label = "waking temperature in ${Bbt.unit(fahrenheit)}")
        Segmented(listOf(false, true), fahrenheit, { Bbt.unit(it) }, onUnit, Modifier.width(128.dp))
    }
    when {
        entry is Bbt.Entry.Bad && text.length >= 3 -> Text(entry.message + ". not saved yet.", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.small, color = Fyp.colors.alertInk)
        else -> Soft("taken before getting up, at about the same time each day")
    }
}

@Composable
private fun StripRow(name: String, ratio: Float, onRemove: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text("%s · %.2f".format(name, ratio), style = Type.bodyStrong); Soft(lineLook(ratio)) }
    RoundIcon(Icons.Rounded.Close, "Remove $name reading", onRemove, filled = false)
}

@Composable
private fun Sleep(minutes: Int?, onChange: (Int?) -> Unit) {
    val haptic = rememberSoftHaptic()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(Icons.Rounded.Remove, "15 minutes less", { haptic(); onChange((((minutes ?: 480) - 1) / 15 * 15).coerceAtLeast(0)) })
        Text(minutes?.let(::sleepText) ?: "– h", Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.title, textAlign = TextAlign.Center)
        RoundIcon(Icons.Rounded.Add, "15 minutes more", { haptic(); onChange((((minutes ?: 465) / 15 + 1) * 15).coerceAtMost(24 * 60)) })
    }
    Wrap { listOf(360, 420, 480, 540).forEach { m -> Pill(sleepText(m), minutes == m, { onChange(if (minutes == m) null else m) }) } }
}

@Composable
private fun Tags(tags: List<String>, logged: Map<String, Int>, onTap: (String) -> Unit, add: (String) -> Unit, remove: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf(false) }
    val tag = newTag(text, tags)
    val submit = { if (tag != null) { add(tag); text = "" } }
    val shown = shownTags(tags, logged)
    if (shown.isEmpty()) Soft("anything we didn't think of. a tag you add stays here for next time.")
    else Wrap {
        if (editing) tags.forEach { t -> Pill("remove $t", false, { remove(t) }, icon = Icons.Rounded.Close) }
        else shown.forEach { t -> SeverityPill(t, logged["$CUSTOM$t"] ?: 0) { onTap("$CUSTOM$t") } }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Field(text, { text = it }, "new tag", Modifier.weight(1f), KeyboardOptions(imeAction = ImeAction.Done), KeyboardActions { submit() })
        PillButton("add", submit, kind = ButtonKind.SOFT, enabled = tag != null)
    }
    if (tags.isNotEmpty()) PillButton(if (editing) "finished" else "tidy tags", { editing = !editing }, kind = ButtonKind.QUIET)
}

/** Saves shortly after typing pauses, and at once when the screen goes away or the app is left. */
@Composable
private fun Note(initial: String, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    var stored by remember { mutableStateOf(initial) }
    val save by rememberUpdatedState(onSave)
    val flush = { if (text != stored) { stored = text; save(text) } }
    LaunchedEffect(text) { delay(500); flush() }
    DisposableEffect(Unit) { onDispose { flush() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { flush() }
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Heading("a note to yourself")
        Field(text, { text = it }, "how it felt, what helped, anything at all", Modifier.fillMaxWidth(), KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), single = false, minLines = 4, label = "note")
        Soft("encrypted on this phone, like everything here")
    }
}
