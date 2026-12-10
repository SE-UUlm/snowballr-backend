package se.uulm.snowballr.backend.fetcher.orchestrator

import io.mockk.coEvery
import io.mockk.coJustRun
import io.mockk.coVerify
import io.mockk.every
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import se.uulm.snowballr.backend.DataBuilder
import se.uulm.snowballr.backend.TestSpecificException
import se.uulm.snowballr.backend.fetcher.FetcherOrchestrator
import se.uulm.snowballr.backend.model.dto.paper.ExternalId
import se.uulm.snowballr.backend.model.dto.paper.ExternalIdType
import se.uulm.snowballr.backend.model.dto.paper.toFetcherPaper
import se.uulm.snowballr.backend.model.dto.project.Project
import se.uulm.snowballr.backend.model.dto.project.SnowballingType
import se.uulm.snowballr.backend.model.exception.FetcherException
import se.uulm.snowballr.backend.model.exception.notfound.FetcherNotFoundException
import se.uulm.snowballr.backend.model.fetcher.FetcherEnqueueJob
import se.uulm.snowballr.backend.model.incoming.paper.CreatePaperRequest
import java.sql.SQLException
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class FetcherOrchestratorProcessJobTest : FetcherOrchestratorTest() {
    private val exampleFetchers = mapOf(
        "foo" to mapOf(
            "fooOp1" to "true",
            "fooOp2" to "10",
        ),
        "bar" to mapOf(
            "barOp1" to "xyz",
        ),
    )

    companion object {
        @JvmStatic
        fun exampleExternalIds() = listOf(
            emptyList(),
            listOf(DataBuilder.createExampleExternalId()),
        )
    }

    /**
     * Calls [FetcherOrchestrator.enqueue] with mocked values.
     */
    private suspend fun FetcherOrchestrator.enqueueTestJob(job: FetcherEnqueueJob, project: Project) {
        coEvery { projectRepoMock.getProjectById(job.projectPaper.projectId) } returns Result.success(project)
        coJustRun { paperRepoMock.ensurePaperExists(job.projectPaper.paperId) }

        this.enqueue(job)
    }

    @Test
    fun `When retrieving the origin paper fails, then no fetching is attempted`() =
        runOrchestratorTest { orchestrator ->
            val job = DataBuilder.createExampleFetcherEnqueueJob()
            val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)

            coEvery {
                paperRepoMock.getPaperById(job.projectPaper.paperId)
            } returns Result.failure(TestSpecificException())

            orchestrator.enqueueTestJob(job, project)

            assertFetchingFailure()
        }

    @Test
    fun `When a job fails, then the next job is still processed`() = runOrchestratorTest { orchestrator ->
        val failingJob = DataBuilder.createExampleFetcherEnqueueJob()
        val succeedingJob = DataBuilder.createExampleFetcherEnqueueJob()
        val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)

        coEvery {
            paperRepoMock.getPaperById(failingJob.projectPaper.paperId)
        } returns Result.failure(TestSpecificException())

        // succeeding job proceeds at least to fetching
        val paper = DataBuilder.createExamplePaper(id = succeedingJob.projectPaper.paperId)
        coEvery { paperRepoMock.getPaperById(succeedingJob.projectPaper.paperId) } returns Result.success(paper)
        coEvery { fetcherManagerMock.fetchBackwardReferences(any(), any(), any()) } returns emptySet()
        coEvery { fetcherManagerMock.fetchForwardReferences(any(), any(), any()) } returns emptySet()

        orchestrator.enqueueTestJob(failingJob, project)
        orchestrator.enqueueTestJob(succeedingJob, project)

        coVerify(atLeast = 1) { paperRepoMock.getPaperById(succeedingJob.projectPaper.paperId) }
    }

    @Nested
    inner class RunFetching {
        @ParameterizedTest
        @EnumSource(SnowballingType::class)
        fun `When fetching fails for all fetchers, then no papers are created or added`(type: SnowballingType) =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val fetcherName = "test"
                val project = DataBuilder.createExampleProject(
                    snowballingType = type,
                    fetchers = mapOf(fetcherName to emptyMap()),
                )
                val paper = DataBuilder.createExamplePaper()
                val fetcherPaper = paper.toFetcherPaper()

                coEvery { paperRepoMock.getPaperById(job.projectPaper.paperId) } returns Result.success(paper)
                if (type.isBackwardOrBoth) {
                    coEvery {
                        fetcherManagerMock.fetchBackwardReferences(fetcherName, fetcherPaper, emptyMap())
                    } throws FetcherException("backward fetching failed")
                }
                if (type.isForwardOrBoth) {
                    coEvery {
                        fetcherManagerMock.fetchForwardReferences(fetcherName, fetcherPaper, emptyMap())
                    } throws FetcherException("forward fetching failed")
                }

                orchestrator.enqueueTestJob(job, project)
                advanceUntilIdle()

                if (type == SnowballingType.FORWARD) {
                    coVerify(exactly = 0) { fetcherManagerMock.fetchBackwardReferences(any(), any(), any()) }
                }
                if (type == SnowballingType.BACKWARD) {
                    coVerify(exactly = 0) { fetcherManagerMock.fetchForwardReferences(any(), any(), any()) }
                }
                assertPaperCreationFailure()
            }

        @ParameterizedTest
        @EnumSource(SnowballingType::class)
        fun `When fetching fails for one fetcher, then other fetchers still produce results`(type: SnowballingType) =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val fetcher1Name = "test1"
                val fetcher2Name = "test2"
                val project = DataBuilder.createExampleProject(
                    snowballingType = type,
                    fetchers = mapOf(
                        fetcher1Name to emptyMap(),
                        fetcher2Name to emptyMap(),
                    ),
                )
                val paper = DataBuilder.createExamplePaper()
                val fetcherPaper = paper.toFetcherPaper()
                val externalId = DataBuilder.createExampleExternalId()
                val fetchedPaper = DataBuilder.createExampleFetcherPaper(externalIds = listOf(externalId))

                coEvery { paperRepoMock.getPaperById(job.projectPaper.paperId) } returns Result.success(paper)
                if (type.isBackwardOrBoth) {
                    coEvery {
                        fetcherManagerMock.fetchBackwardReferences(fetcher1Name, fetcherPaper, emptyMap())
                    } throws FetcherException("backward fetching failed")
                    coEvery {
                        fetcherManagerMock.fetchBackwardReferences(fetcher2Name, fetcherPaper, emptyMap())
                    } returns setOf(fetchedPaper)
                }
                if (type.isForwardOrBoth) {
                    coEvery {
                        fetcherManagerMock.fetchForwardReferences(fetcher1Name, fetcherPaper, emptyMap())
                    } throws FetcherException("forward fetching failed")
                    coEvery {
                        fetcherManagerMock.fetchForwardReferences(fetcher2Name, fetcherPaper, emptyMap())
                    } returns setOf(fetchedPaper)
                }

                // Deduplication passes through; stop at paper creation via externalId lookup
                every { paperMatcherMock.deduplicatePapers(any(), any()) } answers { firstArg() }
                coEvery {
                    paperRepoMock.getPapersByExternalIds(fetchedPaper.externalIds)
                } throws TestSpecificException()

                orchestrator.enqueueTestJob(job, project)
                advanceUntilIdle()

                if (type == SnowballingType.FORWARD) {
                    coVerify(exactly = 0) { fetcherManagerMock.fetchBackwardReferences(any(), any(), any()) }
                }
                if (type == SnowballingType.BACKWARD) {
                    coVerify(exactly = 0) { fetcherManagerMock.fetchForwardReferences(any(), any(), any()) }
                }
                assertPaperCreationFailure()
            }
    }

    @Nested
    inner class FetchRetries {
        private val fetcherName = "test"
        private val project = DataBuilder.createExampleProject(
            snowballingType = SnowballingType.BACKWARD,
            fetchers = mapOf(fetcherName to emptyMap()),
        )

        @Test
        fun `When fetching fails temporarily, then it is retried with growing delay and the result is used`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val paper = DataBuilder.createExamplePaper()
                val fetcherPaper = paper.toFetcherPaper()
                val fetchedPaper = DataBuilder.createExampleFetcherPaper()

                coEvery { paperRepoMock.getPaperById(job.projectPaper.paperId) } returns Result.success(paper)
                coEvery {
                    fetcherManagerMock.fetchBackwardReferences(fetcherName, fetcherPaper, emptyMap())
                } throws FetcherException("first failure") andThenThrows
                    FetcherException("second failure") andThen setOf(fetchedPaper)

                // Stop processing after deduplication
                every {
                    paperMatcherMock.deduplicatePapers(setOf(fetchedPaper), any())
                } throws TestSpecificException()

                val startTime = currentTime
                orchestrator.enqueueTestJob(job, project)
                advanceUntilIdle()

                coVerify(exactly = 3) { fetcherManagerMock.fetchBackwardReferences(any(), any(), any()) }
                coVerify(exactly = 1) { paperMatcherMock.deduplicatePapers(setOf(fetchedPaper), any()) }
                // 1st retry after the base delay, 2nd retry after twice the base delay
                assertEquals((fetchRetryDelay * 3).inWholeMilliseconds, currentTime - startTime)
            }

        @Test
        fun `When fetching fails permanently, then it is attempted once plus the number of retries`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val paper = DataBuilder.createExamplePaper()

                coEvery { paperRepoMock.getPaperById(job.projectPaper.paperId) } returns Result.success(paper)
                coEvery {
                    fetcherManagerMock.fetchBackwardReferences(fetcherName, paper.toFetcherPaper(), emptyMap())
                } throws FetcherException("fetching failed")

                orchestrator.enqueueTestJob(job, project)
                advanceUntilIdle()

                coVerify(exactly = fetchRetries + 1) {
                    fetcherManagerMock.fetchBackwardReferences(any(), any(), any())
                }
                assertPaperCreationFailure()
            }

        @Test
        fun `When fetching fails with an exception other than FetcherException, then it is not retried`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val paper = DataBuilder.createExamplePaper()

                coEvery { paperRepoMock.getPaperById(job.projectPaper.paperId) } returns Result.success(paper)
                coEvery {
                    fetcherManagerMock.fetchBackwardReferences(fetcherName, paper.toFetcherPaper(), emptyMap())
                } throws FetcherNotFoundException(fetcherName)

                orchestrator.enqueueTestJob(job, project)
                advanceUntilIdle()

                coVerify(exactly = 1) { fetcherManagerMock.fetchBackwardReferences(any(), any(), any()) }
                assertPaperCreationFailure()
            }
    }

    @Nested
    inner class RunPaperCreation {
        @Test
        fun `When fetched papers already exist by external IDs, then they are not created again`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val backwardRef = DataBuilder.createExamplePaper(
                    externalIds = listOf(ExternalId(ExternalIdType.DOI, "BackwardId")),
                )
                val forwardRef = DataBuilder.createExamplePaper(
                    externalIds = listOf(ExternalId(ExternalIdType.DOI, "ForwardId")),
                )

                val backwardFetcherRef = backwardRef.toFetcherPaper()
                val forwardFetcherRef = forwardRef.toFetcherPaper()
                mockRunFetching(job, setOf(backwardFetcherRef), setOf(forwardFetcherRef))
                every {
                    paperMatcherMock.deduplicatePapers(setOf(backwardFetcherRef), any())
                } returns setOf(backwardFetcherRef)
                every {
                    paperMatcherMock.deduplicatePapers(setOf(forwardFetcherRef), any())
                } returns setOf(forwardFetcherRef)
                coEvery {
                    paperRepoMock.getPapersByExternalIds(backwardRef.externalIds)
                } returns listOf(backwardRef)
                coEvery {
                    paperRepoMock.getPapersByExternalIds(forwardRef.externalIds)
                } returns listOf(forwardRef)

                stopAtPaperCitation(job, project, backwardRef, forwardRef)

                orchestrator.enqueueTestJob(job, project)

                coVerify(exactly = 0) { paperRepoMock.createPaper(any()) }
                assertAddingPapersToProjectFailure()
            }

        @Test
        fun `When fetched papers already exist by similarity, then they are not created again`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val backwardRef = DataBuilder.createExamplePaper(
                    title = "Backward Paper",
                    year = 2012,
                    fetcherMetadata = mapOf("foo" to "bar"),
                )
                val forwardRef = DataBuilder.createExamplePaper(
                    title = "Forward Paper",
                    year = 2013,
                    fetcherMetadata = mapOf("foo" to "bar"),
                )

                val backwardFetcherRef = backwardRef.toFetcherPaper()
                val forwardFetcherRef = forwardRef.toFetcherPaper()
                mockRunFetching(job, setOf(backwardFetcherRef), setOf(forwardFetcherRef))
                every {
                    paperMatcherMock.deduplicatePapers(setOf(backwardFetcherRef), any())
                } returns setOf(backwardFetcherRef)
                every {
                    paperMatcherMock.deduplicatePapers(setOf(forwardFetcherRef), any())
                } returns setOf(forwardFetcherRef)
                every { paperMatcherMock.config.yearTolerance } returns 1
                coEvery { paperRepoMock.getPapersByYear(backwardFetcherRef.year, 1) } returns listOf(backwardRef)
                coEvery { paperRepoMock.getPapersByYear(forwardFetcherRef.year, 1) } returns listOf(forwardRef)
                coEvery {
                    paperMatcherMock.findMatch(
                        backwardFetcherRef,
                        listOf(backwardRef),
                        project.settings.similarityThreshold,
                    )
                } returns backwardRef
                coEvery {
                    paperMatcherMock.findMatch(
                        forwardFetcherRef,
                        listOf(forwardRef),
                        project.settings.similarityThreshold,
                    )
                } returns forwardRef
                coJustRun { paperRepoMock.mergeFetcherMetadata(backwardRef.id, forwardFetcherRef.fetcherMetadata) }
                coJustRun { paperRepoMock.mergeFetcherMetadata(forwardRef.id, forwardFetcherRef.fetcherMetadata) }

                stopAtPaperCitation(job, project, backwardRef, forwardRef)

                orchestrator.enqueueTestJob(job, project)

                coVerify(exactly = 0) { paperRepoMock.createPaper(any()) }
                assertAddingPapersToProjectFailure()
            }

        @Test
        fun `When fetched papers already exist by external IDs as multiple papers, then the first existence is used`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val backwardRef = DataBuilder.createExamplePaper(
                    externalIds = listOf(ExternalId(ExternalIdType.DOI, "BackwardId")),
                )
                val backwardRef2 = backwardRef.copy(id = UUID.randomUUID())
                val forwardRef = DataBuilder.createExamplePaper(
                    externalIds = listOf(ExternalId(ExternalIdType.DOI, "ForwardId")),
                )
                val forwardRef2 = forwardRef.copy(id = UUID.randomUUID())

                val backwardFetcherRef = backwardRef.toFetcherPaper()
                val forwardFetcherRef = forwardRef.toFetcherPaper()
                mockRunFetching(job, setOf(backwardFetcherRef), setOf(forwardFetcherRef))
                every {
                    paperMatcherMock.deduplicatePapers(setOf(backwardFetcherRef), any())
                } returns setOf(backwardFetcherRef)
                every {
                    paperMatcherMock.deduplicatePapers(setOf(forwardFetcherRef), any())
                } returns setOf(forwardFetcherRef)
                coEvery {
                    paperRepoMock.getPapersByExternalIds(backwardRef.externalIds)
                } returns listOf(backwardRef, backwardRef2)
                coEvery {
                    paperRepoMock.getPapersByExternalIds(forwardRef.externalIds)
                } returns listOf(forwardRef, forwardRef2)

                stopAtPaperCitation(job, project, backwardRef, forwardRef)

                orchestrator.enqueueTestJob(job, project)

                coVerify(exactly = 0) { paperRepoMock.createPaper(any()) }
                assertAddingPapersToProjectFailure()
            }

        @ParameterizedTest
        @MethodSource(
            "se.uulm.snowballr.backend.fetcher.orchestrator.FetcherOrchestratorProcessJobTest#exampleExternalIds",
        )
        fun `When fetched papers don't already exist by external ID, then they are created`(
            externalIds: List<ExternalId>,
        ) = runOrchestratorTest { orchestrator ->
            val job = DataBuilder.createExampleFetcherEnqueueJob()
            val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
            val backwardRef = DataBuilder.createExamplePaper(title = "Back", externalIds = externalIds)
            val backwardFetcherRef = backwardRef.toFetcherPaper()
            val forwardRef = DataBuilder.createExamplePaper(title = "For", externalIds = externalIds)
            val forwardFetcherRef = forwardRef.toFetcherPaper()

            mockRunFetching(job, setOf(backwardFetcherRef), setOf(forwardFetcherRef))
            every {
                paperMatcherMock.deduplicatePapers(setOf(backwardFetcherRef), any())
            } returns setOf(backwardFetcherRef)
            every {
                paperMatcherMock.deduplicatePapers(setOf(forwardFetcherRef), any())
            } returns setOf(forwardFetcherRef)
            if (externalIds.isNotEmpty()) {
                coEvery {
                    paperRepoMock.getPapersByExternalIds(backwardRef.externalIds)
                } returns emptyList()
                coEvery {
                    paperRepoMock.getPapersByExternalIds(forwardRef.externalIds)
                } returns emptyList()
            }
            every { paperMatcherMock.config.yearTolerance } returns 1
            coEvery { paperRepoMock.getPapersByYear(backwardRef.year, 1) } returns emptyList()
            coEvery { paperRepoMock.getPapersByYear(forwardRef.year, 1) } returns emptyList()
            coEvery { paperMatcherMock.findMatch(backwardFetcherRef, emptyList(), any()) } returns null
            coEvery { paperMatcherMock.findMatch(forwardFetcherRef, emptyList(), any()) } returns null
            coEvery {
                paperRepoMock.createPaper(CreatePaperRequest.fromFetcherPaper(backwardFetcherRef))
            } returns backwardRef
            coEvery {
                paperRepoMock.createPaper(CreatePaperRequest.fromFetcherPaper(forwardFetcherRef))
            } returns forwardRef

            stopAtPaperCitation(job, project, backwardRef, forwardRef)

            orchestrator.enqueueTestJob(job, project)

            assertAddingPapersToProjectFailure()
            coVerify(exactly = 1) {
                paperRepoMock.createPaper(CreatePaperRequest.fromFetcherPaper(backwardFetcherRef))
            }
            coVerify(exactly = 1) {
                paperRepoMock.createPaper(CreatePaperRequest.fromFetcherPaper(forwardFetcherRef))
            }
        }

        @ParameterizedTest
        @MethodSource(
            "se.uulm.snowballr.backend.fetcher.orchestrator.FetcherOrchestratorProcessJobTest#exampleExternalIds",
        )
        fun `When fetched papers don't already exist by similarity, then they are created`(
            externalIds: List<ExternalId>,
        ) = runOrchestratorTest { orchestrator ->
            val job = DataBuilder.createExampleFetcherEnqueueJob()
            val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
            val backwardRef = DataBuilder.createExamplePaper(title = "Back", externalIds = externalIds)
            val backwardFetcherRef = backwardRef.toFetcherPaper()
            val forwardRef = DataBuilder.createExamplePaper(title = "For", externalIds = externalIds)
            val forwardFetcherRef = forwardRef.toFetcherPaper()
            val candidates = listOf(
                DataBuilder.createExamplePaper(),
                DataBuilder.createExamplePaper(),
            )

            mockRunFetching(job, setOf(backwardFetcherRef), setOf(forwardFetcherRef))
            every {
                paperMatcherMock.deduplicatePapers(setOf(backwardFetcherRef), any())
            } returns setOf(backwardFetcherRef)
            every {
                paperMatcherMock.deduplicatePapers(setOf(forwardFetcherRef), any())
            } returns setOf(forwardFetcherRef)
            if (externalIds.isNotEmpty()) {
                coEvery {
                    paperRepoMock.getPapersByExternalIds(backwardRef.externalIds)
                } returns emptyList()
                coEvery {
                    paperRepoMock.getPapersByExternalIds(forwardRef.externalIds)
                } returns emptyList()
            }
            every { paperMatcherMock.config.yearTolerance } returns 1
            coEvery { paperRepoMock.getPapersByYear(backwardRef.year, 1) } returns candidates
            coEvery {
                paperMatcherMock.findMatch(backwardFetcherRef, candidates, project.settings.similarityThreshold)
            } returns null
            coEvery { paperRepoMock.getPapersByYear(forwardRef.year, 1) } returns candidates
            coEvery {
                paperMatcherMock.findMatch(forwardFetcherRef, candidates, project.settings.similarityThreshold)
            } returns null
            coEvery {
                paperRepoMock.createPaper(CreatePaperRequest.fromFetcherPaper(backwardFetcherRef))
            } returns backwardRef
            coEvery {
                paperRepoMock.createPaper(CreatePaperRequest.fromFetcherPaper(forwardFetcherRef))
            } returns forwardRef

            stopAtPaperCitation(job, project, backwardRef, forwardRef)

            orchestrator.enqueueTestJob(job, project)

            assertAddingPapersToProjectFailure()
            coVerify(exactly = 1) {
                paperRepoMock.createPaper(CreatePaperRequest.fromFetcherPaper(backwardFetcherRef))
            }
            coVerify(exactly = 1) {
                paperRepoMock.createPaper(CreatePaperRequest.fromFetcherPaper(forwardFetcherRef))
            }
        }

        @Test
        fun `When creating the DB papers fails, then no citations are created`() = runOrchestratorTest { orchestrator ->
            val job = DataBuilder.createExampleFetcherEnqueueJob()
            val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
            val backwardRef = DataBuilder.createExamplePaper(title = "Back")
            val backwardFetcherRef = backwardRef.toFetcherPaper()
            val forwardRef = DataBuilder.createExamplePaper(title = "For")
            val forwardFetcherRef = forwardRef.toFetcherPaper()

            mockRunFetching(job, setOf(backwardFetcherRef), setOf(forwardFetcherRef))
            every {
                paperMatcherMock.deduplicatePapers(setOf(backwardFetcherRef), any())
            } returns setOf(backwardFetcherRef)
            every {
                paperMatcherMock.deduplicatePapers(setOf(forwardFetcherRef), any())
            } returns setOf(forwardFetcherRef)
            every { paperMatcherMock.config.yearTolerance } returns 1
            coEvery { paperRepoMock.getPapersByYear(backwardFetcherRef.year, 1) } returns emptyList()
            coEvery { paperRepoMock.getPapersByYear(forwardFetcherRef.year, 1) } returns emptyList()
            coEvery { paperMatcherMock.findMatch(backwardFetcherRef, emptyList(), any()) } returns null
            coEvery { paperMatcherMock.findMatch(forwardFetcherRef, emptyList(), any()) } returns null
            coEvery {
                paperRepoMock.createPaper(CreatePaperRequest.fromFetcherPaper(backwardFetcherRef))
            } throws SQLException("Creating backward paper failed")
            coEvery {
                paperRepoMock.createPaper(CreatePaperRequest.fromFetcherPaper(forwardFetcherRef))
            } throws SQLException("Creating forward paper failed")

            orchestrator.enqueueTestJob(job, project)

            assertPaperCitationFailure()
        }

        @Test
        fun `When multiple refs share a year, then the candidates for that year are loaded once`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val firstRef = DataBuilder.createExamplePaper(
                    title = "First",
                    year = 2012,
                    externalIds = emptyList(),
                )
                val secondRef = DataBuilder.createExamplePaper(
                    title = "Second",
                    year = 2012,
                    externalIds = emptyList(),
                )
                val firstFetcherRef = firstRef.toFetcherPaper()
                val secondFetcherRef = secondRef.toFetcherPaper()
                val refs = setOf(firstFetcherRef, secondFetcherRef)
                val candidates = listOf(DataBuilder.createExamplePaper(year = 2012))

                mockRunFetching(job, refs, emptySet())
                every { paperMatcherMock.deduplicatePapers(refs, any()) } returns refs
                every { paperMatcherMock.deduplicatePapers(emptySet(), any()) } returns emptySet()
                every { paperMatcherMock.config.yearTolerance } returns 1
                coEvery { paperRepoMock.getPapersByYear(2012, 1) } returns candidates
                coEvery {
                    paperMatcherMock.findMatch(any(), candidates, project.settings.similarityThreshold)
                } returns null
                coEvery { paperRepoMock.createPaper(any()) } returns firstRef andThen secondRef

                // Stop at adding papers to project
                coEvery { citationRepoMock.addBackwardReferencedPapers(job.projectPaper.paperId, any()) } returns 0
                stopAtAddingPapersToProject(job, project)

                orchestrator.enqueueTestJob(job, project)

                assertAddingPapersToProjectFailure()
                coVerify(exactly = 2) { paperRepoMock.createPaper(any()) }
                // Both refs are scored, but the year window is only loaded once
                coVerify(exactly = 2) {
                    paperMatcherMock.findMatch(any(), candidates, project.settings.similarityThreshold)
                }
                coVerify(exactly = 1) { paperRepoMock.getPapersByYear(2012, 1) }
                coVerify(exactly = 0) { citationRepoMock.addForwardReferencedPapers(any(), any()) }
            }
    }

    @Nested
    inner class RunPaperCitation {
        @Test
        fun `When citation creation fails for backward references, then processing continues`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val backwardRef = DataBuilder.createExamplePaper(title = "Back")
                val forwardRef = DataBuilder.createExamplePaper(title = "For")

                mockRunPaperCreation(job, setOf(backwardRef), setOf(forwardRef))
                coEvery {
                    citationRepoMock.addBackwardReferencedPapers(job.projectPaper.paperId, listOf(backwardRef.id))
                } throws SQLException("Citing backwards failed")
                coEvery {
                    citationRepoMock.addForwardReferencedPapers(job.projectPaper.paperId, listOf(forwardRef.id))
                } returns 1

                stopAtAddingPapersToProject(job, project)

                orchestrator.enqueueTestJob(job, project)

                assertAddingPapersToProjectFailure()
                coVerify(exactly = 1) {
                    citationRepoMock.addBackwardReferencedPapers(job.projectPaper.paperId, listOf(backwardRef.id))
                }
                coVerify(exactly = 1) {
                    citationRepoMock.addForwardReferencedPapers(job.projectPaper.paperId, listOf(forwardRef.id))
                }
            }

        @Test
        fun `When citation creation fails for forward references, then processing continues`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val backwardRef = DataBuilder.createExamplePaper(title = "Back")
                val forwardRef = DataBuilder.createExamplePaper(title = "For")

                mockRunPaperCreation(job, setOf(backwardRef), setOf(forwardRef))
                coEvery {
                    citationRepoMock.addBackwardReferencedPapers(job.projectPaper.paperId, listOf(backwardRef.id))
                } returns 1
                coEvery {
                    citationRepoMock.addForwardReferencedPapers(job.projectPaper.paperId, listOf(forwardRef.id))
                } throws SQLException("Citing forwards failed")

                stopAtAddingPapersToProject(job, project)

                orchestrator.enqueueTestJob(job, project)

                assertAddingPapersToProjectFailure()
                coVerify(exactly = 1) {
                    citationRepoMock.addBackwardReferencedPapers(job.projectPaper.paperId, listOf(backwardRef.id))
                }
                coVerify(exactly = 1) {
                    citationRepoMock.addForwardReferencedPapers(job.projectPaper.paperId, listOf(forwardRef.id))
                }
            }

        @Test
        fun `When creating the citation succeeds, then the processing proceeds`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val backwardRef = DataBuilder.createExamplePaper(title = "Back")
                val forwardRef = DataBuilder.createExamplePaper(title = "For")

                mockRunPaperCreation(job, setOf(backwardRef), setOf(forwardRef))
                coEvery {
                    citationRepoMock.addBackwardReferencedPapers(job.projectPaper.paperId, listOf(backwardRef.id))
                } returns 1
                coEvery {
                    citationRepoMock.addForwardReferencedPapers(job.projectPaper.paperId, listOf(forwardRef.id))
                } returns 1

                stopAtAddingPapersToProject(job, project)

                orchestrator.enqueueTestJob(job, project)

                assertAddingPapersToProjectFailure()
            }
    }

    @Nested
    inner class RunAddingPapersToProject {
        @Test
        fun `When all papers already exist in the project, then no new papers are added to it`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val backwardRef = DataBuilder.createExamplePaper(title = "Back")
                val forwardRef = DataBuilder.createExamplePaper(title = "For")

                mockRunPaperCitation(job, setOf(backwardRef), setOf(forwardRef))
                coEvery {
                    citationRepoMock.getBackwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns listOf(backwardRef.id)
                coEvery {
                    citationRepoMock.getForwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns listOf(forwardRef.id)
                coEvery { projectPaperRepoMock.doesProjectPaperExist(project.id, backwardRef.id) } returns true
                coEvery { projectPaperRepoMock.doesProjectPaperExist(project.id, forwardRef.id) } returns true

                orchestrator.enqueueTestJob(job, project)

                assertAddingPapersToProjectFailure()
                coVerify(exactly = 0) { projectRepoMock.updateMaxStageIfExceeded(any(), any()) }
            }

        @Test
        fun `When bumping the max stage fails, then no papers are added to the project`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val backwardRef = DataBuilder.createExamplePaper(title = "Back")
                val forwardRef = DataBuilder.createExamplePaper(title = "For")

                mockRunPaperCitation(job, setOf(backwardRef), setOf(forwardRef))
                coEvery {
                    citationRepoMock.getBackwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns listOf(backwardRef.id)
                coEvery {
                    citationRepoMock.getForwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns listOf(forwardRef.id)
                coEvery { projectPaperRepoMock.doesProjectPaperExist(project.id, backwardRef.id) } returns false
                coEvery { projectPaperRepoMock.doesProjectPaperExist(project.id, forwardRef.id) } returns false
                coEvery {
                    projectRepoMock.updateMaxStageIfExceeded(project.id, job.projectPaper.stage + 1)
                } throws TestSpecificException()

                orchestrator.enqueueTestJob(job, project)

                assertAddingPapersToProjectFailure()
            }

        @Test
        fun `When adding papers to the project fails, then then no papers are added to the project`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val backwardRef = DataBuilder.createExamplePaper(title = "Back")
                val forwardRef = DataBuilder.createExamplePaper(title = "For")
                val targetStage = job.projectPaper.stage + 1

                mockRunPaperCitation(job, setOf(backwardRef), setOf(forwardRef))
                coEvery {
                    citationRepoMock.getBackwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns listOf(backwardRef.id)
                coEvery {
                    citationRepoMock.getForwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns listOf(forwardRef.id)
                coEvery { projectPaperRepoMock.doesProjectPaperExist(project.id, backwardRef.id) } returns false
                coEvery { projectPaperRepoMock.doesProjectPaperExist(project.id, forwardRef.id) } returns false
                coJustRun { projectRepoMock.updateMaxStageIfExceeded(project.id, targetStage) }
                coEvery {
                    projectPaperRepoMock.addPaperToProject(
                        project.id,
                        backwardRef.id,
                        targetStage,
                        job.triggeringUserId,
                    )
                } throws SQLException("Adding backward paper to project failed")
                coEvery {
                    projectPaperRepoMock.addPaperToProject(project.id, forwardRef.id, targetStage, job.triggeringUserId)
                } throws SQLException("Adding forward paper to project failed")

                orchestrator.enqueueTestJob(job, project)

                // Only the two failure calls were made
                coVerify(exactly = 2) { projectPaperRepoMock.addPaperToProject(any(), any(), any(), any()) }
            }

        @Test
        fun `When papers are not already in the project, then they are added to it`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val backwardRef = DataBuilder.createExamplePaper(title = "Back")
                val forwardRef = DataBuilder.createExamplePaper(title = "For")
                val targetStage = job.projectPaper.stage + 1

                mockRunPaperCitation(job, setOf(backwardRef), setOf(forwardRef))
                coEvery {
                    citationRepoMock.getBackwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns listOf(backwardRef.id)
                coEvery {
                    citationRepoMock.getForwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns listOf(forwardRef.id)
                coEvery { projectPaperRepoMock.doesProjectPaperExist(project.id, backwardRef.id) } returns false
                coEvery { projectPaperRepoMock.doesProjectPaperExist(project.id, forwardRef.id) } returns false
                coJustRun { projectRepoMock.updateMaxStageIfExceeded(project.id, targetStage) }
                coJustRun {
                    projectPaperRepoMock.addPaperToProject(
                        project.id,
                        backwardRef.id,
                        targetStage,
                        job.triggeringUserId,
                    )
                }
                coJustRun {
                    projectPaperRepoMock.addPaperToProject(project.id, forwardRef.id, targetStage, job.triggeringUserId)
                }

                orchestrator.enqueueTestJob(job, project)

                // Two successful calls were made
                coVerify(exactly = 2) { projectPaperRepoMock.addPaperToProject(any(), any(), any(), any()) }
            }

        @Test
        fun `When papers are added to the project, then not only creation results are added`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val backwardRef1 = DataBuilder.createExamplePaper(title = "Back1")
                val backwardRef2 = DataBuilder.createExamplePaper(title = "Back2")
                val forwardRef1 = DataBuilder.createExamplePaper(title = "For1")
                val forwardRef2 = DataBuilder.createExamplePaper(title = "For2")
                val targetStage = job.projectPaper.stage + 1

                mockRunPaperCitation(job, setOf(backwardRef1), setOf(forwardRef1))
                coEvery {
                    citationRepoMock.getBackwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns listOf(backwardRef2.id)
                coEvery {
                    citationRepoMock.getForwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns listOf(forwardRef2.id)
                for (ref in listOf(backwardRef2, forwardRef2)) {
                    coEvery { projectPaperRepoMock.doesProjectPaperExist(project.id, ref.id) } returns false
                    coJustRun {
                        projectPaperRepoMock.addPaperToProject(project.id, ref.id, targetStage, job.triggeringUserId)
                    }
                }
                coJustRun { projectRepoMock.updateMaxStageIfExceeded(project.id, targetStage) }

                orchestrator.enqueueTestJob(job, project)

                // Two successful calls were made for the ref2 papers, but none for the ref1 papers
                coVerify(exactly = 2) { projectPaperRepoMock.addPaperToProject(any(), any(), any(), any()) }
                coVerify(exactly = 0) { projectPaperRepoMock.addPaperToProject(any(), backwardRef1.id, any(), any()) }
                coVerify(exactly = 0) { projectPaperRepoMock.addPaperToProject(any(), forwardRef1.id, any(), any()) }
            }
    }
}
