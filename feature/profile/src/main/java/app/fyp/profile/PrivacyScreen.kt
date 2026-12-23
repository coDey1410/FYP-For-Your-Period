// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.AppGraph
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.data.Archive
import app.fyp.core.data.Settings
import app.fyp.core.design.*
import kotlinx.coroutines.*
import kotlin.system.exitProcess

private enum class PrivacyView { HOME, PIN_NEW, PIN_CHANGE, PIN_OFF, BACKUP, RESTORE, EXPORT, STORY, ERASE }

@Composable
fun PrivacyScreen() {
    val graph = LocalGraph.current
    val s by graph.repo.settings.collectAsStateWithLifecycle<Settings?>(null)
    var view by rememberSaveable { mutableStateOf(PrivacyView.HOME) }
    var verified by remember { mutableStateOf(false) }
    val home = { view = PrivacyView.HOME; verified = false }
    when (view) {
        PrivacyView.HOME -> s?.let { PrivacyHome(it) { v -> view = v } } ?: Screen {}
        PrivacyView.PIN_NEW -> SubPage("app lock", home) { PinSetup(home) }
        PrivacyView.PIN_CHANGE -> SubPage("change pin", home) {
            if (verified) PinSetup(home) else Centered { PinCheck("first, your current pin", "so nobody else can change it", { verified = true }) }
        }
        PrivacyView.PIN_OFF -> SubPage("turn off lock", home) {
            Centered { PinCheck("your current pin", "then the lock goes off", {
                graph.scope.launch { graph.repo.updateSettings { it.copy(lockEnabled = false, biometricUnlock = false, pinHash = null) } }; home()
            }) }
        }
        PrivacyView.BACKUP -> BackupView(home)
        PrivacyView.RESTORE -> RestoreView(home, home)
        PrivacyView.EXPORT -> ExportView(home)
        PrivacyView.STORY -> StoryView(home)
        PrivacyView.ERASE -> EraseView(home)
    }
}

@Composable
private fun Centered(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content)

@Composable
private fun PrivacyHome(s: Settings, go: (PrivacyView) -> Unit) {
    val graph = LocalGraph.current; val nav = LocalNavigator.current; val context = LocalContext.current
    fun save(change: (Settings) -> Settings) { graph.scope.launch { graph.repo.updateSettings(change) } }
    Page("privacy", "what you write here stays with you", nav::back) {
        SoftCard(tint = Fyp.colors.phase.aura, onClick = { go(PrivacyView.STORY) }) {
            Heading("kept on this phone, encrypted")
            Text("no account, no ads, no tracking. nobody but you holds a copy.", style = Type.body)
            Text("see exactly what is kept and sent", style = Type.label, color = Fyp.colors.phase.ink)
        }
        SoftCard {
            Heading("app lock")
            SettingToggle("ask for a pin", if (s.lockEnabled) "asks when you open the app, and after 30 seconds away" else "six digits, just for this app", s.lockEnabled) { go(if (it) PrivacyView.PIN_NEW else PrivacyView.PIN_OFF) }
            if (s.lockEnabled) {
                if (remember { Biometrics.available(context) }) SettingToggle("fingerprint or face", "opens for anyone whose fingerprint or face is saved on this phone", s.biometricUnlock) { on -> save { it.copy(biometricUnlock = on) } }
                LinkRow("change pin", null, { go(PrivacyView.PIN_CHANGE) })
            }
        }
        SoftCard {
            Heading("your copies")
            LinkRow("encrypted backup", "one locked file, saved wherever you like", { go(PrivacyView.BACKUP) }, Icons.Rounded.Lock)
            LinkRow("restore a backup", "on this phone or a new one", { go(PrivacyView.RESTORE) }, Icons.Rounded.Restore)
            LinkRow("export", "a readable copy, for you or a spreadsheet", { go(PrivacyView.EXPORT) }, Icons.Rounded.FileDownload)
        }
        SoftCard {
            Heading("from the outside")
            SettingToggle("cycle details on widgets", if (s.widgetShowsCycle) "anyone who sees your home screen can read them" else "widgets show only the date", s.widgetShowsCycle) { on -> save { it.copy(widgetShowsCycle = on) } }
            SettingToggle("packaged food lookup", "asks Open Food Facts about a product when you look one up. the only thing here that uses the internet", s.foodLookupEnabled) { on -> save { it.copy(foodLookupEnabled = on) } }
        }
        PillButton("delete everything", { go(PrivacyView.ERASE) }, Modifier.fillMaxWidth(), ButtonKind.SOFT)
    }
}

@Composable
private fun StoryView(onBack: () -> Unit) = SubPage("the plain account", onBack) {
    @Composable fun part(title: String, vararg lines: String) = Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading(title); lines.forEach { Text(it, style = Type.body) }
    }
    part("kept on this phone", "everything you log, your settings and your reminders, in one encrypted database. its key is random, made on this phone, and guarded by the phone's own secure key store.",
        "android's automatic cloud backup is switched off for this app, so no copy leaves that way.")
    Rule()
    part("sent anywhere", "nothing, unless you turn on food lookup. then the product you look up goes to Open Food Facts, a public food database, which also sees your internet address, as any website does. nothing about your cycle goes with it.")
    Rule()
    part("only when you do it", "backups, exports and partner snapshots go where you put them. backups and snapshots are locked with your passphrase. exports are not.",
        "if you connect Health Connect, finished workouts are written there and follow its own rules.")
    Rule()
    part("what the lock does", "the pin keeps someone holding your unlocked phone out of the app. the encryption protects the file if the phone is lost while locked. neither can help against someone who knows your phone's passcode and your pin.")
}

/** Holds a finished file between "save" and the picker's answer. In memory only, so a rotation cannot lose it. */
private object Outbox { var bytes: ByteArray? = null }

/** Opens the system picker and writes whatever is in the outbox. Reports back in plain words. */
@Composable
internal fun rememberSaver(mime: String, onResult: (String?) -> Unit): (String, ByteArray) -> Unit {
    val context = LocalContext.current; val graph = LocalGraph.current
    val report by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri: Uri? ->
        val bytes = Outbox.bytes; Outbox.bytes = null
        if (uri == null) report(null) else graph.scope.launch(Dispatchers.IO) {
            val said = try {
                context.applicationContext.writeUri(uri, checkNotNull(bytes)); "saved. it's where you put it, and nowhere else"
            } catch (e: Exception) { "that file couldn't be saved, so please don't rely on it. try again, or another place" }
            withContext(Dispatchers.Main) { report(said) }
        }
    }
    return { name, bytes -> Outbox.bytes = bytes; try { launcher.launch(name) } catch (e: android.content.ActivityNotFoundException) { Outbox.bytes = null; report("this phone has no file picker to save with") } }
}

@Composable
internal fun PassphraseFields(value: String, repeat: String, onValue: (String) -> Unit, onRepeat: (String) -> Unit) {
    val strength = Passphrase.strength(value)
    Field(value, onValue, "passphrase", secret = true, hint = if (value.isEmpty()) "four unrelated words work well" else strength.hint)
    Field(repeat, onRepeat, "once more", secret = true, hint = if (repeat.isNotEmpty() && repeat != value) "these don't match yet" else null)
}

@Composable
internal fun BackupView(onBack: () -> Unit, params: KdfParams = KdfParams.FILE) {
    val graph = LocalGraph.current; val context = LocalContext.current; val scope = rememberCoroutineScope()
    var own by rememberSaveable { mutableStateOf(true) }
    var phrase by remember { mutableStateOf("") }; var again by remember { mutableStateOf("") }
    val key = remember { Passphrase.recoveryKey() }
    var kept by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    val save = rememberSaver("application/octet-stream") { status = it }
    SubPage("encrypted backup", onBack, "one file only you can open. save it on this phone, a computer or a cloud drive") {
        Segmented(listOf(true, false), own, { if (it) "my passphrase" else "make me a key" }, { own = it; kept = false })
        if (own) PassphraseFields(phrase, again, { phrase = it }, { again = it })
        else SoftCard(tint = Fyp.colors.phase.aura) {
            Soft("your recovery key")
            SelectionContainer { Text(key.split("-").chunked(4).joinToString("\n") { it.joinToString("  ") }, Modifier.fillMaxWidth(), style = Type.heading.copy(fontFamily = Sans)) }
            PillButton("copy", { copySecret(context, key) }, kind = ButtonKind.SOFT, icon = Icons.Rounded.ContentCopy)
        }
        CheckRow(if (own) "i'll remember this. nobody can reset it" else "i've put this key somewhere safe. nobody can reset it", kept) { kept = it }
        if (busy) Working("locking it up. this takes a few seconds")
        else PillButton("save backup", {
            busy = true; status = null
            scope.launch {
                try {
                    val blob = withContext(Dispatchers.Default) { Backup.seal(graph.repo.archive(), if (own) phrase else key, params) }
                    save("backup-${graph.repo.today()}.bin", blob)
                } catch (e: CancellationException) { throw e } catch (e: Throwable) { status = e.friendly() } finally { busy = false }
            }
        }, Modifier.fillMaxWidth(), enabled = kept && (!own || (Passphrase.strength(phrase).accepted && phrase == again)))
        Status(status)
        Soft("a backup is a copy from today. make a fresh one now and then.")
    }
}

/** Marked sensitive so the clipboard preview hides it on newer phones. */
private fun copySecret(context: Context, text: String) {
    val clip = ClipData.newPlainText("", text)
    clip.description.extras = PersistableBundle().apply { putBoolean(if (android.os.Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

@Composable
internal fun RestoreView(onBack: () -> Unit, onDone: () -> Unit) {
    val graph = LocalGraph.current; val context = LocalContext.current; val scope = rememberCoroutineScope()
    var file by rememberSaveable { mutableStateOf<String?>(null) }
    var phrase by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<Archive?>(null) }
    val hasData by produceState(false) { value = graph.repo.dao.logsNow().isNotEmpty() || graph.repo.dao.cyclesNow().isNotEmpty() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) { file = uri.toString(); status = null } }
    fun run(label: String, work: suspend () -> Unit) {
        busy = label; status = null
        scope.launch { try { work() } catch (e: CancellationException) { throw e } catch (e: Throwable) { status = e.friendly() } finally { busy = null } }
    }
    SubPage("restore a backup", onBack) {
        val a = opened
        when {
            a != null -> {
                SoftCard { Heading("it opened"); Text(Backup.summary(a), style = Type.body) }
                Notice(if (hasData) "restoring replaces everything on this phone with what is in the backup. the two are not merged, and what is here now can't be brought back." else "this will bring your history back to this phone.",
                    title = if (hasData) "this replaces what's here" else null)
                Soft("your app lock, icon and permissions stay as they are on this phone.")
                busy?.let { Working(it) } ?: run {
                    PillButton(if (hasData) "replace with this backup" else "bring it back", { run("bringing it back") {
                        // Not tied to this screen: once started it finishes, even if the user leaves.
                        graph.scope.async { graph.repo.restore(Backup.adapt(a, graph.repo.settingsNow())); Upkeep.run(context.applicationContext, graph) }.await()
                        onDone()
                    } }, Modifier.fillMaxWidth())
                    PillButton("keep things as they are", onBack, Modifier.fillMaxWidth(), ButtonKind.QUIET)
                }
            }
            file == null -> {
                Text("pick the file you saved, then enter its passphrase or recovery key. nothing changes until you say so.", style = Type.body)
                PillButton("choose the file", { try { picker.launch(arrayOf("*/*")) } catch (e: android.content.ActivityNotFoundException) { status = "this phone has no file picker to open one with" } }, Modifier.fillMaxWidth())
            }
            else -> {
                Field(phrase, { phrase = it }, "passphrase or recovery key", secret = true)
                busy?.let { Working(it) } ?: run {
                    PillButton("open it", { run("unlocking. this takes a few seconds") {
                        opened = withContext(Dispatchers.Default) { Backup.open(context.readUri(Uri.parse(file), Backup.MAX_BYTES), phrase) }
                        phrase = ""
                    } }, Modifier.fillMaxWidth(), enabled = phrase.isNotBlank())
                    PillButton("choose another file", { file = null; phrase = "" }, Modifier.fillMaxWidth(), ButtonKind.QUIET)
                }
            }
        }
        Status(status)
    }
}

@Composable
private fun ExportView(onBack: () -> Unit) {
    val graph = LocalGraph.current; val scope = rememberCoroutineScope()
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    val json = rememberSaver("application/json") { status = it }
    val csv = rememberSaver("text/csv") { status = it }
    fun run(save: (String, ByteArray) -> Unit, name: String, make: (Archive) -> String) = scope.launch {
        try {
            // The PIN hash is of no use to a reader, and a six-digit PIN can be guessed from it.
            val a = graph.repo.archive().let { it.copy(settings = it.settings.copy(pinHash = null)) }
            save(name, withContext(Dispatchers.Default) { make(a).toByteArray() })
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { status = e.friendly() }
    }
    SubPage("export", onBack, "your notes, to keep or to use elsewhere") {
        Notice("an export is not encrypted. anyone who opens the file can read it, so choose where it goes with care.", title = "readable by anyone")
        SoftCard {
            Heading("everything"); Soft("a JSON file with all you've logged and your settings")
            PillButton("save JSON", { status = null; run(json, "export-${graph.repo.today()}.json", Archive::toJson) }, kind = ButtonKind.SOFT)
        }
        SoftCard {
            Heading("day by day"); Soft("a CSV for spreadsheets: one row a day with periods, symptoms, food checks and notes. meals and sessions are only in the JSON")
            PillButton("save CSV", { status = null; run(csv, "export-${graph.repo.today()}.csv", Csv::days) }, kind = ButtonKind.SOFT)
        }
        Status(status)
    }
}

/** Replaced in tests, because the real one ends the process. */
internal val LocalEraser = staticCompositionLocalOf<(Context) -> Unit> { ::eraseAndExit }

private fun eraseAndExit(context: Context) {
    val app = context.applicationContext
    Upkeep.halted = true
    // Each step on its own: a failure in one must not spare the data.
    runCatching { AndroidReminders(app).cancelEverything() }
    runCatching { blankWidgets(app) }
    runCatching { AppGraph.eraseEverything(app) }
    runCatching { context.activity()?.finishAndRemoveTask() }
    // Also clears what other libraries keep (work queue, widget state), then ends the process.
    runCatching { app.getSystemService(ActivityManager::class.java).clearApplicationUserData() }
    Thread.sleep(1_500)
    exitProcess(0)
}

@Composable
internal fun EraseView(onBack: () -> Unit, forgotten: Boolean = false) {
    val context = LocalContext.current; val erase = LocalEraser.current; val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf("") }
    var going by remember { mutableStateOf(false) }
    SubPage(if (forgotten) "forgot your pin" else "delete everything", onBack) {
        if (forgotten) Text("a pin can't be reset or looked up. the only way back in is to erase the app and start fresh. if you saved an encrypted backup, you can restore it afterwards.", style = Type.body)
        else Text("this destroys the encryption key first, then every note, setting and reminder on this phone. it can't be undone, by you or by us.", style = Type.body)
        Soft("files you saved or shared elsewhere (backups, exports, snapshots) are not touched. delete those yourself if you want them gone. the app closes when it's done.")
        Field(typed, { typed = it }, "type \"delete\" to confirm")
        if (going) Working("erasing")
        else PillButton("erase it all", { going = true; scope.launch(Dispatchers.IO) { erase(context) } }, Modifier.fillMaxWidth(), enabled = typed.trim().equals("delete", ignoreCase = true))
        PillButton("not now", onBack, Modifier.fillMaxWidth(), ButtonKind.QUIET)
    }
}
