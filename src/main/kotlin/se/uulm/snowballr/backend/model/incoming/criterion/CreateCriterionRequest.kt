package se.uulm.snowballr.backend.model.incoming.criterion

import se.uulm.snowballr.backend.model.constraint.CriterionDescription
import se.uulm.snowballr.backend.model.constraint.CriterionName
import se.uulm.snowballr.backend.model.constraint.CriterionTag
import se.uulm.snowballr.backend.model.dto.criterion.CriterionCategory
import java.util.UUID

data class CreateCriterionRequest(
    @field:CriterionTag
    val tag: String,
    @field:CriterionName
    val name: String,
    @field:CriterionDescription
    val description: String,
    val category: CriterionCategory,
    val projectId: UUID?,
)
