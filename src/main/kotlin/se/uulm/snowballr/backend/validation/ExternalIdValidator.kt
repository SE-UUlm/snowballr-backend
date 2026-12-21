package se.uulm.snowballr.backend.validation

import arrow.core.EitherNel
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.zipOrAccumulate
import se.uulm.snowballr.backend.model.InvalidExternalIdFormat
import se.uulm.snowballr.backend.model.ValidationIssue
import se.uulm.snowballr.backend.model.constraint.ExternalIdConstraints
import se.uulm.snowballr.backend.model.dto.paper.ExternalIdType
import snowballr.PaperOuterClass.Paper.ExternalId

object ExternalIdValidator {
    fun validateExternalId(externalId: ExternalId): EitherNel<ValidationIssue, Unit> = either {
        zipOrAccumulate(
            { ensureValidEnumValue<ExternalIdType>(externalId.type, "External ID Type") },
            {
                ensureTextFieldValidity("value", externalId.value, ExternalIdConstraints.EXTERNAL_ID_MAX_LENGTH)
                ensureExternalIdFormatValidity(externalId.type, externalId.value.trim())
            },
        ) { _, _ -> }
    }

    /**
     * Ensures that the given external ID [value] matches the format expected for its [type], as defined by
     * [ExternalIdConstraints.matchesExpectedFormat].
     *
     * Unknown or unspecified types are ignored here since they are already covered by the enum validity check.
     *
     * @param type The raw external ID type string.
     * @param value The external ID value to check for format validity.
     */
    private fun Raise<ValidationIssue>.ensureExternalIdFormatValidity(type: String, value: String) {
        val parsedType = runCatching { enumValueOf<ExternalIdType>(type) }.getOrNull() ?: return
        ensure(ExternalIdConstraints.matchesExpectedFormat(parsedType, value)) { InvalidExternalIdFormat(type, value) }
    }
}
