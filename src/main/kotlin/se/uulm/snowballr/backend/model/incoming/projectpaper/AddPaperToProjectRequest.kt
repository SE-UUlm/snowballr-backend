package se.uulm.snowballr.backend.model.incoming.projectpaper

import se.uulm.snowballr.backend.model.constraint.ProjectStage
import java.util.UUID

data class AddPaperToProjectRequest(
    val paperId: UUID,
    @field:ProjectStage
    val stage: Int,
)
