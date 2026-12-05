package se.uulm.snowballr.backend.resolution

import io.github.oshai.kotlinlogging.KotlinLogging
import se.uulm.snowballr.backend.matching.IPaperMatcher
import se.uulm.snowballr.backend.model.dto.paper.Paper
import se.uulm.snowballr.backend.model.fetcher.FetcherPaper
import se.uulm.snowballr.backend.model.incoming.paper.CreatePaperRequest
import se.uulm.snowballr.backend.repository.IPaperTableRepo
import java.sql.SQLException

private val logger = KotlinLogging.logger { }

interface IPaperResolver {
    /**
     * Resolves each [FetcherPaper] in [fetcherPapers] against the DB.
     *
     * If a paper exists in the DB, the metadata is merged and the resulting paper is returned. Otherwise, the paper is
     * created from the [FetcherPaper] and its DB instance is returned.
     *
     * @param fetcherPapers The papers that should be resolved.
     * @param similarityThreshold The threshold for accepting a similar paper as the same paper.
     */
    suspend fun resolvePapers(fetcherPapers: Set<FetcherPaper>, similarityThreshold: Float): Set<Paper>
}

class PaperResolver(
    private val paperRepo: IPaperTableRepo,
    private val paperMatcher: IPaperMatcher,
) : IPaperResolver {
    override suspend fun resolvePapers(fetcherPapers: Set<FetcherPaper>, similarityThreshold: Float): Set<Paper> {
        val candidatesByYear = mutableMapOf<Int, List<Paper>>()
        val papers = fetcherPapers.mapNotNull { paper -> resolvePaper(paper, similarityThreshold, candidatesByYear) }
        return papers.toSet()
    }

    /**
     * Resolves a [FetcherPaper] against the DB:
     * 1. External-ID fast path - if an exact match exists, merge metadata and reuse it.
     * 2. Year-filtered similarity fallback - if a similar paper is found, merge metadata and reuse it.
     * 3. No match - create a new paper.
     */
    private suspend fun resolvePaper(
        fetcherPaper: FetcherPaper,
        similarityThreshold: Float,
        candidatesByYear: MutableMap<Int, List<Paper>>,
    ): Paper? {
        val paper = resolveByExternalIds(fetcherPaper)
            ?: resolveExistingPaper(fetcherPaper, similarityThreshold, candidatesByYear)
            ?: createNewPaper(fetcherPaper)

        return paper
    }

    private suspend fun resolveByExternalIds(ref: FetcherPaper): Paper? {
        if (ref.externalIds.isEmpty()) return null

        val existingPapers = paperRepo.getPapersByExternalIds(ref.externalIds)
            .sortedBy { it.createdAt }

        if (existingPapers.isEmpty()) return null

        if (existingPapers.size > 1) {
            logger.error {
                "External IDs of fetcher paper (${ref.externalIds}) refer to many existing papers: $existingPapers"
            }
        }

        val paper = existingPapers.first()
        mergeMetadata(paper, ref)
        return paper
    }

    private suspend fun mergeMetadata(dbPaper: Paper, ref: FetcherPaper) {
        if (ref.fetcherMetadata.isEmpty()) return

        try {
            paperRepo.mergeFetcherMetadata(dbPaper.id, ref.fetcherMetadata)
        } catch (ex: SQLException) {
            logger.error(ex) {
                "Failed to merge fetcher metadata for paper ${dbPaper.id}: ${ex.message ?: "<empty>"}"
            }
        }
    }

    private suspend fun resolveExistingPaper(
        ref: FetcherPaper,
        threshold: Float,
        candidatesByYear: MutableMap<Int, List<Paper>>,
    ): Paper? {
        val candidates = candidatesByYear.getOrPut(ref.year) {
            paperRepo.getPapersByYear(ref.year, paperMatcher.config.yearTolerance)
        }
        val match = paperMatcher.findMatch(ref, candidates, threshold)

        if (match != null) {
            mergeMetadata(match, ref)
            return match
        }

        return null
    }

    private suspend fun createNewPaper(ref: FetcherPaper): Paper? = try {
        paperRepo.createPaper(CreatePaperRequest.fromFetcherPaper(ref))
    } catch (ex: SQLException) {
        logger.error(ex) { "Failed to create paper for fetched paper: ${ex.message ?: "<empty>"}" }
        null
    }
}
