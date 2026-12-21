package se.uulm.snowballr.backend.model.incoming.project

import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import jakarta.validation.Valid
import se.uulm.snowballr.backend.model.constraint.SimilarityThreshold
import se.uulm.snowballr.backend.model.dto.project.ProjectField
import se.uulm.snowballr.backend.model.dto.project.SnowballingType
import se.uulm.snowballr.backend.model.fetcher.FetcherMap

/**
 * Partial update of a project's settings, the body of `PATCH /projects/{projectId}/settings`.
 *
 * Every setting is optional: an omitted setting is left unchanged. The same holds inside [reviewDecisionMatrix].
 * An explicit `null` is rejected rather than treated as omitted, since no setting can be cleared.
 */
data class PatchProjectSettingsRequest(
    @JsonSetter(nulls = Nulls.FAIL)
    @field:SimilarityThreshold
    val similarityThreshold: Float? = null,
    @JsonSetter(nulls = Nulls.FAIL)
    val snowballingType: SnowballingType? = null,
    @JsonSetter(nulls = Nulls.FAIL)
    val reviewMaybeAllowed: Boolean? = null,
    @JsonSetter(nulls = Nulls.FAIL)
    val fetchers: FetcherMap? = null,
    @JsonSetter(nulls = Nulls.FAIL)
    @field:Valid
    val reviewDecisionMatrix: PatchReviewDecisionMatrixRequest? = null,
) {
    /**
     * The settings fields this patch changes, i.e. the ones present in the request.
     */
    fun toProjectFields(): Set<ProjectField> = buildSet {
        if (similarityThreshold != null) add(ProjectField.SIMILARITY_THRESHOLD)
        if (snowballingType != null) add(ProjectField.SNOWBALLING_TYPE)
        if (reviewMaybeAllowed != null) add(ProjectField.REVIEW_MAYBE_ALLOWED)
        if (fetchers != null) add(ProjectField.FETCHERS)
        if (reviewDecisionMatrix?.numberOfReviewers != null) add(ProjectField.NUMBER_OF_REVIEWERS)
        if (reviewDecisionMatrix?.patterns != null) add(ProjectField.DECISION_MATRIX_PATTERNS)
    }

    /**
     * The full settings after applying this patch to [settings]: every setting present in the request replaces the one
     * in [settings], every omitted setting is kept.
     */
    fun toUpdateProjectSettingRequest(settings: UpdateProjectSettingRequest) = UpdateProjectSettingRequest(
        similarityThreshold = similarityThreshold ?: settings.similarityThreshold,
        snowballingType = snowballingType ?: settings.snowballingType,
        reviewMaybeAllowed = reviewMaybeAllowed ?: settings.reviewMaybeAllowed,
        fetchers = fetchers ?: settings.fetchers,
        reviewDecisionMatrix = reviewDecisionMatrix?.toReviewDecisionMatrix(settings.reviewDecisionMatrix)
            ?: settings.reviewDecisionMatrix,
    )
}
