// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import app.fyp.core.data.LifeStage
import app.fyp.core.engine.Phase
import app.fyp.move.figure.Motion3
import app.fyp.move.figure.Motions

data class Exercise(
    val id: String, val name: String, val setup: String, val breath: String, val seconds: Int,
    val easier: String, val caution: String? = null,
    /** The avatar shows one side at a time; the voice says when to swap. */
    val swapSides: Boolean = false,
) { val motion: Motion3 get() = Motions.all.getValue(id) }

/** [name] and [breath] override the exercise's own, for example a warm-up walk. */
data class RoutineStep(val exercise: Exercise, val seconds: Int = exercise.seconds, val rest: Int = 10, private val nameAs: String? = null, private val breathAs: String? = null) {
    val name get() = nameAs ?: exercise.name
    val breath get() = breathAs ?: exercise.breath
}

enum class Goal(val label: String) { MELT("cramps"), ENERGY("strength"), WIND_DOWN("unwind"), MOBILITY("mobility") }
/** How a session is described outside this app. Deliberately says nothing about cycles or pain. */
enum class Activity(val plainTitle: String) { STRETCH("Stretching"), YOGA("Yoga"), PILATES("Pilates"), STRENGTH("Strength training"), WALK("Walk"), CARDIO("Light cardio"), BREATHING("Breathing") }

data class Routine(
    val id: String, val title: String, val line: String, val goal: Goal, val phases: Set<Phase>, val activity: Activity,
    val steps: List<RoutineStep>, val caution: String? = null,
) {
    /** The shape that says most about it. */
    val cover: Exercise get() = Catalog.exercise(COVERS.getValue(id))
    val totalSeconds = steps.sumOf { it.seconds + it.rest }
    val minutes = (totalSeconds + 30) / 60
    fun beats() = steps.map { Beat(it.rest * 1000L, it.seconds * 1000L) }
}

object Catalog {
    private val list = listOf(
        // cramp & back melt
        Exercise("cat-cow", "Cat-Cow", "hands under shoulders, knees under hips. let your spine move like a slow wave.", "breathe in as your belly drops, out as you round up", 60,
            "sore wrists? make fists, or do it seated with hands on your knees."),
        Exercise("wide-child", "Wide-Legged Child's Pose", "knees wide, big toes close. sink your hips back and let your forehead rest.", "breathe into your lower back, and let it widen", 60,
            "put a pillow under your chest, or between your hips and heels.", "skip this if bending your knees deeply hurts."),
        Exercise("cobra", "Cobra", "lie on your front, hands beside your ribs. lift your chest a little and keep your elbows soft.", "breathe in to lift, out to lower", 45,
            "stay on your forearms instead, like a sphinx.", "keep it low. stop if your lower back pinches."),
        Exercise("seated-fold", "Seated Forward Fold", "sit with legs long, knees a little soft. fold from the hips and reach only as far as feels easy.", "breathe in to grow tall, out to soften forward", 60,
            "sit on a folded blanket and bend your knees more.", "with a sore disc or sciatica, stay upright."),
        Exercise("happy-baby", "Happy Baby", "on your back, draw your knees towards your armpits and hold your feet. rock gently side to side.", "slow breaths, letting your pelvic floor go soft", 60,
            "hold behind your thighs instead of your feet."),
        Exercise("supine-twist", "Supine Spinal Twist", "on your back, arms wide. let both knees fall to one side, pause, then the other.", "breathe in through the middle, out as your knees fall", 80,
            "rest your knees on a pillow, so they don't have to reach the floor."),
        Exercise("glute-bridge", "Glute Bridge", "on your back, feet close to your hips. press through your heels and roll your hips up.", "breathe out to lift, in to lower", 45,
            "lift only a few centimetres, or just tilt your pelvis."),
        Exercise("legs-up-wall", "Legs Up the Wall", "hips close to a wall, legs resting up it, arms loose. nothing to do here.", "in for four, out for six", 90,
            "rest your calves on a chair or sofa instead.", "come down slowly. skip it if you have glaucoma or feel lightheaded."),
        // energy & strength
        Exercise("march", "Standing March", "stand tall and lift one knee at a time, opposite arm swinging forward.", "breathe with your steps, two in, two out", 45, "keep your toes on the floor and lift only your heels."),
        Exercise("step-jack", "Step Jack", "step one foot out as both arms sweep up, then step back in. no jumping.", "breathe in as you open, out as you close", 45, "keep your hands at shoulder height."),
        Exercise("brisk-walk", "Brisk Walk", "shoulders loose, elbows bent, quick easy steps. outside or on the spot.", "you should still be able to talk", 240, "slow down whenever you like. it still counts."),
        Exercise("toe-taps", "Toe Taps", "on your back, knees over hips. lower one foot to tap the floor, then swap.", "breathe out as you tap, in as you return", 45, "keep one foot on the floor.", "if your back arches away from the mat, tap less far."),
        Exercise("bird-dog", "Bird Dog", "on hands and knees, reach one arm forward and the opposite leg back, then swap.", "breathe out to reach, in to return", 50, "slide your foot back along the floor, and leave your hands down."),
        Exercise("squat", "Squat", "feet a little wider than your hips. sit back as if into a chair, then press up.", "breathe in on the way down, out on the way up", 45, "sit down to a real chair and stand again.", "only go as low as your knees feel good."),
        Exercise("reverse-lunge", "Reverse Lunge", "hands on hips, step one foot back and lower gently, then swap legs.", "breathe in to step, out to stand", 45, "hold a wall and take a smaller step.", "skip it if your knees complain. do squats instead."),
        Exercise("knee-push-up", "Knee Push-Up", "knees down, hands a little wider than shoulders. lower in one long line, then press away.", "breathe in to lower, out to press", 40, "do them standing, with your hands on a wall."),
        Exercise("hip-hinge", "Hip Hinge", "soft knees, long back. push your hips behind you, then squeeze to stand.", "breathe in to fold, out to stand", 45, "fold only halfway, with your hands on your thighs.", "keep your back long. stop if it aches."),
        // gentle wind-down
        Exercise("supported-recline", "Supported Recline", "lean back on a firm cushion, soles together, knees falling open.", "let each breath out be longer than the breath in", 120, "put a pillow under each knee, or stretch your legs out."),
        Exercise("supported-rest", "Supported Rest", "lie flat with a pillow under your knees and arms a little away from you.", "just watch your breath come and go", 120, "lie on your side with the pillow between your knees."),
        Exercise("knee-hug", "Knees to Chest", "on your back, hug both knees in and let your lower back spread on the mat.", "breathe out as they come closer", 50, "hug one knee at a time."),
        Exercise("side-bend", "Seated Side Bend", "sit cross-legged, one hand down. reach the other arm up and over, then swap.", "breathe in to reach, out to lean", 60, "sit on a cushion or a chair."),
        Exercise("low-lunge", "Low Lunge", "one knee down, other foot forward, hands on your front leg. let your hips drift forward.", "breathe out and let your hips get heavy", 70, "put a folded blanket under your back knee.", swapSides = true),
        Exercise("roll-down", "Standing Roll Down", "soft knees. let your head go first, then roll down one bone at a time, and back up.", "breathe out to roll down, in to pause", 50, "hold a wall or chair, and roll only halfway.", "come up slowly so you don't get dizzy."),
        Exercise("belly-breath", "Belly Breathing", "on your back, knees bent, hands on your belly. let it rise under your palms.", "in for four, out for six", 90, "do it on your side or sitting up."),
        Exercise("deep-squat", "Supported Deep Squat", "feet wide, sink low with your hands together. let everything between your sit bones soften.", "breathe in and let your pelvic floor drop", 45, "sit on a low stool or a stack of books.", "skip it if you have a prolapse, or if your knees or hips hurt."),
        Exercise("seated-breath", "Seated Breathing", "sit comfortably, hands on your knees, shoulders loose.", "in for four, out for six", 90, "sit in a chair with your back supported."),
    ).associateBy { it.id }
    val exercises: Collection<Exercise> get() = list.values
    fun exercise(id: String) = list.getValue(id)
    private fun s(id: String, seconds: Int = exercise(id).seconds, rest: Int = 10, name: String? = null, breath: String? = null) = RoutineStep(exercise(id), seconds, rest, name, breath)

    private val bleed = setOf(Phase.MENSTRUAL); private val up = setOf(Phase.FOLLICULAR, Phase.OVULATORY); private val late = setOf(Phase.LUTEAL)
    val routines = listOf(
        Routine("melt", "Cramp & Back Melt", "eight slow shapes for your belly and lower back", Goal.MELT, bleed, Activity.STRETCH,
            listOf(s("cat-cow"), s("wide-child"), s("cobra"), s("seated-fold"), s("happy-baby"), s("supine-twist"), s("glute-bridge"), s("legs-up-wall"))),
        Routine("melt-short", "Five-Minute Melt", "the gentlest four, for when it's a lot", Goal.MELT, bleed, Activity.STRETCH,
            listOf(s("cat-cow"), s("wide-child"), s("knee-hug", 60), s("supine-twist"))),
        Routine("melt-long", "Slow Melt", "long holds, barely any effort", Goal.MELT, bleed, Activity.STRETCH,
            listOf(s("belly-breath"), s("cat-cow", 90), s("wide-child", 120), s("seated-fold", 90), s("happy-baby", 90), s("supine-twist", 120), s("supported-recline", 150), s("legs-up-wall", 150))),
        Routine("energy", "Energy & Strength", "a little of everything, nothing too hard", Goal.ENERGY, up, Activity.STRENGTH,
            listOf(s("march"), s("squat"), s("step-jack"), s("glute-bridge"), s("bird-dog"), s("knee-push-up"), s("reverse-lunge"), s("hip-hinge"), s("wide-child", 45)), "warm up well, and stop if anything hurts."),
        Routine("strength", "Full-Body Strength", "two slow rounds, head to toe", Goal.ENERGY, up, Activity.STRENGTH,
            listOf(s("march", 60)) + List(2) { listOf(s("squat", rest = 15), s("knee-push-up", rest = 15), s("hip-hinge", rest = 15), s("reverse-lunge", rest = 15), s("bird-dog", rest = 15), s("glute-bridge", rest = 20)) }.flatten() + listOf(s("low-lunge"), s("wide-child")), "rest longer whenever you need. pause is right there."),
        Routine("cardio", "Low-Impact Cardio", "heart up, no jumping, kind to downstairs neighbours", Goal.ENERGY, up, Activity.CARDIO,
            listOf(s("march", 60)) + List(2) { listOf(s("step-jack"), s("squat"), s("march"), s("hip-hinge")) }.flatten() + listOf(s("roll-down"))),
        Routine("walk", "Brisk Walk", "fifteen minutes, with a warm-up and a slow finish", Goal.ENERGY, up, Activity.WALK,
            listOf(s("brisk-walk", 180, 5, "Easy Pace", "let your shoulders drop"), s("brisk-walk", 540, 0), s("brisk-walk", 180, 0, "Slow Down", "longer breaths out, smaller steps"))),
        Routine("pilates", "Pilates Flow", "slow, precise work for your middle", Goal.ENERGY, up, Activity.PILATES,
            listOf(s("belly-breath", 45), s("toe-taps"), s("glute-bridge"), s("bird-dog"), s("toe-taps"), s("cobra"), s("side-bend"), s("wide-child", 45))),
        Routine("wind-down", "Gentle Wind-Down", "soft stretches for a tender, tired day", Goal.WIND_DOWN, late, Activity.YOGA,
            listOf(s("side-bend"), s("cat-cow"), s("low-lunge"), s("seated-fold"), s("knee-hug"), s("supine-twist"), s("supported-rest"))),
        Routine("restore", "Restorative Yoga", "four long rests. bring pillows", Goal.WIND_DOWN, late + bleed, Activity.YOGA,
            listOf(s("supported-recline", 240, 20), s("wide-child", 180, 20), s("legs-up-wall", 240, 20), s("supported-rest", 240, 20))),
        Routine("pelvic", "Pelvic Floor Release", "for when everything down there is clenched", Goal.WIND_DOWN, late, Activity.STRETCH,
            listOf(s("belly-breath"), s("happy-baby"), s("deep-squat"), s("wide-child"), s("supported-recline")), "this is about letting go, not squeezing. if it hurts, a pelvic health physio can help."),
        Routine("mobility", "Morning Mobility", "wake up your hips and spine", Goal.MOBILITY, late + up, Activity.STRETCH,
            listOf(s("roll-down"), s("cat-cow"), s("low-lunge"), s("side-bend"), s("deep-squat"), s("supine-twist"))),
        // Offered during pregnancy as well.
        Routine("breathe", "Quiet Breathing", "sit down for five minutes", Goal.WIND_DOWN, emptySet(), Activity.BREATHING,
            listOf(s("seated-breath", 90, 10), s("seated-breath", 90, 5, breath = "soften your jaw as you breathe out"), s("seated-breath", 100, 5, breath = "let your belly be heavy"))),
        Routine("stroll", "Easy Walk", "ten unhurried minutes", Goal.MOBILITY, emptySet(), Activity.WALK,
            listOf(s("brisk-walk", 180, 5, "Easy Pace", "let your shoulders drop"), s("brisk-walk", 300, 0, "Comfortable Pace", "slow enough to chat"), s("brisk-walk", 120, 0, "Slow Down", "longer breaths out, smaller steps"))),
    )
    fun routine(id: String): Routine? = routines.find { it.id == id }
    private val gentleOnly = listOf("breathe", "stroll")

    /** In pregnancy only breathing and easy walking are offered; anything else is for a midwife or doctor to say. */
    fun library(stage: LifeStage): List<Routine> = if (stage == LifeStage.PREGNANCY) routines.filter { it.id in gentleOnly } else routines
    fun allowed(id: String, stage: LifeStage) = library(stage).any { it.id == id }
}

private val COVERS = mapOf("melt" to "wide-child", "melt-short" to "knee-hug", "melt-long" to "legs-up-wall", "energy" to "reverse-lunge", "strength" to "squat", "cardio" to "step-jack",
    "walk" to "brisk-walk", "pilates" to "bird-dog", "wind-down" to "side-bend", "restore" to "supported-recline", "pelvic" to "happy-baby", "mobility" to "low-lunge",
    "breathe" to "seated-breath", "stroll" to "brisk-walk")

/** [lead] is the main suggestion, with [why] in plain words and a couple of [others]. */
data class Suggestion(val lead: Routine, val why: String, val others: List<Routine>)

/** Pain comes first, then phase, then something that suits any day. Null in pregnancy: we don't recommend there. */
fun suggest(phase: Phase?, pain: Int?, stage: LifeStage): Suggestion? {
    fun pick(lead: String, why: String, vararg rest: String) = Suggestion(Catalog.routine(lead)!!, why, rest.map { Catalog.routine(it)!! })
    return when {
        stage == LifeStage.PREGNANCY -> null
        (pain ?: 0) >= 7 -> pick("melt-short", "you logged strong pain today, so only the softest shapes. resting is fine too.", "breathe", "restore")
        (pain ?: 0) >= 4 -> pick("melt", "you logged some pain today. this one is made for it.", "melt-short", "restore")
        phase == Phase.MENSTRUAL -> pick("melt", "slow and close to the floor, for the first days of your cycle.", "melt-short", "melt-long")
        phase == Phase.FOLLICULAR -> pick("energy", "if your energy is coming back, this is a nice way to use it.", "cardio", "pilates")
        phase == Phase.OVULATORY -> pick("strength", "many people feel strong around now. see if you do.", "walk", "energy")
        phase == Phase.LUTEAL -> pick("wind-down", "a softer pace for the second half of your cycle.", "mobility", "pelvic")
        else -> pick("mobility", "a gentle one that suits any day.", "melt-short", "walk")
    }
}
