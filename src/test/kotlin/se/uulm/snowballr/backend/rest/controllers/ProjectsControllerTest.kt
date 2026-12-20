package se.uulm.snowballr.backend.rest.controllers

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import se.uulm.snowballr.backend.DataBuilder
import se.uulm.snowballr.backend.auth.IAuthenticationManager
import se.uulm.snowballr.backend.auth.ICookieManager
import se.uulm.snowballr.backend.model.dto.project.DecisionMatrixPattern
import se.uulm.snowballr.backend.model.dto.project.DecisionMatrixPatternEntry
import se.uulm.snowballr.backend.model.dto.project.ProjectField
import se.uulm.snowballr.backend.model.dto.project.ProjectStatus
import se.uulm.snowballr.backend.model.dto.project.ReviewDecisionMatrix
import se.uulm.snowballr.backend.model.dto.project.SnowballingType
import se.uulm.snowballr.backend.model.dto.projectpaper.PaperDecision
import se.uulm.snowballr.backend.model.dto.review.ReviewDecision
import se.uulm.snowballr.backend.model.exception.FailedPreconditionException
import se.uulm.snowballr.backend.model.incoming.project.UpdateProjectRequest
import se.uulm.snowballr.backend.model.incoming.project.UpdateProjectSettingRequest
import se.uulm.snowballr.backend.model.jwt.ParsedJwtAuthClaims
import se.uulm.snowballr.backend.model.outgoing.project.ProjectResponse
import se.uulm.snowballr.backend.rest.RestApplicationTest
import se.uulm.snowballr.backend.service.IProjectService
import java.util.UUID

/**
 * Checks [ProjectsController] over HTTP, with a mocked [IProjectService].
 */
class ProjectsControllerTest(
    @Autowired private val projectService: IProjectService,
    @Autowired private val authenticationManager: IAuthenticationManager,
    @Autowired private val cookieManager: ICookieManager,
) : RestApplicationTest() {
    override val authBypassEnabled = false

    private val project = DataBuilder.createExampleProject(
        similarityThreshold = 0.5F,
        reviewDecisionMatrix = DataBuilder.createExampleReviewDecisionMatrix(numberOfReviewers = 2),
    )
    private val request = slot<UpdateProjectRequest>()
    private val fields = slot<Set<ProjectField>>()

    /**
     * Authenticates every request as a random user: the auth bypass only covers the status route, so the settings
     * route needs a regular session.
     */
    @BeforeEach
    fun authenticate() {
        every { cookieManager.parseCookies(any()) } returns emptyMap()
        every { authenticationManager.authenticate(any(), any(), any(), any()) } returns
            Result.success(mockk<ParsedJwtAuthClaims> { every { userId } returns UUID.randomUUID() })
    }

    @BeforeEach
    fun stubProjectService() {
        val response = ProjectResponse.fromProject(project)
        coEvery { projectService.getProjectById(project.id) } returns response
        coEvery { projectService.updateProject(capture(request), capture(fields)) } returns response
    }

    @Nested
    inner class PatchProjectSettings {
        @Test
        fun `When only the similarity threshold is sent, then only it is updated`() {
            patchSettings("""{"similarityThreshold": 0.8}""").andExpect(status().isOk)

            assertEquals(setOf(ProjectField.SIMILARITY_THRESHOLD), fields.captured)
            assertEquals(0.8F, request.captured.settings.similarityThreshold)
        }

        @Test
        fun `When only the number of reviewers is sent, then only it is updated and the patterns are kept`() {
            patchSettings("""{"reviewDecisionMatrix": {"numberOfReviewers": 3}}""").andExpect(status().isOk)

            assertEquals(setOf(ProjectField.NUMBER_OF_REVIEWERS), fields.captured)
            assertEquals(
                ReviewDecisionMatrix(numberOfReviewers = 3, patterns = project.settings.reviewDecisionMatrix.patterns),
                request.captured.settings.reviewDecisionMatrix,
            )
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                """{"similarityThreshold": null}""",
                """{"snowballingType": null}""",
                """{"reviewMaybeAllowed": null}""",
                """{"fetchers": null}""",
                """{"reviewDecisionMatrix": null}""",
                """{"reviewDecisionMatrix": {"numberOfReviewers": null}}""",
                """{"reviewDecisionMatrix": {"patterns": null}}""",
            ],
        )
        fun `When a setting is sent as null, then the request is rejected and nothing is updated`(body: String) {
            patchSettings(body).andExpect(status().isBadRequest)

            coVerify(exactly = 0) { projectService.updateProject(any(), any()) }
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                """{"decisionMatrix": {"numberOfReviewers": 3}}""",
                """{"similarityThreshold": 0.8, "unknown": true}""",
                """{"reviewDecisionMatrix": {"numberOfReviewer": 3}}""",
            ],
        )
        fun `When an unknown key is sent, then the request is rejected and nothing is updated`(body: String) {
            patchSettings(body).andExpect(status().isBadRequest)

            coVerify(exactly = 0) { projectService.updateProject(any(), any()) }
        }

        @ParameterizedTest
        @ValueSource(strings = ["{}", """{"reviewDecisionMatrix": {}}"""])
        fun `When no setting is sent, then the stored project is returned and nothing is updated`(body: String) {
            patchSettings(body)
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.id").value(project.id.toString()))

            coVerify(exactly = 0) { projectService.updateProject(any(), any()) }
        }

        @Test
        fun `When every setting is sent, then every setting is updated`() {
            patchSettings(
                """
                {
                    "similarityThreshold": 0.9,
                    "snowballingType": "FORWARD",
                    "reviewMaybeAllowed": false,
                    "fetchers": {"openalex": {"apiKey": "secret"}},
                    "reviewDecisionMatrix": {
                        "numberOfReviewers": 3,
                        "patterns": [{"decision": "ACCEPTED", "entries": [{"decision": "ACCEPTED", "count": 3}]}]
                    }
                }
                """.trimIndent(),
            ).andExpect(status().isOk)

            assertEquals(
                setOf(
                    ProjectField.SIMILARITY_THRESHOLD,
                    ProjectField.SNOWBALLING_TYPE,
                    ProjectField.REVIEW_MAYBE_ALLOWED,
                    ProjectField.FETCHERS,
                    ProjectField.NUMBER_OF_REVIEWERS,
                    ProjectField.DECISION_MATRIX_PATTERNS,
                ),
                fields.captured,
            )
            assertEquals(
                UpdateProjectSettingRequest(
                    similarityThreshold = 0.9F,
                    snowballingType = SnowballingType.FORWARD,
                    reviewMaybeAllowed = false,
                    fetchers = mapOf("openalex" to mapOf("apiKey" to "secret")),
                    reviewDecisionMatrix = ReviewDecisionMatrix(
                        numberOfReviewers = 3,
                        patterns = listOf(
                            DecisionMatrixPattern(
                                PaperDecision.ACCEPTED,
                                listOf(DecisionMatrixPatternEntry(ReviewDecision.ACCEPTED, 3)),
                            ),
                        ),
                    ),
                ),
                request.captured.settings,
            )
        }
    }

    @Nested
    inner class GetProjects {
        @Test
        fun `When a user and repeated statuses are sent, then the user's projects with these statuses are listed`() {
            val userId = UUID.randomUUID()
            coEvery {
                projectService.getProjects(userId, setOf(ProjectStatus.ARCHIVED, ProjectStatus.DELETED))
            } returns listOf(ProjectResponse.fromProject(project))

            mvc.perform(get("${Routes.PROJECTS_ROUTE}?userId=$userId&status=ARCHIVED&status=DELETED"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$[0].id").value(project.id.toString()))
        }

        @ParameterizedTest
        @ValueSource(strings = ["", "?status="])
        fun `When no status is sent, then the active and active-locked projects are listed`(query: String) {
            coEvery {
                projectService.getProjects(null, setOf(ProjectStatus.ACTIVE, ProjectStatus.ACTIVE_LOCKED))
            } returns emptyList()

            mvc.perform(get("${Routes.PROJECTS_ROUTE}$query")).andExpect(status().isOk)
        }

        @ParameterizedTest
        @ValueSource(strings = ["status=UNKNOWN", "status=ACTIVE&status=UNKNOWN", "userId=not-a-uuid"])
        fun `When a parameter has an invalid value, then the request is rejected`(query: String) {
            mvc.perform(get("${Routes.PROJECTS_ROUTE}?$query")).andExpect(status().isBadRequest)

            coVerify(exactly = 0) { projectService.getProjects(any(), any()) }
        }
    }

    @Nested
    inner class UpdateProject {
        @Test
        fun `When the name is sent, then only the name is updated`() {
            putProject("""{"name": "Renamed"}""").andExpect(status().isOk)

            assertEquals(setOf(ProjectField.NAME), fields.captured)
            assertEquals("Renamed", request.captured.name)
        }

        @Test
        fun `When an unknown key is sent, then the request is rejected and nothing is updated`() {
            putProject("""{"name": "Renamed", "unknown": true}""").andExpect(status().isBadRequest)

            coVerify(exactly = 0) { projectService.updateProject(any(), any()) }
        }
    }

    @Nested
    inner class UpdateProjectStatus {
        @ParameterizedTest
        @EnumSource(ProjectStatus::class, names = ["ACTIVE", "ARCHIVED"])
        fun `When a status is sent, then only the status is updated`(status: ProjectStatus) {
            putStatus("""{"status": "$status"}""").andExpect(status().isOk)

            assertEquals(setOf(ProjectField.STATUS), fields.captured)
            assertEquals(status, request.captured.status)
        }

        @ParameterizedTest
        @ValueSource(strings = ["{}", """{"status": null}""", """{"status": "UNKNOWN"}""", """{"state": "ARCHIVED"}"""])
        fun `When no valid status is sent, then the request is rejected and nothing is updated`(body: String) {
            putStatus(body).andExpect(status().isBadRequest)

            coVerify(exactly = 0) { projectService.updateProject(any(), any()) }
        }

        @Test
        fun `When the service rejects the status change, then the request fails with a conflict`() {
            coEvery { projectService.updateProject(any(), any()) } throws
                FailedPreconditionException("The project status cannot be set to CLEARED.")

            putStatus("""{"status": "CLEARED"}""")
                .andExpect(status().isConflict)
                .andExpect(jsonPath("$.errorCode").value("failed-precondition"))
        }
    }

    private fun putProject(body: String): ResultActions = mvc.perform(
        put("${Routes.PROJECTS_ROUTE}/${project.id}")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body),
    )

    private fun putStatus(body: String): ResultActions = mvc.perform(
        put("${Routes.PROJECTS_ROUTE}/${project.id}/status")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body),
    )

    private fun patchSettings(body: String): ResultActions = mvc.perform(
        patch("${Routes.PROJECTS_ROUTE}/${project.id}/settings")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body),
    )
}
