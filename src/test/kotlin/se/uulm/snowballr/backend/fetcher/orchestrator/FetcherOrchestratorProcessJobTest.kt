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
import se.uulm.snowballr.backend.resolution.ResolutionOutcome
import se.uulm.snowballr.backend.resolution.ResolutionReport
import java.sql.SQLException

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
                    paperResolverMock.resolvePapers(any(), any())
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
        fun `When paper creation runs, then papers are resolved`() = runOrchestratorTest { orchestrator ->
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
                paperResolverMock.resolvePapers(setOf(backwardFetcherRef), any())
            } returns ResolutionReport(mapOf(backwardFetcherRef to ResolutionOutcome.Created(backwardRef)))
            coEvery {
                paperResolverMock.resolvePapers(setOf(forwardFetcherRef), any())
            } returns ResolutionReport(mapOf(forwardFetcherRef to ResolutionOutcome.Created(forwardRef)))

            stopAtPaperCitation(job, project, backwardRef, forwardRef)

            orchestrator.enqueueTestJob(job, project)

            coVerify(exactly = 0) { paperRepoMock.createPaper(any()) }
            assertAddingPapersToProjectFailure()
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
        fun `When the source paper has no references, then the repo call is skipped`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val backwardRef = DataBuilder.createExamplePaper(title = "Back")
                val forwardRef = DataBuilder.createExamplePaper(title = "For")

                mockRunPaperCitation(job, setOf(backwardRef), setOf(forwardRef))
                coEvery {
                    citationRepoMock.getBackwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns emptyList()
                coEvery {
                    citationRepoMock.getForwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns emptyList()

                orchestrator.enqueueTestJob(job, project)

                assertAddingPapersToProjectFailure()
            }

        @Test
        fun `When all papers already exist in the project, then no new papers are added to it`() =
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
                val refIds = setOf(backwardRef.id, forwardRef.id)
                coEvery {
                    projectPaperRepoMock.addPapersToProject(project.id, refIds, targetStage, job.triggeringUserId)
                } returns emptyList()

                orchestrator.enqueueTestJob(job, project)
            }

        @Test
        fun `When adding papers to the project fails, then no papers are added to the project`() =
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
                val refIds = setOf(backwardRef.id, forwardRef.id)
                coEvery {
                    projectPaperRepoMock.addPapersToProject(project.id, refIds, targetStage, job.triggeringUserId)
                } throws SQLException("Adding papers to project failed")

                orchestrator.enqueueTestJob(job, project)
            }

        @Test
        fun `When papers are added to the project, then not only creation results are added`() =
            runOrchestratorTest { orchestrator ->
                val job = DataBuilder.createExampleFetcherEnqueueJob()
                val project = DataBuilder.createExampleProject(fetchers = exampleFetchers)
                val backwardRef1 = DataBuilder.createExamplePaper(title = "Back1")
                val backwardRef2 = DataBuilder.createExamplePaper(title = "Back2")
                val backwardRefProjectPaper = DataBuilder.createExampleProjectPaper(
                    projectId = project.id,
                    paperId = backwardRef2.id,
                )
                val forwardRef1 = DataBuilder.createExamplePaper(title = "For1")
                val forwardRef2 = DataBuilder.createExamplePaper(title = "For2")
                val forwardRefProjectPaper = DataBuilder.createExampleProjectPaper(
                    projectId = project.id,
                    paperId = forwardRef2.id,
                )
                val targetStage = job.projectPaper.stage + 1

                mockRunPaperCitation(job, setOf(backwardRef1), setOf(forwardRef1))
                coEvery {
                    citationRepoMock.getBackwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns listOf(backwardRef2.id)
                coEvery {
                    citationRepoMock.getForwardReferencedPaperIdsOfPaperById(job.projectPaper.paperId)
                } returns listOf(forwardRef2.id)
                val refIds = setOf(backwardRef2.id, forwardRef2.id)
                coEvery {
                    projectPaperRepoMock.addPapersToProject(project.id, refIds, targetStage, job.triggeringUserId)
                } returns listOf(backwardRefProjectPaper, forwardRefProjectPaper)

                orchestrator.enqueueTestJob(job, project)

                // One successful call was made for the ref2 papers, but none for the ref1 papers
                coVerify(exactly = 1) {
                    projectPaperRepoMock.addPapersToProject(project.id, refIds, targetStage, job.triggeringUserId)
                }
                coVerify(exactly = 0) {
                    projectPaperRepoMock.addPapersToProject(
                        any(),
                        match { it.contains(backwardRef1.id) || it.contains(forwardRef1.id) },
                        any(),
                        any(),
                    )
                }
            }
    }
}
