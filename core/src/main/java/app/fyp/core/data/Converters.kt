// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.data

import androidx.room.TypeConverter
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.time.LocalDate

object DateSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

class Converters {
    @TypeConverter fun dateToLong(d: LocalDate?): Long? = d?.toEpochDay()
    @TypeConverter fun longToDate(v: Long?): LocalDate? = v?.let(LocalDate::ofEpochDay)
    @TypeConverter fun areasToText(v: Set<PainArea>): String = v.joinToString(",") { it.name }
    @TypeConverter fun textToAreas(v: String): Set<PainArea> = v.split(",").filter { it.isNotEmpty() }.mapNotNull { n -> PainArea.entries.find { it.name == n } }.toSet()
    @TypeConverter fun mapToText(v: Map<String, Int>): String = Json.encodeToString(v)
    @TypeConverter fun textToMap(v: String): Map<String, Int> = Json.decodeFromString(v)
    @TypeConverter fun setToText(v: Set<String>): String = Json.encodeToString(v)
    @TypeConverter fun textToSet(v: String): Set<String> = Json.decodeFromString(v)
}
