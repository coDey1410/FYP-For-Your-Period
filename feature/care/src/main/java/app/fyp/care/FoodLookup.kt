// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import app.fyp.core.data.FypRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

sealed interface Lookup {
    data class Found(val barcode: String, val name: String, val tags: Set<String>) : Lookup
    data object NotFound : Lookup
    data object Offline : Lookup
    data object Timeout : Lookup
    /** The service answered with something unusable, or is overloaded. */
    data object Unavailable : Lookup
    data object BadBarcode : Lookup
    data object Disabled : Lookup
}

/** Tags a meal can carry. */
val MEAL_TAGS = listOf("iron", "magnesium", "omega-3", "protein", "fiber", "salty", "sweet", "caffeine", "comforting", "home-cooked", "eating out")

/** Digits only, a known length, and a correct GS1 check digit; null otherwise. */
fun cleanBarcode(input: String): String? {
    val d = input.filter { !it.isWhitespace() && it != '-' }
    if (d.length !in setOf(8, 12, 13, 14) || !d.all { it in '0'..'9' }) return null
    val sum = d.dropLast(1).reversed().mapIndexed { i, ch -> (ch - '0') * if (i % 2 == 0) 3 else 1 }.sum()
    return d.takeIf { (10 - sum % 10) % 10 == d.last() - '0' }
}

/** Reads an Open Food Facts v2 product answer. Fields are often missing and numbers sometimes arrive as strings. */
fun parseProduct(barcode: String, body: String): Lookup {
    val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return Lookup.Unavailable
    val status = (root["status"] as? JsonPrimitive)?.content
    val product = root["product"] as? JsonObject
    if (product == null) return if (status == "0") Lookup.NotFound else Lookup.Unavailable
    fun text(key: String) = (product[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
    val name = text("product_name").ifEmpty { text("product_name_en") }
    val brand = text("brands").substringBefore(',').trim()
    if (name.isEmpty() && brand.isEmpty()) return Lookup.NotFound
    val full = if (brand.isEmpty() || name.contains(brand, ignoreCase = true)) name else if (name.isEmpty()) brand else "$name, $brand"

    val nutriments = product["nutriments"] as? JsonObject
    val levels = product["nutrient_levels"] as? JsonObject
    fun per100(key: String) = (nutriments?.get("${key}_100g") as? JsonPrimitive)?.content?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    // The service's own level knows drinks from solids. Without it, fall back to the UK "high" line for solid food.
    fun high(key: String, line: Double) = (levels?.get(key) as? JsonPrimitive)?.content?.let { it == "high" } ?: ((per100(key) ?: 0.0) > line)
    val tags = buildSet {
        // Grams per 100 g. EU labelling lines for "source of": 3 g fiber; 15% of the 14 mg iron reference value.
        if ((per100("iron") ?: 0.0) >= 0.0021) add("iron")
        if ((per100("fiber") ?: 0.0) >= 3.0) add("fiber")
        if (high("salt", 1.5)) add("salty")
        if (high("sugars", 22.5)) add("sweet")
    }
    return Lookup.Found(barcode, full.take(120), tags)
}

/**
 * The only network call in the app. Sends the barcode and nothing else: no cookies, no identifiers, no cache on disk.
 */
internal class FoodLookup(private val repo: FypRepository, private val client: OkHttpClient = defaultClient, private val base: HttpUrl = BASE) {
    suspend fun find(input: String): Lookup {
        val code = cleanBarcode(input) ?: return Lookup.BadBarcode
        // Checked here as well as in the UI, so nothing can reach the network while it is off.
        if (!repo.settingsNow().foodLookupEnabled) return Lookup.Disabled
        val url = base.newBuilder().addPathSegments("api/v2/product/$code.json").addQueryParameter("fields", FIELDS).build()
        val call = client.newCall(Request.Builder().url(url).header("User-Agent", "FYP-Android/0.1").header("Accept", "application/json").build())
        return withContext(Dispatchers.IO) { call.await(code) }
    }

    private suspend fun Call.await(code: String): Lookup = suspendCancellableCoroutine { c ->
        c.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = c.resume(if (e is InterruptedIOException) Lookup.Timeout else Lookup.Offline)
            override fun onResponse(call: Call, response: Response) = c.resume(
                try { response.use { read(code, it) } } catch (e: InterruptedIOException) { Lookup.Timeout } catch (e: IOException) { Lookup.Offline })
        })
    }

    private fun read(code: String, r: Response): Lookup = when {
        r.code == 404 -> Lookup.NotFound
        !r.isSuccessful -> Lookup.Unavailable
        else -> {
            val source = r.body!!.source()
            if (source.request(MAX_BYTES + 1)) Lookup.Unavailable else parseProduct(code, source.readUtf8())
        }
    }

    companion object {
        val BASE = "https://world.openfoodfacts.org/".toHttpUrl()
        private const val FIELDS = "product_name,product_name_en,brands,nutrient_levels,nutriments"
        private const val MAX_BYTES = 512L * 1024
        private val defaultClient by lazy {
            OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS)
                .cookieJar(CookieJar.NO_COOKIES).followRedirects(false).build()
        }
    }
}
