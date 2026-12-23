// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.text.*
import java.io.OutputStream

/**
 * Lays a [ReportModel] out on A4 as lists of drawing commands. The PDF, the on-screen preview and the tests all replay
 * the same commands, so what you preview is what prints. Greyscale only, units are PDF points.
 */
class ReportPages(private val model: ReportModel) {
    companion object { const val W = 595; const val H = 842; private const val M = 44f; private const val TOP = 66f; private const val BOTTOM = H - 58f }

    private val pages = mutableListOf<MutableList<(Canvas) -> Unit>>()
    private var y = TOP
    val count: Int get() = pages.size

    private val sans = Typeface.create("sans-serif", Typeface.NORMAL)
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)
    private fun ink(size: Float, face: Typeface = sans, gray: Int = 0x1A) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = face; color = Color.rgb(gray, gray, gray) }
    private val title = ink(22f, bold); private val h2 = ink(13f, bold); private val body = ink(9.5f); private val soft = ink(8.5f, gray = 0x55)
    private val cell = ink(9f); private val head = ink(8.5f, bold, 0x44); private val tiny = ink(7f, gray = 0x55); private val stat = ink(15f, bold)
    private val rule = Paint().apply { color = Color.rgb(0xC8, 0xC8, 0xC8); strokeWidth = .6f }
    private val width = W - 2 * M

    init {
        page()
        text("Cycle summary", title); y += 3
        text(listOfNotNull(model.name.ifBlank { null }, model.range, "created ${model.created}").joinToString("   ·   "), soft, maxLines = 3); y += 6
        model.blocks.forEachIndexed { i, b ->
            // Keep a heading with the start of what follows it.
            if (b is Block.Heading) heading(b, lead(model.blocks.getOrNull(i + 1)))
            else draw(b)
        }
    }

    private fun page() { pages += mutableListOf<(Canvas) -> Unit>(); y = TOP }
    private fun cmd(c: (Canvas) -> Unit) { pages.last() += c }
    private fun need(h: Float) { if (y + h > BOTTOM && y > TOP) page() }
    private fun lead(b: Block?): Float = when (b) { is Block.Grid -> 74f; is Block.Curves -> 128f; is Block.Table -> if (b.rows.size <= 6) 24f + 22f * b.rows.size else 48f; is Block.Stats -> 44f; else -> 26f }

    private fun layout(s: CharSequence, p: TextPaint, w: Float, maxLines: Int = Int.MAX_VALUE, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL) =
        StaticLayout.Builder.obtain(s, 0, s.length, p, w.toInt().coerceAtLeast(1)).setAlignment(align).setLineSpacing(1.5f, 1f).setIncludePad(false)
            .setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END).setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY).build()

    private fun put(l: StaticLayout, x: Float, top: Float) = cmd { c -> c.save(); c.translate(x, top); l.draw(c); c.restore() }

    /** Flowing text that may run over several pages. */
    private fun text(s: String, p: TextPaint, maxLines: Int = Int.MAX_VALUE) {
        val l = layout(s, p, width, maxLines)
        var line = 0
        while (line < l.lineCount) {
            need((l.getLineBottom(line) - l.getLineTop(line)).toFloat())
            val from = l.getLineTop(line)
            var end = line
            while (end + 1 < l.lineCount && y + l.getLineBottom(end + 1) - from <= BOTTOM) end++
            val to = l.getLineBottom(end); val top = y
            cmd { c -> c.save(); c.clipRect(M, top, M + width + 2, top + to - from); c.translate(M, top - from); l.draw(c); c.restore() }
            y += to - from
            line = end + 1
        }
    }

    private fun heading(b: Block.Heading, next: Float) {
        val note = b.note?.let { layout(it, soft, width) }
        val t = layout(b.text, h2, width)
        need(20f + t.height + (note?.height ?: 0) + next)
        if (y > TOP) y += 14
        put(t, M, y); y += t.height + 2
        note?.let { put(it, M, y); y += it.height }
        y += 5
    }

    private fun draw(b: Block) { when (b) {
        is Block.Heading -> Unit
        is Block.Text -> { text(b.text, if (b.soft) soft else body); y += 4 }
        is Block.Stats -> stats(b)
        is Block.Table -> table(b)
        is Block.Grid -> grid(b)
        is Block.Curves -> curves(b)
    } }

    private fun stats(b: Block.Stats) {
        val w = width / b.items.size
        need(42f)
        b.items.forEachIndexed { i, (label, value) ->
            put(layout(label, soft, w - 8, 1), M + i * w, y)
            val short = value.any { it.isDigit() }
            put(layout(value, if (short) stat else body, w - 8, 1), M + i * w, y + if (short) 13 else 16)
        }
        y += 40
    }

    private fun table(b: Block.Table) {
        val total = b.weights.sum(); val widths = b.weights.map { it / total * width }
        fun row(cells: List<String>, p: TextPaint) = cells.mapIndexed { i, s -> layout(s, p, widths[i] - 8, 4) }
        fun put(row: List<StaticLayout>) {
            var x = M
            row.forEachIndexed { i, l -> put(l, x, y + 4); x += widths[i] }
            y += row.maxOf { it.height } + 8
            val at = y; cmd { it.drawLine(M, at, M + width, at, rule) }
        }
        val header = row(b.head, head)
        val short = if (b.rows.size <= 6) b.rows.sumOf { r -> row(r, cell).maxOf { it.height } + 8 }.toFloat() else 0f
        need(header.maxOf { it.height } + maxOf(32f, short)); put(header)
        b.rows.forEach { r ->
            val cells = row(r, cell)
            if (y + cells.maxOf { it.height } + 8 > BOTTOM) { page(); put(header) }
            put(cells)
        }
        y += 6
    }

    private fun shade(v: Float): Int = (0xFF - (v.coerceIn(0f, 1f) * 0xB8)).toInt().let { Color.rgb(it, it, it) }

    private fun cellBox(x: Float, top: Float, w: Float, h: Float, g: GridCell) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = shade(g.shade) }
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = .5f; color = Color.rgb(0xAA, 0xAA, 0xAA) }
        val t = ink(6.5f, if (g.shade >= .5f) bold else sans, if (g.shade > .62f) 0xFF else 0x22).apply { textAlign = Paint.Align.CENTER }
        cmd { c ->
            val r = RectF(x + .6f, top + .6f, x + w - .6f, top + h - .6f)
            c.drawRect(r, p); if (g.shade < .15f) c.drawRect(r, edge)
            c.drawText(g.text, x + w / 2, top + h / 2 + 2.4f, t)
        }
    }

    private fun grid(b: Block.Grid) {
        val left = 58f; val w = (width - left) / b.columns; val h = 12.5f
        fun axis() {
            val top = y
            cmd { c -> val p = TextPaint(tiny).apply { textAlign = Paint.Align.CENTER }
                (1..b.columns).filter { it == 1 || it % 7 == 0 }.forEach { c.drawText("$it", M + left + (it - .5f) * w, top + 7, p) }
                c.drawText("day", M, top + 7, tiny) }
            y += 11
        }
        need(30 + h * minOf(3, b.rows.size))
        var x = M + left
        b.key.forEach { (g, name) ->
            cellBox(x, y, 12f, 12f, g)
            val at = x; val top = y; cmd { it.drawText(name, at + 16, top + 8.5f, tiny) }
            x += 30 + tiny.measureText(name)
        }
        y += 18
        axis()
        b.rows.forEach { r ->
            if (y + h > BOTTOM) { page(); axis() }
            val top = y
            cmd { c -> c.drawText(r.label, M, top + 9, tiny); c.drawLine(M + left, top + h, M + left + r.length * w, top + h, rule) }
            r.cells.forEach { (day, g) -> cellBox(M + left + (day - 1) * w, top, w, h, g) }
            y += h
        }
        y += 8
    }

    private fun curves(b: Block.Curves) {
        val gap = 18f; val w = (width - gap) / 2; val h = 108f
        fun shown(centi: Int) = if (b.fahrenheit) centi / 100.0 * 9 / 5 + 32 else centi / 100.0
        // One temperature scale for every curve, so they can be compared at a glance.
        val all = b.cycles.flatMap { it.temps.map { t -> t.second } }.sorted()
        val lo = minOf(all[all.size / 50] - 10, b.cycles.mapNotNull { it.coverline }.minOrNull() ?: Int.MAX_VALUE); val hi = all[all.size - 1 - all.size / 50] + 10
        val days = b.cycles.maxOf { it.temps.last().first }.coerceIn(28, 60)
        b.cycles.chunked(2).forEach { pair ->
            need(h)
            pair.forEachIndexed { i, cycle ->
                val x0 = M + i * (w + gap); val top = y; val px = x0 + 30; val pw = w - 30; val pt = top + 14; val ph = h - 40
                fun px(day: Int) = px + (day - 1f) / (days - 1) * (pw - 6)
                fun py(v: Int) = pt + (hi - v.coerceIn(lo, hi)) / (hi - lo).toFloat() * ph
                cmd { c ->
                    c.drawText("Cycle from " + java.time.format.DateTimeFormatter.ofPattern("d MMM yy", java.util.Locale.getDefault()).format(cycle.start), x0, top + 8, head)
                    c.drawLine(px, pt + ph, px + pw, pt + ph, rule); c.drawLine(px, pt, px + pw, pt, rule)
                    c.drawText("%.1f°".format(shown(hi)), x0, pt + 3, tiny); c.drawText("%.1f°".format(shown(lo)), x0, pt + ph + 3, tiny)
                    val center = TextPaint(tiny).apply { textAlign = Paint.Align.CENTER }
                    (1..days).filter { it == 1 || it % 7 == 0 }.forEach { c.drawText("$it", px(it), pt + ph + 10, center) }
                    cycle.coverline?.let { v ->
                        c.drawLine(px, py(v), px + pw, py(v), Paint().apply { style = Paint.Style.STROKE; color = Color.rgb(0x55, 0x55, 0x55); strokeWidth = .8f; pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f) })
                    }
                    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.1f; strokeJoin = Paint.Join.ROUND; color = Color.BLACK }
                    val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
                    val seen = cycle.temps.filter { it.first <= days }
                    seen.zipWithNext { a, z -> if (z.first - a.first <= 3) c.drawLine(px(a.first), py(a.second), px(z.first), py(z.second), line) }
                    seen.forEach { c.drawCircle(px(it.first), py(it.second), 1.5f, dot) }
                }
            }
            y += h
        }
    }

    fun draw(index: Int, c: Canvas) {
        c.drawColor(Color.WHITE)
        if (index > 0) { c.drawText("Cycle summary", M, 40f, head); val r = TextPaint(soft).apply { textAlign = Paint.Align.RIGHT }; c.drawText(model.range, W - M, 40f, r); c.drawLine(M, 48f, W - M, 48f, rule) }
        pages[index].forEach { it(c) }
        c.drawLine(M, H - 44f, W - M, H - 44f, rule)
        c.drawText(ReportBuilder.FOOTER, M, H - 31f, soft)
        c.drawText("page ${index + 1} of $count", W - M, H - 31f, TextPaint(soft).apply { textAlign = Paint.Align.RIGHT })
    }

    fun write(out: OutputStream) {
        val pdf = PdfDocument()
        try {
            repeat(count) { i -> pdf.startPage(PdfDocument.PageInfo.Builder(W, H, i + 1).create()).also { draw(i, it.canvas); pdf.finishPage(it) } }
            pdf.writeTo(out)
        } finally { pdf.close() }
    }
}
