package se.uulm.snowballr.backend.fetcher

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import se.uulm.snowballr.backend.matching.IPaperMatcher
import se.uulm.snowballr.backend.model.dto.paper.Paper
import se.uulm.snowballr.backend.model.dto.paper.toFetcherPaper
import se.uulm.snowballr.backend.model.dto.project.SnowballingType
import se.uulm.snowballr.backend.model.exception.FetcherException
import se.uulm.snowballr.backend.model.fetcher.FetcherEnqueueJob
import se.uulm.snowballr.backend.model.fetcher.FetcherMap
import se.uulm.snowballr.backend.model.fetcher.FetcherPaper
import se.uulm.snowballr.backend.model.fetcher.FetcherProcessingJob
import se.uulm.snowballr.backend.model.fetcher.FetchingDirection
import se.uulm.snowballr.backend.model.fetcher.FetchingResults
import se.uulm.snowballr.backend.model.fetcher.PaperCreationResults
import se.uulm.snowballr.backend.model.incoming.paper.CreatePaperRequest
import se.uulm.snowballr.backend.repository.IPaperTableRepo
import se.uulm.snowballr.backend.repository.IProjectTableRepo
import se.uulm.snowballr.backend.repository.association.ICitationTableRepo
import se.uulm.snowballr.backend.repository.association.IProjectPaperTableRepo
import se.uulm.snowballr.backend.repository.isUniqueConstraintViolation
import java.sql.SQLException
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.time.Duration

private val logger = KotlinLogging.logger { }

/** Placeholder for values that are undefined because their divisor is zero. */
private const val NOT_AVAILABLE = "n/a"

/**
 * Formats the processing times of a fetcher job for the debug log.
 *
 * Each stage is listed with its time and its share of the total time, followed by the total time and the time per
 * paper. The shares are not available if the total time is zero, and the time per paper is not available if no
 * papers were processed.
 *
 * @param stageTimes The processing stages in order, each with its time in milliseconds.
 * @param paperCount The number of papers processed in the job.
 */
@Suppress("MagicNumber")
private fun formatProcessingTimes(stageTimes: List<Pair<String, Long>>, paperCount: Int): String {
    val totalMs = stageTimes.sumOf { (_, time) -> time }
    fun share(time: Long) = if (totalMs == 0L) NOT_AVAILABLE else "${(time * 1000.0 / totalMs).roundToInt() / 10.0}%"
    val perPaper = if (paperCount == 0) NOT_AVAILABLE else "${(totalMs * 100.0 / paperCount).roundToInt() / 100.0}"

    val stageLines = stageTimes.joinToString("\n") { (stage, time) ->
        "  - ${"$stage:".padEnd(9)} ${time.toString().padStart(6)} ms - ${share(time).padStart(5)}"
    }
    return "Processing Times:\n$stageLines\n  total: $totalMs ms / $paperCount papers - $perPaper ms/paper"
}

interface IFetcherOrchestrator {
    /**
     * Start the fetcher orchestrator.
     *
     * An instance of [IFetcherOrchestrator] can only be started once and cannot be restarted again.
     *
     * @throws IllegalStateException if the fetcher orchestrator already is running or has been stopped before.
     */
    fun start()

    /**
     * Stop the fetcher orchestrator.
     */
    fun stop()

    /**
     * Enqueue a job to the fetcher orchestrator.
     *
     * @throws IllegalStateException if the fetcher orchestrator is not running.
     */
    suspend fun enqueue(job: FetcherEnqueueJob)
}

@Suppress("LongParameterList", "TooManyFunctions")
class FetcherOrchestrator(
    private val fetcherManager: IFetcherManager,
    private val projectRepo: IProjectTableRepo,
    private val paperRepo: IPaperTableRepo,
    private val citationRepo: ICitationTableRepo,
    private val projectPaperRepo: IProjectPaperTableRepo,
    private val paperMatcher: IPaperMatcher,
    private val fetchRetries: Int,
    private val fetchRetryDelay: Duration,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : IFetcherOrchestrator {
    init {
        require(fetchRetries >= 0) { "Number of fetch retries must not be negative" }
        require(!fetchRetryDelay.isNegative()) { "Fetch retry delay must not be negative" }
    }

    private val queue = Channel<FetcherProcessingJob>(Channel.UNLIMITED)

    // Use supervisor job so that jobs can fail without cancelling the entire scope
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    private var isStarted = false

    @OptIn(DelicateCoroutinesApi::class)
    override fun start() {
        check(!isStarted) { "Orchestrator is already running" }
        check(!queue.isClosedForSend) { "Orchestrator has been closed" }

        isStarted = true
        scope.launch {
            for (job in queue) {
                @Suppress("TooGenericExceptionCaught")
                try {
                    processJob(job)
                } catch (e: Exception) {
                    logger.error(e) { "Failed to process job: ${e.message ?: "<empty>"}" }
                }
            }
        }

        logger.info { "Fetcher Orchestrator started" }
    }

    override fun stop() {
        scope.cancel()
        queue.close()
        isStarted = false

        logger.info { "Fetcher Orchestrator stopped" }
    }

    override suspend fun enqueue(job: FetcherEnqueueJob) {
        check(isStarted) { "Orchestrator has not been started yet" }

        val project = projectRepo.getProjectById(job.projectPaper.projectId).getOrThrow()

        if (project.settings.fetchers.isEmpty()) {
            logger.warn { "No fetchers configured for project '${job.projectPaper.projectId}'." }
            return
        }

        paperRepo.ensurePaperExists(job.projectPaper.paperId)

        val processingJob = FetcherProcessingJob(
            projectId = project.id,
            fetchers = project.settings.fetchers,
            snowballingType = project.settings.snowballingType,
            targetStage = job.projectPaper.stage + 1,
            paperId = job.projectPaper.paperId,
            triggeringUserId = job.triggeringUserId,
            similarityThreshold = project.settings.similarityThreshold,
        )

        val result = queue.trySend(processingJob)

        if (result.isSuccess) {
            logger.info {
                "Successfully enqueued job for paper ${job.projectPaper.id} in stage ${job.projectPaper.stage}"
            }
        } else {
            logger.error { "Failed to enqueue job for paper ${job.projectPaper.id} in stage ${job.projectPaper.stage}" }
        }
    }

    private suspend fun processJob(job: FetcherProcessingJob) {
        logger.info { "Starting fetcher processing job for paper ${job.paperId}" }

        val paper = paperRepo.getPaperById(job.paperId).getOrThrow()

        val (fetchingResults, fetchingTime) = measureTime { runFetching(job, paper) }

        val (dedupResults, dedupTime) = measureTime { runDeduplication(fetchingResults, job) }

        val (creationResults, creationTime) = measureTime { runPaperCreation(dedupResults, job) }

        val (_, citationTime) = measureTime { runPaperCitation(job.paperId, creationResults) }

        val (_, addingTime) = measureTime { runAddingPapersToProject(job) }

        logger.info { "Finished fetcher processing job for paper ${job.paperId}" }
        logger.debug {
            formatProcessingTimes(
                stageTimes = listOf(
                    "fetching" to fetchingTime,
                    "dedup" to dedupTime,
                    "creation" to creationTime,
                    "citation" to citationTime,
                    "adding" to addingTime,
                ),
                paperCount = creationResults.allRefs.size,
            )
        }
    }

    /**
     * Runs the fetching part of the job processing.
     *
     * Based on the snowballing type papers that are referenced either forward, backward, or from both directions are
     * fetched by calling the [fetcherManager].
     */
    private suspend fun runFetching(job: FetcherProcessingJob, paper: Paper): FetchingResults {
        val backwardReferences = if (job.snowballingType.isBackwardOrBoth) {
            fetch(job.fetchers, paper, FetchingDirection.BACKWARD)
        } else {
            emptySet()
        }

        val forwardReferences = if (job.snowballingType.isForwardOrBoth) {
            fetch(job.fetchers, paper, FetchingDirection.FORWARD)
        } else {
            emptySet()
        }

        return FetchingResults(backwardReferences, forwardReferences)
    }

    /**
     * Calls the [fetcherManager] to fetch papers according to the passed [direction] for each fetcher in [fetchers].
     *
     * If a [FetcherException] is thrown by one of the fetchers, the call is retried up to [fetchRetries] times with an
     * exponentially growing delay starting at [fetchRetryDelay]. If all attempts fail, the last exception is logged and
     * the fetcher is skipped.
     */
    private suspend fun fetch(fetchers: FetcherMap, paper: Paper, direction: FetchingDirection): Set<FetcherPaper> {
        val fetchCall = when (direction) {
            FetchingDirection.BACKWARD -> fetcherManager::fetchBackwardReferences
            FetchingDirection.FORWARD -> fetcherManager::fetchForwardReferences
        }

        val set = mutableSetOf<FetcherPaper>()

        for ((fetcher, options) in fetchers) {
            try {
                val fetchedPapers = withFetchRetries(fetcher, direction) {
                    fetchCall.invoke(fetcher, paper.toFetcherPaper(), options)
                }
                set += fetchedPapers
            } catch (ex: FetcherException) {
                logger.error(ex) {
                    "Failed to fetch ${direction.displayName} with fetcher '$fetcher' after ${fetchRetries + 1} " +
                        "attempt(s): ${ex.message ?: "<empty>"}"
                }
            }
        }
        logger.info {
            "Fetched ${set.size} ${direction.displayName} referenced papers from ${fetchers.size} fetcher(s) for " +
                "paper ${paper.id}"
        }

        return set
    }

    /**
     * Runs [block] and retries it up to [fetchRetries] times if it throws a [FetcherException]. The delay between two
     * attempts starts at [fetchRetryDelay] and doubles after each retry.
     *
     * @throws FetcherException if the last attempt fails.
     */
    private suspend fun <T> withFetchRetries(
        fetcher: String,
        direction: FetchingDirection,
        block: suspend () -> T,
    ): T {
        var retryDelay = fetchRetryDelay
        repeat(fetchRetries) { retry ->
            try {
                return block()
            } catch (ex: FetcherException) {
                logger.warn {
                    "Fetching ${direction.displayName} with fetcher '$fetcher' failed, retrying in $retryDelay " +
                        "(retry ${retry + 1}/$fetchRetries): ${ex.message ?: "<empty>"}"
                }
            }
            delay(retryDelay)
            retryDelay *= 2
        }
        return block()
    }

    /**
     * Deduplicates the results from the fetching part of the processing job.
     */
    private fun runDeduplication(results: FetchingResults, job: FetcherProcessingJob): FetchingResults {
        val dedupedBackward = paperMatcher.deduplicatePapers(results.backwardRefs, job.similarityThreshold)
        val dedupedForward = paperMatcher.deduplicatePapers(results.forwardRefs, job.similarityThreshold)

        val dedupResults = FetchingResults(dedupedBackward, dedupedForward)

        if (results.allRefs.size != dedupResults.allRefs.size) {
            logger.info {
                "Deduplicated fetching results (Backward: ${dedupedBackward.size}/${results.backwardRefs.size}; " +
                    "Forward: ${dedupedForward.size}/${results.forwardRefs.size})"
            }
        }

        return dedupResults
    }

    /**
     * Runs the paper creation part of the job processing.
     *
     * For both sets in [results] the paper data is stored in the DB if not already existent.
     */
    private suspend fun runPaperCreation(results: FetchingResults, job: FetcherProcessingJob): PaperCreationResults {
        val createdBackwardRefs = createRefs(results.backwardRefs, job.similarityThreshold)
        logger.info { "Created ${createdBackwardRefs.size} backward referenced papers" }
        val createdForwardRefs = createRefs(results.forwardRefs, job.similarityThreshold)
        logger.info { "Created ${createdForwardRefs.size} forward referenced papers" }

        return PaperCreationResults(createdBackwardRefs, createdForwardRefs)
    }

    /**
     * Resolves each [FetcherPaper] in [refs] against the DB:
     * 1. External-ID fast path — if an exact match exists, merge metadata and reuse it.
     * 2. Year-filtered similarity fallback — if a similar paper is found, merge metadata and reuse it.
     * 3. No match — create a new paper.
     */
    private suspend fun createRefs(refs: Set<FetcherPaper>, threshold: Float): Set<Paper> {
        val result = mutableSetOf<Paper>()
        val candidatesByYear = mutableMapOf<Int, List<Paper>>()

        for (ref in refs) {
            val paper = resolveByExternalIds(ref)
                ?: resolveExistingPaper(ref, threshold, candidatesByYear)
                ?: createNewPaper(ref)

            if (paper != null) result += paper
        }
        return result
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

    /**
     * Resolves a paper by the external IDs of [ref].
     */
    private suspend fun resolveByExternalIds(ref: FetcherPaper): Paper? {
        if (ref.externalIds.isEmpty()) return null

        val existingPapers = paperRepo.getPapersByExternalIds(ref.externalIds)
            .sortedBy { it.createdAt }

        if (existingPapers.isEmpty()) return null

        if (existingPapers.size > 1) {
            logger.error {
                "External IDs of fetcher paper (${ref.externalIds}) refer to many existing papers: " +
                    "$existingPapers"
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

    private suspend fun createNewPaper(ref: FetcherPaper): Paper? = try {
        paperRepo.createPaper(CreatePaperRequest.fromFetcherPaper(ref))
    } catch (ex: SQLException) {
        logger.error(ex) { "Failed to create paper for fetched paper: ${ex.message ?: "<empty>"}" }
        null
    }

    /**
     * Runs the citation part of the job processing.
     *
     * For both sets in [creationResults] citation entries are added for the origin paper with the passed [paperId] and
     * the reference in one of the sets.
     */
    private suspend fun runPaperCitation(paperId: UUID, creationResults: PaperCreationResults) {
        createCitation(paperId, creationResults.backwardRefs, FetchingDirection.BACKWARD)
        createCitation(paperId, creationResults.forwardRefs, FetchingDirection.FORWARD)
    }

    /**
     * Creates a citation entry for the paper with the passed [paperId] and each reference in [refs] according to the
     * [direction].
     *
     * If a citation entry already exists for a combination, nothing happens as this means the connection between both
     * papers already exists (no-op).
     */
    private suspend fun createCitation(paperId: UUID, refs: Set<Paper>, direction: FetchingDirection) {
        val citeCall = when (direction) {
            FetchingDirection.BACKWARD -> citationRepo::addBackwardReferencedPaper
            FetchingDirection.FORWARD -> citationRepo::addForwardReferencedPaper
        }
        val refName = "${direction.displayName} reference"

        var addedCitations = 0
        for (ref in refs) {
            try {
                citeCall.invoke(paperId, ref.id)
                addedCitations++
            } catch (ex: SQLException) {
                // A unique constraint violation is okay (no-op)
                if (!ex.isUniqueConstraintViolation()) {
                    logger.error(ex) {
                        "Failed to create $refName between paper $paperId and reference ${ref.id}: " +
                            (ex.message ?: "<empty>")
                    }
                }
            }
        }

        logger.info { "Added $addedCitations ${refName}s for paper $paperId" }
    }

    /**
     * Runs the part of the job processing in which the created papers are added to the project.
     *
     * All referenced papers are added to the target stage in the project, if not already added. If the maximum stage of
     * the project is below the target stage, it will be increased. A paper that has already been added to the project
     * is a reference of a paper in an earlier stage.
     */
    private suspend fun runAddingPapersToProject(job: FetcherProcessingJob) {
        val allReferencedIds = getAllReferencedPaperIdsOfPaperById(job.paperId, job.snowballingType)

        val filteredReferencedIds = mutableListOf<UUID>()
        for (id in allReferencedIds) {
            val doesAlreadyExist = projectPaperRepo.doesProjectPaperExist(job.projectId, id)
            if (doesAlreadyExist) {
                logger.debug {
                    "Skipping paper $id because it is already added to the project"
                }
                continue
            }

            filteredReferencedIds += id
        }

        logger.debug {
            "Adding ${filteredReferencedIds.size}/${allReferencedIds.size} papers to project ${job.projectId}"
        }

        if (filteredReferencedIds.isNotEmpty()) {
            projectRepo.updateMaxStageIfExceeded(job.projectId, job.targetStage)
        }

        for (id in filteredReferencedIds) {
            try {
                projectPaperRepo.addPaperToProject(job.projectId, id, job.targetStage, job.triggeringUserId)
            } catch (ex: SQLException) {
                logger.error(ex) {
                    "Failed to add paper $id to project ${job.projectId} in stage ${job.targetStage}: " +
                        (ex.message ?: "<empty>")
                }
            }
        }
    }

    private suspend fun getAllReferencedPaperIdsOfPaperById(paperId: UUID, type: SnowballingType): Set<UUID> {
        val referencedIds = mutableSetOf<UUID>()

        if (type.isBackwardOrBoth) {
            referencedIds += citationRepo.getBackwardsReferencedPaperIdsOfPaperById(paperId)
        }
        if (type.isForwardOrBoth) {
            referencedIds += citationRepo.getForwardReferencedPaperIdsOfPaperById(paperId)
        }

        return referencedIds
    }

    private suspend fun <T> measureTime(block: suspend () -> T): Pair<T, Long> {
        val start = System.currentTimeMillis()
        val result = block()
        return result to System.currentTimeMillis() - start
    }
}
