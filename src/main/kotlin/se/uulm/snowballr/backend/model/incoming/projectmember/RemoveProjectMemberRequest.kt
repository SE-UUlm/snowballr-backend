package se.uulm.snowballr.backend.model.incoming.projectmember

import se.uulm.snowballr.backend.model.constraint.UserEmail

/**
 * Keyed by email, not user ID, because pending invitees have no user ID yet. The email goes in the body, not the URL,
 * so it stays out of access logs.
 */
data class RemoveProjectMemberRequest(
    @field:UserEmail
    val email: String,
)
