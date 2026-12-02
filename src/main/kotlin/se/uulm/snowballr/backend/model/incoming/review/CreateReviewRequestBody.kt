package se.uulm.snowballr.backend.model.incoming.review

import se.uulm.snowballr.backend.model.dto.review.ReviewDecision
import java.util.UUID

data class CreateReviewRequestBody(
    val decision: ReviewDecision,
    val selectedCriteriaIds: List<UUID>,
)
