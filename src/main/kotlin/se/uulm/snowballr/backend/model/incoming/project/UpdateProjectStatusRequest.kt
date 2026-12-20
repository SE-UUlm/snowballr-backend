package se.uulm.snowballr.backend.model.incoming.project

import se.uulm.snowballr.backend.model.dto.project.ProjectStatus

/**
 * The REST body for changing a project's status, e.g. to archive or unarchive it. Which changes are allowed is decided
 * by the service.
 */
data class UpdateProjectStatusRequest(
    val status: ProjectStatus,
)
