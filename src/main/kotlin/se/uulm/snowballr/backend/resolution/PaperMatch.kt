package se.uulm.snowballr.backend.resolution

import se.uulm.snowballr.backend.model.dto.paper.Paper

/**
 * Represents a match of a paper and how it's matched stored as [MatchedBy].
 */
data class PaperMatch(
    val paper: Paper,
    val matchedBy: MatchedBy,
)
