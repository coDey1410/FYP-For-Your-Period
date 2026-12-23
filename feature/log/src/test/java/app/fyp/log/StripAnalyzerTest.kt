// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.log

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

class StripAnalyzerTest {
    /** Builds a strip through the same 8-bit sRGB path a camera frame takes. Densities are optical (log10). */
    private fun strip(test: Double, control: Double, w: Int = 900, h: Int = 180, testAt: Double = .32, controlAt: Double = .68, sigma: Double = .012,
                      noise: Double = 0.0, tilt: Double = 0.0, blue: Boolean = false, light: (Double, Double) -> Double = { _, _ -> .75 }): IntArray {
        val rnd = Random(7)
        return IntArray(w * h) { i ->
            val x = (i % w) / w.toDouble(); val y = (i / w) / h.toDouble()
            fun line(at: Double, d: Double) = d * exp(-(x - at - tilt * (y - .5)).pow(2) / (2 * sigma * sigma))
            val d = line(testAt, test) + line(controlAt, control)
            fun ch(absorb: Double) = (((light(x, y) * 10.0.pow(-d * absorb)).pow(1 / 2.2) + rnd.nextDouble(-1.0, 1.0) * noise) * 255).roundToInt().coerceIn(0, 255)
            val r = ch(if (blue) 1.0 else .1); val g = ch(if (blue) .4 else 1.0); val b = ch(if (blue) .1 else .5)
            (255 shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    private fun read(px: IntArray, w: Int = 900, h: Int = 180) = StripAnalyzer.read(StripAnalyzer.gray(w, h, px))
    private fun ratio(px: IntArray): Float { val r = read(px); assertTrue("$r", r is StripReading.Lines); return (r as StripReading.Lines).ratio }
    private fun why(px: IntArray): Unreadable { val r = read(px); assertTrue("$r", r is StripReading.Failed); return (r as StripReading.Failed).why }

    @Test fun `ratios are recovered`() = listOf(.15, .3, .5, .8, 1.0, 1.4, 2.0).forEach { assertEquals(it.toFloat(), ratio(strip(.3 * it, .3)), (.08 * it + .03).toFloat()) }
    @Test fun `blue dye reads like pink`() = assertEquals(.6f, ratio(strip(.18, .3, blue = true)), .08f)
    @Test fun `no test line reads as zero`() = assertEquals(0f, ratio(strip(.0, .3)), 0f)
    @Test fun `no test line with noise still reads as zero`() = assertEquals(0f, ratio(strip(.0, .3, noise = .05)), 0f)
    @Test fun `uneven light does not change the ratio`() {
        assertEquals(.5f, ratio(strip(.15, .3, light = { x, _ -> .25 + .6 * x })), .07f)
        assertEquals(1f, ratio(strip(.3, .3, light = { x, y -> .8 - .5 * x * x - .1 * y })), .1f)
        assertEquals(0f, ratio(strip(.0, .3, light = { x, _ -> .3 + .5 * sin(x * 3) })), 0f)
    }
    @Test fun `noise is tolerated`() = listOf(.3, 1.0, 1.5).forEach { assertEquals(it.toFloat(), ratio(strip(.25 * it, .25, noise = .06)), .12f) }
    @Test fun `noise and uneven light together`() = assertEquals(.7f, ratio(strip(.21, .3, noise = .04, light = { x, _ -> .8 - .4 * x })), .1f)
    @Test fun `a slight tilt is fine`() = assertEquals(.8f, ratio(strip(.24, .3, tilt = .03)), .1f)
    @Test fun `off-centre lines are found`() = assertEquals(.5f, ratio(strip(.15, .3, testAt = .2, controlAt = .6)), .07f)

    @Test fun `missing control line`() = assertEquals(Unreadable.NO_CONTROL_LINE, why(strip(.3, .0)))
    @Test fun `missing control line with noise`() { val w = why(strip(.3, .0, noise = .05)); assertTrue("$w", w == Unreadable.NO_CONTROL_LINE || w == Unreadable.LOW_CONTRAST) }
    @Test fun `blank strip`() {
        assertEquals(Unreadable.NO_CONTROL_LINE, why(strip(.0, .0)))
        assertEquals(Unreadable.NO_CONTROL_LINE, why(strip(.0, .0, light = { x, _ -> .3 + .5 * x })))
        why(strip(.0, .0, noise = .08))
    }
    @Test fun `blurry picture`() = assertEquals(Unreadable.BLURRY, why(strip(.12, .25, sigma = .06)))
    @Test fun `barely visible control is low contrast`() = assertEquals(Unreadable.LOW_CONTRAST, why(strip(.01, .022)))
    @Test fun `too dark`() = assertEquals(Unreadable.TOO_DARK, why(strip(.3, .3, light = { _, _ -> .015 })))
    @Test fun `a speck on the strip is not a line`() {
        val px = strip(.0, .3)
        for (y in 80..100) for (x in 280..300) px[y * 900 + x] = 0xFF301010.toInt()
        assertEquals(0f, ratio(px), 0f)
        val bare = strip(.0, .0)
        for (y in 80..100) for (x in 600..620) bare[y * 900 + x] = 0xFF301010.toInt()
        why(bare)
    }
    @Test fun `random texture never yields a reading`() = repeat(20) { seed ->
        val rnd = Random(seed); val v = StripAnalyzer.read(GrayImage(400, 80, FloatArray(400 * 80) { rnd.nextFloat() }))
        assertTrue("$seed $v", v is StripReading.Failed)
    }

    @Test fun `guide maps into a rotated buffer`() {
        // Crop in the buffer then turn upright, and compare with turning first.
        val w = 40; val h = 30; val px = IntArray(w * h) { it }; val g = Guide(.1f, .4f, .9f, .6f)
        for (turn in listOf(0, 90, 180, 270)) {
            val (uw, uh, up) = rotatePixels(w, h, px, turn)
            val u = guideInBuffer(Box4(0, 0, uw, uh), 0, g)
            val b = guideInBuffer(Box4(0, 0, w, h), turn, g)
            val crop = IntArray(b.width * b.height) { px[(b.top + it / b.width) * w + b.left + it % b.width] }
            val (cw, ch, got) = rotatePixels(b.width, b.height, crop, turn)
            assertEquals("$turn", u.width to u.height, cw to ch)
            assertArrayEquals("$turn", IntArray(cw * ch) { up[(u.top + it / cw) * uw + u.left + it % cw] }, got)
        }
        assertEquals(Box4(110, 200, 190, 300), guideInBuffer(Box4(100, 200, 200, 300), 0, Guide(.1f, 0f, .9f, 1f)))
    }
}
