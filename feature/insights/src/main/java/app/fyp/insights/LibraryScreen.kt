// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.*
import app.fyp.core.data.LifeStage
import app.fyp.core.design.*
import kotlinx.coroutines.*

const val UNREVIEWED = "general information, not yet reviewed by a clinician"

object LibraryAssets {
    @Volatile private var cached: List<Article>? = null
    fun load(c: Context): List<Article> = cached ?: c.assets.list("library").orEmpty().filter { it.endsWith(".md") }
        .map { f -> Markdown.article(c.assets.open("library/$f").bufferedReader().use { it.readText() }) }.sortedBy { it.order }.also { cached = it }
}

@Composable
fun LibraryScreen(articleId: String?) {
    val graph = LocalGraph.current; val nav = LocalNavigator.current; val context = LocalContext.current
    val settings by graph.repo.settings.collectAsStateWithLifecycle(null)
    val all by produceState<List<Article>?>(null) { value = withContext(Dispatchers.IO) { LibraryAssets.load(context.applicationContext) } }
    val teen = (settings ?: return Screen {}).stage == LifeStage.TEEN
    val articles = remember(all, teen) { all?.filter { it.visibleTo(teen) } } ?: return Screen {}
    if (articleId == null) LibraryHome(articles, nav::back) { nav.go(Dest.Library(it)) }
    else {
        val article = articles.find { it.id == articleId }
        if (article == null) Page("not here", onBack = nav::back) {
            Text("that article is not part of your library right now.", color = Fyp.colors.textSoft)
            PillButton("browse the library", { nav.go(Dest.Library()) }, kind = ButtonKind.SOFT)
        } else ArticlePage(article, articles, nav::back) { nav.go(Dest.Library(it)) }
    }
}

@Composable
fun LibraryHome(articles: List<Article>, onBack: () -> Unit, open: (String) -> Unit) {
    val c = Fyp.colors
    var query by rememberSaveable { mutableStateOf("") }
    val categories = remember(articles) { articles.map { it.category }.distinct() }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    val search = remember(articles) { LibrarySearch(articles) }
    val results = remember(search, query) { search.ask(query) }
    Page("the library", "short reads, all on your phone", onBack = onBack) {
        Field(query, { query = it.take(200) }, "ask, or search a word", modifier = Modifier.padding(top = 8.dp),
            leading = { Icon(Icons.Rounded.Search, null, tint = c.textSoft) },
            trailing = if (query.isEmpty()) null else { { RoundIcon(Icons.Rounded.Close, "Clear search", { query = "" }, filled = false) } })
        if (query.isNotBlank()) { Results(query, results, open); return@Page }

        Soft("this looks up passages in the articles below. it is a library search, not AI, and it cannot answer about you personally.")
        FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.forEach { k -> Pill(k, category == k, { category = if (category == k) null else k }) }
        }
        val shown = category?.let { listOf(it) } ?: categories
        shown.forEach { k ->
            Column(Modifier.padding(top = 12.dp)) {
                Heading(k, Modifier.padding(bottom = 4.dp))
                articles.filter { it.category == k }.forEachIndexed { i, a ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
                    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { open(a.id) }.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(a.title, style = Type.bodyStrong)
                        Soft(a.summary)
                    }
                }
            }
        }
        Soft(UNREVIEWED)
    }
}

@Composable
private fun Results(query: String, results: List<Passage>, open: (String) -> Unit) {
    val c = Fyp.colors
    if (LibrarySearch.isCrisis(query)) Notice("if you might hurt yourself, please call your local emergency number or a crisis line now, or go to someone you trust. you deserve help with this today.", title = "you do not have to handle this alone")
    if (results.isEmpty()) {
        if (query.trim().length > 2) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading("nothing close enough")
            Soft("try one or two plain words, such as \"cramps\" or \"late period\". for anything about you, a pharmacist or doctor is the better person to ask.")
        }
        return
    }
    Soft("closest passages from the library · a word search, not AI")
    results.forEachIndexed { i, p ->
        Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Open article", role = Role.Button) { open(p.article.id) }.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(p.article.title + (p.heading?.let { " · $it" } ?: ""), style = Type.label, color = c.phase.ink)
            Text(p.text, style = if (i == 0) Type.heading.copy(fontSize = 19.sp, lineHeight = 27.sp) else Type.body, maxLines = if (i == 0) 8 else 4, overflow = TextOverflow.Ellipsis)
        }
        if (i < results.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
    }
    Soft(UNREVIEWED)
}

@Composable
fun ArticlePage(a: Article, all: List<Article>, onBack: () -> Unit, open: (String) -> Unit) {
    val c = Fyp.colors
    val known = remember(all) { all.map { it.id }.toSet() }
    @Composable fun rich(s: String) = remember(s, c, known) { inline(s, c.phase.ink, known, open) }
    val reading = Type.body.copy(fontSize = 16.sp, lineHeight = 26.sp)
    val scroll = rememberScrollState()
    Screen {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).safeDrawingPadding().padding(horizontal = 24.dp)) {
            RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack, Modifier.padding(top = 12.dp))
            Text(a.category, Modifier.padding(top = 32.dp), style = Type.label, color = c.phase.ink)
            Text(a.title, Modifier.padding(top = 6.dp).semantics { heading() }, style = Type.title.copy(fontSize = 38.sp, lineHeight = 44.sp))
            Text(a.summary, Modifier.padding(top = 12.dp), style = Type.heading, color = c.textSoft)
            Soft("${a.minutes} min · $UNREVIEWED", Modifier.padding(top = 14.dp, bottom = 12.dp))
            a.blocks.forEachIndexed { i, b -> when (b) {
                is Md.Heading -> Text(b.text, Modifier.padding(top = 28.dp, bottom = 2.dp).semantics { heading() }, style = Type.heading.copy(fontSize = 24.sp, lineHeight = 30.sp))
                is Md.Paragraph -> Text(rich(b.text), Modifier.padding(top = if (a.blocks.getOrNull(i - 1).let { it is Md.Item || it is Md.Callout }) 18.dp else 10.dp), style = reading)
                is Md.Item -> Row(Modifier.padding(top = 10.dp)) {
                    Text(b.number?.let { "$it." } ?: "•", Modifier.width(24.dp), style = reading, color = c.phase.ink)
                    Text(rich(b.text), style = reading)
                }
                is Md.Callout -> Box(Modifier.padding(top = 20.dp).fillMaxWidth().background(c.phase.aura, RoundedCornerShape(Radius.inner)).padding(18.dp)) { Text(rich(b.text)) }
            } }
            Box(Modifier.padding(top = 36.dp, bottom = 14.dp).fillMaxWidth().height(1.dp).background(c.hairline))
            Soft("this is $UNREVIEWED. it does not replace advice from someone who knows you." +
                (a.sources?.let { " good places to read more: $it." } ?: ""))
            Spacer(Modifier.height(40.dp))
        }
        StatusBarVeil { scroll.value > 0 }
    }
}

private val INLINE = Regex("\\*\\*(.+?)\\*\\*|\\[([^]]+)]\\(article:([^)]+)\\)")

/** Bold and article links. A link to an article this person cannot see becomes plain text. */
internal fun inline(s: String, link: androidx.compose.ui.graphics.Color, known: Set<String>, open: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    var at = 0
    INLINE.findAll(s).forEach { m ->
        append(s.substring(at, m.range.first)); at = m.range.last + 1
        val (bold, text, id) = m.destructured
        when {
            bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight(600))) { append(bold) }
            id in known -> withLink(LinkAnnotation.Clickable(id, TextLinkStyles(SpanStyle(link, fontWeight = FontWeight(600), textDecoration = TextDecoration.Underline))) { open(id) }) { append(text) }
            else -> append(text)
        }
    }
    append(s.substring(at))
}
