// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.log

import kotlin.math.*

/** Linear light, 0 (black) to 1 (white), row by row. */
class GrayImage(val width: Int, val height: Int, val px: FloatArray) {
    init { require(px.size == width * height) }
    operator fun get(x: Int, y: Int) = px[y * width + x]
}

enum class Unreadable(val message: String) {
    NO_CONTROL_LINE("we couldn't find the control line. check the strip fills the frame, with the control line on the right"),
    BLURRY("the picture is a little blurry. hold still, or move back slightly so it can focus"),
    LOW_CONTRAST("the lines don't stand out enough to read. try brighter, softer light without shadows"),
    TOO_DARK("it's too dark to read. try near a window"),
}

sealed interface StripReading {
    /** [ratio] is test over control, by integrated optical density. Positions are 0..1 across the frame. */
    data class Lines(val ratio: Float, val controlAt: Float, val testAt: Float?) : StripReading
    data class Failed(val why: Unreadable) : StripReading
}

/**
 * Reads a horizontal strip whose control line is in the right half and test line in the left half.
 *
 * Rows collapse to one intensity profile; the bright envelope of that profile is taken as the unprinted
 * strip, so slow lighting changes cancel; what remains is optical density, whose area under each line gives
 * the ratio. When in doubt it refuses: a wrong number is worse than "try again".
 */
object StripAnalyzer {
    private const val WIDTH = 400
    /** Sideways room around the brightest part of a line where it may still be measured. */
    private const val MAX_LINE_WIDTH = .11f
    private const val MIN_CONTROL_DENSITY = .03f

    private class Profile(val density: FloatArray, val noise: Float)
    private class Peak(val at: Int, val height: Float, val left: Int, val right: Int, val area: Float) { val width get() = right - left + 1 }

    fun read(image: GrayImage): StripReading {
        if (image.width < 80 || image.height < 12) return StripReading.Failed(Unreadable.BLURRY)
        val top = image.height / 6; val bottom = image.height - top
        val raw = columns(image, top, bottom)
        if (raw.sortedArray()[(WIDTH * .9f).toInt()] < .035f) return StripReading.Failed(Unreadable.TOO_DARK)
        val whole = density(raw)
        val third = (bottom - top) / 3
        val bands = (0..2).map { density(columns(image, top + it * third, top + (it + 1) * third)) }

        val control = strongest(whole, bands, WIDTH / 2, (WIDTH * .96f).toInt(), MIN_CONTROL_DENSITY)
        if (control == null) {
            // Something is there, but too faint or too smeared to be trusted as a control line.
            val hint = (WIDTH / 2 until (WIDTH * .96f).toInt()).maxOf { whole.density[it] }
            return StripReading.Failed(if (hint > max(.012f, 5 * whole.noise)) Unreadable.LOW_CONTRAST else Unreadable.NO_CONTROL_LINE)
        }
        if (control.width > WIDTH * MAX_LINE_WIDTH) return StripReading.Failed(Unreadable.BLURRY)
        if (whole.noise > control.height / 6) return StripReading.Failed(Unreadable.LOW_CONTRAST)
        val test = strongest(whole, bands, (WIDTH * .04f).toInt(), WIDTH / 2, max(.01f, control.height * .04f))
        if (test != null && test.width > WIDTH * MAX_LINE_WIDTH) return StripReading.Failed(Unreadable.BLURRY)
        val ratio = if (test == null) 0f else test.area / control.area
        return StripReading.Lines(ratio, control.at / WIDTH.toFloat(), test?.let { it.at / WIDTH.toFloat() })
    }

    /** Average of each column's middle half, which ignores specks and glare, resampled to [WIDTH]. */
    private fun columns(im: GrayImage, y0: Int, y1: Int): FloatArray {
        val buf = FloatArray(y1 - y0); val cut = buf.size / 4
        val full = FloatArray(im.width) { x ->
            for (i in buf.indices) buf[i] = im[x, y0 + i]
            buf.sort()
            var sum = 0f; for (i in cut until buf.size - cut) sum += buf[i]
            sum / (buf.size - 2 * cut)
        }
        return FloatArray(WIDTH) { i ->
            val a = i * im.width / WIDTH; val b = max(a + 1, (i + 1) * im.width / WIDTH)
            var sum = 0f; for (x in a until b) sum += full[x]
            sum / (b - a)
        }
    }

    private fun density(raw: FloatArray): Profile {
        val smooth = blur(raw, 2)
        // Closing with a window wider than any line but narrower than the strip's lighting changes.
        val r = WIDTH / 8
        val base = blur(slide(slide(smooth, r, ::maxOf), r, ::minOf), r / 2)
        val d = FloatArray(WIDTH) { log10(max(base[it], .002f) / max(smooth[it], .002f)) }
        // The envelope rides on top of the noise, so bare strip sits slightly above zero.
        val floor = d.sortedArray()[WIDTH / 2]
        val rest = FloatArray(WIDTH) { d[it] - floor }
        val noise = 1.48f * rest.map { abs(it) }.sorted()[WIDTH / 2]
        return Profile(rest, noise)
    }

    private fun strongest(p: Profile, bands: List<Profile>, from: Int, to: Int, minimum: Float): Peak? {
        val candidates = (max(1, from) until min(WIDTH - 1, to)).filter { p.density[it] >= p.density[it - 1] && p.density[it] > p.density[it + 1] }
        val need = max(minimum, 5 * p.noise)
        return candidates.sortedByDescending { p.density[it] }.take(4).filter { p.density[it] >= need }.firstOrNull { x ->
            // A printed line crosses the strip from edge to edge; a speck does not. Allows a slight tilt.
            bands.all { b -> (max(0, x - WIDTH / 25)..min(WIDTH - 1, x + WIDTH / 25)).maxOf { b.density[it] } > .35f * p.density[x] }
        }?.let { measure(p.density, it) }
    }

    private fun measure(d: FloatArray, at: Int): Peak {
        val h = d[at]
        var l = at; while (l > 0 && d[l - 1] > h / 2) l--
        var r = at; while (r < WIDTH - 1 && d[r + 1] > h / 2) r++
        // Area out to where the line fades, or to the dip before a neighbour.
        var a = l; while (a > 0 && d[a - 1] > h * .08f && at - a < WIDTH / 8) a--
        var b = r; while (b < WIDTH - 1 && d[b + 1] > h * .08f && b - at < WIDTH / 8) b++
        var area = 0f; for (i in a..b) area += max(0f, d[i])
        return Peak(at, h, l, r, area)
    }

    private fun blur(v: FloatArray, r: Int) = FloatArray(v.size) { i ->
        val a = max(0, i - r); val b = min(v.size - 1, i + r)
        var s = 0f; for (j in a..b) s += v[j]; s / (b - a + 1)
    }
    private fun slide(v: FloatArray, r: Int, pick: (Float, Float) -> Float) = FloatArray(v.size) { i ->
        var m = v[i]; for (j in max(0, i - r)..min(v.size - 1, i + r)) m = pick(m, v[j]); m
    }

    /** Pink lines absorb green light and blue lines absorb red, so the darker of the two channels shows either best. */
    fun gray(width: Int, height: Int, argb: IntArray) = GrayImage(width, height, FloatArray(argb.size) {
        val c = argb[it]
        linear[min((c shr 16) and 255, (c shr 8) and 255)]
    })
    private val linear = FloatArray(256) { (it / 255f).pow(2.2f) }
}

/** Whole-number rectangle, right and bottom exclusive. */
data class Box4(val left: Int, val top: Int, val right: Int, val bottom: Int) { val width get() = right - left; val height get() = bottom - top }

/** Where the on-screen guide sits, as fractions of the preview. */
data class Guide(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * Finds the guide in the unrotated camera buffer. [visible] is the part of the buffer shown in the preview and
 * [rotation] the clockwise turn that makes the buffer upright.
 */
fun guideInBuffer(visible: Box4, rotation: Int, g: Guide): Box4 {
    fun at(u: Float, v: Float): Pair<Float, Float> = when (rotation) {
        90 -> v to 1 - u
        180 -> 1 - u to 1 - v
        270 -> 1 - v to u
        else -> u to v
    }
    val (ax, ay) = at(g.left, g.top); val (bx, by) = at(g.right, g.bottom)
    fun x(f: Float) = (visible.left + f * visible.width).roundToInt()
    fun y(f: Float) = (visible.top + f * visible.height).roundToInt()
    return Box4(x(min(ax, bx)), y(min(ay, by)), x(max(ax, bx)), y(max(ay, by)))
}

/** Turns pixels clockwise by a multiple of 90. Returns the new width with the pixels. */
fun rotatePixels(w: Int, h: Int, px: IntArray, rotation: Int): Triple<Int, Int, IntArray> = when (rotation) {
    90 -> Triple(h, w, IntArray(px.size) { i -> val x = i % h; val y = i / h; px[(h - 1 - x) * w + y] })
    180 -> Triple(w, h, IntArray(px.size) { px[px.size - 1 - it] })
    270 -> Triple(h, w, IntArray(px.size) { i -> val x = i % h; val y = i / h; px[x * w + (w - 1 - y)] })
    else -> Triple(w, h, px)
}
