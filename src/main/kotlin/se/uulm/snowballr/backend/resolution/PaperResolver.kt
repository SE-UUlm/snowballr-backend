package se.uulm.snowballr.backend.resolution

import io.github.oshai.kotlinlogging.KotlinLogging
import se.uulm.snowballr.backend.matching.IPaperMatcher
import se.uulm.snowballr.backend.model.dto.paper.Paper
import se.uulm.snowballr.backend.model.dto.paper.PaperData
import se.uulm.snowballr.backend.model.fetcher.FetcherPaper
import se.uulm.snowballr.backend.model.incoming.paper.CreatePaperRequest
import se.uulm.snowballr.backend.repository.IPaperTableRepo
import java.sql.SQLException
import java.util.UUID

private val logger = KotlinLogging.logger { }

interface IPaperResolver {
    /**
     * Finds papers in the DB that match the [papers] and returns all matches.
     *
     * There are two cases for each paper in [papers]:
     * - A match was found: the paper is in the result map together with information on how it was matched.
     * - No match was found: the paper is not in the result map.
     *
     * @param T The type of [PaperData].
     * @param papers The papers that should be found in the DB.
     * @param similarityThreshold The threshold for accepting a similar paper as the same paper.
     * @param excludeIds IDs of papers that should not be considered matches.
     */
    suspend fun <T : PaperData> findPapers(
        papers: Set<T>,
        similarityThreshold: Float,
        excludeIds: Set<UUID> = emptySet(),
    ): Map<T, PaperMatch>

    /**
     * Resolves each [FetcherPaper] in [fetcherPapers] against the DB.
     *
     * If a paper exists in the DB, the metadata is merged and the resulting paper is returned. Otherwise, the paper is
     * created from the [FetcherPaper] and its DB instance is returned.
     *
     * @param fetcherPapers The papers that should be resolved.
     * @param similarityThreshold The threshold for accepting a similar paper as the same paper.
     */
    suspend fun resolvePapers(fetcherPapers: Set<FetcherPaper>, similarityThreshold: Float): ResolutionReport
}

class PaperResolver(
    private val paperRepo: IPaperTableRepo,
    private val paperMatcher: IPaperMatcher,
) : IPaperResolver {
    override suspend fun <T : PaperData> findPapers(
        papers: Set<T>,
        similarityThreshold: Float,
        excludeIds: Set<UUID>,
    ): Map<T, PaperMatch> {
        val externalIds = papers.flatMap { it.externalIds }.distinct()
        val existingPapers = if (externalIds.isEmpty()) emptyList() else paperRepo.getPapersByExternalIds(externalIds)
        val existingByExternalId = existingPapers
            .flatMap { paper -> paper.externalIds.map { it to paper } }
            .toMap()

        fun matchByExternalId(paper: T): PaperMatch? =
            paper.externalIds.firstNotNullOfOrNull { existingByExternalId[it] }
                ?.let { PaperMatch(it, MatchedBy.EXTERNAL_ID) }

        val candidatesByYear = mutableMapOf<Int, List<Paper>>()

        return papers.mapNotNull { paper ->
            val match = matchByExternalId(paper)
                ?: matchBySimilarity(paper, similarityThreshold, candidatesByYear)
            match?.let { paper to it }
        }.toMap()
    }

    override suspend fun resolvePapers(fetcherPapers: Set<FetcherPaper>, similarityThreshold: Float): ResolutionReport {
        val paperByMatch = findPapers(fetcherPapers, similarityThreshold)

        val result = mutableMapOf<FetcherPaper, ResolutionOutcome>()
        for (paper in fetcherPapers) {
            val a = paperByMatch[paper]
            if (a != null) {
                result[paper] = ResolutionOutcome.Matched(a.paper, a.matchedBy)
            } else {
                val created = createNewPaper(paper)
                result[paper] = if (created == null) ResolutionOutcome.Failed else ResolutionOutcome.Created(created)
            }
        }

        return ResolutionReport(result)
    }

    private suspend fun <T : PaperData> matchBySimilarity(
        fetcherPaper: T,
        similarityThreshold: Float,
        candidatesByYear: MutableMap<Int, List<Paper>>,
    ): PaperMatch? {
        val similarityMatch = resolveExistingPaper(fetcherPaper, similarityThreshold, candidatesByYear)
        if (similarityMatch != null) {
            return PaperMatch(similarityMatch, MatchedBy.SIMILARITY)
        }

        return null
    }

    private suspend fun <T : PaperData> resolveExistingPaper(
        paper: T,
        threshold: Float,
        candidatesByYear: MutableMap<Int, List<Paper>>,
    ): Paper? {
        val candidates = candidatesByYear.getOrPut(paper.year) {
            paperRepo.getPapersByYear(paper.year, paperMatcher.config.yearTolerance)
        }
        val match = paperMatcher.findMatch(paper, candidates, threshold)

        if (match != null) {
            mergeMetadata(match, paper)
            return match
        }

        return null
    }

    private suspend fun <T : PaperData> mergeMetadata(dbPaper: Paper, ref: T) {
        if (ref.fetcherMetadata.isEmpty()) return

        try {
            paperRepo.mergeFetcherMetadata(dbPaper.id, ref.fetcherMetadata)
        } catch (ex: SQLException) {
            logger.error(ex) {
                "Failed to merge fetcher metadata for paper ${dbPaper.id}: ${ex.message ?: "<empty>"}"
            }
        }
    }

    private suspend fun createNewPaper(ref: FetcherPaper): Paper? = try {
        paperRepo.createPaper(CreatePaperRequest.fromFetcherPaper(ref))
    } catch (ex: SQLException) {
        logger.error(ex) { "Failed to create paper for fetched paper: ${ex.message ?: "<empty>"}" }
        null
    }
}
