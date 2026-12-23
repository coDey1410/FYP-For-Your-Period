// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.engine

import java.time.LocalDate
import kotlin.math.exp

enum class CervicalFluid { DRY, STICKY, CREAMY, WATERY, EGG_WHITE }

/** The biomarkers of one day. [bbtCenti] is hundredths of a degree Celsius. */
data class FertilitySign(
    val date: LocalDate,
    val bbtCenti: Int? = null,
    /** Test line intensity divided by control line intensity. */
    val lhRatio: Float? = null,
    val fluid: CervicalFluid? = null,
    val manualOvulation: Boolean = false,
)

data class BbtShift(val coverlineCenti: Int, val ovulation: LocalDate, val confirmedOn: LocalDate)

object Fertility {
    /** An LH test line at least as dark as the control line reads as a surge. */
    const val LH_SURGE = 1.0f

    /**
     * Three-over-six rule: three readings in a row above the highest of the previous six, the third by at
     * least 0.20 °C. Ovulation is placed the day before the first high reading.
     */
    fun bbtShift(signs: List<FertilitySign>): BbtShift? {
        val temps = signs.filter { it.bbtCenti != null }.sortedBy { it.date }
        for (i in 6..temps.size - 3) {
            // Large gaps make the baseline meaningless.
            if (temps[i + 2].date.toEpochDay() - temps[i - 6].date.toEpochDay() > 14) continue
            val base = temps.subList(i - 6, i).maxOf { it.bbtCenti!! }
            val high = temps.subList(i, i + 3)
            if (high.all { it.bbtCenti!! > base } && high.last().bbtCenti!! >= base + 20)
                return BbtShift(base + 5, high.first().date.minusDays(1), high.last().date)
        }
        return null
    }

    /** Best evidence of ovulation within one cycle's signs. Order: manual, temperature, LH, cervical fluid. */
    fun ovulation(signs: List<FertilitySign>): Ovulation? {
        val sorted = signs.sortedBy { it.date }
        sorted.lastOrNull { it.manualOvulation }?.let { return Ovulation(it.date, OvulationSource.MANUAL) }
        bbtShift(sorted)?.let { return Ovulation(it.ovulation, OvulationSource.BBT) }
        // Ovulation usually follows the first surge reading by about a day.
        sorted.firstOrNull { (it.lhRatio ?: 0f) >= LH_SURGE }?.let { return Ovulation(it.date.plusDays(1), OvulationSource.LH) }
        // Peak day: last fertile-quality fluid, confirmed by three drier days after it.
        val fluid = sorted.filter { it.fluid != null }
        val peak = fluid.lastOrNull { it.fluid!! >= CervicalFluid.WATERY } ?: return null
        val after = fluid.filter { it.date > peak.date }
        return if (after.size >= 3) Ovulation(peak.date, OvulationSource.CERVICAL_FLUID) else null
    }

    /** Finds at most one ovulation in each logged cycle. */
    fun ovulations(periods: List<Period>, signs: List<FertilitySign>): List<Ovulation> {
        val starts = periods.map { it.start }.sorted()
        return starts.mapIndexedNotNull { i, start ->
            val next = starts.getOrNull(i + 1)
            ovulation(signs.filter { it.date >= start && (next == null || it.date < next) })
        }
    }

    /**
     * Rough chance of conception from intercourse on a day, relative to ovulation (0 = ovulation day).
     * Population averages after Wilcox et al. 1995. An indicator only.
     */
    fun conceptionChance(daysFromOvulation: Int): Double = when (daysFromOvulation) {
        -5 -> 0.10; -4 -> 0.16; -3 -> 0.14; -2 -> 0.27; -1 -> 0.31; 0 -> 0.33; else -> 0.01
    }
}

/** Illustrative relative hormone levels, 0..1 each. A teaching curve, not a measurement. */
data class Hormones(val estrogen: Float, val progesterone: Float, val lh: Float, val fsh: Float)

object HormoneCurve {
    fun at(day: Float, cycleLength: Int, ovulationDay: Int): Hormones {
        // Stretch each half onto a 14 + 14 day template so long and short cycles keep the same shape.
        val t = if (day <= ovulationDay) day / ovulationDay * 14f
            else 14f + (day - ovulationDay) / (cycleLength - ovulationDay).coerceAtLeast(1) * 14f
        fun bell(center: Float, width: Float) = exp(-((t - center) * (t - center)) / (2 * width * width))
        return Hormones(
            (0.12f + 0.85f * bell(12.5f, 2.4f) + 0.5f * bell(21f, 3.4f)).coerceIn(0f, 1f),
            (0.05f + 0.88f * bell(21.5f, 3.3f)).coerceIn(0f, 1f),
            (0.08f + 0.9f * bell(13.5f, 0.9f)).coerceIn(0f, 1f),
            (0.14f + 0.22f * bell(3f, 2.5f) + 0.38f * bell(13.5f, 1f) + 0.12f * bell(28f, 2f)).coerceIn(0f, 1f),
        )
    }
}
