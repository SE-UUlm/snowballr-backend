package se.uulm.snowballr.backend.model.incoming.user

import se.uulm.snowballr.backend.model.dto.user.UserRole

data class UpdateUserRoleRequest(
    val role: UserRole,
)
