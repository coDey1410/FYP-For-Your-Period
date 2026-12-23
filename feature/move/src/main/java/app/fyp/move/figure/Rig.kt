// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move.figure

import kotlin.math.*

/*
 * The avatar's skeleton: pure maths, no Android. Joints live in 3-D (x = the way a side-on figure faces,
 * y = up from the mat, z = towards the viewer, unit = 1 cm) and are flattened to 2-D only when drawn. That is what keeps
 * bone lengths constant while knees open towards the viewer or a twist rolls over.
 */

data class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V3(x * k, y * k, z * k)
    operator fun unaryMinus() = V3(-x, -y, -z)
    infix fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length get() = sqrt(this dot this)
    fun unit(): V3 { val l = length; return if (l < 1e-5f) V3(0f, 1f, 0f) else this * (1f / l) }
    fun mirrored() = V3(x, y, -z)
}
fun v(x: Number, y: Number, z: Number = 0) = V3(x.toFloat(), y.toFloat(), z.toFloat())
fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
fun mix(a: V3, b: V3, t: Float) = a + (b - a) * t

/** Interpolates direction and length separately, so a free limb swings on an arc instead of folding through its root. */
fun arc(a: V3, b: V3, t: Float): V3 {
    val la = a.length; val lb = b.length
    if (la < 1e-3f || lb < 1e-3f) return mix(a, b, t)
    val ua = a.unit(); val ub = b.unit()
    val angle = acos((ua dot ub).coerceIn(-1f, 1f))
    if (angle < 1e-3f || angle > 3.1f) return mix(a, b, t)
    val s = sin(angle)
    return (ua * (sin((1 - t) * angle) / s) + ub * (sin(t * angle) / s)) * mix(la, lb, t)
}

/** Like [arc], but a swing of nearly half a turn (arm down to arm overhead) is steered out past [side] instead of across the body. */
private fun sweep(a: V3, b: V3, t: Float, side: V3): V3 {
    if ((a.unit() dot b.unit()) > -.6f) return arc(a, b, t)
    val mid = ((a.unit() + b.unit()) * .5f + side).unit() * ((a.length + b.length) / 2)
    return arc(arc(a, mid, t), arc(mid, b, t), t)
}

/** Orientation of a slice of torso or the head. [pitch] is the heading of "up the spine": 90 standing, 0 face down with the head to the right, 180 lying on the back with the head to the left. */
data class Turn(val pitch: Float, val lean: Float = 0f, val twist: Float = 0f) {
    fun frame(): Frame {
        val p = rad(pitch); val l = rad(lean); val t = rad(twist)
        val up0 = V3(cos(p), sin(p), 0f); val fwd = V3(sin(p), -cos(p), 0f); val right0 = V3(0f, 0f, 1f)
        val up = up0 * cos(l) + right0 * sin(l)
        val right = right0 * cos(l) - up0 * sin(l)
        return Frame(up, fwd * cos(t) + right * sin(t), right * cos(t) - fwd * sin(t))
    }
}
fun mix(a: Turn, b: Turn, t: Float) = Turn(mix(a.pitch, b.pitch, t), mix(a.lean, b.lean, t), mix(a.twist, b.twist, t))
data class Frame(val up: V3, val fwd: V3, val right: V3)
internal fun rad(d: Float) = d * PI.toFloat() / 180f

/** What a hand or foot target is measured from. ROOT is the limb's own shoulder or hip, NEAR_KNEE the right knee for either hand, KNEE and ANKLE are the same side's knee or ankle. */
enum class From { FLOOR, ROOT, KNEE, ANKLE, PELVIS, NEAR_KNEE }

/** Where a wrist or ankle goes, which way the elbow or knee points ([pole]) and where the fingers or toes point ([tip]). */
data class Reach(val at: V3, val pole: V3, val tip: V3, val from: From = From.FLOOR,
                 /** Set when this knee rests on the mat here. While it stays set from one key to the next the knee cannot slide. */
                 val knee: V3? = null) {
    fun mirrored() = Reach(at.mirrored(), pole.mirrored(), tip.mirrored(), from, knee?.mirrored())
}

/** One key pose. Index 0 is the figure's left (away from the viewer when side-on), 1 its right. */
data class Pose(
    val pelvis: V3, val hips: Turn, val chest: Turn, val neck: Turn, val head: Turn,
    val armL: Reach, val armR: Reach, val legL: Reach, val legR: Reach,
    /** Set when the shoulders rest on the mat: the pelvis then follows from the spine instead of [pelvis]. */
    val shoulders: V3? = null,
    /** 0 empty .. 1 full. Gently fills the belly. */
    val breath: Float = 0f,
)

object Bones {
    const val SPINE = 48f; const val SEGMENTS = 16
    const val NECK = 8.5f; const val HEAD_UP = 9.5f; const val HEAD_R = 10.6f
    const val UPPER_ARM = 27f; const val FOREARM = 24.5f; const val HAND = 13f
    const val THIGH = 42f; const val SHIN = 40f; const val FOOT = 15f
    const val HIP_HALF = 8.2f; const val SHOULDER_HALF = 15.5f
    const val KNEE_R = 5.7f; const val ANKLE_Y = 6.6f; const val WRIST_Y = 2.9f; const val SEAT = 10.8f
}

data class Limb(val root: V3, val mid: V3, val end: V3, val tip: V3, val missed: Float)

/** Every joint of one frame. */
class Skeleton(val spine: List<V3>, val slices: List<Frame>, val skull: V3, val headAt: V3, val headFrame: Frame,
               val armL: Limb, val armR: Limb, val legL: Limb, val legR: Limb, val breath: Float)

/** Two-bone IK. Out-of-reach targets are approached as far as the bones allow and the shortfall is reported, never stretched. */
fun solve(root: V3, target: V3, l1: Float, l2: Float, pole: V3): Triple<V3, V3, Float> {
    val to = target - root
    val dir = to.unit()
    val d = to.length.coerceIn(abs(l1 - l2) + .5f, l1 + l2 - .02f)
    val a = (l1 * l1 - l2 * l2 + d * d) / (2 * d)
    val h = sqrt(max(0f, l1 * l1 - a * a))
    var side = pole - dir * (pole dot dir)
    if (side.length < 1e-3f) side = V3(-dir.y, dir.x, 0f)
    return Triple(root + dir * a + side.unit() * h, root + dir * d, abs(to.length - d))
}

private class Mix(val a: Pose, val b: Pose, val t: Float) {
    fun turn(f: (Pose) -> Turn) = mix(f(a), f(b), t)
    fun limb(root: V3, l1: Float, l2: Float, knee: V3?, ankle: V3?, near: V3?, pelvis: V3, side: Float, f: (Pose) -> Reach): Limb {
        val ra = f(a); val rb = f(b)
        fun origin(r: Reach) = when (r.from) {
            From.FLOOR -> v(0, 0, 0); From.ROOT -> root; From.KNEE -> knee!!; From.ANKLE -> ankle!!; From.PELVIS -> pelvis; From.NEAR_KNEE -> near!!
        }
        if (ra.knee != null && rb.knee != null) {
            val knee0 = mix(ra.knee, rb.knee, t)
            return Limb(root, root + (knee0 - root).unit() * l1, knee0 + (mix(ra.at, rb.at, t) - knee0).unit() * l2, arc(ra.tip.unit(), rb.tip.unit(), t).unit(), abs((knee0 - root).length - l1))
        }
        val target = if (ra.from == From.ROOT && rb.from == From.ROOT) root + (if (side == 0f) arc(ra.at, rb.at, t) else sweep(ra.at, rb.at, t, V3(0f, 0f, side)))
            else mix(origin(ra) + ra.at, origin(rb) + rb.at, t)
        val (mid, end, miss) = solve(root, target, l1, l2, arc(ra.pole.unit(), rb.pole.unit(), t))
        return Limb(root, mid, end, (if (side == 0f) arc(ra.tip.unit(), rb.tip.unit(), t) else sweep(ra.tip.unit(), rb.tip.unit(), t, V3(0f, 0f, side))).unit(), miss)
    }
}

fun skeleton(a: Pose, b: Pose = a, t: Float = 0f): Skeleton {
    val m = Mix(a, b, t)
    val hips = m.turn { it.hips }; val chest = m.turn { it.chest }
    val n = Bones.SEGMENTS
    val turns = (0..n).map { mix(hips, chest, it / n.toFloat()) }
    val slices = turns.map { it.frame() }
    var pelvis = mix(a.pelvis, b.pelvis, t)
    val bend = turns.zipWithNext { p, q -> mix(p, q, .5f).frame().up * (Bones.SPINE / n) }
    if (a.shoulders != null && b.shoulders != null) pelvis = mix(a.shoulders, b.shoulders, t) - bend.reduce(V3::plus)
    // A planted knee fixes the hip's distance from it, so the pelvis rides an arc round the knee.
    listOf(a.legR to b.legR to 1f, a.legL to b.legL to -1f).firstOrNull { (l, _) -> l.first.knee != null && l.second.knee != null }?.let { (l, side) ->
        val knee = mix(l.first.knee!!, l.second.knee!!, t); val hip = slices[0].right * (Bones.HIP_HALF * side)
        val gap = pelvis + hip - knee
        val flat = V3(gap.x, gap.y, 0f)
        pelvis = knee - hip + V3(0f, 0f, gap.z) + flat.unit() * sqrt(max(1f, Bones.THIGH * Bones.THIGH - gap.z * gap.z))
    }
    val spine = ArrayList<V3>().apply { add(pelvis); for (i in 0 until n) add(last() + bend[i]) }
    val skull = spine.last() + m.turn { it.neck }.frame().up * Bones.NECK
    val headFrame = m.turn { it.head }.frame()
    val headAt = skull + headFrame.up * Bones.HEAD_UP
    val hipR = slices[0].right * Bones.HIP_HALF; val shR = slices[n].right * Bones.SHOULDER_HALF; val top = spine.last() - slices[n].up * 2.5f
    val legL = m.limb(pelvis - hipR, Bones.THIGH, Bones.SHIN, null, null, null, pelvis, 0f) { it.legL }
    val legR = m.limb(pelvis + hipR, Bones.THIGH, Bones.SHIN, null, null, null, pelvis, 0f) { it.legR }
    val armL = m.limb(top - shR, Bones.UPPER_ARM, Bones.FOREARM, legL.mid, legL.end, legR.mid, pelvis, -1f) { it.armL }
    val armR = m.limb(top + shR, Bones.UPPER_ARM, Bones.FOREARM, legR.mid, legR.end, legR.mid, pelvis, 1f) { it.armR }
    return Skeleton(spine, slices, skull, headAt, headFrame, armL, armR, legL, legR, mix(a.breath, b.breath, t))
}
