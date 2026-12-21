package se.uulm.snowballr.backend.model.constraint

import jakarta.validation.Validation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import se.uulm.snowballr.backend.model.dto.paper.Author

class AuthorConstraintsTest {
    private val validator = Validation.buildDefaultValidatorFactory().validator

    @ParameterizedTest
    @CsvSource("Ada,Lovelace", "'',Lovelace", "Ada,''", "'  ',Lovelace")
    fun `When at least one name is not blank, then the author is valid`(firstName: String, lastName: String) {
        assertEquals(emptySet<Any>(), validator.validate(Author(firstName, lastName)))
    }

    @ParameterizedTest
    @CsvSource("'',''", "'  ',' '")
    fun `When both names are blank, then the author is invalid`(firstName: String, lastName: String) {
        val violations = validator.validate(Author(firstName, lastName))

        assertEquals(listOf("first name and last name must not both be blank"), violations.map { it.message })
    }

    @Test
    fun `When a name is too long, then the author is invalid`() {
        val violations = validator.validate(
            Author(
                firstName = "a".repeat(AuthorConstraints.FIRST_NAME_MAX_LENGTH + 1),
                lastName = "b".repeat(AuthorConstraints.LAST_NAME_MAX_LENGTH + 1),
            ),
        )

        assertEquals(setOf("firstName", "lastName"), violations.map { it.propertyPath.toString() }.toSet())
    }
}
