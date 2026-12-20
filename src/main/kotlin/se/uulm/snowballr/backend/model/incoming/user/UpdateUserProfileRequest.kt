package se.uulm.snowballr.backend.model.incoming.user

import se.uulm.snowballr.backend.model.constraint.UserFirstName
import se.uulm.snowballr.backend.model.constraint.UserLastName

/**
 * The REST body for replacing a user's profile. Role, email and status are not part of it: the role has its own
 * intent route, and the email and status are not exposed.
 */
data class UpdateUserProfileRequest(
    @field:UserFirstName
    val firstName: String,
    @field:UserLastName
    val lastName: String,
)
