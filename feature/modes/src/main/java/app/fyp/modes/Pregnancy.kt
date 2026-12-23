// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.modes

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** How far along, counted from the first day of the last period as clinics do. */
data class Pregnancy(val lmp: LocalDate, val today: LocalDate) {
    val days: Int = ChronoUnit.DAYS.between(lmp, today).toInt()
    val week: Int get() = days / 7
    val day: Int get() = days % 7
    val due: LocalDate get() = dueFrom(lmp)
    val daysToGo: Int get() = LENGTH - days
    val progress: Float get() = (days / LENGTH.toFloat()).coerceIn(0f, 1f)

    companion object {
        const val LENGTH = 280
        /** Far enough past the due date that something needs updating. */
        private const val LONGEST = 43 * 7
        fun dueFrom(lmp: LocalDate): LocalDate = lmp.plusDays(LENGTH.toLong())
        fun lmpFrom(due: LocalDate): LocalDate = due.minusDays(LENGTH.toLong())
        /** Why a date can't be right, or null when it is plausible. */
        fun problem(lmp: LocalDate, today: LocalDate): String? = when {
            lmp > today -> "that would put the start of your last period in the future"
            ChronoUnit.DAYS.between(lmp, today) > LONGEST -> "that would be more than 43 weeks. could the date be off?"
            else -> null
        }
    }
}

data class WeekNote(val baby: String, val you: String)

/** Short, cautious notes for weeks 4 to 41. Sizes are rounded averages; not clinician-reviewed. */
object WeekNotes {
    val weeks = 4..41
    fun at(week: Int): WeekNote? = notes[week]
    private val notes: Map<Int, WeekNote> = listOf(
        WeekNote("a tiny cluster of cells is settling into the lining of the womb.", "a missed period is often the first sign. feeling nothing at all is common too."),
        WeekNote("the beginnings of the brain, spine and heart are forming.", "tiredness and tender breasts often start around now."),
        WeekNote("the early heart is starting to beat, though a scan may not pick it up yet.", "nausea can come at any hour. small, plain snacks help some people."),
        WeekNote("about a centimetre long. small buds are turning into arms and legs.", "needing to pee more is common."),
        WeekNote("around 1.5 cm. fingers and toes are beginning to take shape.", "smells may feel stronger than usual."),
        WeekNote("around 2 cm. eyes, mouth and tongue are forming.", "moods can swing with hormones and tiredness. be gentle with yourself."),
        WeekNote("around 3 cm. the tiny ears and joints are taking shape.", "if you haven't had a first appointment yet, it's a good time to ask for one."),
        WeekNote("around 4 cm. bones are beginning to harden.", "clothes may feel snug, often from bloating more than bump."),
        WeekNote("around 5 cm. organs are in place and will keep growing from here.", "a first scan is often offered between about 11 and 14 weeks."),
        WeekNote("around 7 cm from head to bottom.", "for many people, nausea starts to ease in the coming weeks."),
        WeekNote("around 8.5 cm. swallowing begins with little sips of fluid.", "energy often creeps back about now."),
        WeekNote("around 10 cm. hearing is starting to develop.", "a blocked nose or bleeding gums can be part of pregnancy too."),
        WeekNote("around 11.5 cm. the muscles of the face can move.", "first flutters are usually felt between about 16 and 24 weeks."),
        WeekNote("around 12 cm. fingerprints are forming.", "a side-lying position with a pillow between your knees can feel good."),
        WeekNote("around 14 cm. there's a lot of moving about, even if you can't feel it yet.", "a mid-pregnancy scan is often offered between about 18 and 21 weeks."),
        WeekNote("around 15 cm. adult teeth are forming behind the first set.", "aches at the sides of your belly are common. strong or lasting pain is worth a call."),
        WeekNote("around 25 cm, now measured from head to heel.", "halfway, give or take."),
        WeekNote("around 27 cm. fine, soft hair covers the skin.", "heartburn may show up. smaller meals can help."),
        WeekNote("around 28 cm. taste and touch are developing.", "backache is common as your balance shifts."),
        WeekNote("around 29 cm. the lungs are practising, without air yet.", "swollen ankles are common. sudden swelling of face or hands needs a call the same day."),
        WeekNote("around 30 cm. movements may be easier to notice.", "if you haven't felt any movement by 24 weeks, tell your midwife or doctor."),
        WeekNote("around 35 cm. sudden sounds may bring a wriggle.", "a glucose test may be offered in the next few weeks."),
        WeekNote("around 36 cm. the eyelids begin to open.", "sleep may get trickier. naps count."),
        WeekNote("around 37 cm. there may be regular quiet and busy times.", "you're getting to know a pattern of movement that is your baby's own."),
        WeekNote("around 38 cm and about 1 kg.", "the last third begins. appointments often become more frequent."),
        WeekNote("around 39 cm. kicks can feel surprisingly strong.", "feeling breathless on the stairs is common. being breathless at rest is worth a call."),
        WeekNote("around 40 cm. the eyes can start to focus.", "practice tightenings, often called braxton hicks, may come and go."),
        WeekNote("around 41 cm. there's more filling out than lengthening from here.", "a good week to write down questions for your next appointment."),
        WeekNote("around 42 cm. some babies are head-down by now, and others take their time.", "movements shouldn't slow down as birth gets closer. if they do, call."),
        WeekNote("around 44 cm. the bones of the head stay soft for birth.", "resting with your feet up may ease heavy legs."),
        WeekNote("around 45 cm and about 2 kg.", "you could start gathering a bag for the birth, a bit at a time."),
        WeekNote("around 46 cm. space is tighter, but movement carries on as before.", "it helps to have your maternity unit's number saved."),
        WeekNote("around 47 cm. many babies are head-down by about now.", "your team can check the baby's position and talk through options."),
        WeekNote("around 48 cm. from 37 weeks, birth isn't usually considered premature.", "labour can begin any time in the coming weeks."),
        WeekNote("around 49 cm. the last layers of fat are building up.", "a sticky, jelly-like discharge can be an early sign that things are shifting."),
        WeekNote("around 50 cm. lungs and brain are still maturing.", "rest when you can, and eat what appeals."),
        WeekNote("ready when ready. a due date is an estimate, and few babies arrive exactly on it.", "going past the date is common. your team will talk through what's next."),
        WeekNote("still growing, still cosy.", "extra checks are often offered now, and you may be asked about starting labour."),
    ).mapIndexed { i, n -> i + 4 to n }.toMap()
}
