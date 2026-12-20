package se.uulm.snowballr.backend.model.incoming.authentication

import jakarta.validation.constraints.NotBlank
import se.uulm.snowballr.backend.model.constraint.UserPassword

data class ChangePasswordRequest(
    @field:NotBlank
    val oldPassword: String,
    @field:UserPassword
    val newPassword: String,
)
