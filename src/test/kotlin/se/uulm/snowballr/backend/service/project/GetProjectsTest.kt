package se.uulm.snowballr.backend.service.project

import io.mockk.coEvery
import io.mockk.coJustRun
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EmptySource
import org.junit.jupiter.params.provider.NullSource
import se.uulm.snowballr.backend.DataBuilder
import se.uulm.snowballr.backend.TestSpecificException
import se.uulm.snowballr.backend.model.dto.project.ProjectStatus

class GetProjectsTest : ProjectServiceTest() {
    private val currentUser = DataBuilder.createExampleUser()
    private val project = DataBuilder.createExampleProject()

    @Nested
    inner class WithoutUser {
        @Test
        fun `When the user may not read all projects, then a TestSpecificException is thrown`() = runTest {
            mockCurrentUser(currentUser)
            coEvery { projectAccessCheckerMock.isAllowedToReadAllProjects(currentUser) } throws TestSpecificException()

            assertThrows<TestSpecificException> { service.getProjects(userId = null, statuses = null) }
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

        @ParameterizedTest
        @NullSource
        @EmptySource
        fun `When no statuses are given, then the active and active-locked projects are returned`(
            statuses: Set<ProjectStatus>?,
        ) = runTest {
            mockCurrentUser(currentUser)
            coJustRun { projectAccessCheckerMock.isAllowedToReadAllProjects(currentUser) }
            coEvery {
                projectRepoMock.getAllProjects(setOf(ProjectStatus.ACTIVE, ProjectStatus.ACTIVE_LOCKED))
            } returns listOf(project)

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

            assertThrows<TestSpecificException> { service.getProjects(userId = requestedUser.id, statuses = null) }
        }

        @Test
        fun `When the user may not read the user's projects, then a TestSpecificException is thrown`() = runTest {
            mockCurrentUser(currentUser)
            coEvery { userRepoMock.getUserById(requestedUser.id) } returns Result.success(requestedUser)
            coEvery {
                projectAccessCheckerMock.isAllowedToReadUserProjects(currentUser, requestedUser.id)
            } throws TestSpecificException()

            assertThrows<TestSpecificException> { service.getProjects(userId = requestedUser.id, statuses = null) }
        }

        @Test
        fun `When the user requests their own projects without statuses, then their active projects are returned`() =
            runTest {
                mockCurrentUser(currentUser)
                coJustRun { projectAccessCheckerMock.isAllowedToReadUserProjects(currentUser, currentUser.id) }
                coEvery {
                    projectRepoMock.getUserProjects(
                        currentUser.id,
                        setOf(ProjectStatus.ACTIVE, ProjectStatus.ACTIVE_LOCKED),
                    )
                } returns listOf(project)

                val result = service.getProjects(userId = currentUser.id, statuses = null)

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
