// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.data.DailyLog
import app.fyp.core.data.Settings
import app.fyp.core.design.*
import app.fyp.core.engine.CycleSnapshot
import app.fyp.core.engine.Phase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private data class ShareState(val s: Settings, val snap: CycleSnapshot, val today: DailyLog?)

@Composable
fun PartnerScreen() {
    val graph = LocalGraph.current; val nav = LocalNavigator.current
    val state by remember(graph) {
        combine(graph.repo.settings, graph.repo.snapshot, graph.repo.logs) { s, snap, logs -> ShareState(s, snap, logs.find { it.date == snap.today }) }
    }.collectAsStateWithLifecycle<ShareState?>(null)
    var viewing by rememberSaveable { mutableStateOf(false) }
    Page("sharing", "a small window for someone you trust", nav::back) {
        Segmented(listOf(false, true), viewing, { if (it) "view theirs" else "share mine" }, { viewing = it })
        if (viewing) ViewShared(graph.repo.today()) else state?.let { ShareMine(it.s, it.snap, it.today) }
    }
}

@Composable
private fun ColumnScope.ShareMine(s: Settings, snap: CycleSnapshot, today: DailyLog?, params: KdfParams = KdfParams.FILE) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    var chosen by rememberSaveable { mutableStateOf(setOf(ShareItem.DATES.name)) }
    var phrase by remember { mutableStateOf("") }; var again by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    val save = rememberSaver("application/octet-stream") { status = it }
    val open = Partner.available(s, snap, today)
    val items = chosen.map(ShareItem::valueOf).toSet()
    val shared = Partner.build(items, s, snap, today)
    val any = shared.periods != null || shared.phase != null || shared.cue != null

    SoftCard {
        Heading("what they can see")
        @Composable fun item(i: ShareItem, title: String, detail: String) = SettingToggle(title, detail, i in items && i in open) { on -> if (i in open) chosen = if (on) chosen + i.name else chosen - i.name }
        item(ShareItem.DATES, "estimated dates", if (ShareItem.DATES in open) "your next three periods, as ranges" else "there's no forecast to share right now")
        if (s.stage.showsFertility) item(ShareItem.PHASE, "today's phase", snap.phase?.let { "today that's ${it.label.lowercase()}" } ?: "there's no phase to share right now")
        item(ShareItem.CUE, "how today feels", Partner.cue(today)?.let { "a gentle cue that it's ${it.own}, without the details" } ?: "appears after you log cramps or low energy today")
        Soft("your journal, flow and intimacy are never included. there is no switch for them.")
    }
    if (any) {
        SoftCard(tint = Fyp.colors.phase.aura) { Soft("exactly what they'll get"); SharedBody(shared, snap.today) }
        Notice("it doesn't update, and once sent it can't be taken back. they need this app and the passphrase to read it. send the passphrase another way, or say it in person.", title = "this is a snapshot of today")
        PassphraseFields(phrase, again, { phrase = it }, { again = it })
        val ready = Passphrase.strength(phrase).accepted && phrase == again
        fun seal(use: (ByteArray) -> Unit) {
            busy = true; status = null
            scope.launch {
                try { use(withContext(Dispatchers.Default) { Partner.seal(shared, phrase, params) }) }
                catch (e: CancellationException) { throw e } catch (e: Throwable) { status = e.friendly() } finally { busy = false }
            }
        }
        if (busy) Working("locking it up") else {
            PillButton("share as a code", { seal { blob ->
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Partner.toCode(blob)), null))
            } }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Share, enabled = ready)
            PillButton("save as a file", { seal { blob -> save("shared-${snap.today}.bin", blob) } }, Modifier.fillMaxWidth(), ButtonKind.QUIET, enabled = ready)
        }
    } else Soft("turn something on to see a preview here.", Modifier.padding(horizontal = 4.dp))
    Status(status)
}

/** The same composable draws the preview and the partner's view, so the two cannot drift apart. */
@Composable
internal fun SharedBody(s: SharedSnapshot, today: LocalDate) {
    s.cue?.let { Heading(it.seen) }
    s.periods?.let { all ->
        val coming = all.filter { it.latest >= today }
        coming.firstOrNull()?.let { next ->
            val days = ChronoUnit.DAYS.between(today, next.expected).toInt()
            Text(when { days > 0 -> "period in about ${days.days()}"; days == 0 -> "period estimated for today"; else -> "period could start any day" }, style = Type.heading)
            Text("likely ${prettyRange(next.earliest, next.latest)}", style = Type.body)
        } ?: Text("these dates have passed. ask for a fresh one", style = Type.body)
        if (coming.size > 1) Soft("then around " + coming.drop(1).joinToString(" and ") { it.expected.pretty() })
    }
    s.phase?.let { Text("${it.label.lowercase()} phase on ${s.madeOn.pretty()}: ${phaseNote(it)}", style = Type.body) }
    Soft("made on ${s.madeOn.pretty()}. dates are estimates")
}

private fun phaseNote(p: Phase) = when (p) {
    Phase.MENSTRUAL -> "rest and warmth are often welcome"
    Phase.FOLLICULAR -> "energy often starts to lift"
    Phase.OVULATORY -> "often a brighter few days"
    Phase.LUTEAL -> "often a time for winding down"
}

@Composable
private fun ColumnScope.ViewShared(today: LocalDate) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    var code by rememberSaveable { mutableStateOf("") }
    var file by rememberSaveable { mutableStateOf<String?>(null) }
    var phrase by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var seen by remember { mutableStateOf<SharedSnapshot?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> if (uri != null) { file = uri.toString(); code = "" } }
    seen?.let { s ->
        SoftCard(tint = Fyp.colors.phase.aura, padding = 24.dp) { SharedBody(s, today) }
        val age = ChronoUnit.DAYS.between(s.madeOn, today).toInt()
        if (age > 0) Soft("this is ${age.days()} old and doesn't update. things may have changed since.", Modifier.padding(horizontal = 4.dp))
        Soft("it isn't saved on this phone. you'll need the code again next time.", Modifier.padding(horizontal = 4.dp))
        PillButton("close it", { seen = null }, Modifier.fillMaxWidth(), ButtonKind.SOFT)
        return
    }
    Text("open a snapshot someone shared with you. paste their code or pick the file, then enter the passphrase they gave you.", style = Type.body)
    if (file == null) Field(code, { code = it }, "their code", singleLine = false) else SoftCard { Text("file chosen", style = Type.bodyStrong) }
    PillButton(if (file == null) "pick a file instead" else "paste a code instead", {
        if (file != null) file = null else try { picker.launch(arrayOf("*/*")) } catch (e: android.content.ActivityNotFoundException) { status = "this phone has no file picker to open one with" }
    }, kind = ButtonKind.QUIET)
    Field(phrase, { phrase = it }, "passphrase", secret = true)
    if (busy) Working("unlocking") else PillButton("open it", {
        busy = true; status = null
        scope.launch {
            try {
                seen = withContext(Dispatchers.Default) { Partner.open(file?.let { context.readUri(Uri.parse(it), Partner.MAX_BYTES) } ?: Partner.fromCode(code), phrase) }
                phrase = ""
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { status = e.friendly() } finally { busy = false }
        }
    }, Modifier.fillMaxWidth(), enabled = phrase.isNotBlank() && (file != null || code.isNotBlank()))
    Status(status)
}
