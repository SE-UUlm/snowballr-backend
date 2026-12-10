package se.uulm.snowballr.backend.model.outgoing.criterion

import se.uulm.snowballr.backend.model.dto.criterion.Criterion
import se.uulm.snowballr.backend.model.dto.criterion.CriterionCategory
import java.util.UUID

/**
 * API view of a [Criterion], with the same fields as the gRPC criterion.
 */
data class CriterionResponse(
    val id: UUID,
    val tag: String,
    val name: String,
    val description: String,
    val category: CriterionCategory,
) {
    companion object {
        fun fromCriterion(criterion: Criterion) = CriterionResponse(
            id = criterion.id,
            tag = criterion.tag,
            name = criterion.name,
            description = criterion.description,
            category = criterion.category,
        )
    }
}
