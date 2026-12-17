package se.uulm.snowballr.backend.service.project

import io.mockk.coEvery
import io.mockk.coJustRun
import io.mockk.coVerify
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import se.uulm.snowballr.backend.DataBuilder
import se.uulm.snowballr.backend.TestSpecificException
import se.uulm.snowballr.backend.model.AccessType
import se.uulm.snowballr.backend.model.dto.project.Project
import se.uulm.snowballr.backend.model.dto.project.ProjectField
import se.uulm.snowballr.backend.model.dto.project.ProjectStatus
import se.uulm.snowballr.backend.model.exception.FailedPreconditionException
import se.uulm.snowballr.backend.model.fetcher.FetcherInformationWithId
import se.uulm.snowballr.backend.model.fetcher.FetcherOptions
import se.uulm.snowballr.backend.model.incoming.project.UpdateProjectRequest
import kotlin.test.assertContains

class UpdateProjectTest : ProjectServiceTest() {
    private fun getRequest(project: Project) = UpdateProjectRequest.fromProject(project)

    @Test
    fun `When a user updates a project, but has no access, then a TestSpecificException is thrown`() = runTest {
        val user = DataBuilder.createExampleUser()
        val project = DataBuilder.createExampleProject()

        val request = getRequest(project)

        mockCurrentUser(user)
        coEvery {
            projectAccessCheckerMock.isProjectOrServerAdmin(user, project.id, AccessType.UPDATE)
        } throws TestSpecificException()

        assertThrows<TestSpecificException> { service.updateProject(request, emptySet()) }
    }

    @Test
    fun `When retrieving the project fails, then a TestSpecificException is thrown`() = runTest {
        val user = DataBuilder.createExampleUser()
        val project = DataBuilder.createExampleProject()

        val request = getRequest(project)

        mockCurrentUser(user)
        coJustRun { projectAccessCheckerMock.isProjectOrServerAdmin(user, project.id, AccessType.UPDATE) }
        coEvery { projectRepoMock.getProjectById(project.id) } returns Result.failure(TestSpecificException())

        assertThrows<TestSpecificException> { service.updateProject(request, emptySet()) }
    }

    @Test
    fun `When a user updates a project and has access, then the correct values are returned`() = runTest {
        val user = DataBuilder.createExampleUser()
        val project = DataBuilder.createExampleProject()

        val request = getRequest(project)

        mockCurrentUser(user)
        coJustRun { projectAccessCheckerMock.isProjectOrServerAdmin(user, project.id, AccessType.UPDATE) }
        coEvery { projectRepoMock.getProjectById(project.id) } returns Result.success(project)
        coEvery { projectRepoMock.isProjectLocked(project.id) } returns false
        coEvery { projectRepoMock.updateProject(request, emptySet()) } returns project

        val result = service.updateProject(request, emptySet())

        assertProjectEquality(project, result)
    }

    @ParameterizedTest
    @EnumSource(ProjectStatus::class, names = ["DELETED", "CLEARED"])
    fun `When a user updates a deleted or cleared project, then a FailedPreconditionException is thrown`(
        status: ProjectStatus,
    ) = runTest {
        val user = DataBuilder.createExampleUser()
        val project = DataBuilder.createExampleProject(status = status)

        val updatedProject = project.copy(name = "Updated Name")
        val request = getRequest(updatedProject)

        mockCurrentUser(user)
        coJustRun { projectAccessCheckerMock.isProjectOrServerAdmin(user, project.id, AccessType.UPDATE) }
        coEvery { projectRepoMock.getProjectById(project.id) } returns Result.success(project)

        assertThrows<FailedPreconditionException> { service.updateProject(request, setOf(ProjectField.NAME)) }
    }

    @Test
    fun `When a user updates an archived project (not only status), then a FailedPreconditionException is thrown`() =
        runTest {
            val user = DataBuilder.createExampleUser()
            val project = DataBuilder.createExampleProject(status = ProjectStatus.ARCHIVED)

            val updatedProject = project.copy(name = "Updated Name", status = ProjectStatus.ACTIVE)
            val request = getRequest(updatedProject)

            mockCurrentUser(user)
            coJustRun { projectAccessCheckerMock.isProjectOrServerAdmin(user, project.id, AccessType.UPDATE) }
            coEvery { projectRepoMock.getProjectById(project.id) } returns Result.success(project)

            assertThrows<FailedPreconditionException> {
                service.updateProject(request, setOf(ProjectField.NAME, ProjectField.STATUS))
            }
        }

    @Test
    fun `When a user updates an active locked project (project settings), then a FailedPreconditionException is thrown`() =
        runTest {
            val user = DataBuilder.createExampleUser()
            val project = DataBuilder.createExampleProject(status = ProjectStatus.ACTIVE_LOCKED)

            val updatedProject = project.copy(settings = project.settings.copy(reviewMaybeAllowed = false))
            val request = getRequest(updatedProject)

            mockCurrentUser(user)
            coJustRun { projectAccessCheckerMock.isProjectOrServerAdmin(user, project.id, AccessType.UPDATE) }
            coEvery { projectRepoMock.getProjectById(project.id) } returns Result.success(project)

            assertThrows<FailedPreconditionException> {
                service.updateProject(request, setOf(ProjectField.REVIEW_MAYBE_ALLOWED))
            }
        }

    @Test
    fun `When a user updates an active locked project (not project settings), then the correct values are returned`() =
        runTest {
            val user = DataBuilder.createExampleUser()
            val project = DataBuilder.createExampleProject(status = ProjectStatus.ACTIVE_LOCKED)

            val updatedProject = project.copy(name = "Updated Name")
            val request = getRequest(updatedProject)

            mockCurrentUser(user)
            coJustRun { projectAccessCheckerMock.isProjectOrServerAdmin(user, project.id, AccessType.UPDATE) }
            coEvery { projectRepoMock.getProjectById(project.id) } returns Result.success(project)
            coEvery { projectRepoMock.isProjectLocked(project.id) } returns true
            coEvery { projectRepoMock.updateProject(request, setOf(ProjectField.NAME)) } returns updatedProject

            val result = service.updateProject(request, setOf(ProjectField.NAME))

            assertProjectEquality(updatedProject, result)
        }

    @Test
    fun `When a user updates an active project, then the correct values are returned`() = runTest {
        val user = DataBuilder.createExampleUser()
        val project = DataBuilder.createExampleProject(status = ProjectStatus.ACTIVE)

        val updatedProject = project.copy(name = "Updated Name")
        val request = getRequest(updatedProject)

        mockCurrentUser(user)
        coJustRun { projectAccessCheckerMock.isProjectOrServerAdmin(user, project.id, AccessType.UPDATE) }
        coEvery { projectRepoMock.getProjectById(project.id) } returns Result.success(project)
        coEvery { projectRepoMock.isProjectLocked(project.id) } returns false
        coEvery { projectRepoMock.updateProject(request, setOf(ProjectField.NAME)) } returns updatedProject

        val result = service.updateProject(request, setOf(ProjectField.NAME))

        assertProjectEquality(updatedProject, result)
    }

    @Test
    fun `When a user updates the fetchers of a project, then the fetchers are sanitized`() = runTest {
        val user = DataBuilder.createExampleUser()
        val project = DataBuilder.createExampleProject(fetchers = emptyMap())
        val availableFetchers = setOf(
            FetcherInformationWithId(
                id = "existent-fetcher",
                information = DataBuilder.createExampleFetcherInformation(
                    optionSchema = mapOf(
                        "existent-option" to DataBuilder.createExampleFetcherOptionsSchema(),
                    ),
                ),
            ),
        )

        val fetchers = mapOf(
            "existent-fetcher" to mapOf(
                "existent-option" to "foo",
                "non-existent-option" to "bar",
            ),
            "non-existent-fetcher" to emptyMap(),
        )
        val updatedProject = project.copy(settings = project.settings.copy(fetchers = fetchers))
        val request = getRequest(updatedProject)

        mockCurrentUser(user)
        coJustRun { projectAccessCheckerMock.isProjectOrServerAdmin(user, project.id, AccessType.UPDATE) }
        coEvery { projectRepoMock.getProjectById(project.id) } returns Result.success(project)
        coEvery { projectRepoMock.isProjectLocked(project.id) } returns false
        coEvery { fetcherManagerMock.getAvailableFetchers() } returns availableFetchers
        val finalRequest = slot<UpdateProjectRequest>()
        coEvery {
            projectRepoMock.updateProject(capture(finalRequest), setOf(ProjectField.FETCHERS))
        } returns updatedProject

        service.updateProject(request, setOf(ProjectField.FETCHERS))

        val sanitizedRequest = finalRequest.captured

        val updatedFetchers = sanitizedRequest.settings.fetchers
        assertContains(updatedFetchers.keys, "existent-fetcher")
        assertFalse(updatedFetchers.containsKey("non-existent-fetcher"))

        val existentFetcher = updatedFetchers["existent-fetcher"]
        assertInstanceOf<FetcherOptions>(existentFetcher)
        assertContains(existentFetcher.keys, "existent-option")
        assertFalse(existentFetcher.containsKey("non-existent-option"))
    }

    @Test
    fun `When a user updates the fetchers of a project and doesn't include a required option, then a FailedPreconditionException is thrown`() =
        runTest {
            val user = DataBuilder.createExampleUser()
            val project = DataBuilder.createExampleProject(fetchers = emptyMap())
            val availableFetchers = setOf(
                FetcherInformationWithId(
                    id = "fetcher",
                    information = DataBuilder.createExampleFetcherInformation(
                        optionSchema = mapOf(
                            "option1" to DataBuilder.createExampleFetcherOptionsSchema(isRequired = true),
                        ),
                    ),
                ),
            )

            val fetchers = mapOf(
                "fetcher" to emptyMap<String, String>(),
            )
            val updatedProject = project.copy(settings = project.settings.copy(fetchers = fetchers))
            val request = getRequest(updatedProject)

            mockCurrentUser(user)
            coJustRun { projectAccessCheckerMock.isProjectOrServerAdmin(user, project.id, AccessType.UPDATE) }
            coEvery { projectRepoMock.getProjectById(project.id) } returns Result.success(project)
            coEvery { projectRepoMock.isProjectLocked(project.id) } returns false
            coEvery { fetcherManagerMock.getAvailableFetchers() } returns availableFetchers

            assertThrows<FailedPreconditionException> {
                service.updateProject(request, setOf(ProjectField.FETCHERS))
            }
        }

    @Test
    fun `When a user updates the fetchers of a project and keeps a required option empty, then a FailedPreconditionException is thrown`() =
        runTest {
            val user = DataBuilder.createExampleUser()
            val project = DataBuilder.createExampleProject(fetchers = emptyMap())
            val availableFetchers = setOf(
                FetcherInformationWithId(
                    id = "fetcher",
                    information = DataBuilder.createExampleFetcherInformation(
                        optionSchema = mapOf(
                            "option1" to DataBuilder.createExampleFetcherOptionsSchema(isRequired = true),
                        ),
                    ),
                ),
            )

            val fetchers = mapOf(
                "fetcher" to mapOf(
                    "option1" to "",
                ),
            )
            val updatedProject = project.copy(settings = project.settings.copy(fetchers = fetchers))
            val request = getRequest(updatedProject)

            mockCurrentUser(user)
            coJustRun { projectAccessCheckerMock.isProjectOrServerAdmin(user, project.id, AccessType.UPDATE) }
            coEvery { projectRepoMock.getProjectById(project.id) } returns Result.success(project)
            coEvery { projectRepoMock.isProjectLocked(project.id) } returns false
            coEvery { fetcherManagerMock.getAvailableFetchers() } returns availableFetchers

            assertThrows<FailedPreconditionException> {
                service.updateProject(request, setOf(ProjectField.FETCHERS))
            }
        }

    /**
     * Every pair of current and requested status, sent with only the `status` field, as the status endpoint does.
     */
    @Nested
    inner class StatusChange {
        private val statusField = setOf(ProjectField.STATUS)

        /**
         * Stubs an authorized update of a project with the [current] status and returns it with the request. Whether
         * the project [isLocked] is only stubbed if given and an active status is requested, since only then is it read.
         */
        private fun stubStatusUpdate(
            current: ProjectStatus,
            requested: ProjectStatus,
            isLocked: Boolean? = null,
        ): Pair<Project, UpdateProjectRequest> {
            val user = DataBuilder.createExampleUser()
            val project = DataBuilder.createExampleProject(status = current)
            val request = getRequest(project.copy(status = requested))

            mockCurrentUser(user)
            coJustRun { projectAccessCheckerMock.isProjectOrServerAdmin(user, project.id, AccessType.UPDATE) }
            coEvery { projectRepoMock.getProjectById(project.id) } returns Result.success(project)
            if (isLocked != null && (requested == ProjectStatus.ACTIVE || requested == ProjectStatus.ACTIVE_LOCKED)) {
                coEvery { projectRepoMock.isProjectLocked(project.id) } returns isLocked
            }
            return project to request
        }

        @ParameterizedTest(name = "{0} -> {1} (locked: {2}) stores {3}")
        @CsvSource(
            "ACTIVE,        ARCHIVED,      false, ARCHIVED",
            "ACTIVE_LOCKED, ARCHIVED,      true,  ARCHIVED",
            "ARCHIVED,      ACTIVE,        false, ACTIVE",
            "ARCHIVED,      ACTIVE,        true,  ACTIVE_LOCKED",
            "ARCHIVED,      ACTIVE_LOCKED, false, ACTIVE",
            "ARCHIVED,      ACTIVE_LOCKED, true,  ACTIVE_LOCKED",
        )
        fun `When the status change is allowed, then the effective status is stored`(
            current: ProjectStatus,
            requested: ProjectStatus,
            isLocked: Boolean,
            stored: ProjectStatus,
        ) = runTest {
            val (project, request) = stubStatusUpdate(current, requested, isLocked)
            val storedRequest = slot<UpdateProjectRequest>()
            coEvery {
                projectRepoMock.updateProject(capture(storedRequest), statusField)
            } returns project.copy(status = stored)

            val result = service.updateProject(request, statusField)

            assertEquals(stored, storedRequest.captured.status)
            assertEquals(stored, result.status)
        }

        @ParameterizedTest(name = "{0} -> {1} (locked: {2})")
        @CsvSource(
            "ACTIVE,        ACTIVE,        false",
            "ACTIVE,        ACTIVE_LOCKED, false",
            "ACTIVE_LOCKED, ACTIVE,        true",
            "ACTIVE_LOCKED, ACTIVE_LOCKED, true",
            "ARCHIVED,      ARCHIVED,      false",
        )
        fun `When the status stays the same, then nothing is stored and the project is returned`(
            current: ProjectStatus,
            requested: ProjectStatus,
            isLocked: Boolean,
        ) = runTest {
            val (project, request) = stubStatusUpdate(current, requested, isLocked)

            val result = service.updateProject(request, statusField)

            assertProjectEquality(project, result)
            coVerify(exactly = 0) { projectRepoMock.updateProject(any(), any()) }
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @MethodSource("se.uulm.snowballr.backend.service.project.UpdateProjectTest#rejectedStatusChanges")
        fun `When the project or the requested status is deleted or cleared, then a FailedPreconditionException is thrown`(
            current: ProjectStatus,
            requested: ProjectStatus,
        ) = runTest {
            val (_, request) = stubStatusUpdate(current, requested)

            assertThrows<FailedPreconditionException> { service.updateProject(request, statusField) }
            coVerify(exactly = 0) { projectRepoMock.updateProject(any(), any()) }
        }
    }

    companion object {
        private val deletedOrClearedStatuses = setOf(ProjectStatus.DELETED, ProjectStatus.CLEARED)

        /**
         * Every pair in which the project is deleted or cleared, or such a status is requested: 16 of the 25 pairs.
         * Deleting goes through the soft delete, clearing only through the cleanup job.
         */
        @JvmStatic
        fun rejectedStatusChanges(): List<Arguments> = ProjectStatus.entries.flatMap { current ->
            ProjectStatus.entries
                .filter { requested -> current in deletedOrClearedStatuses || requested in deletedOrClearedStatuses }
                .map { requested -> Arguments.of(current, requested) }
        }
    }
}
