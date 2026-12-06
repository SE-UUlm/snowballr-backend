package se.uulm.snowballr.backend.repository

import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import se.uulm.snowballr.backend.model.dto.review.ReviewDecision
import se.uulm.snowballr.backend.model.exception.NotFoundException
import se.uulm.snowballr.backend.model.exception.invalidargument.CriteriaNotInProjectException
import se.uulm.snowballr.backend.model.exception.notfound.entity.ProjectPaperNotFoundException
import se.uulm.snowballr.backend.model.incoming.review.CreateReviewRequest
import se.uulm.snowballr.backend.repository.RepositoryHelper.assignCriterionToReview
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertCriterionAndGetId
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertPaperAndGetId
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertProjectAndGetId
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertProjectPaperAndGetId
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertReviewAndGetId
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertUserAndGetId
import se.uulm.snowballr.backend.repository.association.ReviewHasCriterionTableRepo
import se.uulm.snowballr.backend.table.CriterionTable
import se.uulm.snowballr.backend.table.PaperTable
import se.uulm.snowballr.backend.table.ProjectTable
import se.uulm.snowballr.backend.table.ReviewTable
import se.uulm.snowballr.backend.table.association.ProjectPaperTable
import se.uulm.snowballr.backend.table.association.ReviewHasCriterionTable
import se.uulm.snowballr.backend.utils.assertResultFailure
import se.uulm.snowballr.backend.utils.assertResultSuccess
import java.sql.SQLException
import java.util.UUID
import kotlin.test.assertContains

class ReviewTableRepoTest : RepositoryTest(
    arrayOf(
        ReviewTable,
        ProjectTable,
        ProjectPaperTable,
        PaperTable,
        ReviewHasCriterionTable,
        CriterionTable,
    ),
    true,
) {
    private val repo = ReviewTableRepo(db)
    private val reviewHasCriterionRepo = ReviewHasCriterionTableRepo(db)

    @Nested
    inner class GetReviewById {
        @Test
        fun `When a review is found, then a successful result with the correct review is returned`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            val paperId = insertPaperAndGetId()
            val projectPaperId =
                insertProjectPaperAndGetId(paperId = paperId, projectId = projectId, createdBy = testUserId)
            val reviewId = insertReviewAndGetId(projectPaperId, userId = testUserId)
            val result = repo.getReviewById(reviewId)

            val review = assertResultSuccess(result)
            assertEquals(reviewId, review.id)
            assertEquals(projectId, review.projectId)
            assertEquals(paperId, review.paperId)
            assertEquals(testUserId, review.userId)
            assertEquals(ReviewDecision.ACCEPTED, review.decision)
        }

        @Test
        fun `When a review is not found, then a failed result with a NotFoundException is returned`() = runTest {
            val result = repo.getReviewById(UUID.randomUUID())

            assertResultFailure<NotFoundException>(result)
        }
    }

    @Nested
    inner class GetAllReviewsForProjectPaper {
        @Test
        fun `When the project paper has reviews, then the reviews are correctly returned`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            val paperId = insertPaperAndGetId()
            val projectPaperId =
                insertProjectPaperAndGetId(paperId = paperId, projectId = projectId, createdBy = testUserId)
            val reviewId = insertReviewAndGetId(projectPaperId, userId = testUserId)
            val reviews = repo.getAllReviewsForProjectPaper(projectId, paperId)

            assertThat(reviews).hasSize(1)
            assertThat(reviews).anyMatch { it.id == reviewId }
        }

        @Test
        fun `When the project paper has no reviews, then an empty list is returned`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            val paperId1 = insertPaperAndGetId()
            val paperId2 = insertPaperAndGetId()
            insertProjectPaperAndGetId(
                paperId = paperId1,
                projectId = projectId,
                createdBy = testUserId,
            )
            val reviewProjectPaperId = insertProjectPaperAndGetId(
                paperId = paperId2,
                projectId = projectId,
                createdBy = testUserId,
            )
            val reviewId = insertReviewAndGetId(reviewProjectPaperId, userId = testUserId)
            val reviews = repo.getAllReviewsForProjectPaper(projectId, paperId1)

            assertThat(reviews).hasSize(0)
            assertThat(reviews).noneMatch { it.id == reviewId }
        }

        @Test
        fun `When the project paper has reviews and other reviews exist too, then only the project paper reviews are returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId1 = insertPaperAndGetId()
                val paperId2 = insertPaperAndGetId()
                val projectPaperId1 = insertProjectPaperAndGetId(
                    paperId = paperId1,
                    projectId = projectId,
                    createdBy = testUserId,
                )
                val projectPaperId2 = insertProjectPaperAndGetId(
                    paperId = paperId2,
                    projectId = projectId,
                    createdBy = testUserId,
                )
                val reviewId1 = insertReviewAndGetId(projectPaperId1, userId = testUserId)
                val reviewId2 = insertReviewAndGetId(projectPaperId2, userId = testUserId)
                val reviews = repo.getAllReviewsForProjectPaper(projectId, paperId1)

                assertThat(reviews).hasSize(1)
                assertThat(reviews).anyMatch { it.id == reviewId1 }
                assertThat(reviews).noneMatch { it.id == reviewId2 }
            }
    }

    @Nested
    inner class GetAllReviewsWithSelectedCriteriaIdsForProjectPaper {
        @Test
        fun `When the project paper has reviews with selected criteria, then the reviews are correctly returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                val projectPaperId =
                    insertProjectPaperAndGetId(paperId = paperId, projectId = projectId, createdBy = testUserId)
                val reviewId = insertReviewAndGetId(projectPaperId, userId = testUserId)
                val criterionId1 = insertCriterionAndGetId(projectId = projectId, createdBy = testUserId)
                assignCriterionToReview(reviewId, criterionId1)
                val criterionId2 = insertCriterionAndGetId(projectId = projectId, createdBy = testUserId)
                assignCriterionToReview(reviewId, criterionId2)
                val reviews = repo.getAllReviewsWithSelectedCriteriaIdsForProjectPaper(projectId, paperId)

                assertThat(reviews).hasSize(1)
                assertThat(reviews).anyMatch { it.review.id == reviewId }
                val reviewWithCriteria = reviews[0]
                assertThat(reviewWithCriteria.selectedCriteriaIds).hasSize(2)
                assertThat(reviewWithCriteria.selectedCriteriaIds).contains(criterionId1, criterionId2)
            }

        @Test
        fun `When the project paper has no reviews, then an empty list is returned`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            val paperId1 = insertPaperAndGetId()
            val paperId2 = insertPaperAndGetId()
            insertProjectPaperAndGetId(
                paperId = paperId1,
                projectId = projectId,
                createdBy = testUserId,
            )
            val reviewProjectPaperId = insertProjectPaperAndGetId(
                paperId = paperId2,
                projectId = projectId,
                createdBy = testUserId,
            )
            val reviewId = insertReviewAndGetId(reviewProjectPaperId, userId = testUserId)
            val criterionId = insertCriterionAndGetId(projectId = projectId, createdBy = testUserId)
            assignCriterionToReview(reviewId, criterionId)
            val reviews = repo.getAllReviewsWithSelectedCriteriaIdsForProjectPaper(projectId, paperId1)

            assertThat(reviews).hasSize(0)
            assertThat(reviews).noneMatch { it.review.id == reviewId }
        }

        @Test
        fun `When the project paper has reviews and other reviews exist too, then only the project paper reviews are returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId1 = insertPaperAndGetId()
                val paperId2 = insertPaperAndGetId()
                val projectPaperId1 = insertProjectPaperAndGetId(
                    paperId = paperId1,
                    projectId = projectId,
                    createdBy = testUserId,
                )
                val projectPaperId2 = insertProjectPaperAndGetId(
                    paperId = paperId2,
                    projectId = projectId,
                    createdBy = testUserId,
                )
                val reviewId1 = insertReviewAndGetId(projectPaperId1, userId = testUserId)
                val criterionId1 = insertCriterionAndGetId(projectId = projectId, createdBy = testUserId)
                assignCriterionToReview(reviewId1, criterionId1)
                val reviewId2 = insertReviewAndGetId(projectPaperId2, userId = testUserId)
                val criterionId2 = insertCriterionAndGetId(projectId = projectId, createdBy = testUserId)
                assignCriterionToReview(reviewId2, criterionId2)
                val reviews = repo.getAllReviewsWithSelectedCriteriaIdsForProjectPaper(projectId, paperId1)

                assertThat(reviews).hasSize(1)
                assertThat(reviews).anyMatch { it.review.id == reviewId1 }
                assertThat(reviews).noneMatch { it.review.id == reviewId2 }
                val review = reviews[0]
                assertThat(review.selectedCriteriaIds).hasSize(1)
                assertThat(review.selectedCriteriaIds).contains(criterionId1)
            }
    }

    @Nested
    inner class GetAllReviewsWithSelectedCriteriaIdsForProject {
        @Test
        fun `When the project has no reviews, then an empty list is returned`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            insertProjectPaperAndGetId(paperId = insertPaperAndGetId(), projectId = projectId, createdBy = testUserId)

            val reviews = repo.getAllReviewsWithSelectedCriteriaIdsForProject(projectId)

            assertThat(reviews).isEmpty()
        }

        @Test
        fun `When several project papers have reviews, then the reviews of all of them are returned with their criteria`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId1 = insertPaperAndGetId()
                val paperId2 = insertPaperAndGetId()
                val projectPaperId1 =
                    insertProjectPaperAndGetId(paperId = paperId1, projectId = projectId, createdBy = testUserId)
                val projectPaperId2 =
                    insertProjectPaperAndGetId(paperId = paperId2, projectId = projectId, createdBy = testUserId)
                val otherUserId = insertUserAndGetId(email = "other@example.com")
                val reviewId1 = insertReviewAndGetId(projectPaperId1, userId = testUserId)
                val reviewId2 = insertReviewAndGetId(projectPaperId1, userId = otherUserId)
                val reviewId3 = insertReviewAndGetId(projectPaperId2, userId = testUserId)
                val criterionId1 = insertCriterionAndGetId(projectId = projectId, createdBy = testUserId)
                val criterionId2 = insertCriterionAndGetId(projectId = projectId, createdBy = testUserId)
                assignCriterionToReview(reviewId1, criterionId1)
                assignCriterionToReview(reviewId1, criterionId2)
                assignCriterionToReview(reviewId3, criterionId2)

                val reviews = repo.getAllReviewsWithSelectedCriteriaIdsForProject(projectId)
                    .associateBy { it.review.id }

                assertThat(reviews.keys).containsExactlyInAnyOrder(reviewId1, reviewId2, reviewId3)
                assertThat(reviews.getValue(reviewId1).review.paperId).isEqualTo(paperId1)
                assertThat(reviews.getValue(reviewId1).selectedCriteriaIds)
                    .containsExactlyInAnyOrder(criterionId1, criterionId2)
                assertThat(reviews.getValue(reviewId2).review.paperId).isEqualTo(paperId1)
                assertThat(reviews.getValue(reviewId2).selectedCriteriaIds).isEmpty()
                assertThat(reviews.getValue(reviewId3).review.paperId).isEqualTo(paperId2)
                assertThat(reviews.getValue(reviewId3).selectedCriteriaIds).containsExactly(criterionId2)
            }

        @Test
        fun `When another project has reviews for the same paper, then only the reviews of the requested project are returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val otherProjectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                val projectPaperId =
                    insertProjectPaperAndGetId(paperId = paperId, projectId = projectId, createdBy = testUserId)
                val otherProjectPaperId =
                    insertProjectPaperAndGetId(paperId = paperId, projectId = otherProjectId, createdBy = testUserId)
                val reviewId = insertReviewAndGetId(projectPaperId, userId = testUserId)
                insertReviewAndGetId(otherProjectPaperId, userId = testUserId)

                val reviews = repo.getAllReviewsWithSelectedCriteriaIdsForProject(projectId)

                assertThat(reviews.map { it.review.id }).containsExactly(reviewId)
            }
    }

    @Nested
    inner class CreateReview {
        private fun createReviewRequest(projectId: UUID, paperId: UUID, selectedCriteriaIds: List<UUID> = emptyList()) =
            CreateReviewRequest(
                projectId = projectId,
                paperId = paperId,
                decision = ReviewDecision.ACCEPTED,
                selectedCriteriaIds = selectedCriteriaIds,
            )

        @Test
        fun `When a review is created, then the correct review is returned`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            val paperId = insertPaperAndGetId()
            insertProjectPaperAndGetId(paperId = paperId, projectId = projectId, createdBy = testUserId)
            val userId = insertUserAndGetId(email = "existing.reviewer@example.com")

            val review = repo.createReview(createReviewRequest(projectId, paperId), userId).getOrThrow()

            assertEquals(projectId, review.projectId)
            assertEquals(paperId, review.paperId)
            assertEquals(ReviewDecision.ACCEPTED, review.decision)
            assertEquals(userId, review.userId)
        }

        @Test
        fun `When a review is created for a paper that is not in the project, then a ProjectPaperNotFoundException is returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()

                val result = repo.createReview(createReviewRequest(projectId, paperId), testUserId)

                assertResultFailure<ProjectPaperNotFoundException>(result)
            }

        @Test
        fun `When a review is created, but the assigned user does not exist, then a SQLException is thrown`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                insertProjectPaperAndGetId(paperId = paperId, projectId = projectId, createdBy = testUserId)

                assertThrows<SQLException> {
                    repo.createReview(createReviewRequest(projectId, paperId), UUID.randomUUID())
                }
            }

        @Test
        fun `When a review is created, but the user already reviewed this project paper, then a SQLException is thrown`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                val projectPaperId =
                    insertProjectPaperAndGetId(paperId = paperId, projectId = projectId, createdBy = testUserId)
                val userId = insertUserAndGetId(email = "double.reviewing.user@example.com")
                insertReviewAndGetId(projectPaperId, userId)

                assertThrows<SQLException> {
                    repo.createReview(createReviewRequest(projectId, paperId), userId)
                }
            }

        @Test
        fun `When a review is created with criteria, then the correct review is created and the criteria are stored correctly`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                insertProjectPaperAndGetId(paperId = paperId, projectId = projectId, createdBy = testUserId)
                val userId = insertUserAndGetId(email = "reviewing.user.with.criteria@example.com")
                val selectedCriterion = insertCriterionAndGetId(projectId = projectId, createdBy = testUserId)

                val createReviewWithCriteriaRequest = createReviewRequest(projectId, paperId, listOf(selectedCriterion))

                val review = repo.createReview(createReviewWithCriteriaRequest, userId).getOrThrow()

                val selectedCriteria = reviewHasCriterionRepo.getSelectedCriteriaIdsForReviewById(review.id)
                assertThat(selectedCriteria).hasSize(1)
                assertContains(selectedCriteria, selectedCriterion)
            }

        @Test
        fun `When a review is created with a criterion of another project, then a CriteriaNotInProjectException is returned and nothing is stored`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val otherProjectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                insertProjectPaperAndGetId(
                    paperId = paperId,
                    projectId = projectId,
                    createdBy = testUserId,
                )
                val projectCriterion = insertCriterionAndGetId(projectId = projectId, createdBy = testUserId)
                val foreignCriterion = insertCriterionAndGetId(projectId = otherProjectId, createdBy = testUserId)
                val request = createReviewRequest(projectId, paperId, listOf(projectCriterion, foreignCriterion))

                val result = repo.createReview(request, testUserId)

                assertResultFailure<CriteriaNotInProjectException>(result)
                assertThat(repo.getAllReviewsForProjectPaper(projectId, paperId)).isEmpty()
            }

        @Test
        fun `When a review is created with a user criterion, then a CriteriaNotInProjectException is returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                insertProjectPaperAndGetId(
                    paperId = paperId,
                    projectId = projectId,
                    createdBy = testUserId,
                )
                val userCriterion = insertCriterionAndGetId(projectId = null, createdBy = testUserId)

                val result = repo.createReview(
                    createReviewRequest(projectId, paperId, listOf(userCriterion)),
                    testUserId,
                )

                assertResultFailure<CriteriaNotInProjectException>(result)
            }

        @Test
        fun `When a review is created with a non-existing criterion, then a CriteriaNotInProjectException is returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                insertProjectPaperAndGetId(
                    paperId = paperId,
                    projectId = projectId,
                    createdBy = testUserId,
                )

                val result =
                    repo.createReview(
                        createReviewRequest(projectId, paperId, listOf(UUID.randomUUID())),
                        testUserId,
                    )

                assertResultFailure<CriteriaNotInProjectException>(result)
            }
    }
}
