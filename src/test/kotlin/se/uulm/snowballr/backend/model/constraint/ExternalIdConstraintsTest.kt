package se.uulm.snowballr.backend.model.constraint

import jakarta.validation.Valid
import jakarta.validation.Validation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import se.uulm.snowballr.backend.model.dto.paper.ExternalId
import se.uulm.snowballr.backend.model.dto.paper.ExternalIdType

class ExternalIdConstraintsTest {
    private val validator = Validation.buildDefaultValidatorFactory().validator

    private fun violatedPaths(externalId: ExternalId) =
        validator.validate(externalId).map { it.propertyPath.toString() to it.message }

    @Nested
    inner class Value {
        @ParameterizedTest
        @ValueSource(strings = ["10.1000/xyz123", "  10.1000/xyz123  "])
        fun `When the value matches the format of its type, then the external ID is valid`(value: String) {
            assertEquals(emptyList<Any>(), violatedPaths(ExternalId(ExternalIdType.DOI, value)))
        }

        @Test
        fun `When the value does not match the format of its type, then it is reported on the value`() {
            assertEquals(
                listOf("value" to "does not match the format of the external ID type"),
                violatedPaths(ExternalId(ExternalIdType.DOI, "not-a-doi")),
            )
        }

        @ParameterizedTest
        @ValueSource(strings = ["", "   "])
        fun `When the value is blank, then only its blankness is reported`(value: String) {
            val violations = violatedPaths(ExternalId(ExternalIdType.DOI, value))

            assertEquals(listOf("value"), violations.map { it.first }.distinct())
            assertEquals(false, violations.any { it.second.contains("format") })
        }

        @Test
        fun `When the value is too long, then only its length is reported`() {
            val value = "10.1000/" + "x".repeat(ExternalIdConstraints.EXTERNAL_ID_MAX_LENGTH)

            val violations = violatedPaths(ExternalId(ExternalIdType.DOI, value))

            assertEquals(1, violations.size)
            assertEquals("value", violations.single().first)
        }
    }

    @Nested
    inner class UniqueTypes {
        private inner class Holder(
            @field:Valid
            @field:UniqueExternalIdTypes
            val externalIds: List<ExternalId>,
        )

        private val doi = ExternalId(ExternalIdType.DOI, "10.1000/xyz123")
        private val arxiv = ExternalId(ExternalIdType.ARXIV, "2101.00001")

        @Test
        fun `When every type occurs at most once, then the list is valid`() {
            assertEquals(emptySet<Any>(), validator.validate(Holder(listOf(doi, arxiv))))
        }

        @Test
        fun `When a type occurs more than once, then the list is invalid and names the type`() {
            val violations = validator.validate(Holder(listOf(doi, arxiv, doi.copy(value = "10.1000/abc"))))

            assertEquals(
                listOf("must contain at most one external ID per type, but contains several of: DOI"),
                violations.map { it.message },
            )
        }
    }
}
