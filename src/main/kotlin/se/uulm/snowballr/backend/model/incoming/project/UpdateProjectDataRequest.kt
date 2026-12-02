package se.uulm.snowballr.backend.model.incoming.project

/**
 * The REST body for replacing a project's own data. The status and the settings are not part of it, they have their
 * own intent endpoints.
 */
data class UpdateProjectDataRequest(
    val name: String,
)
