// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import java.util.Locale
import kotlin.math.ln

/** A bundled article. Tags `fertility` and `intimacy` hide it from teens unless it is also tagged `safety`. */
data class Article(
    val id: String, val title: String, val category: String, val summary: String, val order: Int,
    val tags: Set<String>, val keywords: String, val sources: String?, val body: String,
) {
    fun visibleTo(teen: Boolean) = !teen || "safety" in tags || tags.none { it == "fertility" || it == "intimacy" }
    val blocks: List<Md> by lazy { Markdown.parse(body) }
    val minutes: Int get() = (body.split(Regex("\\s+")).size / 200).coerceAtLeast(1)
}

sealed interface Md {
    data class Heading(val text: String) : Md
    data class Paragraph(val text: String) : Md
    data class Item(val text: String, val number: Int?) : Md
    data class Callout(val text: String) : Md
}

/** The small part of Markdown our articles use. Inline styles are handled when drawing. */
object Markdown {
    fun article(raw: String): Article {
        val parts = raw.replace("\r\n", "\n").removePrefix("---\n").split("\n---\n", limit = 2)
        require(parts.size == 2) { "article needs a header" }
        val meta = parts[0].lines().filter { ':' in it }.associate { it.substringBefore(':').trim() to it.substringAfter(':').trim() }
        fun need(k: String) = requireNotNull(meta[k]) { "missing $k" }
        return Article(need("id"), need("title"), need("category"), need("summary"), need("order").toInt(),
            meta["tags"].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(), meta["keywords"].orEmpty(), meta["sources"]?.ifBlank { null }, parts[1].trim())
    }

    fun parse(body: String): List<Md> = body.split(Regex("\n\\s*\n")).flatMap { chunk ->
        val lines = chunk.trim().lines()
        when {
            lines[0].startsWith("## ") -> listOf(Md.Heading(lines[0].drop(3))) + if (lines.size > 1) parse(lines.drop(1).joinToString("\n")) else emptyList()
            lines[0].startsWith("- ") -> items(lines, Regex("^- "))
            lines[0].matches(Regex("^\\d+\\. .*")) -> items(lines, Regex("^\\d+\\. "))
            lines[0].startsWith("> ") -> listOf(Md.Callout(lines.joinToString(" ") { it.removePrefix(">").trim() }))
            lines[0].isBlank() -> emptyList()
            else -> listOf(Md.Paragraph(lines.joinToString(" ") { it.trim() }))
        }
    }

    private fun items(lines: List<String>, marker: Regex): List<Md> {
        val out = mutableListOf<String>()
        lines.forEach { if (marker.containsMatchIn(it)) out += it.replace(marker, "") else out[out.lastIndex] = out.last() + " " + it.trim() }
        val numbered = lines[0][0].isDigit()
        return out.mapIndexed { i, s -> Md.Item(s, if (numbered) i + 1 else null) }
    }

    private val LINK = Regex("\\[([^]]+)]\\(([^)]+)\\)")
    fun plain(s: String): String = s.replace(LINK, "$1").replace("**", "").replace("*", "")
}

data class Passage(val article: Article, val heading: String?, val text: String, val score: Double)

/** Ranked word search (BM25 with a few synonyms) over article sections. No model, no network. */
class LibrarySearch(articles: List<Article>) {
    private class Doc(val article: Article, val heading: String?, val text: String, val words: Map<String, Double>, val size: Double)

    private val docs: List<Doc> = articles.flatMap { a ->
        val sections = mutableListOf<Pair<String?, MutableList<String>>>(null to mutableListOf())
        a.blocks.forEach { b -> when (b) {
            is Md.Heading -> sections += b.text to mutableListOf()
            is Md.Paragraph -> sections.last().second += Markdown.plain(b.text)
            is Md.Callout -> sections.last().second += Markdown.plain(b.text)
            is Md.Item -> sections.last().second += "• " + Markdown.plain(b.text)
        } }
        sections.filter { it.second.isNotEmpty() }.map { (h, lines) ->
            val words = HashMap<String, Double>()
            fun add(s: String, w: Double) = tokens(s).forEach { words.merge(it, w, Double::plus) }
            add(lines.joinToString(" "), 1.0); add(h.orEmpty(), 2.5); add(a.title, 2.0)
            // Keywords describe the article as a whole, so they steer people to its opening.
            add(a.keywords, if (h == null) 2.0 else .5)
            Doc(a, h, lines.joinToString(" "), words, words.values.sum())
        }
    }
    private val average = docs.map { it.size }.average()
    private val df = docs.flatMap { it.words.keys }.groupingBy { it }.eachCount()

    fun ask(question: String, limit: Int = 4): List<Passage> {
        val asked = tokens(question).distinct()
        if (asked.isEmpty()) return emptyList()
        // Someone still typing should already see results: the last word may match as a prefix.
        val terms = asked.map { t -> (listOf(t to 1.0) + SYNONYMS[t].orEmpty().flatMap { tokens(it) }.map { it to .6 }) +
            if (t == asked.last() && t !in df && t.length >= 3) df.keys.filter { it.startsWith(t) }.take(8).map { it to .8 } else emptyList() }
        return docs.mapNotNull { d ->
            var matched = 0
            val score = terms.sumOf { options ->
                val best = options.maxOf { (t, w) ->
                    val tf = d.words[t] ?: 0.0
                    val n = df[t] ?: 0
                    w * ln(1 + (docs.size - n + .5) / (n + .5)) * tf * 2.2 / (tf + 1.2 * (.4 + .6 * d.size / average))
                }
                if (best > 0) matched++
                best
            }
            // One incidental word out of a long question is not an answer.
            if (matched == 0 || matched * 3 < asked.size) null else Passage(d.article, d.heading, d.text, score * (.5 + .5 * matched / asked.size))
        }.sortedByDescending { it.score }.let { r -> r.filter { it.score >= 1.2 && it.score >= r[0].score * .35 } }
            .groupBy { it.article.id }.values.flatMap { it.take(2) }.sortedByDescending { it.score }.take(limit)
    }

    companion object {
        private val STOP = ("a an the and or but if of to in on at for with from by is are was were be been being am i me my we you your it its this that these those do does did " +
            "can could should would will what when why how which who where there so as not no have has had get got need about than then too very just any some more into out up im ive").split(' ').toSet()
        private val SYNONYMS = mapOf(
            "cramp" to listOf("pain"), "pain" to listOf("cramp"), "hurt" to listOf("pain", "cramp"), "sore" to listOf("pain", "tender"), "ache" to listOf("pain"),
            "late" to listOf("missed", "irregular"), "miss" to listOf("late"), "bleed" to listOf("flow", "period"), "menstruation" to listOf("period"),
            "menstrual" to listOf("period"), "birth" to listOf("contraception"), "contraceptive" to listOf("contraception"), "plan" to listOf("emergency contraception"), "doctor" to listOf("help"),
            "gp" to listOf("doctor"), "temperature" to listOf("bbt"), "thermometer" to listOf("temperature"), "mucus" to listOf("fluid"), "discharge" to listOf("fluid"),
            "mood" to listOf("pmdd", "emotional"), "sad" to listOf("low", "mood"), "depressed" to listOf("low", "mood", "pmdd"), "menopause" to listOf("perimenopause"),
            "exercise" to listOf("movement"), "workout" to listOf("movement"), "sport" to listOf("movement"), "food" to listOf("nutrition", "eat"), "eat" to listOf("food"), "diet" to listOf("food"),
            "clot" to listOf("heavy"), "privacy" to listOf("data"), "teen" to listOf("first"), "forgot" to listOf("missed"), "forget" to listOf("missed"), "sex" to listOf("intimacy"), "tired" to listOf("fatigue", "iron"),
        )

        fun tokens(s: String): List<String> = s.lowercase(Locale.ROOT).replace(Regex("['’]"), "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 1 && it !in STOP }.map(::stem)

        /** Light plural and -ing/-ed stripping; both sides go through it, so it only has to be consistent. */
        private fun stem(w: String): String = when {
            w.length > 5 && w.endsWith("ing") -> w.dropLast(3).let { if (it.length > 3 && it.last() == it[it.length - 2]) it.dropLast(1) else it }
            w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
            w.length > 5 && (w.endsWith("sses") || w.endsWith("ches") || w.endsWith("shes")) -> w.dropLast(2)
            w.length > 4 && w.endsWith("ed") -> w.dropLast(2)
            w.length > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") && !w.endsWith("is") -> w.dropLast(1)
            else -> w
        }

        private val CRISIS = Regex("suicid|kill (myself|me)|end my life|self.?harm|hurt(ing)? myself|want to die", RegexOption.IGNORE_CASE)
        fun isCrisis(q: String) = CRISIS.containsMatchIn(q)
    }
}
