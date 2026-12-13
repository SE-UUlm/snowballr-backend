package se.uulm.snowballr.backend.service.review

import io.mockk.coEvery
import io.mockk.coJustRun
import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import se.uulm.snowballr.backend.DataBuilder
import se.uulm.snowballr.backend.TestSpecificException
import se.uulm.snowballr.backend.model.dto.criterion.CriterionCategory
import se.uulm.snowballr.backend.model.dto.project.DecisionMatrixPattern
import se.uulm.snowballr.backend.model.dto.project.DecisionMatrixPatternEntry
import se.uulm.snowballr.backend.model.dto.project.Project
import se.uulm.snowballr.backend.model.dto.project.ProjectField
import se.uulm.snowballr.backend.model.dto.project.ProjectStatus
import se.uulm.snowballr.backend.model.dto.project.ReviewDecisionMatrix
import se.uulm.snowballr.backend.model.dto.project.SnowballingType
import se.uulm.snowballr.backend.model.dto.projectpaper.PaperDecision
import se.uulm.snowballr.backend.model.dto.review.Review
import se.uulm.snowballr.backend.model.dto.review.ReviewDecision
import se.uulm.snowballr.backend.model.exception.FailedPreconditionException
import se.uulm.snowballr.backend.model.exception.alreadyexists.DuplicateReviewException
import se.uulm.snowballr.backend.model.exception.invalidargument.CriteriaNotInProjectException
import se.uulm.snowballr.backend.model.fetcher.FetcherEnqueueJob
import se.uulm.snowballr.backend.model.incoming.project.UpdateProjectRequest
import se.uulm.snowballr.backend.model.incoming.project.UpdateProjectSettingRequest
import se.uulm.snowballr.backend.model.incoming.review.CreateReviewRequest
import java.util.UUID
import java.util.stream.Stream
import kotlin.reflect.KFunction

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CreateReviewTest : ReviewServiceTest() {
    private val userId = UUID.randomUUID()
    private val project = DataBuilder.createExampleProject(
        reviewDecisionMatrix = DataBuilder.createExampleReviewDecisionMatrix(),
    )
    private val paperId = UUID.randomUUID()
    private val decision = ReviewDecision.ACCEPTED
    private val defaultCriterion = UUID.randomUUID()
    private val defaultProjectCriterion = DataBuilder.createExampleProjectCriterion(
        id = defaultCriterion,
        projectId = project.id,
    )
    private val selectedCriteriaIds = listOf<UUID>(defaultCriterion)

    private val validCreateReviewRequest = CreateReviewRequest(
        projectId = project.id,
        paperId = paperId,
        decision = decision,
        selectedCriteriaIds = selectedCriteriaIds,
    )

    fun failingFunctions(): Stream<Arguments?> = Stream.of(
        Arguments.of(projectPaperRepoMock::getProjectPaper),
        Arguments.of(reviewAccessCheckerMock::isAllowedToCreateReview),
        Arguments.of(projectRepoMock::getProjectById),
    )

    fun getUpdateProjectStatusRequest(projectId: UUID): UpdateProjectRequest = UpdateProjectRequest(
        projectId = projectId,
        status = ProjectStatus.ACTIVE_LOCKED,
        name = "",
        settings = UpdateProjectSettingRequest(
            similarityThreshold = 0F,
            snowballingType = SnowballingType.BOTH,
            reviewMaybeAllowed = false,
            fetchers = emptyMap(),
            reviewDecisionMatrix = ReviewDecisionMatrix(
                numberOfReviewers = 1,
                patterns = emptyList(),
            ),
        ),
    )

    @Suppress("LongParameterList", "ReturnCount", "LongMethod")
    private fun mockCreateReview(
        project: Project = this.project,
        initialPaperDecision: PaperDecision = PaperDecision.UNREVIEWED,
        updatedPaperDecision: PaperDecision = PaperDecision.IN_REVIEW,
        existingReviews: List<Review> = emptyList(),
        stopBefore: KFunction<*>? = null,
        failAt: KFunction<*>? = null,
    ) {
        val currentUser = DataBuilder.createExampleUser(id = userId)
        val projectPaper = DataBuilder.createExampleProjectPaper(
            paperId = paperId,
            projectId = project.id,
            decision = initialPaperDecision,
        )
        val review = DataBuilder.createExampleReview(
            projectId = project.id,
            paperId = paperId,
            decision = decision,
            userId = currentUser.id,
        )
        val projectResult = Result.success(project)

        mockCurrentUser(currentUser)

        if (stopBefore == projectRepoMock::getProjectById) {
            return
        } else if (failAt == projectRepoMock::getProjectById) {
            val result = Result.failure<Project>(TestSpecificException())
            coEvery { projectRepoMock.getProjectById(project.id) } returns result
            coJustRun { reviewAccessCheckerMock.isAllowedToCreateReview(currentUser, project.id, result) }
            return
        }
        coEvery { projectRepoMock.getProjectById(project.id) } returns projectResult

        if (stopBefore == reviewAccessCheckerMock::isAllowedToCreateReview) {
            return
        } else if (failAt == reviewAccessCheckerMock::isAllowedToCreateReview) {
            coEvery {
                reviewAccessCheckerMock.isAllowedToCreateReview(currentUser, project.id, projectResult)
            } throws TestSpecificException()
            return
        }
        coJustRun { reviewAccessCheckerMock.isAllowedToCreateReview(currentUser, project.id, projectResult) }

        if (failAt == projectPaperRepoMock::getProjectPaper) {
            coEvery {
                projectPaperRepoMock.getProjectPaper(project.id, paperId)
            } returns Result.failure(TestSpecificException())
            return
        }
        coEvery { projectPaperRepoMock.getProjectPaper(project.id, paperId) } returns Result.success(projectPaper)

        if (stopBefore == reviewRepoMock::getAllReviewsForProjectPaper) {
            return
        }
        coEvery { reviewRepoMock.getAllReviewsForProjectPaper(project.id, paperId) } returns existingReviews
        if (stopBefore == reviewRepoMock::createReview) {
            return
        }
        coEvery {
            reviewRepoMock.createReview(validCreateReviewRequest, currentUser.id)
        } returns Result.success(review)
        coEvery { criterionRepoMock.getAllProjectCriteria(project.id) } returns listOf(defaultProjectCriterion)
        coJustRun { projectPaperRepoMock.updateProjectPaperDecision(project.id, paperId, updatedPaperDecision) }
        if (project.status != ProjectStatus.ACTIVE_LOCKED) {
            coJustRun {
                projectRepoMock.updateProject(getUpdateProjectStatusRequest(project.id), setOf(ProjectField.STATUS))
            }
        }
        if (updatedPaperDecision == PaperDecision.ACCEPTED) {
            coJustRun { fetcherOrchestratorMock.enqueue(FetcherEnqueueJob(projectPaper, currentUser.id)) }
        }
    }

    @ParameterizedTest
    @MethodSource("failingFunctions")
    fun `When a repo call fails, then a TestSpecificException is thrown`(failAt: KFunction<*>) = runTest {
        mockCreateReview(failAt = failAt)

        assertThrows<TestSpecificException> { service.createReview(validCreateReviewRequest) }
        coVerify(exactly = 0) { reviewRepoMock.createReview(any(), any()) }
    }

    @Test
    fun `When a user creates a review and has access, then the created review has the correct values`() = runTest {
        mockCreateReview()

        val review = service.createReview(validCreateReviewRequest)

        assertEquals(userId, review.userId)
        assertEquals(decision, review.decision)
        assertEquals(selectedCriteriaIds, review.selectedCriteriaIds)

        coVerify(exactly = 1) {
            projectRepoMock.updateProject(getUpdateProjectStatusRequest(project.id), setOf(ProjectField.STATUS))
        }
    }

    @Test
    fun `When a user already reviewed the project paper, then a DuplicateReviewException is thrown`() = runTest {
        val firstReview = DataBuilder.createExampleReview(
            projectId = project.id,
            paperId = paperId,
            decision = decision,
            userId = userId,
        )
        mockCreateReview(stopBefore = reviewRepoMock::getAllReviewsForProjectPaper)
        coEvery { reviewRepoMock.getAllReviewsForProjectPaper(project.id, paperId) } returns listOf(firstReview)

        assertThrows<DuplicateReviewException> { service.createReview(validCreateReviewRequest) }
        coVerify(exactly = 0) { reviewRepoMock.createReview(any(), any()) }
    }

    @Test
    fun `When the project paper is already finally decided, then a FailedPreconditionException is thrown`() = runTest {
        mockCreateReview(
            initialPaperDecision = PaperDecision.ACCEPTED,
            stopBefore = reviewRepoMock::createReview,
        )

        assertThrows<FailedPreconditionException> { service.createReview(validCreateReviewRequest) }
        coVerify(exactly = 0) { reviewRepoMock.createReview(any(), any()) }
    }

    @Test
    fun `When another user reviewed the project paper but not finally decided it, then the paper decision is updated accordingly to the review decision matrix`() =
        runTest {
            val reviewByAnotherUser = DataBuilder.createExampleReview(
                projectId = project.id,
                paperId = paperId,
                decision = decision,
                userId = UUID.randomUUID(),
            )
            mockCreateReview(
                existingReviews = listOf(reviewByAnotherUser),
                initialPaperDecision = PaperDecision.IN_REVIEW,
                updatedPaperDecision = PaperDecision.ACCEPTED,
            )

            service.createReview(validCreateReviewRequest)

            coVerify(exactly = 1) {
                projectPaperRepoMock.updateProjectPaperDecision(project.id, paperId, PaperDecision.ACCEPTED)
            }
        }

    @Test
    fun `When the paper is not finally decided after the required number of reviews, then the paper is only accepted if the next review is an acceptance`() =
        runTest {
            val firstReview = DataBuilder.createExampleReview(
                projectId = project.id,
                paperId = paperId,
                decision = ReviewDecision.MAYBE,
                userId = UUID.randomUUID(),
            )
            val secondReview = DataBuilder.createExampleReview(
                projectId = project.id,
                paperId = paperId,
                decision = ReviewDecision.MAYBE,
                userId = UUID.randomUUID(),
            )
            mockCreateReview(
                existingReviews = listOf(firstReview, secondReview),
                initialPaperDecision = PaperDecision.IN_REVIEW,
                updatedPaperDecision = PaperDecision.ACCEPTED,
            )

            service.createReview(validCreateReviewRequest)

            coVerify(exactly = 1) {
                projectPaperRepoMock.updateProjectPaperDecision(project.id, paperId, PaperDecision.ACCEPTED)
            }
        }

    @Test
    fun `When no matching pattern could be found in the decision matrix, then the default paper decision is PAPER_DECISION_IN_REVIEW`() =
        runTest {
            val declinePattern = DecisionMatrixPattern(
                decision = PaperDecision.DECLINED,
                entries = listOf(
                    DecisionMatrixPatternEntry(
                        decision = ReviewDecision.DECLINED,
                        count = 1,
                    ),
                ),
            )
            val project = DataBuilder.createExampleProject(
                id = project.id,
                reviewDecisionMatrix = DataBuilder.createExampleReviewDecisionMatrix(
                    numberOfReviewers = 1,
                    patterns = listOf(declinePattern),
                ),
            )
            mockCreateReview(project = project)

            service.createReview(validCreateReviewRequest)
            coVerify(exactly = 1) {
                projectPaperRepoMock.updateProjectPaperDecision(
                    project.id,
                    paperId,
                    PaperDecision.IN_REVIEW,
                )
            }
        }

    @Test
    fun `When a declining review decision is justified with a hard exclusion criterion, then the paper decision is instantly PAPER_DECISION_DECLINED`() =
        runTest {
            val exclusionCriterion = DataBuilder.createExampleProjectCriterion(
                category = CriterionCategory.EXCLUSION,
            )
            val hardExclusionCriterion = DataBuilder.createExampleProjectCriterion(
                category = CriterionCategory.HARD_EXCLUSION,
            )
            val review = DataBuilder.createExampleReview(
                projectId = project.id,
                paperId = paperId,
                decision = ReviewDecision.DECLINED,
                userId = userId,
            )
            val createReviewRequest = validCreateReviewRequest.copy(
                decision = ReviewDecision.DECLINED,
                selectedCriteriaIds = listOf(exclusionCriterion.id, hardExclusionCriterion.id),
            )

            mockCreateReview(stopBefore = reviewRepoMock::createReview)
            coEvery {
                reviewRepoMock.createReview(createReviewRequest, userId)
            } returns Result.success(review)
            coEvery {
                criterionRepoMock.getAllProjectCriteria(project.id)
            } returns listOf(exclusionCriterion, hardExclusionCriterion)
            coJustRun {
                projectPaperRepoMock.updateProjectPaperDecision(project.id, paperId, PaperDecision.DECLINED)
            }
            coJustRun {
                projectRepoMock.updateProject(getUpdateProjectStatusRequest(project.id), setOf(ProjectField.STATUS))
            }

            service.createReview(createReviewRequest)

            coVerify(exactly = 1) {
                projectPaperRepoMock.updateProjectPaperDecision(project.id, paperId, PaperDecision.DECLINED)
            }
        }

    @Test
    fun `When required review count is exceeded and the latest review is REVIEW_DECISION_DECLINED, then final paper decision is REVIEW_DECISION_DECLINED`() =
        runTest {
            val project = DataBuilder.createExampleProject(
                id = project.id,
                reviewDecisionMatrix = DataBuilder.createExampleReviewDecisionMatrix(numberOfReviewers = 2),
            )
            val firstReview = DataBuilder.createExampleReview(
                projectId = project.id,
                paperId = paperId,
                decision = ReviewDecision.MAYBE,
                userId = UUID.randomUUID(),
            )
            val secondReview = DataBuilder.createExampleReview(
                projectId = project.id,
                paperId = paperId,
                decision = ReviewDecision.ACCEPTED,
                userId = UUID.randomUUID(),
            )
            val declineReview = DataBuilder.createExampleReview(
                projectId = project.id,
                paperId = paperId,
                decision = ReviewDecision.DECLINED,
                userId = userId,
            )
            val createReviewRequest = validCreateReviewRequest.copy(decision = ReviewDecision.DECLINED)

            mockCreateReview(
                project = project,
                existingReviews = listOf(firstReview, secondReview),
                stopBefore = reviewRepoMock::createReview,
            )
            coEvery {
                reviewRepoMock.createReview(createReviewRequest, userId)
            } returns Result.success(declineReview)
            coEvery { criterionRepoMock.getAllProjectCriteria(project.id) } returns listOf(defaultProjectCriterion)
            coJustRun {
                projectPaperRepoMock.updateProjectPaperDecision(project.id, paperId, PaperDecision.DECLINED)
            }
            coJustRun {
                projectRepoMock.updateProject(getUpdateProjectStatusRequest(project.id), setOf(ProjectField.STATUS))
            }

            service.createReview(createReviewRequest)
            coVerify(exactly = 1) {
                projectPaperRepoMock.updateProjectPaperDecision(project.id, paperId, PaperDecision.DECLINED)
            }
        }

    @Test
    fun `When hard exclusion criterion is selected but review is REVIEW_DECISION_ACCEPTED, then normal decision matrix is used`() =
        runTest {
            val hardExclusionCriterion = DataBuilder.createExampleProjectCriterion(
                category = CriterionCategory.HARD_EXCLUSION,
            )
            val acceptedReview = DataBuilder.createExampleReview(
                projectId = project.id,
                paperId = paperId,
                decision = ReviewDecision.ACCEPTED,
                userId = userId,
            )
            val createReviewRequest = validCreateReviewRequest.copy(
                decision = ReviewDecision.ACCEPTED,
                selectedCriteriaIds = selectedCriteriaIds + listOf(hardExclusionCriterion.id),
            )

            mockCreateReview(stopBefore = reviewRepoMock::createReview)
            coEvery {
                reviewRepoMock.createReview(createReviewRequest, userId)
            } returns Result.success(acceptedReview)
            coEvery {
                criterionRepoMock.getAllProjectCriteria(project.id)
            } returns listOf(defaultProjectCriterion, hardExclusionCriterion)
            coJustRun {
                projectPaperRepoMock.updateProjectPaperDecision(project.id, paperId, PaperDecision.IN_REVIEW)
            }
            coJustRun {
                projectRepoMock.updateProject(getUpdateProjectStatusRequest(project.id), setOf(ProjectField.STATUS))
            }

            service.createReview(createReviewRequest)
            coVerify(exactly = 1) {
                projectPaperRepoMock.updateProjectPaperDecision(project.id, paperId, PaperDecision.IN_REVIEW)
            }
        }

    @Test
    fun `When the project has already status ACTIVE_LOCKED, then the status is not updated again`() = runTest {
        val project = project.copy(status = ProjectStatus.ACTIVE_LOCKED)
        val createReviewRequest = validCreateReviewRequest.copy(decision = ReviewDecision.ACCEPTED)

        mockCreateReview(project)

        service.createReview(createReviewRequest)

        coVerify(exactly = 0) { projectRepoMock.updateProject(any(), any()) }
    }

    @Test
    fun `When the repo rejects the selected criteria, then the exception is thrown and nothing else is updated`() =
        runTest {
            val foreignCriterionId = UUID.randomUUID()
            val createReviewRequest = validCreateReviewRequest.copy(
                selectedCriteriaIds = listOf(defaultCriterion, foreignCriterionId),
            )
            mockCreateReview(stopBefore = reviewRepoMock::createReview)
            coEvery {
                reviewRepoMock.createReview(createReviewRequest, userId)
            } returns Result.failure(CriteriaNotInProjectException(listOf(foreignCriterionId), project.id))

            assertThrows<CriteriaNotInProjectException> { service.createReview(createReviewRequest) }
            coVerify(exactly = 0) { projectPaperRepoMock.updateProjectPaperDecision(any(), any(), any()) }
            coVerify(exactly = 0) { projectRepoMock.updateProject(any(), any()) }
        }
}
