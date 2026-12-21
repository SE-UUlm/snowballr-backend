package se.uulm.snowballr.backend.model.constraint

import jakarta.validation.Constraint
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.Payload
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import se.uulm.snowballr.backend.model.InvalidPassword
import kotlin.reflect.KClass

object UserConstraints {
    const val FIRST_NAME_MAX_LENGTH = 100
    const val LAST_NAME_MAX_LENGTH = 100
    const val INVITATION_QUERY_MIN_LENGTH = 3
    const val INVITATION_QUERY_MAX_LENGTH = 200

    // Password
    const val PASSWORD_MIN_NUMBER_LOWERCASE_LETTERS = 2
    const val PASSWORD_MIN_NUMBER_UPPERCASE_LETTERS = 2
    const val PASSWORD_MIN_NUMBER_DIGITS = 2
    const val PASSWORD_MIN_NUMBER_SPECIAL_CHARS = 2
    const val PASSWORD_MIN_LENGTH = 8
    val SPECIAL_CHAR_REGEX = Regex("[" + Regex.escape("#$%&@^`~.,:;\"'/|_-<>*+!?={[()]}ß") + "]")

    /** Every password rule [password] breaks; an empty list means the password is valid. */
    fun passwordViolations(password: String): List<InvalidPassword.Reason> = buildList {
        if (password.length < PASSWORD_MIN_LENGTH) add(InvalidPassword.Reason.TOO_SHORT)
        if (password.count { it.isLowerCase() } < PASSWORD_MIN_NUMBER_LOWERCASE_LETTERS) {
            add(InvalidPassword.Reason.NOT_ENOUGH_LOWERCASE_CHARS)
        }
        if (password.count { it.isUpperCase() } < PASSWORD_MIN_NUMBER_UPPERCASE_LETTERS) {
            add(InvalidPassword.Reason.NOT_ENOUGH_UPPERCASE_CHARS)
        }
        if (password.count { it.isDigit() } < PASSWORD_MIN_NUMBER_DIGITS) add(InvalidPassword.Reason.NOT_ENOUGH_DIGITS)
        if (password.count { SPECIAL_CHAR_REGEX.containsMatchIn(it.toString()) } < PASSWORD_MIN_NUMBER_SPECIAL_CHARS) {
            add(InvalidPassword.Reason.NOT_ENOUGH_SPECIAL_CHARS)
        }
    }
}

@NotBlank
@Size(min = 1, max = UserConstraints.FIRST_NAME_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class UserFirstName(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@NotBlank
@Size(min = 1, max = UserConstraints.LAST_NAME_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class UserLastName(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@NotBlank
@Email
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class UserEmail(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@Size(min = UserConstraints.PASSWORD_MIN_LENGTH)
@Constraint(validatedBy = [UserPasswordValidator::class])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class UserPassword(
    val message: String = "does not meet the password policy",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

class UserPasswordValidator : ConstraintValidator<UserPassword, String> {
    override fun isValid(value: String?, context: ConstraintValidatorContext): Boolean {
        if (value == null) return true // null is @NotNull's job, by convention
        val reasons = UserConstraints.passwordViolations(value)
            .filterNot { it == InvalidPassword.Reason.TOO_SHORT } // @Size already reports this

        if (reasons.isEmpty()) return true

        context.disableDefaultConstraintViolation()
        reasons.forEach { context.buildConstraintViolationWithTemplate(it.message).addConstraintViolation() }
        return false
    }
}

@NotBlank
@Size(min = UserConstraints.INVITATION_QUERY_MIN_LENGTH, max = UserConstraints.INVITATION_QUERY_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.RUNTIME)
annotation class UserInvitationQuery(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)
