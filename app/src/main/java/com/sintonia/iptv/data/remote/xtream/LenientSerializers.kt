package com.sintonia.iptv.data.remote.xtream

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

object LenientIntSerializer : KSerializer<Int> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientInt", PrimitiveKind.INT)

    override fun serialize(encoder: Encoder, value: Int) = encoder.encodeInt(value)

    override fun deserialize(decoder: Decoder): Int {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeInt()
        val element = jsonDecoder.decodeJsonElement()
        return element.asLenientInt()
    }
}

object LenientLongSerializer : KSerializer<Long> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientLong", PrimitiveKind.LONG)

    override fun serialize(encoder: Encoder, value: Long) = encoder.encodeLong(value)

    override fun deserialize(decoder: Decoder): Long {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeLong()
        val element = jsonDecoder.decodeJsonElement()
        return element.asLenientLong()
    }
}

object LenientDoubleSerializer : KSerializer<Double> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientDouble", PrimitiveKind.DOUBLE)

    override fun serialize(encoder: Encoder, value: Double) = encoder.encodeDouble(value)

    override fun deserialize(decoder: Decoder): Double {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeDouble()
        val element = jsonDecoder.decodeJsonElement()
        return element.asLenientDouble()
    }
}

object LenientStringSerializer : KSerializer<String> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientString", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value)

    override fun deserialize(decoder: Decoder): String {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeString()
        return jsonDecoder.decodeJsonElement().asLenientString()
    }
}

object LenientStringListSerializer : KSerializer<List<String>> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientStringList", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: List<String>) {
        encoder.encodeString(value.joinToString(","))
    }

    override fun deserialize(decoder: Decoder): List<String> {
        val jsonDecoder = decoder as? JsonDecoder ?: return emptyList()
        return when (val el = jsonDecoder.decodeJsonElement()) {
            is JsonArray -> el.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }
            is JsonPrimitive -> el.contentOrNull?.takeIf(String::isNotBlank)?.let { listOf(it) } ?: emptyList()
            else -> emptyList()
        }
    }
}

fun JsonElement?.asLenientInt(default: Int = 0): Int {
    val prim = this as? JsonPrimitive ?: return default
    if (prim is JsonNull) return default
    prim.intOrNull?.let { return it }
    prim.doubleOrNull?.let { return it.toInt() }
    prim.booleanOrNull?.let { return if (it) 1 else 0 }
    return prim.contentOrNull?.trim()?.toDoubleOrNull()?.toInt() ?: default
}

fun JsonElement?.asLenientLong(default: Long = 0L): Long {
    val prim = this as? JsonPrimitive ?: return default
    if (prim is JsonNull) return default
    prim.longOrNull?.let { return it }
    prim.doubleOrNull?.let { return it.toLong() }
    return prim.contentOrNull?.trim()?.toDoubleOrNull()?.toLong() ?: default
}

fun JsonElement?.asLenientDouble(default: Double = 0.0): Double {
    val prim = this as? JsonPrimitive ?: return default
    if (prim is JsonNull) return default
    prim.doubleOrNull?.let { return it }
    return prim.contentOrNull?.trim()?.replace(',', '.')?.toDoubleOrNull() ?: default
}

fun JsonElement?.asLenientString(default: String = ""): String {
    val prim = this as? JsonPrimitive ?: return default
    if (prim is JsonNull) return default
    return prim.contentOrNull ?: default
}
