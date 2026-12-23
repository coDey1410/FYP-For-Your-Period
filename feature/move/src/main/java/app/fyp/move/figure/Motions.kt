// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move.figure

import kotlin.math.*

/** A key pose at [at] (0..1 of the loop). Speed is zero at each key, so repeating a pose makes a hold. */
class Key(val at: Float, val pose: Pose)

/** Something drawn with the figure. All sizes in cm. */
sealed interface Prop {
    /** Upright wall whose surface is at [x]. */
    data class Wall(val x: Float) : Prop
    /** A soft cushion: the shape shrink-wrapped round some balls. */
    data class Cushion(val balls: List<Pair<V3, Float>>) : Prop
}

/** Parts of the body that rest on the mat for the whole loop (A_FOOT: always at least one); unit tests hold every frame to this. */
enum class Plant { HANDS, KNEES, FEET, FOOT_R, A_FOOT, SEAT, BACK }

enum class Part { ARM_L, LEG_L, TORSO, LEG_R, ARM_R, HEAD }

/**
 * A seamless loop. [yaw] turns the camera round the figure (0 = side-on, 90 = the figure faces you) and [tilt] looks down on it.
 * [still] is the most telling moment, shown when motion is reduced.
 */
class Motion3(
    val seconds: Float, val yaw: Float, val tilt: Float, val still: Float, val plants: Set<Plant>,
    val props: List<Prop> = emptyList(), val mat: Boolean = true,
    /** Back to front. Fixed for the loop so nothing pops. */
    val order: List<Part> = SIDE_ORDER,
    val sortLegs: Boolean = false,
    val frame: (Float) -> Skeleton,
) {
    fun at(t: Float): Skeleton = frame(t - floor(t))
    companion object { val SIDE_ORDER = listOf(Part.ARM_L, Part.LEG_L, Part.TORSO, Part.HEAD, Part.LEG_R, Part.ARM_R) }
}

fun keyed(vararg keys: Key): (Float) -> Skeleton {
    val sorted = keys.sortedBy { it.at }
    return { t ->
        val i = sorted.indexOfLast { it.at <= t }
        val a = if (i < 0) sorted.last() else sorted[i]
        val b = sorted[(if (i < 0) 0 else i + 1) % sorted.size]
        val from = if (i < 0) a.at - 1 else a.at
        val to = if (b.at <= from) b.at + 1 else b.at
        val u = if (to - from < 1e-4f) 0f else ((t - from) / (to - from)).coerceIn(0f, 1f)
        skeleton(a.pose, b.pose, u * u * (3 - 2 * u))
    }
}

private fun turn(p: Number, lean: Number = 0, twist: Number = 0) = Turn(p.toFloat(), lean.toFloat(), twist.toFloat())
private val DOWN = v(0, -1); private val UP = v(0, 1); private val FWD = v(1, 0); private val BACK = v(-1, 0); private val OUT = v(0, 0, 1)

/** Symmetric pose: give the near (right) side, the far side mirrors it. */
private fun pose(pelvis: V3, hips: Turn, chest: Turn, neck: Turn, head: Turn, arm: Reach, leg: Reach, armL: Reach = arm.mirrored(), legL: Reach = leg.mirrored()) =
    Pose(pelvis, hips, chest, neck, head, armL, arm, legL, leg)

private fun polar(deg: Number, len: Number, z: Number = 0) = V3(cos(rad(deg.toFloat())) * len.toFloat(), sin(rad(deg.toFloat())) * len.toFloat(), z.toFloat())

object Motions {
    private const val HIP = Bones.HIP_HALF
    private const val KNEE = Bones.KNEE_R
    private const val WRIST = Bones.WRIST_Y
    private const val SOLE = Bones.ANKLE_Y
    private const val SEAT = Bones.SEAT

    /** Shin flat on the mat behind the knee. */
    private fun kneel(kneeX: Number, z: Number = HIP, ankleX: Number = kneeX.toFloat() - 40, ankleZ: Number = z) =
        Reach(v(ankleX, 4.2, ankleZ), v(.3, -1, 0), v(-1, -.06, 0), knee = v(kneeX, KNEE, z))
    private fun palm(x: Number, z: Number = 15.5, elbow: V3 = v(-.6, -.2, .5)) = Reach(v(x, WRIST, z), elbow, v(1, -.02, -.05))
    private fun stand(x: Number, z: Number = 9, toe: V3 = v(1, 0, .12), knee: V3 = v(1, 0, .1)) = Reach(v(x, SOLE, z), knee, toe)
    private fun hang(at: V3, pole: V3, tip: V3) = Reach(at, pole, tip, From.ROOT)
    private fun Reach.via(f: From) = copy(from = f)
    private fun loop(times: Int, one: (Float) -> Skeleton): (Float) -> Skeleton = { t -> val u = t * times; one(u - floor(u)) }

    // Arms used again and again.
    private val armsDown = hang(v(3, -50, 3), v(-1, 0, .3), v(.12, -1, 0))
    private val armFront = hang(v(29, -5, -3), v(-.7, -1, .2), v(.7, .6, -.1))
    private val armBack = hang(v(3, -34, 1), v(-1, -.3, .3), v(1, -.2, 0))
    private val armsAlongside = Reach(v(0, WRIST, 23), v(0, .4, 1), v(1, 0, .05))

    // ---- cramp & back melt ----
    private val catCow = run {
        fun p(x: Number, hips: Int, chest: Int, neck: Int, head: Int) = pose(v(x, 47.6), turn(hips), turn(chest), turn(neck), turn(head), palm(49), kneel(0))
        val cow = p(-1, -18, 34, 44, 62); val cat = p(2, 42, -28, -54, -72)
        Motion3(8f, 14f, 9f, .5f, setOf(Plant.HANDS, Plant.KNEES), frame = keyed(Key(0f, cow), Key(.08f, cow), Key(.5f, cat), Key(.58f, cat)))
    }
    private val wideChild = run {
        val legs = kneel(0, 25, -35, 7)
        val up = pose(v(-2, 44), turn(6), turn(8), turn(0), turn(-10), palm(58), legs)
        val down = pose(v(-36.5, 18), turn(-19), turn(-3), turn(8), turn(-7), palm(58), legs)
        Motion3(9f, 24f, 20f, .55f, setOf(Plant.KNEES, Plant.HANDS), frame = keyed(Key(0f, up), Key(.35f, down), Key(.75f, down.copy(breath = 1f))))
    }
    private val cobra = run {
        val legs = Reach(v(-81.75, 4.8, 8), v(0, -1, .1), v(-1, -.05, 0))
        val hands = palm(41, 20, v(-1, .5, .35))
        val low = pose(v(0, 10.4), turn(1), turn(1), turn(-2), turn(-10), hands, legs)
        val high = pose(v(0, 10.4), turn(6), turn(66), turn(74), turn(88), hands, legs)
        Motion3(8f, 14f, 10f, .5f, setOf(Plant.HANDS), frame = keyed(Key(0f, low), Key(.08f, low), Key(.45f, high), Key(.62f, high)))
    }
    private val seatedFold = run {
        val legs = Reach(v(81, 5.4, 8), v(0, 1, .1), v(.12, 1, .08))
        val tall = pose(v(0, SEAT), turn(90), turn(88), turn(88), turn(90), Reach(v(-18, 7.5, 3), v(-.8, .2, .8), v(1, -.15, 0), From.KNEE), legs)
        val fold = pose(v(0, SEAT), turn(64), turn(4), turn(-4), turn(-22), Reach(v(-7, 7, 4), v(-.2, -.4, 1), v(1, .1, -.2), From.ANKLE), legs)
        Motion3(9f, 16f, 11f, .55f, setOf(Plant.SEAT), frame = keyed(Key(0f, tall), Key(.42f, fold), Key(.75f, fold.copy(breath = 1f))))
    }
    private val happyBaby = run {
        fun p(roll: Number, z: Number): Pose {
            val leg = hang(v(-24, 38, 20), v(-1, .3, 1.2), v(-1, .05, .1))
            val hand = Reach(v(-7, 1, 4), v(-.2, -.2, 1), v(.5, .6, -.6), From.ANKLE)
            return pose(v(0, 11.4, z), turn(187, 0, roll), turn(178, 0, roll), turn(175, 0, roll), turn(172, 0, roll), hand, leg)
        }
        Motion3(7f, 14f, 15f, 0f, setOf(Plant.BACK), order = listOf(Part.LEG_L, Part.ARM_L, Part.TORSO, Part.HEAD, Part.LEG_R, Part.ARM_R),
            frame = keyed(Key(0f, p(12, 4)), Key(.5f, p(-12, -4))))
    }
    private val supineTwist = run {
        val arm = Reach(v(-46, WRIST, 65), v(1, .1, 0), v(0, 0, 1))
        fun p(side: Int): Pose {
            val s = side.toFloat()
            fun leg(z: Float): Reach {
                val lower = z * s > 0
                return if (side == 0) Reach(v(34, SOLE, z), v(.2, 1, 0), v(1, 0, 0)) else Reach(v(36, if (lower) 5.8 else 18, 40 * s), v(-.12, if (lower) 0 else .1, s), v(1, 0, 0))
            }
            // Rolled onto one hip the pelvis is as high as it is wide.
            return pose(v(0, if (side == 0) SEAT else 15.7f), turn(if (side == 0) 180 else 190, 0, 74 * s), turn(if (side == 0) 182 else 184), turn(178, 0, -20 * s), turn(178, 0, -48 * s), arm, leg(HIP), legL = leg(-HIP))
        }
        val mid = p(0); val r = p(1); val l = p(-1)
        Motion3(10f, 20f, 52f, .25f, setOf(Plant.BACK), sortLegs = true, order = listOf(Part.ARM_L, Part.ARM_R, Part.TORSO, Part.HEAD, Part.LEG_L, Part.LEG_R),
            frame = keyed(Key(0f, mid), Key(.2f, r), Key(.36f, r), Key(.5f, mid), Key(.7f, l), Key(.86f, l)))
    }
    private val shouldersDown = v(-48, 8.8)
    private fun supine(hips: Number, chest: Number, arm: Reach, leg: Reach, legL: Reach = leg.mirrored(), armL: Reach = arm.mirrored(), breath: Float = 0f) =
        pose(v(0, SEAT), turn(hips), turn(chest), turn(177), turn(176), arm, leg, armL, legL).copy(shoulders = shouldersDown, breath = breath)
    private val bridge = run {
        val foot = stand(33, 10)
        val low = supine(181, 183, armsAlongside, foot); val high = supine(213, 206, armsAlongside, foot)
        Motion3(6f, 16f, 11f, .5f, setOf(Plant.FEET, Plant.HANDS), frame = keyed(Key(0f, low), Key(.06f, low), Key(.45f, high), Key(.62f, high)))
    }
    private val legsUpWall = run {
        fun p(z: Number, breath: Float) = supine(181, 183, Reach(v(-3, WRIST, 34), v(0, .2, 1), v(.9, 0, .3)), Reach(v(9.4, 91.9, z), v(-1, 0, .1), v(-1, .1, .08)), breath = breath)
        Motion3(9f, -26f, 14f, 0f, setOf(Plant.BACK), props = listOf(Prop.Wall(15.2f)), frame = keyed(Key(0f, p(9, 0f)), Key(.5f, p(16, 1f))))
    }

    // ---- energy & strength ----
    private fun upright(y: Number, armR: Reach, armL: Reach, legR: Reach, legL: Reach, x: Number = 0, z: Number = 0, lean: Number = 0) =
        pose(v(x, y, z), turn(88), turn(90 - lean.toFloat()), turn(88 - lean.toFloat()), turn(90), armR, legR, armL, legL)
    private val march = run {
        val lifted = Reach(v(35, 50, HIP), FWD, v(1, -.35, 0)); val foot = stand(0, 8)
        val r = upright(88, armBack, armFront.mirrored(), lifted, foot.mirrored()); val l = upright(88, armFront, armBack.mirrored(), foot, lifted.mirrored())
        val easy = hang(v(18, -27, 0), v(-1, -.6, .25), v(1, .2, -.05)); val down = upright(87.4, easy, easy.mirrored(), foot, foot.mirrored())
        Motion3(6f, 28f, 8f, 0f, setOf(Plant.A_FOOT), frame = loop(4, keyed(Key(0f, r), Key(.25f, down), Key(.5f, l), Key(.75f, down))))
    }
    private val stepJack = run {
        val low = hang(v(2, -50.4, 9), v(-1, 0, .1), v(0, -1, .3)); val high = hang(v(2, 48, 17), v(-1, 0, .2), v(0, 1, .12))
        val near = stand(0, 9, v(1, 0, .3), v(1, 0, .3)); val wide = stand(0, 44, v(1, 0, .5), v(1, 0, .5))
        val shut = upright(87.6, low, low.mirrored(), near, near.mirrored())
        val r = upright(84.3, high, high.mirrored(), wide, near.mirrored(), z = 14); val l = upright(84.3, high, high.mirrored(), near, wide.mirrored(), z = -14)
        Motion3(6f, 76f, 7f, .125f, setOf(Plant.A_FOOT), order = listOf(Part.LEG_L, Part.LEG_R, Part.TORSO, Part.HEAD, Part.ARM_L, Part.ARM_R),
            frame = loop(2, keyed(Key(0f, shut), Key(.25f, r), Key(.5f, shut), Key(.75f, l))))
    }
    /** One foot of a walk seen from a moving camera. The foot rides back at a steady speed while it carries weight. */
    private fun stride(phase: Float, z: Float): Reach {
        val u = phase - floor(phase); val stance = .6f
        val pitch: Float; val x: Float; val lift: Float
        if (u < stance) {
            val k = u / stance; x = mix(21f, -21f, k); lift = 0f
            pitch = if (k < .2f) mix(16f, 0f, smooth(k / .2f)) else if (k > .6f) mix(0f, -48f, ((k - .6f) / .4f).pow(1.6f)) else 0f
        } else {
            val k = (u - stance) / (1 - stance)
            // Leaves and lands at the floor's own speed, so there is no jerk.
            val slope = -42f * (1 - stance) / stance
            x = hermite(-21f, 21f, slope, slope, k); lift = 7f * sin(PI.toFloat() * k).pow(2)
            pitch = mix(-48f, 16f, smooth(k))
        }
        val a = rad(pitch)
        // Rolls over the ball of the foot behind, over the heel in front.
        val heelUp = if (pitch < 0) sin(-a) * 11f else sin(a) * 2.5f
        return Reach(v(x + if (pitch < 0) (1 - cos(a)) * 11f else 0f, SOLE + heelUp + lift, z), FWD, v(cos(a), sin(a), z * .012f))
    }
    private fun smooth(k: Float) = k * k * (3 - 2 * k)
    private fun hermite(p0: Float, p1: Float, m0: Float, m1: Float, t: Float): Float {
        val t2 = t * t; val t3 = t2 * t
        return (2 * t3 - 3 * t2 + 1) * p0 + (t3 - 2 * t2 + t) * m0 + (-2 * t3 + 3 * t2) * p1 + (t3 - t2) * m1
    }
    private val walk = Motion3(6f, 22f, 7f, .02f, setOf(Plant.A_FOOT), mat = false, frame = loop(5) { t ->
        val swing = cos(2 * PI.toFloat() * t)
        fun arm(k: Float, side: Float): Reach {
            val a = rad(2 + 24 * k); val elbow = v(sin(a) * 27, -cos(a) * 27); val f = rad(92 + 30 * k)
            return hang(elbow + v(sin(f) * 24.5f, -cos(f) * 24.5f) + v(0, 0, 3 * side), v(-1, -.2, .2 * side), v(sin(f), -cos(f), -.1 * side))
        }
        skeleton(pose(v(0, 86.2f - 1.0f * cos(4 * PI.toFloat() * t)), turn(87, 0, -5 * swing), turn(86, 0, 6 * swing), turn(84), turn(89), arm(-swing, 1f), stride(t, 7f), arm(swing, -1f), stride(t + .5f, -7f)))
    })
    private val toeTaps = run {
        val top = hang(v(40, 41.5, 0), v(-1, 1, .05), v(1, .1, 0)); val tap = hang(v(57.6, -.8, 0), v(-.3, 1, .05), v(.86, -.5, 0))
        val both = supine(181, 183, armsAlongside, top)
        Motion3(8f, 16f, 11f, .25f, setOf(Plant.BACK, Plant.HANDS), frame = loop(2, keyed(Key(0f, both), Key(.25f, supine(181, 183, armsAlongside, tap, top.mirrored())),
            Key(.5f, both), Key(.75f, supine(181, 183, armsAlongside, top, tap.mirrored())))))
    }
    private val birdDog = run {
        val hand = palm(49); val knee = kneel(0)
        val reach = hang(v(50.5, 5, 0), v(0, -1, .3), v(1, .05, 0)); val back = hang(v(-81, 4, 0), v(0, -1, .1), v(-1, -.12, 0))
        fun p(armR: Reach, armL: Reach, legR: Reach, legL: Reach) = pose(v(0, 47.6), turn(6), turn(9), turn(4), turn(-2), armR, legR, armL, legL)
        val four = p(hand, hand.mirrored(), knee, knee.mirrored())
        val a = p(reach, hand.mirrored(), knee, back.mirrored()); val b = p(hand, reach.mirrored(), back, knee.mirrored())
        Motion3(10f, 16f, 9f, .25f, emptySet(), frame = keyed(Key(0f, four), Key(.2f, a), Key(.36f, a), Key(.5f, four), Key(.7f, b), Key(.86f, b)))
    }
    private val squat = run {
        val foot = stand(0, 14, v(1, 0, .3), v(1, 0, .3)); val out = hang(v(49, 4, -5), v(0, -1, .5), v(1, 0, -.1))
        val up = pose(v(0, 87), turn(88), turn(90), turn(88), turn(90), armsDown, foot)
        val down = pose(v(-24, 47), turn(56), turn(64), turn(70), turn(80), out, foot)
        Motion3(6f, 30f, 9f, .5f, setOf(Plant.FEET), frame = loop(1, keyed(Key(0f, up), Key(.08f, up), Key(.5f, down), Key(.62f, down))))
    }
    private val reverseLunge = run {
        val front = stand(0, 9); val behind = Reach(v(-64, 19, 9), v(.6, -1, .1), v(.42, -.9, 0)); val hips = Reach(v(2, 7, 15), v(-.8, 0, 1), v(.6, -.3, -.6), From.PELVIS)
        fun p(x: Number, y: Number, r: Reach, l: Reach) = upright(y, hips, hips.mirrored(), r, l, x)
        val up = p(0, 87.6, front, front.mirrored()); val a = p(-25, 49, front, behind.mirrored()); val b = p(-25, 49, behind, front.mirrored())
        Motion3(8f, 24f, 9f, .25f, setOf(Plant.A_FOOT), frame = keyed(Key(0f, up), Key(.24f, a), Key(.3f, a), Key(.5f, up), Key(.74f, b), Key(.8f, b)))
    }
    private val kneePushUp = run {
        val hands = palm(78, 21, v(-1, .25, .8)); val legs = kneel(0)
        val up = pose(v(35.6, 28), turn(31), turn(31), turn(26), turn(18), hands, legs); val down = pose(v(41.4, 12.6), turn(9), turn(8), turn(6), turn(0), hands, legs)
        Motion3(6f, 16f, 10f, .5f, setOf(Plant.HANDS, Plant.KNEES), frame = loop(1, keyed(Key(0f, up), Key(.06f, up), Key(.5f, down), Key(.56f, down))))
    }
    private val hinge = run {
        val foot = stand(0, 10); val up = pose(v(0, 87.4), turn(88), turn(90), turn(88), turn(90), armsDown, foot)
        val down = pose(v(-15, 82), turn(16), turn(8), turn(6), turn(6), hang(v(5, -48, 2), v(-1, 0, .4), v(.05, -1, 0)), foot)
        Motion3(6f, 18f, 8f, .5f, setOf(Plant.FEET), frame = loop(1, keyed(Key(0f, up), Key(.08f, up), Key(.5f, down), Key(.6f, down))))
    }

    // ---- gentle wind-down ----
    private val recline = run {
        val legs = Reach(v(36, 6.2, 4.2), v(0, .16, 1), v(.8, .1, -.35)); val arm = Reach(v(-31, WRIST, 58), v(.2, .1, 1), v(.7, .1, .7))
        fun p(b: Float) = pose(v(0, SEAT), turn(158), turn(160), turn(164), turn(158), arm, legs).copy(breath = b)
        Motion3(9f, 28f, 26f, 0f, setOf(Plant.SEAT), props = listOf(Prop.Cushion(listOf(v(-20, 3.6, 13) to 3.5f, v(-20, 3.6, -13) to 3.5f, v(-74, 13.5, 13) to 13f, v(-74, 13.5, -13) to 13f))),
            frame = keyed(Key(0f, p(0f)), Key(.45f, p(1f))))
    }
    private val rest = run {
        val legs = Reach(v(76, 5.6, 12), v(0, 1, .2), v(.35, 1, .5)); val arm = Reach(v(-6, WRIST, 34), v(0, .3, 1), v(1, .1, .1))
        Motion3(9f, 18f, 16f, 0f, setOf(Plant.BACK), props = listOf(Prop.Cushion(listOf(v(38, 7.6, 20) to 7.4f, v(38, 7.6, -20) to 7.4f))),
            frame = keyed(Key(0f, supine(181, 183, arm, legs)), Key(.45f, supine(181, 183, arm, legs, breath = 1f))))
    }
    private val kneeHug = run {
        fun p(x: Number, y: Number, b: Float): Pose { val leg = hang(v(x, y, 2), v(-1, .4, .25), v(.7, .7, 0))
            return supine(181, 183, Reach(v(5, 6.5, 0), v(.2, -.4, 1), v(.4, .3, -.9), From.KNEE), leg).copy(breath = b) }
        Motion3(7f, 18f, 12f, .5f, setOf(Plant.BACK), frame = keyed(Key(0f, p(15, 35, 1f)), Key(.5f, p(4, 33, 0f))))
    }
    private val crossed = Reach(v(27, 5.2, -9), v(.35, .12, 1), v(.5, -.05, -.8))
    private val sideBend = run {
        fun p(s: Int): Pose { val k = s.toFloat()
            val over = hang(v(5, 41, -28), v(-.3, .3, 1), v(0, .2, -1)); val prop = Reach(v(4, WRIST, 50), v(-.4, .4, .8), v(.3, 0, 1)); val knees = hang(v(17, -40, 21), v(-.9, 0, .8), v(.3, -.6, .5))
            return pose(v(0, SEAT + .4f), turn(90, 3 * k), turn(90, 40 * k), turn(90, 34 * k), turn(90, 28 * k), if (s > 0) prop else if (s < 0) over else knees, crossed,
                if (s < 0) prop.mirrored() else if (s > 0) over.mirrored() else knees.mirrored(), crossed.mirrored().copy(at = v(33, 5.2, 9))) }
        Motion3(10f, 86f, 13f, .25f, setOf(Plant.SEAT), order = listOf(Part.TORSO, Part.HEAD, Part.LEG_R, Part.LEG_L, Part.ARM_L, Part.ARM_R),
            frame = keyed(Key(0f, p(0)), Key(.2f, p(1)), Key(.36f, p(1)), Key(.5f, p(0)), Key(.7f, p(-1)), Key(.86f, p(-1))))
    }
    private val lowLunge = run {
        val knee = kneel(-16).mirrored(); val foot = stand(44, 9); val hand = Reach(v(-9, 8, 3), v(-.6, -.2, 1), v(1, .1, -.4), From.NEAR_KNEE)
        val far = hand.copy(at = v(-13, 9, -4), pole = v(-.6, -.2, -1), tip = v(1, .1, .3))
        val up = pose(v(-15, 47.7), turn(84), turn(84), turn(86), turn(90), hand.copy(at = v(-14, 9, 2)), foot, far.copy(at = v(-18, 10, -4)), knee); val deep = pose(v(12, 38), turn(94), turn(97), turn(94), turn(92), hand, foot, far, knee)
        Motion3(8f, 18f, 9f, .5f, setOf(Plant.FOOT_R), frame = keyed(Key(0f, up), Key(.45f, deep), Key(.65f, deep)))
    }
    private val rollDown = run {
        val foot = stand(0, 9); val up = pose(v(0, 87.4), turn(88), turn(90), turn(88), turn(90), armsDown, foot)
        val down = pose(v(-9, 84), turn(-4), turn(-84), turn(-92), turn(-104), hang(v(4, -40, 2), v(-1, 0, .6), v(.2, -1, 0)), foot)
        Motion3(9f, 18f, 8f, .5f, setOf(Plant.FEET), frame = keyed(Key(0f, up), Key(.06f, up), Key(.48f, down), Key(.68f, down)))
    }
    private val bellyBreath = run {
        fun p(b: Float) = supine(181, 183, Reach(v(-16, 11.5 + b * 2.6, 9), v(.5, 0, 1), v(.35, .05, -.9), From.PELVIS), stand(34, 10), breath = b)
        Motion3(10f, 18f, 13f, .4f, setOf(Plant.BACK, Plant.FEET), frame = keyed(Key(0f, p(0f)), Key(.4f, p(1f)), Key(.46f, p(1f))))
    }
    private val deepSquat = run {
        val foot = stand(0, 19, v(1, 0, .55), v(1, .2, .7))
        fun p(y: Number, b: Float) = pose(v(-15, y), turn(66), turn(76), turn(80), turn(86), hang(v(23, -9, -13), v(-.1, -1, .55), v(.15, 1, -.25)), foot).copy(breath = b)
        Motion3(9f, 38f, 10f, 0f, setOf(Plant.FEET), frame = keyed(Key(0f, p(25, 0f)), Key(.45f, p(23.5, 1f))))
    }
    private val seatedBreath = run {
        fun p(b: Float) = pose(v(0, SEAT + .4f), turn(89), turn(88 + b * 3), turn(88), turn(90), Reach(v(-9, 8.5, -2), v(-.8, 0, .8), v(1, -.35, 0), From.KNEE), crossed, legL = crossed.mirrored().copy(at = v(33, 5.2, 9))).copy(breath = b)
        Motion3(10f, 74f, 13f, 0f, setOf(Plant.SEAT), order = listOf(Part.TORSO, Part.HEAD, Part.LEG_R, Part.LEG_L, Part.ARM_L, Part.ARM_R), frame = keyed(Key(0f, p(0f)), Key(.4f, p(1f)), Key(.46f, p(1f))))
    }

    val all: Map<String, Motion3> = mapOf(
        "cat-cow" to catCow, "wide-child" to wideChild, "cobra" to cobra, "seated-fold" to seatedFold, "happy-baby" to happyBaby,
        "supine-twist" to supineTwist, "glute-bridge" to bridge, "legs-up-wall" to legsUpWall,
        "march" to march, "step-jack" to stepJack, "brisk-walk" to walk, "toe-taps" to toeTaps, "bird-dog" to birdDog,
        "squat" to squat, "reverse-lunge" to reverseLunge, "knee-push-up" to kneePushUp, "hip-hinge" to hinge,
        "supported-recline" to recline, "supported-rest" to rest, "knee-hug" to kneeHug, "side-bend" to sideBend, "low-lunge" to lowLunge,
        "roll-down" to rollDown, "belly-breath" to bellyBreath, "deep-squat" to deepSquat, "seated-breath" to seatedBreath,
    )
}
