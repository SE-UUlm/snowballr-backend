package se.uulm.snowballr.backend.model.outgoing.project

import se.uulm.snowballr.backend.model.dto.project.ProjectSettings
import se.uulm.snowballr.backend.model.dto.project.ReviewDecisionMatrix
import se.uulm.snowballr.backend.model.dto.project.SnowballingType
import se.uulm.snowballr.backend.model.fetcher.FetcherMap

/**
 * Settings of a project.
 *
 * [fetchers] holds the fetcher options, which may include API keys.
 */
data class ProjectSettingsResponse(
    val similarityThreshold: Float,
    val snowballingType: SnowballingType,
    val reviewMaybeAllowed: Boolean,
    val reviewDecisionMatrix: ReviewDecisionMatrix,
    val fetchers: FetcherMap,
) {
    companion object {
        fun fromProjectSettings(settings: ProjectSettings) = ProjectSettingsResponse(
            similarityThreshold = settings.similarityThreshold,
            snowballingType = settings.snowballingType,
            reviewMaybeAllowed = settings.reviewMaybeAllowed,
            reviewDecisionMatrix = settings.reviewDecisionMatrix,
            fetchers = settings.fetchers,
        )
    }
}
