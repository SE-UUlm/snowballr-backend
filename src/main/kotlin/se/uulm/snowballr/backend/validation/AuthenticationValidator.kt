package se.uulm.snowballr.backend.validation

import arrow.core.EitherNel
import arrow.core.left
import arrow.core.raise.either
import arrow.core.raise.zipOrAccumulate
import arrow.core.right
import arrow.core.toNonEmptyListOrNull
import se.uulm.snowballr.backend.model.InvalidPassword
import se.uulm.snowballr.backend.model.ValidationIssue
import se.uulm.snowballr.backend.model.constraint.UserConstraints
import snowballr.Authentication

/**
 * A validator for [Authentication] related requests.
 */
object AuthenticationValidator {
    fun validateRegisterRequest(request: Authentication.RegisterRequest): EitherNel<ValidationIssue, Unit> = either {
        val result1 = either {
            zipOrAccumulate(
                { ensureEmailValidity(request.email) },
                { ensureFirstNameValidity(request.firstName) },
                { ensureLastNameValidity(request.lastName) },
            ) { _, _, _ -> }
        }

        val result2 = ensurePasswordValidity(request.password)

        return EitherNel.zipOrAccumulate(result1, result2) { _, _ -> }
    }

    fun validateVerifyEmailRequest(request: Authentication.VerifyEmailRequest): EitherNel<ValidationIssue, Unit> =
        either {
            ensureFieldNonBlank("token", request.token)
        }.toEitherNel()

    fun validateLoginRequest(request: Authentication.LoginRequest): EitherNel<ValidationIssue, Unit> = either {
        ensureEmailValidity(request.email)
        ensureFieldNonBlank("password", request.password)
    }.toEitherNel()

    fun validateChangePasswordRequest(
        request: Authentication.PasswordChangeRequest,
    ): EitherNel<ValidationIssue, Unit> = either {
        val result1 = either {
            ensureFieldNonBlank("old_password", request.oldPassword)
        }.toEitherNel()

        val result2 = ensurePasswordValidity(request.newPassword)
        return EitherNel.zipOrAccumulate(result1, result2) { _, _ -> }
    }

    /**
     * Ensures that the provided password meets the required complexity criteria.
     *
     * It checks the conditions set in [UserConstraints.passwordViolations].
     *
     * @param password The password to validate.
     * @return An [arrow.core.Either] containing either the validation issues or a success indication.
     */
    private fun ensurePasswordValidity(password: String): EitherNel<ValidationIssue, Unit> =
        UserConstraints.passwordViolations(password)
            .map { InvalidPassword(password, it) }
            .toNonEmptyListOrNull()
            ?.left()
            ?: Unit.right()
}
