package se.uulm.snowballr.backend.model.incoming.project

import se.uulm.snowballr.backend.model.constraint.ProjectName

/**
 * The REST body for replacing a project's own data. The status and the settings are not part of it, they have their
 * own intent endpoints.
 */
data class UpdateProjectDataRequest(
    @field:ProjectName
    val name: String,
)
