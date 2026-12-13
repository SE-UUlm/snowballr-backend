package se.uulm.snowballr.backend.resolution

import se.uulm.snowballr.backend.model.dto.paper.Paper
import se.uulm.snowballr.backend.model.fetcher.FetcherPaper

data class ResolutionReport(
    val outcomes: Map<FetcherPaper, ResolutionOutcome>,
) {
    val papers: Set<Paper>
        get() = outcomes.values.filterIsInstance<ResolutionOutcome.Resolved>().mapTo(mutableSetOf()) { it.paper }

    val matchedByExternalId: Int
        get() = outcomes.values.count { it is ResolutionOutcome.Matched && it.matchedBy == MatchedBy.EXTERNAL_ID }
    val matchedBySimilarity: Int
        get() = outcomes.values.count { it is ResolutionOutcome.Matched && it.matchedBy == MatchedBy.SIMILARITY }
    val created: Int get() = outcomes.values.count { it is ResolutionOutcome.Created }
    val failed: Int get() = outcomes.values.count { it is ResolutionOutcome.Failed }
    val metadataMergeFailures: Int
        get() = outcomes.values.count { it is ResolutionOutcome.Matched && it.hasMetadataMergeFailed }
}
