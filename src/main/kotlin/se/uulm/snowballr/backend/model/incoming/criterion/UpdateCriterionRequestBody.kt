package se.uulm.snowballr.backend.model.incoming.criterion

import se.uulm.snowballr.backend.model.dto.criterion.CriterionCategory

data class UpdateCriterionRequestBody(
    val tag: String,
    val name: String,
    val description: String,
    val category: CriterionCategory,
)
