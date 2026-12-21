package se.uulm.snowballr.backend.model.dto.paper

import io.swagger.v3.oas.annotations.media.Schema
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import se.uulm.snowballr.backend.model.constraint.ExternalIdFormat
import se.uulm.snowballr.backend.model.constraint.ExternalIdValue

@Serializable
@ExternalIdFormat
data class ExternalId(
    @SerialName("type")
    val type: ExternalIdType,
    @SerialName("value")
    @field:ExternalIdValue
    @field:Schema(description = "Must match the format of the type, e.g. `10.1000/xyz123` for a DOI.")
    val value: String,
)

/**
 * Returns this [ExternalId] with its value trimmed and converted to the [canonical case][ExternalIdType.canonicalCase]
 * of its [type][ExternalId.type]. Two external IDs referring to the same entity are equal after normalization.
 */
fun ExternalId.normalized(): ExternalId {
    val trimmed = value.trim()
    val cased = when (type.canonicalCase) {
        CanonicalCase.AS_IS -> trimmed
        CanonicalCase.LOWER -> trimmed.lowercase()
        CanonicalCase.UPPER -> trimmed.uppercase()
    }
    return copy(value = cased)
}
