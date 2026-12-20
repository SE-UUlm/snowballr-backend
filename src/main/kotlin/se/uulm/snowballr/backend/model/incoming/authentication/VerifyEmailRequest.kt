package se.uulm.snowballr.backend.model.incoming.authentication

import jakarta.validation.constraints.NotBlank

/**
 * The verification token is a bearer credential, so it goes in the body and never in the URL, which ends up in access
 * logs.
 */
data class VerifyEmailRequest(
    @field:NotBlank
    val token: String,
)
