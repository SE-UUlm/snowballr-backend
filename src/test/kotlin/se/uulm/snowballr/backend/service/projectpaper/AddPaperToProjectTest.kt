package se.uulm.snowballr.backend.service.projectpaper

import io.mockk.coEvery
import io.mockk.coJustRun
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import se.uulm.snowballr.backend.DataBuilder
import se.uulm.snowballr.backend.TestSpecificException
import se.uulm.snowballr.backend.model.dto.project.Project
import se.uulm.snowballr.backend.model.exception.invalidargument.StageOutOfRangeException
import java.util.UUID

class AddPaperToProjectTest : ProjectPaperServiceTest() {
    @Test
    fun `When a user adds a paper to a project and has access, then the created project paper has the correct values`() =
        runTest {
            val user = DataBuilder.createExampleUser()
            val project = DataBuilder.createExampleProject()
            val projectResult = Result.success(project)
            val paper = DataBuilder.createExamplePaper()
            val projectPaper = DataBuilder.createExampleProjectPaper(projectId = project.id, paperId = paper.id)

            val backwardReferences = listOf(UUID.randomUUID(), UUID.randomUUID())
            val criteriaIds0 = listOf(UUID.randomUUID(), UUID.randomUUID())
            val criteriaIds1 = listOf(UUID.randomUUID(), UUID.randomUUID())
            val reviews = listOf(
                DataBuilder.createExampleReviewWithSelectedCriteriaIds(selectedCriteriaIds = criteriaIds0),
                DataBuilder.createExampleReviewWithSelectedCriteriaIds(selectedCriteriaIds = criteriaIds1),
            )

            mockCurrentUser(user)
            coJustRun { projectPaperAccessCheckerMock.isAllowedToAddPaperToProject(user, project.id, projectResult) }
            coEvery { projectRepoMock.getProjectById(project.id) } returns projectResult
            coEvery { paperRepoMock.getPaperById(paper.id) } returns Result.success(paper)
            coEvery {
                projectPaperRepoMock.addPapersToProject(project.id, setOf(paper.id), 0, user.id)
            } returns listOf(projectPaper)
            coEvery { citationRepoMock.getBackwardReferencedPaperIdsOfPaperById(paper.id) } returns backwardReferences
            coEvery {
                reviewRepoMock.getAllReviewsWithSelectedCriteriaIdsForProjectPaper(
                    projectPaper.projectId,
                    projectPaper.paperId,
                )
            } returns reviews

            val addedProjectPaper = service.addPaperToProject(project.id, paper.id, 0)

            assertEquals(2, addedProjectPaper.reviews.size)
            val review0 = addedProjectPaper.reviews[0]
            val review1 = addedProjectPaper.reviews[1]
            assertEquals(review0.id, reviews[0].review.id)
            assertEquals(review1.id, reviews[1].review.id)

            val criteriaIdsReview0 = review0.selectedCriteriaIds
            val criteriaIdsReview1 = review1.selectedCriteriaIds
            assertEquals(2, criteriaIdsReview0.size)
            assertEquals(2, criteriaIdsReview1.size)
            assertEquals(criteriaIds0[0], criteriaIdsReview0[0])
            assertEquals(criteriaIds0[1], criteriaIdsReview0[1])
            assertEquals(criteriaIds1[0], criteriaIdsReview1[0])
            assertEquals(criteriaIds1[1], criteriaIdsReview1[1])
        }

    @Test
    fun `When a user adds a paper to a project that already is part of the project, then the paper is not added again`() =
        runTest {
            val user = DataBuilder.createExampleUser()
            val project = DataBuilder.createExampleProject()
            val projectResult = Result.success(project)
            val paper = DataBuilder.createExamplePaper()
            val projectPaper = DataBuilder.createExampleProjectPaper(projectId = project.id, paperId = paper.id)

            mockCurrentUser(user)
            coEvery { projectRepoMock.getProjectById(project.id) } returns projectResult
            coJustRun { projectPaperAccessCheckerMock.isAllowedToAddPaperToProject(user, project.id, projectResult) }
            coEvery { paperRepoMock.getPaperById(paper.id) } returns Result.success(paper)
            coEvery {
                projectPaperRepoMock.addPapersToProject(project.id, setOf(paper.id), 0, user.id)
            } returns emptyList()
            coEvery { projectPaperRepoMock.getProjectPaper(project.id, paper.id) } returns Result.success(projectPaper)
            coEvery { citationRepoMock.getBackwardReferencedPaperIdsOfPaperById(paper.id) } returns emptyList()
            coEvery {
                reviewRepoMock.getAllReviewsWithSelectedCriteriaIdsForProjectPaper(
                    projectPaper.projectId,
                    projectPaper.paperId,
                )
            } returns emptyList()

            val addedProjectPaper = service.addPaperToProject(project.id, paper.id, 0)

            assertEquals(projectPaper.localPaperId, addedProjectPaper.localPaperId)
        }

    @Test
    fun `When a user adds a paper to a project, but has no access, then a TestSpecificException is thrown`() = runTest {
        val user = DataBuilder.createExampleUser()
        val project = DataBuilder.createExampleProject()
        val projectResult = Result.success(project)
        val paper = DataBuilder.createExamplePaper()

        mockCurrentUser(user)
        coEvery {
            projectPaperAccessCheckerMock.isAllowedToAddPaperToProject(user, project.id, projectResult)
        } throws TestSpecificException()
        coEvery { projectRepoMock.getProjectById(project.id) } returns projectResult

        assertThrows<TestSpecificException> { service.addPaperToProject(project.id, paper.id, 0) }
    }

    @Test
    fun `When retrieving the project fails, then a TestSpecificException is thrown`() = runTest {
        val user = DataBuilder.createExampleUser()
        val project = DataBuilder.createExampleProject()
        val projectResult = Result.failure<Project>(TestSpecificException())
        val paper = DataBuilder.createExamplePaper()

        mockCurrentUser(user)
        coJustRun { projectPaperAccessCheckerMock.isAllowedToAddPaperToProject(user, project.id, projectResult) }
        coEvery { projectRepoMock.getProjectById(project.id) } returns projectResult

        assertThrows<TestSpecificException> { service.addPaperToProject(project.id, paper.id, 0) }
    }

    @Test
    fun `When retrieving the paper fails, then a TestSpecificException is thrown`() = runTest {
        val user = DataBuilder.createExampleUser()
        val project = DataBuilder.createExampleProject()
        val projectResult = Result.success(project)
        val paper = DataBuilder.createExamplePaper()

        mockCurrentUser(user)
        coJustRun { projectPaperAccessCheckerMock.isAllowedToAddPaperToProject(user, project.id, projectResult) }
        coEvery { projectRepoMock.getProjectById(project.id) } returns projectResult
        coEvery { paperRepoMock.getPaperById(paper.id) } throws TestSpecificException()

        assertThrows<TestSpecificException> { service.addPaperToProject(project.id, paper.id, 0) }
    }

    @Test
    fun `When the requested stage is greater than the projects max stage, then a StageOutOfRangeException is thrown`() =
        runTest {
            val user = DataBuilder.createExampleUser()
            val project = DataBuilder.createExampleProject()
            val projectResult = Result.success(project)
            val paper = DataBuilder.createExamplePaper()

            mockCurrentUser(user)
            coJustRun { projectPaperAccessCheckerMock.isAllowedToAddPaperToProject(user, project.id, projectResult) }
            coEvery { projectRepoMock.getProjectById(project.id) } returns projectResult
            coEvery { paperRepoMock.getPaperById(paper.id) } returns Result.success(paper)

            assertThrows<StageOutOfRangeException> { service.addPaperToProject(project.id, paper.id, 1) }
        }

    @Test
    fun `When the requested stage is negative, then a StageOutOfRangeException is thrown`() = runTest {
        val user = DataBuilder.createExampleUser()
        val project = DataBuilder.createExampleProject()
        val projectResult = Result.success(project)
        val paper = DataBuilder.createExamplePaper()

        mockCurrentUser(user)
        coJustRun { projectPaperAccessCheckerMock.isAllowedToAddPaperToProject(user, project.id, projectResult) }
        coEvery { projectRepoMock.getProjectById(project.id) } returns projectResult
        coEvery { paperRepoMock.getPaperById(paper.id) } returns Result.success(paper)

        assertThrows<StageOutOfRangeException> { service.addPaperToProject(project.id, paper.id, -1) }
    }
}
