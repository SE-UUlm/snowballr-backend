package se.uulm.snowballr.backend.model.incoming.project

import se.uulm.snowballr.backend.model.constraint.ProjectName

data class CreateProjectRequest(
    @field:ProjectName
    val name: String,
)
