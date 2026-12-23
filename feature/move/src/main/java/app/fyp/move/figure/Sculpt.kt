// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move.figure

import kotlin.math.*

/*
 * Turns a skeleton into flat shapes, back to front. Still pure: the Compose painter (and the contact-sheet test) only fill polygons.
 */

enum class Tone { WALL, WALL_EDGE, MAT, MAT_EDGE, MAT_LINE, SHADOW, CUSHION, CUSHION_LIGHT, SKIN, SKIN_FAR, TOP, LEGS, LEGS_FAR, HAIR, FACE, SEAM_SKIN, SEAM_LEGS }

/** Polygons that share one colour and are filled as one path. Each polygon is x,y pairs in scene units, y down, wound the same way. */
class Shape(val tone: Tone, val polys: List<FloatArray>)

class Camera(yaw: Float, tilt: Float) {
    private val cy = cos(rad(yaw)); private val sy = sin(rad(yaw)); private val ct = cos(rad(tilt)); private val st = sin(rad(tilt))
    /** Screen right and screen up, and the direction towards the viewer. */
    val right = V3(cy, 0f, -sy)
    val toEye = V3(sy * ct, st, cy * ct)
    val up = toEye cross right
    fun x(p: V3) = p dot right
    fun y(p: V3) = -(p dot up)
}

private const val STEPS = 36
private val COS = FloatArray(STEPS) { cos(it * 2 * PI.toFloat() / STEPS) }
private val SIN = FloatArray(STEPS) { -sin(it * 2 * PI.toFloat() / STEPS) }

/** Projected ellipsoid with semi-axes given as vectors. Point k is the outermost one in direction k, which makes [wrap] trivial. */
private fun Camera.oval(c: V3, a: V3, b: V3, d: V3): FloatArray {
    val ax = a dot right; val bx = b dot right; val dx = d dot right
    val ay = a dot up; val by = b dot up; val dy = d dot up
    val cx = x(c); val cyy = y(c)
    return FloatArray(STEPS * 2) { i ->
        val ux = COS[i / 2]; val uy = SIN[i / 2]
        // Support point of the ellipsoid in screen direction (ux, uy).
        val pa = ax * ux + ay * uy; val pb = bx * ux + by * uy; val pd = dx * ux + dy * uy
        val l = sqrt(pa * pa + pb * pb + pd * pd).coerceAtLeast(1e-4f)
        if (i % 2 == 0) cx + (ax * pa + bx * pb + dx * pd) / l else cyy - (ay * pa + by * pb + dy * pd) / l
    }
}
private fun Camera.ball(c: V3, r: Float) = oval(c, V3(r, 0f, 0f), V3(0f, r, 0f), V3(0f, 0f, r))

/** Shrink-wraps two outlines from [oval] (or from this): in each direction, whichever reaches further. The result can be wrapped again. */
internal fun wrap(a: FloatArray, b: FloatArray): FloatArray {
    val o = FloatArray(a.size)
    for (k in 0 until STEPS) {
        val x = 2 * k; val y = x + 1
        val src = if (a[x] * COS[k] - a[y] * SIN[k] >= b[x] * COS[k] - b[y] * SIN[k]) a else b
        o[x] = src[x]; o[y] = src[y]
    }
    return o
}

/** Convex hull (monotone chain) of two outlines, always wound the same way. */
internal fun hull(a: FloatArray, b: FloatArray): FloatArray {
    val n = (a.size + b.size) / 2
    val xs = FloatArray(n) { if (it * 2 < a.size) a[it * 2] else b[it * 2 - a.size] }
    val ys = FloatArray(n) { if (it * 2 < a.size) a[it * 2 + 1] else b[it * 2 + 1 - a.size] }
    val idx = (0 until n).sortedWith { p, q -> val c = xs[p].compareTo(xs[q]); if (c != 0) c else ys[p].compareTo(ys[q]) }
    val h = IntArray(2 * n + 1); var k = 0
    fun turn(o: Int, p: Int, q: Int) = (xs[p] - xs[o]) * (ys[q] - ys[o]) - (ys[p] - ys[o]) * (xs[q] - xs[o])
    for (i in idx) { while (k >= 2 && turn(h[k - 2], h[k - 1], i) <= 0) k--; h[k++] = i }
    val lower = k + 1
    for (j in n - 2 downTo 0) { val i = idx[j]; while (k >= lower && turn(h[k - 2], h[k - 1], i) <= 0) k--; h[k++] = i }
    k--
    return FloatArray(k * 2) { if (it % 2 == 0) xs[h[it / 2]] else ys[h[it / 2]] }
}

/** A soft tube through [pts] with radius per point. */
private fun Camera.tube(pts: List<Pair<V3, Float>>, grow: Float = 0f): List<FloatArray> {
    val balls = pts.map { ball(it.first, it.second + grow) }
    return if (balls.size == 1) balls else balls.zipWithNext { a, b -> wrap(a, b) }
}

/** Body volumes as spheres; used for drawing, for shadows and by the tests to check what touches the mat. */
internal object Flesh {
    /** Rounds a rough list of radii and offsets into a gentle contour. */
    private fun soft(p: List<Pair<V3, Float>>, per: Int = 3): List<Pair<V3, Float>> = buildList {
        for (i in 0 until p.lastIndex) {
            val a = p[max(0, i - 1)]; val b = p[i]; val c = p[i + 1]; val d = p[min(p.lastIndex, i + 2)]
            for (k in 0 until per) { val t = k / per.toFloat(); add(V3(curve(a.first.x, b.first.x, c.first.x, d.first.x, t), curve(a.first.y, b.first.y, c.first.y, d.first.y, t), curve(a.first.z, b.first.z, c.first.z, d.first.z, t)) to curve(a.second, b.second, c.second, d.second, t)) }
        }
        add(p.last())
    }
    /** Catmull-Rom. */
    private fun curve(a: Float, b: Float, c: Float, d: Float, t: Float) = .5f * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t)
    private fun along(a: V3, b: V3, vararg s: Pair<Float, Float>) = soft(s.map { (t, r) -> mix(a, b, t) to r })
    fun thigh(l: Limb) = along(l.root, l.mid, 0f to 9.2f, .33f to 8.6f, .7f to 6.7f, 1f to Bones.KNEE_R)
    fun shin(l: Limb): List<Pair<V3, Float>> {
        // The calf sits behind the bone, on the side away from where the knee points.
        val dir = (l.end - l.mid).unit(); val back = (l.mid - l.root).unit().let { it - dir * (it dot dir) } * -1f
        val bulge = if (back.length > .05f) back.unit() * min(1f, back.length * 2) else v(0, 0)
        return soft(listOf(l.mid to Bones.KNEE_R, mix(l.mid, l.end, .3f) + bulge * .8f to 5.4f, mix(l.mid, l.end, .65f) + bulge * .4f to 4.3f, l.end to 3.4f))
    }
    fun foot(l: Limb): List<Pair<V3, Float>> {
        val shin = (l.end - l.mid).unit()
        val sole = shin - l.tip * (shin dot l.tip)
        return soft(listOf(l.end to 3.4f, l.end + sole * 3.2f - l.tip * 2.2f to 3.2f, l.end + sole * 4f + l.tip * 9f to 2.5f, l.end + sole * 4.4f + l.tip * Bones.FOOT to 1.9f), 2)
    }
    fun arm(l: Limb) = along(l.root, l.mid, 0f to 5f, .4f to 4.2f, 1f to 3.4f) + along(l.mid, l.end, 0f to 3.4f, .3f to 3.5f, 1f to 2.4f)
    fun hand(l: Limb) = soft(listOf(l.end to 2.4f, l.end + l.tip * 5f to 2.7f, l.end + l.tip * Bones.HAND to 1.5f))
    private val width = floatArrayOf(14.4f, 14.8f, 13.2f, 11.3f, 10.6f, 11.4f, 12.8f, 13.4f, 11f)
    private val depth = floatArrayOf(10.4f, 10.2f, 8.9f, 7.9f, 7.7f, 8.4f, 8.9f, 8.1f, 5.8f)
    private fun sample(a: FloatArray, i: Int): Float { val f = i * 8f / Bones.SEGMENTS; val k = f.toInt().coerceAtMost(7); return curve(a[max(0, k - 1)], a[k], a[k + 1], a[min(8, k + 2)], f - k) }
    fun halfWidth(i: Int) = sample(width, i)
    fun halfDepth(i: Int) = sample(depth, i)
    /** How far the belly lifts with a full breath, by height along the spine. */
    fun belly(i: Int) = exp(-(i - 6f) * (i - 6f) / 14f)
}

fun sculpt(s: Skeleton, m: Motion3, cam: Camera): List<Shape> {
    val out = ArrayList<Shape>()
    fun add(tone: Tone, polys: List<FloatArray>) { out += Shape(tone, polys) }

    // Seen from the front neither side is further away, so both share one tone.
    val facing = abs(m.yaw) > 50f
    fun leg(l: Limb, far: Boolean) {
        val cloth = Flesh.thigh(l) + Flesh.shin(l).drop(1)
        val foot = Flesh.foot(l)
        add(Tone.SEAM_LEGS, cam.tube(cloth.drop(4), .7f))
        add(if (far && !facing) Tone.SKIN_FAR else Tone.SKIN, cam.tube(foot))
        add(if (far && !facing) Tone.LEGS_FAR else Tone.LEGS, cam.tube(cloth.dropLast(1)))
    }
    fun arm(l: Limb, far: Boolean) {
        val pts = Flesh.arm(l) + Flesh.hand(l).drop(1)
        add(Tone.SEAM_SKIN, cam.tube(pts.drop(3), .7f))
        add(if (far && !facing) Tone.SKIN_FAR else Tone.SKIN, cam.tube(pts))
    }
    fun torso() {
        val n = Bones.SEGMENTS
        val ovals = s.spine.indices.map { i -> val f = s.slices[i]; val swell = s.breath * 1.7f * Flesh.belly(i)
            cam.oval(s.spine[i] + f.fwd * swell, f.right * Flesh.halfWidth(i), f.fwd * (Flesh.halfDepth(i) + swell), f.up * (if (i == 0) 8.5f else 2f)) }
        val f = s.slices[n]; val top = s.spine[n]
        add(Tone.SKIN, cam.tube(listOf(top - f.up * 5f to 6.6f, top to 5.4f, s.skull to 4.6f, s.skull + s.headFrame.up * 4f to 4.8f)) +
            listOf(s.armL.root, s.armR.root).map { wrap(cam.ball(it, 4.8f), cam.ball(top + f.up * 1.5f, 4.6f)) })
        val seat = s.slices[0]
        val glutes = listOf(-1f, 1f).map { cam.ball(s.spine[0] + seat.right * (it * 6.2f) - seat.fwd * 2.6f - seat.up * 1.5f, 8.6f) }
        add(Tone.LEGS, (0 until 6).map { wrap(ovals[it], ovals[it + 1]) } + wrap(glutes[0], glutes[1]) + glutes.map { wrap(it, ovals[3]) })
        val bust = s.slices[12]; val b = s.spine[12] + bust.fwd * 4.4f - bust.up * 1f
        val cups = listOf(-1f, 1f).map { cam.ball(b + bust.right * (it * 5.4f), 5.9f) }
        val yoke = cam.oval(top - f.up * 3f, f.right * 11.5f, f.fwd * 5.2f, f.up * 3.4f)
        add(Tone.TOP, (5 until n - 1).map { wrap(ovals[it], ovals[it + 1]) } + wrap(ovals[n - 2], yoke) + wrap(wrap(cups[0], cups[1]), ovals[13]) + wrap(wrap(cups[0], cups[1]), ovals[9]))
    }
    fun head() {
        val f = s.headFrame; val c = s.headAt; val r = Bones.HEAD_R
        val bun = c - f.fwd * 9.2f + f.up * 8.2f
        val bunBehind = (bun - c) dot cam.toEye < 0
        if (bunBehind) add(Tone.HAIR, listOf(cam.ball(bun, 5.4f)))
        val a = f.right * (r * .92f); val b = f.fwd * r; val d = f.up * (r * 1.1f)
        add(Tone.HAIR, listOf(cam.oval(c, a, b, d)))
        // Face: a patch of the head's surface, laid in small tiles so any angle works. Tiles that have turned away are left out,
        // and corners just past the edge are pulled back onto it.
        val eye = V3((cam.toEye dot f.right) / .92f, cam.toEye dot f.fwd, (cam.toEye dot f.up) / 1.1f).unit()
        fun spot(ring: Int, k: Int): Pair<V3, Boolean> {
            val across = FACE_COS[k]; val upward = FACE_SIN[k]
            // Not a plain circle: the hairline runs from the forehead back past the temples and down behind the jaw.
            val open = rad(58f + 15f * across * across + 10f * max(0f, -upward)) * ring / FACE_RINGS
            val p = FACE_DIR * cos(open) + (V3(across, 0f, 0f) + FACE_UP * upward) * sin(open)
            val k0 = p dot eye
            val q = if (k0 < 0) (p - eye * k0).unit() else p
            return (c + a * q.x + b * q.y + d * q.z) to (k0 >= 0)
        }
        val grid = Array(FACE_RINGS + 1) { r0 -> Array(FACE_SIDES) { k -> spot(r0, k) } }
        val tiles = ArrayList<FloatArray>()
        for (q in 0 until FACE_RINGS) for (k in 0 until FACE_SIDES) {
            val n = (k + 1) % FACE_SIDES
            val corner = listOf(grid[q][k], grid[q + 1][k], grid[q + 1][n], grid[q][n])
            if (corner.any { it.second }) tiles += orient(FloatArray(8) { if (it % 2 == 0) cam.x(corner[it / 2].first) else cam.y(corner[it / 2].first) })
        }
        if (tiles.isNotEmpty()) add(Tone.FACE, tiles)
        if (!bunBehind) add(Tone.HAIR, listOf(cam.ball(bun, 5.4f)))
    }
    val order = if (!m.sortLegs) m.order else {
        // Whichever knee is nearer goes on top; they only trade places while apart.
        val (back, front) = listOf(Part.LEG_L to s.legL, Part.LEG_R to s.legR).sortedBy { (_, l) -> (l.mid + l.end) dot cam.toEye }.map { it.first }
        var first = true
        m.order.map { if (it == Part.LEG_L || it == Part.LEG_R) { if (first) back.also { first = false } else front } else it }
    }
    for (p in order) when (p) {
        Part.ARM_L -> arm(s.armL, true); Part.ARM_R -> arm(s.armR, false)
        Part.LEG_L -> leg(s.legL, true); Part.LEG_R -> leg(s.legR, false)
        Part.TORSO -> torso(); Part.HEAD -> head()
    }
    return out
}

private const val FACE_RINGS = 5
private const val FACE_SIDES = 32
private val FACE_COS = FloatArray(FACE_SIDES) { cos(it * 2 * PI.toFloat() / FACE_SIDES) }
private val FACE_SIN = FloatArray(FACE_SIDES) { sin(it * 2 * PI.toFloat() / FACE_SIDES) }
/** Slightly down from straight ahead. In head space: x right, y forward, z up. */
private val FACE_DIR = v(0, .88, -.46).unit()
private val FACE_UP = v(0, .46, .88).unit()

private fun orient(p: FloatArray): FloatArray {
    var area = 0f; val n = p.size / 2
    for (i in 0 until n) { val j = (i + 1) % n; area += p[2 * i] * p[2 * j + 1] - p[2 * j] * p[2 * i + 1] }
    return if (area >= 0) p else FloatArray(p.size) { val i = n - 1 - it / 2; p[2 * i + it % 2] }
}

/** Mat, shadow and props: everything drawn before the figure. */
fun stage(s: Skeleton, m: Motion3, cam: Camera): List<Shape> {
    val out = ArrayList<Shape>()
    fun quad(vararg p: V3) = orient(FloatArray(p.size * 2) { if (it % 2 == 0) cam.x(p[it / 2]) else cam.y(p[it / 2]) })
    m.props.filterIsInstance<Prop.Wall>().forEach { w ->
        out += Shape(Tone.WALL, listOf(quad(v(w.x, 0, -46), v(w.x, 118, -46), v(w.x, 118, 46), v(w.x, 0, 46))))
        out += Shape(Tone.WALL_EDGE, listOf(quad(v(w.x, 0, 46), v(w.x, 118, 46), v(w.x + 5, 118, 46), v(w.x + 5, 0, 46))))
    }
    val spheres = Flesh.thigh(s.legL).let { a -> listOf(a, Flesh.shin(s.legL), Flesh.foot(s.legL), Flesh.thigh(s.legR), Flesh.shin(s.legR), Flesh.foot(s.legR),
        Flesh.arm(s.armL), Flesh.hand(s.armL), Flesh.arm(s.armR), Flesh.hand(s.armR), s.spine.mapIndexed { i, p -> p to Flesh.halfWidth(i) * .8f }, listOf(s.spine.last() to 5f, s.headAt to 10f)) }
    if (m.mat) {
        val (x0, x1) = matSpan(m)
        // Turned sideways on when the figure faces us, so side steps still land on it.
        val z = if (abs(m.yaw) > 50f) 64f else 34f
        fun slab(y: Float) = roundRect(x0, x1, z, y).let { ps -> quad(*ps.toTypedArray()) }
        out += Shape(Tone.MAT_EDGE, listOf(hull(slab(-3.2f), slab(-.6f))))
        out += Shape(Tone.MAT, listOf(slab(0f)))
    }
    // Contact shadow: the body dropped straight down onto the floor, fainter and wider with height.
    for (grow in listOf(5f, 3.4f, 1.8f, 0f)) out += Shape(Tone.SHADOW, spheres.flatMap { chain ->
        chain.filter { it.first.y < 75f }.map { (p, r) -> val lift = max(0f, p.y - r); val k = (r + grow) * (1f - (lift / 170f)).coerceAtLeast(.4f)
            cam.oval(V3(p.x + lift * .06f, 0f, p.z), v(k, 0, 0), v(0, .01, 0), v(0, 0, k)) }.zipWithNext { a, b -> wrap(a, b) }
    })
    m.props.filterIsInstance<Prop.Cushion>().forEach { c ->
        out += Shape(Tone.CUSHION, listOf(c.balls.map { (p, r) -> cam.ball(p, r) }.reduce(::wrap)))
    }
    return out
}

private fun roundRect(x0: Float, x1: Float, z: Float, y: Float, r: Float = 7f): List<V3> = buildList {
    for ((cx, cz, start) in listOf(Triple(x1 - r, z - r, 0f), Triple(x0 + r, z - r, 90f), Triple(x0 + r, -z + r, 180f), Triple(x1 - r, -z + r, 270f)))
        for (i in 0..6) { val a = rad(start + i * 15f); add(V3(cx + r * cos(a), y, cz + r * sin(a))) }
}

private val spans = java.util.concurrent.ConcurrentHashMap<Motion3, Pair<Float, Float>>()
/** The mat is just long enough for everything the figure does in the loop. */
private fun matSpan(m: Motion3) = spans.getOrPut(m) {
    var lo = 1e9f; var hi = -1e9f
    for (i in 0 until 24) { val s = m.at(i / 24f)
        for (p in s.spine + listOf(s.headAt, s.legL.mid, s.legL.end, s.legR.mid, s.legR.end, s.armL.end, s.armR.end, s.legR.end + s.legR.tip * 12f, s.legL.end + s.legL.tip * 12f)) if (p.y < 40f) { lo = min(lo, p.x); hi = max(hi, p.x) } }
    val wall = m.props.filterIsInstance<Prop.Wall>().firstOrNull()?.x
    val pad = max(12f, ((if (abs(m.yaw) > 50f) 70f else 120f) - (hi - lo)) / 2)
    (lo - pad) to (wall ?: (hi + pad))
}

/** Scene-space box (left, top, right, bottom) that contains the whole loop, so framing never moves. */
fun bounds(m: Motion3, cam: Camera): FloatArray {
    val b = floatArrayOf(1e9f, 1e9f, -1e9f, -1e9f)
    for (i in 0 until 24) { val s = m.at(i / 24f)
        for (sh in stage(s, m, cam) + sculpt(s, m, cam)) for (p in sh.polys) for (j in p.indices step 2) {
            b[0] = min(b[0], p[j]); b[1] = min(b[1], p[j + 1]); b[2] = max(b[2], p[j]); b[3] = max(b[3], p[j + 1]) } }
    return b
}
