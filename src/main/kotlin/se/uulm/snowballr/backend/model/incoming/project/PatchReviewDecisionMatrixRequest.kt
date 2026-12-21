package se.uulm.snowballr.backend.model.incoming.project

import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import jakarta.validation.Valid
import se.uulm.snowballr.backend.model.constraint.NumberOfReviewers
import se.uulm.snowballr.backend.model.dto.project.DecisionMatrixPattern
import se.uulm.snowballr.backend.model.dto.project.ReviewDecisionMatrix

/**
 * Partial update of a project's [ReviewDecisionMatrix], part of [PatchProjectSettingsRequest]. An omitted field is
 * left unchanged, an explicit `null` is rejected.
 */
data class PatchReviewDecisionMatrixRequest(
    @JsonSetter(nulls = Nulls.FAIL)
    @field:NumberOfReviewers
    val numberOfReviewers: Int? = null,
    @JsonSetter(nulls = Nulls.FAIL)
    @field:Valid
    val patterns: List<DecisionMatrixPattern>? = null,
) {
    /**
     * The full matrix after applying this patch to [matrix], keeping every omitted field.
     */
    fun toReviewDecisionMatrix(matrix: ReviewDecisionMatrix) = ReviewDecisionMatrix(
        numberOfReviewers = numberOfReviewers ?: matrix.numberOfReviewers,
        patterns = patterns ?: matrix.patterns,
    )
}
