// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.*
import app.fyp.core.design.*
import kotlinx.coroutines.*

private val SectionsSaver = listSaver<Set<Section>, String>({ it.map(Section::name) }, { it.map(Section::valueOf).toSet() })

@Composable
fun ReportScreen() {
    val graph = LocalGraph.current; val nav = LocalNavigator.current; val context = LocalContext.current
    val data by remember(graph) { graph.repo.insightData() }.collectAsStateWithLifecycle(null)
    var months by rememberSaveable { mutableIntStateOf(6) }
    var sections by rememberSaveable(stateSaver = SectionsSaver) { mutableStateOf(ReportOptions().sections) }
    // Plain remember on purpose: the name must not reach saved state or the database.
    var name by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val pages by produceState<ReportPages?>(null, data, months, sections, name) {
        val d = data ?: return@produceState
        // Typing a name should not lay the report out on every letter.
        if (value != null) delay(250)
        value = withContext(Dispatchers.Default) { ReportPages(ReportBuilder.build(d, ReportOptions(months, sections, name))) }
    }

    val scope = rememberCoroutineScope()
    val save = rememberLauncherForActivityResult(CreateDocument("application/pdf")) { uri: Uri? ->
        val p = pages
        if (uri != null && p != null) graph.scope.launch(Dispatchers.IO) {
            val ok = runCatching { requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use(p::write) }.isSuccess
            withContext(Dispatchers.Main) { message = if (ok) "saved. the file is not encrypted, so keep it somewhere only you can open." else "that did not save. try another folder." }
        }
    }
    val share = rememberLauncherForActivityResult(StartActivityForResult()) {
        // The receiving app may still be reading, so wait before deleting. Anything missed is swept up at next launch.
        graph.scope.launch(Dispatchers.IO) { delay(ReportFiles.KEEP_MS); ReportFiles.purge(context) }
    }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { ReportFiles.purge(context) } }

    val file = "summary-${graph.repo.today()}.pdf"
    ReportContent(
        available = data?.let { Section.available(it.settings.stage) }.orEmpty(), months, { months = it; message = null },
        sections, { s -> sections = if (s in sections) sections - s else sections + s; message = null }, name, { name = it.take(60) }, pages, busy, message, nav::back,
        onSave = { runCatching { save.launch(file) }.onFailure { message = "no app on this phone can save files. try sharing instead." } },
        onShare = {
            val p = pages
            if (p != null) { busy = true; scope.launch {
                val f = withContext(Dispatchers.IO) { runCatching { ReportFiles.create(context, file, p) }.getOrNull() }
                busy = false
                if (f == null || runCatching { share.launch(ReportFiles.shareIntent(context, f)) }.isFailure) message = "sharing did not work. try saving the file instead."
            } }
        },
    )
}

@Composable
fun ReportContent(
    available: List<Section>, months: Int, onMonths: (Int) -> Unit, sections: Set<Section>, onToggle: (Section) -> Unit,
    name: String, onName: (String) -> Unit, pages: ReportPages?, busy: Boolean, message: String?, onBack: () -> Unit, onSave: () -> Unit, onShare: () -> Unit,
) {
    Page("your report", "a clear summary to bring to an appointment", onBack = onBack) {
        Segmented(listOf(3, 6, 12), months, { "$it months" }, onMonths, Modifier.padding(top = 8.dp))
        if (pages != null) Preview(pages)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("save as pdf", onSave, Modifier.fillMaxWidth(), icon = Icons.Rounded.Download, enabled = pages != null)
            PillButton(if (busy) "preparing" else "share", onShare, Modifier.fillMaxWidth(), kind = ButtonKind.SOFT, icon = Icons.Rounded.Share, enabled = pages != null && !busy)
            if (message != null) Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.label)
            Soft("made on this phone. nothing is uploaded. once you save or share it, anyone with the file can read it.")
        }
        Heading("what goes in", Modifier.padding(top = 16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            available.filter { it.default }.forEach { SettingToggle(it.label, it.detail, it in sections) { _ -> onToggle(it) } }
        }
        Heading("only if you want to", Modifier.padding(top = 8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            available.filter { !it.default }.forEach { SettingToggle(it.label, it.detail, it in sections) { _ -> onToggle(it) } }
        }
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(name, onName, "name on the report", "optional")
            Soft("printed on the first page only. we do not keep it.")
        }
    }
}

@Composable
private fun Preview(pages: ReportPages) {
    val state = rememberPagerState { pages.count }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalPager(state, contentPadding = PaddingValues(horizontal = 44.dp), pageSpacing = 14.dp) { i ->
            Canvas(Modifier.fillMaxWidth().aspectRatio(ReportPages.W / ReportPages.H.toFloat()).clip(RoundedCornerShape(6.dp)).border(1.dp, Fyp.colors.hairline, RoundedCornerShape(6.dp))
                .semantics { contentDescription = "Preview of page ${i + 1} of ${pages.count}" }) {
                drawIntoCanvas { c ->
                    val n = c.nativeCanvas; val k = size.width / ReportPages.W
                    n.save(); n.clipRect(0f, 0f, size.width, size.height); n.scale(k, k); pages.draw(i.coerceAtMost(pages.count - 1), n); n.restore()
                }
            }
        }
        Soft("page ${state.currentPage + 1} of ${pages.count} · swipe to look through", Modifier.fillMaxWidth(), androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Quiet rounded text field; [hint] doubles as its spoken label. */
@Composable
internal fun Field(value: String, onChange: (String) -> Unit, hint: String, extra: String? = null, modifier: Modifier = Modifier, leading: @Composable (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    val c = Fyp.colors
    BasicTextField(value, onChange, modifier.fillMaxWidth().semantics { contentDescription = hint }, singleLine = true, textStyle = Type.body.copy(color = c.text), cursorBrush = SolidColor(c.phase.ink)) { inner ->
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).background(c.input, RoundedCornerShape(28.dp)).padding(start = 20.dp, end = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
            Box(Modifier.weight(1f)) { if (value.isEmpty()) Text(hint + (extra?.let { " ($it)" } ?: ""), color = c.textSoft, maxLines = 1); inner() }
            trailing?.invoke()
        }
    }
}
