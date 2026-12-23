// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LibraryTest {
    private val articles = File("src/main/assets/library").listFiles()!!.map { Markdown.article(it.readText()).also { a -> assertEquals(it.nameWithoutExtension, a.id) } }.sortedBy { it.order }
    private val search = LibrarySearch(articles)
    private fun top(q: String, n: Int = 1) = search.ask(q).take(n).map { it.article.id }

    @Test fun `articles are complete and links lead somewhere`() {
        assertTrue(articles.size >= 20); assertEquals(articles.size, articles.map { it.order }.distinct().size)
        val ids = articles.map { it.id }.toSet()
        articles.forEach { a ->
            Regex("article:([^)]+)").findAll(a.body).forEach { assertTrue("${a.id} -> ${it.groupValues[1]}", it.groupValues[1] in ids) }
            assertFalse("no web links in ${a.id}", "http" in a.body); assertFalse("no exclamation marks in ${a.id}", "!" in a.body)
            assertTrue(a.id, a.blocks.size > 5)
            assertTrue("${a.id} needs a when-to-get-help part", a.category == "about this app" || a.id in setOf("tss", "see-a-doctor") || "## when to get help" in a.body)
        }
        listOf("irregular-cycles", "heavy-bleeding", "see-a-doctor", "cramps", "perimenopause").forEach { assertTrue(it in ids) }
    }

    @Test fun `teens keep safety articles and lose fertility and intimacy ones`() {
        val seen = articles.filter { it.visibleTo(true) }.map { it.id }.toSet()
        assertTrue(seen.containsAll(listOf("tss", "first-periods", "emergency-contraception", "missed-pill", "see-a-doctor", "pmdd")))
        listOf("ovulation-signs", "bbt", "lh-tests", "contraception").forEach { assertFalse(it, it in seen) }
        assertEquals(articles.size, articles.count { it.visibleTo(false) })
    }

    @Test fun `plain questions find the right article`() {
        mapOf(
            "why is my period late?" to "irregular-cycles", "I forgot to take my pill" to "missed-pill", "how long can I leave a tampon in" to "tss",
            "what helps with cramps" to "cramps", "big blood clots" to "heavy-bleeding", "can I exercise on my period" to "movement",
            "what does the coverline mean" to "bbt", "the condom broke" to "emergency-contraception", "hot flushes at night" to "perimenopause",
            "who can see my data" to "privacy", "how accurate is the prediction" to "how-fyp-predicts", "what is PCOS" to "pcos", "I feel so depressed before my period" to "pmdd",
            "what should I eat for iron" to "nutrition", "first period at school" to "first-periods",
        ).forEach { (q, id) -> assertTrue("$q -> ${top(q, 2)}", id in top(q, 2)) }
        assertTrue(search.ask("football scores tonight").isEmpty()); assertTrue(search.ask("").isEmpty()); assertTrue(search.ask("the and of").isEmpty())
        assertTrue("partial words work while typing", "endometriosis" in top("endomet", 2))
        assertTrue(LibrarySearch.isCrisis("I want to kill myself")); assertFalse(LibrarySearch.isCrisis("killer cramps"))
    }

    @Test fun `markdown blocks`() {
        val b = Markdown.parse("para one\nstill one\n\n## head\n\n- a\n- b\n  more\n\n1. x\n2. y\n\n> note")
        assertEquals(listOf(Md.Paragraph("para one still one"), Md.Heading("head"), Md.Item("a", null), Md.Item("b more", null), Md.Item("x", 1), Md.Item("y", 2), Md.Callout("note")), b)
        assertEquals("bold and link", Markdown.plain("**bold** and [link](article:x)"))
    }
}
