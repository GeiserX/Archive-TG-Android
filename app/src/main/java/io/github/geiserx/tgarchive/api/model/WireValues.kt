package io.github.geiserx.tgarchive.api.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalQueries
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

private fun invalid(): Nothing = throw SerializationException("Invalid archive scalar")

private fun Decoder.scalar(): JsonPrimitive {
    val value = (this as JsonDecoder).decodeJsonElement()
    return if (value is JsonPrimitive && value !== JsonNull) value else invalid()
}

// The same parser handles all B and F fields. Only display flags may widen the integer rule.
internal open class BooleanSerializer(private val display: Boolean) :
    KSerializer<Boolean> by Boolean.serializer() {
    override fun deserialize(decoder: Decoder): Boolean {
        val value = decoder.scalar()
        return when (value.content.trim().lowercase()) {
            "true", "1" -> true
            "false", "0" -> false
            else -> if (display && !value.isString) {
                (value.content.toLongOrNull() ?: invalid()) != 0L
            } else invalid()
        }
    }
}

internal object Flag : BooleanSerializer(display = false)
internal object DisplayFlag : BooleanSerializer(display = true)

internal object IntegerId : KSerializer<Long> by Long.serializer() {
    override fun deserialize(decoder: Decoder): Long = decoder.scalar().content.toLongOrNull() ?: invalid()
}

internal object IdList : KSerializer<List<Long>> by ListSerializer(IntegerId)

internal object CheckedInt : KSerializer<Int> by Int.serializer() {
    override fun deserialize(decoder: Decoder): Int = decoder.scalar().content.toIntOrNull() ?: invalid()
}

internal object OpaqueKey : KSerializer<String> by String.serializer() {
    private val integer = Regex("-?[0-9]+")

    override fun deserialize(decoder: Decoder): String {
        val value = decoder.scalar()
        return if (value.isString || integer.matches(value.content)) value.content else invalid()
    }
}

internal object Timestamp : KSerializer<Instant> {
    override val descriptor = String.serializer().descriptor
    private val compactOffset = Regex("([+-][0-9]{2})([0-9]{2})$")
    private val millisThreshold = BigDecimal("100000000000")

    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): Instant {
        val value = decoder.scalar()
        return try {
            if (value.isString) {
                val iso = value.content.replace(' ', 'T').replace(compactOffset, "$1:$2")
                val parsed = DateTimeFormatter.ISO_DATE_TIME.parse(iso)
                LocalDateTime.from(parsed).toInstant(parsed.query(TemporalQueries.offset()) ?: ZoneOffset.UTC)
            } else {
                val number = value.content.toBigDecimalOrNull() ?: invalid()
                if (number.scale() !in -30..50) invalid()
                val seconds = if (number.abs() >= millisThreshold) number.movePointLeft(3) else number
                val whole = seconds.setScale(0, RoundingMode.FLOOR)
                val nanos = (seconds - whole).movePointRight(9).toLong()
                Instant.ofEpochSecond(whole.longValueExact(), nanos)
            }
        } catch (_: DateTimeException) {
            invalid()
        } catch (_: ArithmeticException) {
            invalid()
        }
    }
}
