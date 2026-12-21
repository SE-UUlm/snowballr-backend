package se.uulm.snowballr.backend.model.incoming.invitation

import se.uulm.snowballr.backend.model.constraint.UserEmail

data class InviteUserRequest(
    @field:UserEmail
    val userEmail: String,
)
