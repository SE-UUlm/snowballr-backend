package se.uulm.snowballr.backend.resolution

import se.uulm.snowballr.backend.model.dto.paper.Paper

sealed interface ResolutionOutcome {
    /**
     * The input ended up with a DB entry.
     */
    sealed interface Resolved : ResolutionOutcome {
        val paper: Paper
    }

    /**
     * An existing paper was found (directly, or after a unique-key race on create).
     * [hasMetadataMergeFailed] is false when there was nothing to merge.
     */
    data class Matched(
        override val paper: Paper,
        val matchedBy: MatchedBy,
        val hasMetadataMergeFailed: Boolean = false,
    ) : Resolved

    /**
     * No existing paper; a new one was created.
     */
    data class Created(override val paper: Paper) : Resolved

    /**
     * No DB entry exists for this input. It drops out of the citation graph.
     */
    data object Failed : ResolutionOutcome
}
