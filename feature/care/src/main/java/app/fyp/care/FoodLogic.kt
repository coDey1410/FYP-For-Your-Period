// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import app.fyp.core.data.LifeStage
import app.fyp.core.data.NutritionLog
import app.fyp.core.engine.Phase
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate

/* Pure food content and rotation. */

@Serializable
enum class Diet(val label: String) {
    @SerialName("everything") EVERYTHING("everything"), @SerialName("vegetarian") VEGETARIAN("vegetarian"), @SerialName("vegan") VEGAN("vegan");
    /** On an eater: whether [food] fits. Constants run from least to most restrictive. */
    fun accepts(food: Diet) = food.ordinal >= ordinal
}

@Serializable
data class Food(val name: String, val note: String, val nutrients: List<String>, val diet: Diet, /** bowl, plate, toast, snack or glass. */ val art: String)
@Serializable
data class FoodSet(val title: String, val intro: String, val foods: List<Food>)
@Serializable
data class Tea(val name: String, val note: String, val care: String)
@Serializable
data class FoodBook(val phases: Map<Phase, FoodSet>, val general: FoodSet, val pregnancy: FoodSet, val teas: List<Tea>) {
    /** Pregnancy never uses the phase sets, whatever the snapshot says. */
    fun setFor(phase: Phase?, stage: LifeStage): FoodSet = when {
        stage == LifeStage.PREGNANCY -> pregnancy
        phase == null -> general
        else -> phases[phase] ?: general
    }
    companion object { fun parse(text: String): FoodBook = Json.decodeFromString(serializer(), text) }
}

/** [count] different items that move on every day and come round to everything in [pool]. */
fun <T> rotate(pool: List<T>, date: LocalDate, count: Int): List<T> {
    if (pool.size <= count) return pool
    val start = Math.floorMod(date.toEpochDay() * count, pool.size.toLong()).toInt()
    return List(count) { pool[(start + it) % pool.size] }
}

fun foodsFor(set: FoodSet, diet: Diet, date: LocalDate, count: Int = 4): List<Food> = rotate(set.foods.filter { diet.accepts(it.diet) }, date, count)

/** One tap counter on the daily checklist. */
enum class Tally(val label: String, val hint: String, val trigger: Boolean, val get: (NutritionLog) -> Int, val set: (NutritionLog, Int) -> NutritionLog) {
    IRON("iron", "lentils, greens, meat", false, { it.iron }, { n, v -> n.copy(iron = v) }),
    MAGNESIUM("magnesium", "nuts, seeds, cocoa", false, { it.magnesium }, { n, v -> n.copy(magnesium = v) }),
    OMEGA3("omega-3", "flax, walnut, oily fish", false, { it.omega3 }, { n, v -> n.copy(omega3 = v) }),
    PROTEIN("protein", "dal, eggs, tofu, fish", false, { it.protein }, { n, v -> n.copy(protein = v) }),
    FIBER("fiber", "veg, fruit, whole grains", false, { it.fiber }, { n, v -> n.copy(fiber = v) }),
    CAFFEINE("caffeine", "coffee, chai, cola", true, { it.caffeine }, { n, v -> n.copy(caffeine = v) }),
    SALT("salty", "chips, instant noodles", true, { it.salt }, { n, v -> n.copy(salt = v) }),
    SUGAR("sweet", "sweets, fizzy drinks", true, { it.sugar }, { n, v -> n.copy(sugar = v) }),
    ALCOHOL("alcohol", "wine, beer, spirits", true, { it.alcohol }, { n, v -> n.copy(alcohol = v) });

    companion object {
        const val MAX = 20
        fun nutrients() = entries.filter { !it.trigger }
        /** Alcohol is not offered in pregnancy, or to teens. */
        fun triggers(stage: LifeStage) = entries.filter { it.trigger && (it != ALCOHOL || stage != LifeStage.PREGNANCY && stage != LifeStage.TEEN) }
    }
}
