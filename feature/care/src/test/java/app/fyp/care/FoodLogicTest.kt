// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import app.fyp.core.data.LifeStage
import app.fyp.core.data.NutritionLog
import app.fyp.core.engine.Phase
import com.google.zxing.BarcodeFormat
import com.google.zxing.oned.EAN13Writer
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

class FoodLogicTest {
    private val text = File("src/main/assets/care_foods.json").readText()
    private val book = FoodBook.parse(text)
    private val day = LocalDate.of(2026, 12, 20)
    private val sets = book.phases.values + book.general + book.pregnancy

    @Test fun everySetWorksForEveryDiet() {
        assertEquals(Phase.entries.toSet(), book.phases.keys)
        sets.forEach { s ->
            assertEquals(s.foods.size, s.foods.map { it.name }.toSet().size)
            Diet.entries.forEach { d -> assertTrue("${s.title} $d", s.foods.count { d.accepts(it.diet) } >= 7) }
            assertTrue(s.foods.any { it.diet == Diet.EVERYTHING })
            s.foods.forEach { f -> assertTrue(f.name, f.nutrients.all { it in setOf("iron", "magnesium", "omega-3", "protein", "fiber") }); assertTrue(f.art in setOf("bowl", "plate", "toast", "snack", "glass")) }
        }
    }
    @Test fun dietFilterIsStrict() {
        val meat = Food("x", "", emptyList(), Diet.EVERYTHING, "bowl")
        assertFalse(Diet.VEGETARIAN.accepts(Diet.EVERYTHING)); assertFalse(Diet.VEGAN.accepts(Diet.VEGETARIAN))
        assertTrue(Diet.VEGETARIAN.accepts(Diet.VEGAN)); assertTrue(Diet.EVERYTHING.accepts(meat.diet))
    }
    @Test fun noDietCultureLanguage() = listOf("calorie", "kcal", "weight", "guilt", "cheat", "skinny", "detox", "clean eating", "diet ", "burn", "slim", "!").forEach { assertFalse(it, text.contains(it, ignoreCase = true)) }
    @Test fun phaseChoice() {
        assertSame(book.phases[Phase.LUTEAL], book.setFor(Phase.LUTEAL, LifeStage.CYCLE))
        assertSame(book.general, book.setFor(null, LifeStage.CYCLE))
        assertSame(book.pregnancy, book.setFor(Phase.LUTEAL, LifeStage.PREGNANCY))
    }
    @Test fun rotationIsStablePerDayAndCoversEverything() {
        val pool = (1..14).toList()
        assertEquals(rotate(pool, day, 4), rotate(pool, day, 4))
        assertTrue(rotate(pool, day, 4).intersect(rotate(pool, day.plusDays(1), 4).toSet()).isEmpty())
        assertEquals(pool.toSet(), (0L..6).flatMap { rotate(pool, day.plusDays(it), 4) }.toSet())
        assertEquals(4, rotate(pool, LocalDate.of(1960, 1, 1), 4).toSet().size); assertEquals(listOf(1, 2), rotate(listOf(1, 2), day, 4))
    }
    @Test fun tallies() {
        Tally.entries.forEach { t -> val n = t.set(NutritionLog(day), 3); assertEquals(3, t.get(n)); assertEquals(1, Tally.entries.count { it.get(n) == 3 }) }
        assertFalse(Tally.ALCOHOL in Tally.triggers(LifeStage.PREGNANCY)); assertFalse(Tally.ALCOHOL in Tally.triggers(LifeStage.TEEN)); assertTrue(Tally.ALCOHOL in Tally.triggers(LifeStage.CYCLE))
    }

    @Test fun barcodes() {
        assertEquals("3017620422003", cleanBarcode("3017620422003")); assertEquals("3017620422003", cleanBarcode(" 3017-620422003 "))
        assertEquals("036000291452", cleanBarcode("036000291452")); assertEquals("96385074", cleanBarcode("96385074"))
        listOf("3017620422004", "123", "", "30176204220a3", "../../etc").forEach { assertNull(it, cleanBarcode(it)) }
    }
    @Test fun parsesProduct() {
        val r = parseProduct("3017620422003", """{"code":"3017620422003","product":{"brands":"Nutella,Ferrero","product_name":"Nutella","nutrient_levels":{"fat":"high","salt":"low","saturated-fat":"high","sugars":"high"},"nutriments":{"salt_100g":0.107,"sugars_100g":56.3,"energy-kcal_100g":539}},"status":1,"status_verbose":"product found"}""")
        assertEquals(Lookup.Found("3017620422003", "Nutella", setOf("sweet")), r)
    }
    @Test fun parsesStringsMissingLevelsAndBrand() {
        val r = parseProduct("1", """{"product":{"brands":"Acme, Other","product_name":"  Bran   flakes ","nutriments":{"fiber_100g":"15","iron_100g":0.008,"salt_100g":"1,9","sugars_100g":""}},"status":1}""")
        assertEquals(Lookup.Found("1", "Bran flakes, Acme", setOf("iron", "fiber", "salty")), r)
        assertEquals(emptySet<String>(), (parseProduct("1", """{"product":{"product_name":"Plain","nutriments":[],"nutrient_levels":{}},"status":1}""") as Lookup.Found).tags)
    }
    @Test fun badAnswers() {
        assertEquals(Lookup.NotFound, parseProduct("1", """{"code":"1","status":0,"status_verbose":"product not found"}"""))
        assertEquals(Lookup.NotFound, parseProduct("1", """{"product":{"product_name":""},"status":1}"""))
        listOf("", "<html>busy</html>", "[]", "null", """{"status":1}""", """{"product":"x"}""").forEach { assertEquals(it, Lookup.Unavailable, parseProduct("1", it)) }
    }

    @Test fun decodesBarcodeAtEveryCameraRotation() {
        val w = 640; val h = 240; val m = EAN13Writer().encode("3017620422003", BarcodeFormat.EAN_13, w, h)
        val image = ByteArray(w * h) { if (m.get(it % w, it / w)) 20 else 230.toByte() }
        // What a sensor mounted at each angle would deliver, with padded rows.
        for (deg in listOf(0, 90, 180, 270)) {
            val turned = uprightLuma(image, w, w, h, (360 - deg) % 360)
            val stride = turned.width + 16; val padded = ByteArray(stride * turned.height)
            for (y in 0 until turned.height) turned.data.copyInto(padded, y * stride, y * turned.width, (y + 1) * turned.width)
            val up = uprightLuma(padded, stride, turned.width, turned.height, deg)
            assertArrayEquals("$deg", image, up.data); assertEquals("3017620422003", BarcodeDecoder().decode(up))
        }
        assertNull(BarcodeDecoder().decode(Luma(ByteArray(w * h) { 120 }, w, h)))
    }
}
