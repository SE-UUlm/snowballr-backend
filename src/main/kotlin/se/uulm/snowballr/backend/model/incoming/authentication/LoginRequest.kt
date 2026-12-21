package se.uulm.snowballr.backend.model.incoming.authentication

import jakarta.validation.constraints.NotBlank
import se.uulm.snowballr.backend.model.constraint.UserEmail

data class LoginRequest(
    @field:UserEmail
    val email: String,
    @field:NotBlank
    val password: String,
)
