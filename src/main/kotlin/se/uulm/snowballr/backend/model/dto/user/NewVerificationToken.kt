package se.uulm.snowballr.backend.model.dto.user

import java.time.OffsetDateTime

/**
 * A verification token that is not stored yet, e.g., because it is created together with its user.
 *
 * @property token The token value that is sent to the user.
 * @property expiresAt The point in time after which the token is no longer valid.
 */
data class NewVerificationToken(
    val token: String,
    val expiresAt: OffsetDateTime,
)
