package se.uulm.snowballr.backend.model.constraint

import jakarta.validation.Constraint
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.Payload
import jakarta.validation.constraints.Size
import se.uulm.snowballr.backend.model.dto.paper.Author
import se.uulm.snowballr.backend.model.dto.paper.isNotBlank
import kotlin.reflect.KClass

object AuthorConstraints {
    const val FIRST_NAME_MAX_LENGTH = 100
    const val LAST_NAME_MAX_LENGTH = 100
}

/**
 * Either name may be blank, as long as the other is not: see [AuthorNotBlank].
 */
@Size(max = AuthorConstraints.FIRST_NAME_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class AuthorFirstName(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

/**
 * Either name may be blank, as long as the other is not: see [AuthorNotBlank].
 */
@Size(max = AuthorConstraints.LAST_NAME_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class AuthorLastName(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

/**
 * An [Author] needs a first or a last name: one of them may be blank, e.g. for an organization as author, but not
 * both.
 */
@Constraint(validatedBy = [AuthorNotBlankValidator::class])
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class AuthorNotBlank(
    val message: String = "first name and last name must not both be blank",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

class AuthorNotBlankValidator : ConstraintValidator<AuthorNotBlank, Author> {
    // null is @NotNull's job, by convention
    override fun isValid(value: Author?, context: ConstraintValidatorContext): Boolean =
        value == null || value.isNotBlank()
}
