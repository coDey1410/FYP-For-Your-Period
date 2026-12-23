// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.data.*
import app.fyp.core.data.ReminderKind.*
import app.fyp.core.design.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.*

/** What each kind starts from. [every] is an example interval, always editable, never advice. */
internal data class Preset(val kind: ReminderKind, val pick: String, val title: String, val every: Int, val minute: Int, val about: String? = null)
internal fun preset(kind: ReminderKind): Preset = when (kind) {
    PILL -> Preset(kind, "daily pill", "take my pill", 1, 20 * 60, "if your pack has a break week, just skip those days")
    SUPPLEMENT -> Preset(kind, "supplement", "take my supplement", 1, 8 * 60)
    MEDICATION -> Preset(kind, "medicine", "take my medicine", 1, 8 * 60)
    CHECK_IN -> Preset(kind, "evening check-in", "a moment to check in", 1, 20 * 60 + 30)
    PATCH -> Preset(kind, "patch", "change my patch", 7, 9 * 60, "set for weekly. on a patch-free week, skip it")
    RING -> Preset(kind, "ring", "put in a new ring", 28, 9 * 60, "set for every 28 days. add a second one for taking it out, if that helps. your leaflet has the exact timing")
    INJECTION -> Preset(kind, "injection", "book my injection", 84, 10 * 60, "set for every 12 weeks as an example. use the interval your clinic gave you")
    IUD_RENEWAL -> Preset(kind, "IUD renewal", "book my IUD renewal", 0, 10 * 60, "pick a date a few weeks before it's due, so there's time to book. your clinic can tell you the date")
    IMPLANT_RENEWAL -> Preset(kind, "implant renewal", "book my implant renewal", 0, 10 * 60, "pick a date a few weeks before it's due, so there's time to book. your clinic can tell you the date")
    PERIOD_SOON -> Preset(kind, "period coming up", "my period may be close", 2, 9 * 60, "follows your forecast, so the day moves as the estimate does")
    SUPPLY_RESTOCK -> Preset(kind, "restock supplies", "check my supplies", 5, 17 * 60, "follows your forecast, so the day moves as the estimate does")
    TAMPON -> Preset(kind, "tampon timer", "tampon", 0, 0)
    CUP -> Preset(kind, "cup timer", "cup", 0, 0)
}

@Composable
internal fun schedule(r: Reminder): String {
    val at = timeText(r.minuteOfDay)
    return when {
        r.kind.followsForecast -> if (r.everyDays == 0) "on the estimated day, $at" else "${r.everyDays.days()} before, $at"
        r.everyDays == 0 -> "${r.startDate.pretty()} ${r.startDate.year}, $at"
        r.everyDays == 1 -> "every day, $at"
        else -> "every ${r.everyDays.days()}, $at"
    }
}

private const val HOME = 0; private const val PICK = 1; private const val EDIT = 2; private const val MISSED = 3

@Composable
fun RemindersScreen() {
    val graph = LocalGraph.current; val context = LocalContext.current
    val engine = remember { ReminderEngine(graph.repo, AndroidReminders(context)) }
    val rows by remember { graph.repo.dao.reminders() }.collectAsStateWithLifecycle<List<Reminder>?>(null)
    val events by remember { graph.repo.dao.reminderEvents() }.collectAsStateWithLifecycle(emptyList())
    val settings by graph.repo.settings.collectAsStateWithLifecycle<Settings?>(null)
    val prefs by remember { graph.repo.dao.settings().map { all -> SideStore.decodePrefs(all.find { it.key == SideStore.PREFS }?.value) } }.collectAsStateWithLifecycle(NotifyPrefs())
    val forecast by remember { graph.repo.snapshot.map { it.upcoming.map { f -> f.nextPeriod } } }.collectAsStateWithLifecycle(emptyList())
    var view by rememberSaveable { mutableIntStateOf(HOME) }
    var editId by rememberSaveable { mutableLongStateOf(0) }
    var editKind by rememberSaveable { mutableStateOf(CHECK_IN) }
    // Both can change in system settings while we are away.
    var notify by remember { mutableStateOf(AndroidReminders.canNotify(context)) }
    var exact by remember { mutableStateOf(AndroidReminders(context).exact) }
    LifecycleResumeEffect(Unit) { notify = AndroidReminders.canNotify(context); exact = AndroidReminders(context).exact; onPauseOrDispose {} }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notify = AndroidReminders.canNotify(context) }
    // Asked only at the moment something has been set that needs it.
    val askIfNeeded = { if (!notify && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
    fun save(r: Reminder) { graph.scope.launch { engine.save(r) } }

    val all = rows ?: return Screen {}
    val s = settings ?: return Screen {}
    when (view) {
        PICK -> PickKind(s, { view = HOME }) { k -> editId = 0; editKind = k; view = EDIT }
        EDIT -> {
            val existing = all.find { it.id == editId }
            val p = preset(existing?.kind ?: editKind)
            EditReminder(existing ?: Reminder(0, p.kind, p.title, true, p.minute, p.every, graph.repo.today()), graph.repo.today(), s.predicts && forecast.isNotEmpty(), { view = if (editId == 0L) PICK else HOME },
                onSave = { save(it); view = HOME; askIfNeeded() },
                onDelete = existing?.let { r -> { view = HOME; graph.scope.launch { graph.repo.dao.deleteReminder(r); graph.deleteReminderEvents("reminderId = ?", r.id); AndroidReminders(context).dismiss(r.id); engine.tick() }; Unit } })
        }
        MISSED -> MissedDose { view = HOME }
        else -> Page("reminders", "quiet nudges that give nothing away", LocalNavigator.current::back) {
            val timers = all.filter { it.kind.isTimer }
            if (!notify && all.any { it.enabled }) SoftCard {
                Heading("nudges are switched off"); Text("your phone isn't letting this app send notifications, so nothing below can reach you.", style = Type.body)
                PillButton("open settings", { context.open(Intent(ACTION_APP_NOTIFICATION_SETTINGS).putExtra(EXTRA_APP_PACKAGE, context.packageName)) }, kind = ButtonKind.SOFT)
            }
            all.filter { it.kind == PILL && it.enabled }.forEach { r -> PillCard(r, events.filter { it.reminderId == r.id }, graph.repo.clock.instant(), { graph.scope.launch { engine.markDone(r.id) } },
                { d -> graph.scope.launch { graph.deleteReminderEvents("reminderId = ? AND date = ?", r.id, d.toEpochDay()); engine.tick() } }) { view = MISSED } }
            ChangeTimers(timers, exact, { graph.repo.clock.millis() },
                onStart = { kind, h -> save(startTimer(timers.find { it.kind == kind } ?: Reminder(0, kind, preset(kind).title, startDate = graph.repo.today()), h, graph.repo.clock.millis())); askIfNeeded() },
                onDone = { r -> graph.scope.launch { engine.markDone(r.id) } },
                onExact = { if (Build.VERSION.SDK_INT >= 31) context.open(Intent(ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) })
            val list = all.filterNot { it.kind.isTimer }
            SoftCard {
                Heading(if (list.isEmpty()) "nothing planned" else "on your list")
                if (list.isEmpty()) Soft("add a pill, a check-in, or a heads-up before your period, and it will show here.")
                list.forEachIndexed { i, r ->
                    if (i > 0) Rule()
                    val waiting = r.kind.followsForecast && forecast.isEmpty()
                    ReminderRow(r, if (waiting) "waiting for a forecast" else schedule(r), { editId = r.id; view = EDIT }) { on ->
                        if (on && r.everyDays == 0 && !r.kind.followsForecast && r.startDate < graph.repo.today()) { editId = r.id; view = EDIT } else { save(r.copy(enabled = on)); if (on) askIfNeeded() }
                    }
                }
                Spacer(Modifier.height(4.dp))
                PillButton("add a reminder", { view = PICK }, Modifier.fillMaxWidth(), if (all.any { it.kind == PILL && it.enabled }) ButtonKind.SOFT else ButtonKind.PRIMARY, icon = Icons.Rounded.Add)
            }
            SoftCard {
                Heading("how they look")
                fun put(p: NotifyPrefs) { graph.scope.launch { SideStore(graph.repo.dao).putPrefs(p) } }
                SettingToggle("use my own words", if (prefs.ownWords) "shows the name you gave each reminder" else "they say things like \"time for a little reset\"", prefs.ownWords) { put(prefs.copy(ownWords = it)) }
                SettingToggle("show on the lock screen", if (prefs.onLockScreen) "always in discreet words, with the app's name above them" else "hidden until you unlock your phone", prefs.onLockScreen) { put(prefs.copy(onLockScreen = it)) }
            }
        }
    }
}

private fun android.content.Context.open(i: Intent) = try { startActivity(i) } catch (e: ActivityNotFoundException) { }

@Composable
private fun PillCard(r: Reminder, events: List<ReminderEvent>, now: Instant, onTaken: () -> Unit, onUndo: (LocalDate) -> Unit, onMissed: () -> Unit) {
    val zoned = now.atZone(ZoneId.systemDefault())
    val done = events.map { it.date }.toSet()
    val today = zoned.toLocalDate()
    val taken = today in done
    SoftCard(tint = Fyp.colors.phase.aura, padding = 24.dp) {
        Text(if (taken) "taken for today" else "today's pill", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.title)
        Soft(if (taken) "all set" else "${r.title} · ${timeText(r.minuteOfDay)}")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (taken) PillButton("undo", { onUndo(today) }, kind = ButtonKind.SOFT) else PillButton("taken", onTaken, icon = Icons.Rounded.Check)
            PillButton("missed one?", onMissed, kind = ButtonKind.QUIET)
        }
    }
}

@Composable
private fun ReminderRow(r: Reminder, detail: String, onOpen: () -> Unit, onToggle: (Boolean) -> Unit) {
    val c = Fyp.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Edit", onClick = onOpen).heightIn(min = 52.dp).padding(vertical = 6.dp), Arrangement.Center) {
            Text(r.title, style = Type.bodyStrong, color = if (r.enabled) c.text else c.textSoft); Soft(detail)
        }
        Switch(r.enabled, onToggle, Modifier.semantics { contentDescription = r.title }, colors = SwitchDefaults.colors(checkedTrackColor = c.phase.ink, checkedThumbColor = c.onInk, uncheckedTrackColor = c.input, uncheckedThumbColor = c.textSoft, uncheckedBorderColor = c.hairline))
    }
}

@Composable
private fun ChangeTimers(timers: List<Reminder>, exact: Boolean, now: () -> Long, onStart: (ReminderKind, Int) -> Unit, onDone: (Reminder) -> Unit, onExact: () -> Unit) {
    var kind by rememberSaveable { mutableStateOf(timers.firstOrNull { it.fireAtMillis != null }?.kind ?: TAMPON) }
    val clock by produceState(now(), timers) { while (true) { value = now(); delay(15_000) } }
    val r = timers.find { it.kind == kind }
    val at = r?.fireAtMillis?.takeIf { clock - it < 24 * 3_600_000L }
    SoftCard {
        Heading("change timer")
        Segmented(listOf(TAMPON, CUP), kind, { if (it == TAMPON) "tampon" else "cup" }, { kind = it })
        if (r != null && at != null) {
            val minutes = ((at - clock + 59_999) / 60_000).toInt()
            if (minutes > 0) {
                Text(if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min left" else "$minutes min left", style = Type.title)
                Soft("change by ${timeText(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).run { hour * 60 + minute })}")
            } else { Text("time to change", style = Type.title); Soft("whenever you can, soon") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PillButton("changed it", { onDone(r) }, kind = ButtonKind.SOFT) }
        } else {
            var hours by rememberSaveable(kind) { mutableIntStateOf(if (kind == TAMPON) 6 else 8) }
            PillGroup(if (kind == TAMPON) listOf(4, 6, 8) else listOf(6, 8, 10, 12), hours, { "$it h" }, { if (it != null) hours = it })
            PillButton("start", { onStart(kind, hours) }, kind = ButtonKind.SOFT)
        }
        Soft(if (kind == TAMPON) "never longer than 8 hours. use the lowest absorbency you need. if you suddenly feel very unwell with one in, with a fever, rash, vomiting or dizziness, take it out and get urgent medical help."
            else "never longer than 12 hours, or sooner if its leaflet says so. if you suddenly feel very unwell with one in, with a fever, rash, vomiting or dizziness, take it out and get urgent medical help.")
        if (!exact) { Rule(); LinkRow("make timers precise", "without this, android may be late, so we aim 20 minutes early", onExact) }
    }
}

@Composable
private fun PickKind(s: Settings, onBack: () -> Unit, onPick: (ReminderKind) -> Unit) = SubPage("add a reminder", onBack) {
    @Composable fun group(title: String, kinds: List<ReminderKind>) = Column(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(10.dp)) {
        Heading(title)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { kinds.forEach { k -> Pill(preset(k).pick, false, { onPick(k) }) } }
    }
    group("day to day", listOf(CHECK_IN, SUPPLEMENT, MEDICATION))
    if (s.stage.showsFertility) group("birth control", ReminderKind.entries.filter { it.isBirthControl })
    if (s.predicts) group("before your period", listOf(PERIOD_SOON, SUPPLY_RESTOCK))
}

@Composable
private fun EditReminder(start: Reminder, today: LocalDate, hasForecast: Boolean, onBack: () -> Unit, onSave: (Reminder) -> Unit, onDelete: (() -> Unit)?) {
    val p = preset(start.kind)
    var title by rememberSaveable { mutableStateOf(start.title) }
    var minute by rememberSaveable { mutableIntStateOf(start.minuteOfDay) }
    var every by rememberSaveable { mutableIntStateOf(start.everyDays) }
    val oneOff = p.every == 0
    var date by rememberSaveable { mutableStateOf(start.startDate.toString()) }
    var removing by rememberSaveable { mutableStateOf(false) }
    SubPage(p.pick, onBack) {
        if (p.about != null) Text(p.about, style = Type.body)
        if (start.kind.followsForecast && !hasForecast) Notice("there's no forecast yet. this will wake up once there is one.")
        Field(title, { title = it.take(60) }, "call it", hint = "only you see this, unless you turn on your own words")
        SoftCard { Heading(if (start.kind.followsForecast) "what time" else "when"); TimeChooser(minute) { minute = it } }
        when {
            start.kind.followsForecast -> SoftCard { Heading("how far ahead"); PillGroup(listOf(1, 2, 3, 5, 7), every, { it.days() }, { if (it != null) every = it }) }
            p.every > 1 -> SoftCard { Heading("how often"); Soft("days from one to the next"); LengthStepper("interval", every, 1..120) { every = it } }
        }
        if (oneOff || p.every > 1) SoftCard(padding = 16.dp) {
            Heading(if (oneOff) "on" else "starting")
            // An old start date is fine for something that repeats; a one-off has to be ahead.
            MonthPicker(LocalDate.parse(date), today, (if (oneOff) today else today.minusYears(1))..today.plusYears(if (oneOff) 12 else 1), { date = it.toString() })
        }
        PillButton("save", { onSave(start.copy(title = title.trim().ifEmpty { p.title }, minuteOfDay = minute, everyDays = every, startDate = LocalDate.parse(date).let { if (oneOff && it < today) today else it }, enabled = true)) }, Modifier.fillMaxWidth())
        if (onDelete != null) PillButton(if (removing) "tap again to remove" else "remove", { if (removing) onDelete() else removing = true }, Modifier.fillMaxWidth(), ButtonKind.QUIET)
    }
}

/** Deliberately general. What to do depends on the pill, the timing and the pack, and we do not know those. */
@Composable
private fun MissedDose(onBack: () -> Unit) = SubPage("missed a pill?", onBack) {
    Text("it happens. what to do next depends on which pill it is, how late you are and where you are in the pack, so there isn't one answer we can give you.", style = Type.body)
    SoftCard {
        Heading("where to look")
        Text("the leaflet in your pack has a section on missed pills. find the part that matches how late you are.", style = Type.body)
        Rule()
        Text("lost it, or not sure? a pharmacist can help, often without an appointment. have the pack with you.", style = Type.body)
    }
    SoftCard {
        Heading("worth asking about soon")
        Text("ask a pharmacist or doctor today if you've missed more than one, if you were sick or had bad diarrhoea after taking it, or if you could be pregnant or are worried about it. some options work best the sooner you ask.", style = Type.body)
    }
    Notice("this is general information. it has not been reviewed by a clinician, and your leaflet or pharmacist comes first.")
}
