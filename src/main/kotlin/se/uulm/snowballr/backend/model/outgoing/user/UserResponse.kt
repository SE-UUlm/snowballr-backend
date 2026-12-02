package se.uulm.snowballr.backend.model.outgoing.user

import se.uulm.snowballr.backend.model.dto.user.User
import se.uulm.snowballr.backend.model.dto.user.UserRole
import java.util.UUID

/**
 * Public view of a [User], safe to return for any user the caller may read.
 *
 * Deliberately leaves out [User.settings]: they hold the user's fetcher options, including API keys.
 */
data class UserResponse(
    val id: UUID,
    val email: String,
    val firstName: String,
    val lastName: String,
    val role: UserRole,
) {
    companion object {
        fun fromUser(user: User) = UserResponse(
            id = user.id,
            email = user.email,
            firstName = user.firstName,
            lastName = user.lastName,
            role = user.role,
        )
    }
}
