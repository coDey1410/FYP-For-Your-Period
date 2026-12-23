// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import app.fyp.move.figure.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

/** Holds every frame of every loop to the anatomy: bones never stretch, planted parts never slide or sink, loops never jump. */
class FigureTest {
    private val frames = 360
    private fun each(check: (String, Motion3, Int, Skeleton) -> Unit) = Motions.all.forEach { (id, m) -> for (i in 0 until frames) check(id, m, i, m.at(i / frames.toFloat())) }
    private fun near(what: String, want: Float, got: Float, tol: Float) = assertTrue("$what: wanted $want, got $got", abs(want - got) <= tol)
    private fun flesh(s: Skeleton) = listOf(s.legL, s.legR).flatMap { Flesh.thigh(it) + Flesh.shin(it) + Flesh.foot(it) } + listOf(s.armL, s.armR).flatMap { Flesh.arm(it) + Flesh.hand(it) }

    @Test fun everyExerciseHasAMotion() = Catalog.exercises.forEach { assertNotNull(it.id, Motions.all[it.id]) }
    @Test fun loopsLastFiveToTenSeconds() = Motions.all.forEach { (id, m) -> assertTrue(id, m.seconds in 5f..10f) }

    @Test fun bonesKeepTheirLength() = each { id, _, i, s ->
        for (l in listOf(s.armL, s.armR)) { near("$id $i upper arm", Bones.UPPER_ARM, (l.mid - l.root).length, .05f); near("$id $i forearm", Bones.FOREARM, (l.end - l.mid).length, .05f) }
        for (l in listOf(s.legL, s.legR)) { near("$id $i thigh", Bones.THIGH, (l.mid - l.root).length, .05f); near("$id $i shin", Bones.SHIN, (l.end - l.mid).length, .05f) }
        near("$id $i spine", Bones.SPINE, s.spine.zipWithNext { a, b -> (b - a).length }.sum(), .05f)
        near("$id $i shoulders", 2 * Bones.SHOULDER_HALF, (s.armR.root - s.armL.root).length, .05f)
        near("$id $i hips", 2 * Bones.HIP_HALF, (s.legR.root - s.legL.root).length, .05f)
        near("$id $i neck", Bones.NECK, (s.skull - s.spine.last()).length, .05f)
    }

    @Test fun handsAndFeetArriveWhereTheyAreMeantTo() = each { id, _, i, s ->
        listOf("left arm" to s.armL, "right arm" to s.armR, "left leg" to s.legL, "right leg" to s.legR).forEach { (n, l) -> near("$id $i $n falls short", 0f, l.missed, 1.2f) }
    }

    @Test fun nothingSinksIntoTheFloor() = each { id, _, i, s ->
        flesh(s).forEach { (p, r) -> assertTrue("$id $i limb at ${p.y - r}", p.y - r > -1.6f) }
        assertTrue("$id $i head at ${s.headAt.y - Bones.HEAD_R}", s.headAt.y - Bones.HEAD_R > -2.5f)
        s.spine.forEachIndexed { k, p -> assertTrue("$id $i back at ${p.y}", p.y - Flesh.halfDepth(k) > -1.6f || s.slices[k].up.y > .5f) }
    }

    @Test fun plantedPartsStayPut() = Motions.all.forEach { (id, m) ->
        val first = m.at(0f)
        for (i in 0 until frames) { val s = m.at(i / frames.toFloat())
            fun still(what: String, a: V3, b: V3, tol: Float = .6f) = near("$id $i $what slid", 0f, (a - b).length, tol)
            fun grounded(what: String, l: Limb) = near("$id $i $what off the mat", 0f, Flesh.foot(l).minOf { (p, r) -> p.y - r }, 1.7f)
            for (p in m.plants) when (p) {
                Plant.HANDS -> { still("left hand", first.armL.end, s.armL.end, 1.2f); still("right hand", first.armR.end, s.armR.end, 1.2f); near("$id $i palm", Bones.WRIST_Y, s.armR.end.y, 1f) }
                Plant.KNEES -> { still("left knee", first.legL.mid, s.legL.mid); still("right knee", first.legR.mid, s.legR.mid); near("$id $i knee height", Bones.KNEE_R, s.legR.mid.y, .3f) }
                Plant.FEET -> { still("left foot", first.legL.end, s.legL.end); still("right foot", first.legR.end, s.legR.end); grounded("foot", s.legL); grounded("foot", s.legR) }
                Plant.FOOT_R -> { still("right foot", first.legR.end, s.legR.end); grounded("foot", s.legR) }
                Plant.A_FOOT -> assertTrue("$id $i is floating", listOf(s.legL, s.legR).any { l -> Flesh.foot(l).minOf { (p, r) -> p.y - r } < 1.7f })
                Plant.SEAT -> near("$id $i seat", Bones.SEAT, s.spine[0].y, 1f)
                Plant.BACK -> { near("$id $i hips on the mat", kotlin.math.hypot(Flesh.halfDepth(0) * s.slices[0].fwd.y, Flesh.halfWidth(0) * s.slices[0].right.y), s.spine[0].y, 2f); near("$id $i shoulders on the mat", Flesh.halfDepth(13), s.spine[16].y, 3f) }
            }
        }
    }

    @Test fun loopsCloseAndNeverJump() = Motions.all.forEach { (id, m) ->
        fun joints(s: Skeleton) = listOf(s.legL, s.legR, s.armL, s.armR).flatMap { listOf(it.mid, it.end, it.end + it.tip * 10f) } + s.spine + s.headAt
        val step = 1f / (m.seconds * 60)
        var t = 0f
        // Includes the seam: the last step wraps from just before 1 to just after 0.
        while (t < 1f) {
            val jump = joints(m.at(t)).zip(joints(m.at(t + step))).maxOf { (a, b) -> (a - b).length }
            assertTrue("$id jumps $jump cm at $t", jump < 6.5f)
            t += step
        }
        val gap = joints(m.at(0f)).zip(joints(m.at(.99999f))).maxOf { (a, b) -> (a - b).length }
        assertTrue("$id does not close: $gap", gap < .2f)
    }

    @Test fun kneesBendTheRightWay() = each { id, _, i, s ->
        for ((l, side) in listOf(s.legL to -1f, s.legR to 1f)) {
            val thigh = (l.mid - l.root).unit(); val shin = (l.end - l.mid).unit(); val right = s.slices[0].right
            // Folding the heel towards the seat turns one way about the hip's own axis. Legs opened out to the side are exempt from that, but must open outwards.
            val fold = (thigh cross shin) dot right
            assertTrue("$id $i knee bends backwards: $fold", fold < .12f || (thigh dot right) * side > .35f || s.slices[0].fwd.z != 0f)
        }
    }

    @Test fun drawingNeverProducesBrokenShapes() = Motions.all.forEach { (id, m) ->
        val cam = Camera(m.yaw, m.tilt); val box = bounds(m, cam)
        assertTrue(id, box.all { it.isFinite() } && box[2] - box[0] in 60f..260f && box[3] - box[1] in 30f..260f)
        for (i in 0 until 40) { val s = m.at(i / 40f); (stage(s, m, cam) + sculpt(s, m, cam)).forEach { sh -> sh.polys.forEach { p ->
            assertTrue("$id ${sh.tone}", p.size >= 6 && p.all { it.isFinite() })
            // Same winding everywhere, or overlaps would punch holes.
            var area = 0f; for (k in p.indices step 2) { val n = (k + 2) % p.size; area += p[k] * p[n + 1] - p[n] * p[k + 1] }
            assertTrue("$id $i ${sh.tone} wound backwards ($area)", area > -.01f)
        } } }
    }
}
