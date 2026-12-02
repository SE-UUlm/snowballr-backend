package se.uulm.snowballr.backend.model.incoming.user

/**
 * The REST body for replacing a user's profile. Role, email and status are not part of it: the role has its own
 * intent route, and the email and status are not exposed.
 */
data class UpdateUserProfileRequest(
    val firstName: String,
    val lastName: String,
)
