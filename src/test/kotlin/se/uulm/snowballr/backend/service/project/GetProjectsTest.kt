package se.uulm.snowballr.backend.service.project

import io.mockk.coEvery
import io.mockk.coJustRun
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import se.uulm.snowballr.backend.DataBuilder
import se.uulm.snowballr.backend.TestSpecificException
import se.uulm.snowballr.backend.model.dto.project.ProjectStatus

class GetProjectsTest : ProjectServiceTest() {
    private val currentUser = DataBuilder.createExampleUser()
    private val project = DataBuilder.createExampleProject()
    private val activeStatuses = setOf(ProjectStatus.ACTIVE, ProjectStatus.ACTIVE_LOCKED)

    @Nested
    inner class WithoutUser {
        @Test
        fun `When the user may not read all projects, then a TestSpecificException is thrown`() = runTest {
            mockCurrentUser(currentUser)
            coEvery { projectAccessCheckerMock.isAllowedToReadAllProjects(currentUser) } throws TestSpecificException()

            assertThrows<TestSpecificException> { service.getProjects(userId = null, statuses = activeStatuses) }
        }

        @Test
        fun `When statuses are given and the user may read all projects, then the projects with them are returned`() =
            runTest {
                val statuses = setOf(ProjectStatus.ARCHIVED, ProjectStatus.CLEARED)
                mockCurrentUser(currentUser)
                coJustRun { projectAccessCheckerMock.isAllowedToReadAllProjects(currentUser) }
                coEvery { projectRepoMock.getAllProjects(statuses) } returns listOf(project)

                val result = service.getProjects(userId = null, statuses = statuses)

                assertEquals(1, result.size)
                assertProjectEquality(project, result.first())
            }
    }

    @Nested
    inner class WithUser {
        private val requestedUser = DataBuilder.createExampleUser()

        @Test
        fun `When retrieving the requested user fails, then a TestSpecificException is thrown`() = runTest {
            mockCurrentUser(currentUser)
            coEvery { userRepoMock.getUserById(requestedUser.id) } returns Result.failure(TestSpecificException())

            assertThrows<TestSpecificException> { service.getProjects(requestedUser.id, activeStatuses) }
        }

        @Test
        fun `When the user may not read the user's projects, then a TestSpecificException is thrown`() = runTest {
            mockCurrentUser(currentUser)
            coEvery { userRepoMock.getUserById(requestedUser.id) } returns Result.success(requestedUser)
            coEvery {
                projectAccessCheckerMock.isAllowedToReadUserProjects(currentUser, requestedUser.id)
            } throws TestSpecificException()

            assertThrows<TestSpecificException> { service.getProjects(requestedUser.id, activeStatuses) }
        }

        @Test
        fun `When the user requests their own projects, then the projects with the given statuses are returned`() =
            runTest {
                mockCurrentUser(currentUser)
                coJustRun { projectAccessCheckerMock.isAllowedToReadUserProjects(currentUser, currentUser.id) }
                coEvery {
                    projectRepoMock.getUserProjects(currentUser.id, activeStatuses)
                } returns listOf(project)

                val result = service.getProjects(userId = currentUser.id, statuses = activeStatuses)

                assertEquals(1, result.size)
                assertProjectEquality(project, result.first())
            }

        @Test
        fun `When statuses are given and the user may read the user's projects, then the matching ones are returned`() =
            runTest {
                val statuses = setOf(ProjectStatus.DELETED)
                mockCurrentUser(currentUser)
                coEvery { userRepoMock.getUserById(requestedUser.id) } returns Result.success(requestedUser)
                coJustRun { projectAccessCheckerMock.isAllowedToReadUserProjects(currentUser, requestedUser.id) }
                coEvery { projectRepoMock.getUserProjects(requestedUser.id, statuses) } returns listOf(project)

                val result = service.getProjects(userId = requestedUser.id, statuses = statuses)

                assertEquals(1, result.size)
                assertProjectEquality(project, result.first())
            }
    }
}
