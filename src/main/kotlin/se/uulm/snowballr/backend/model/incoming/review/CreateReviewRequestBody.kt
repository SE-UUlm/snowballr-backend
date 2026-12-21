package se.uulm.snowballr.backend.model.incoming.review

import io.swagger.v3.oas.annotations.media.ArraySchema
import org.hibernate.validator.constraints.UniqueElements
import se.uulm.snowballr.backend.model.dto.review.ReviewDecision
import java.util.UUID

data class CreateReviewRequestBody(
    val decision: ReviewDecision,
    @field:UniqueElements
    @field:ArraySchema(uniqueItems = true)
    val selectedCriteriaIds: List<UUID>,
)
