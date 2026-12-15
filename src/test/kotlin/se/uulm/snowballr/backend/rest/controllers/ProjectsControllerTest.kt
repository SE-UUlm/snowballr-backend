package se.uulm.snowballr.backend.rest.controllers

import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import se.uulm.snowballr.backend.DataBuilder
import se.uulm.snowballr.backend.auth.IAuthenticationManager
import se.uulm.snowballr.backend.auth.ICookieManager
import se.uulm.snowballr.backend.env.AppProfile
import se.uulm.snowballr.backend.env.EnvReader
import se.uulm.snowballr.backend.model.dto.project.DecisionMatrixPattern
import se.uulm.snowballr.backend.model.dto.project.DecisionMatrixPatternEntry
import se.uulm.snowballr.backend.model.dto.project.ProjectField
import se.uulm.snowballr.backend.model.dto.project.ReviewDecisionMatrix
import se.uulm.snowballr.backend.model.dto.project.SnowballingType
import se.uulm.snowballr.backend.model.dto.projectpaper.PaperDecision
import se.uulm.snowballr.backend.model.dto.review.ReviewDecision
import se.uulm.snowballr.backend.model.incoming.project.UpdateProjectRequest
import se.uulm.snowballr.backend.model.incoming.project.UpdateProjectSettingRequest
import se.uulm.snowballr.backend.model.jwt.ParsedJwtAuthClaims
import se.uulm.snowballr.backend.model.outgoing.project.ProjectResponse
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.SnowballRApplication
import se.uulm.snowballr.backend.service.IAuthenticationService
import se.uulm.snowballr.backend.service.ICriterionService
import se.uulm.snowballr.backend.service.IExportService
import se.uulm.snowballr.backend.service.IFetcherService
import se.uulm.snowballr.backend.service.IInvitationService
import se.uulm.snowballr.backend.service.IPaperService
import se.uulm.snowballr.backend.service.IProjectMemberService
import se.uulm.snowballr.backend.service.IProjectPaperService
import se.uulm.snowballr.backend.service.IProjectService
import se.uulm.snowballr.backend.service.IReadingListService
import se.uulm.snowballr.backend.service.IReviewService
import se.uulm.snowballr.backend.service.IUserService
import java.util.UUID

/**
 * Checks [ProjectsController] over HTTP, with a mocked [IProjectService].
 *
 * See [se.uulm.snowballr.backend.openapi.OpenApiContractTest] for why Koin is started with mocks.
 */
@SpringBootTest(
    classes = [SnowballRApplication::class],
    properties = [
        // Bind the gRPC server to a free port, so the test doesn't depend on 9090 being available
        "spring.grpc.server.port=0",
        "$REST_API_ENABLED_PROPERTY=true",
    ],
)
@AutoConfigureMockMvc
class ProjectsControllerTest(
    @Autowired private val mvc: MockMvc,
    @Autowired private val projectService: IProjectService,
    @Autowired private val authenticationManager: IAuthenticationManager,
    @Autowired private val cookieManager: ICookieManager,
) {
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

    @AfterEach
    fun resetMocks() = clearMocks(projectService, authenticationManager, cookieManager)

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

    private fun putProject(body: String): ResultActions = mvc.perform(
        put("${Routes.PROJECTS_ROUTE}/${project.id}")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body),
    )

    private fun patchSettings(body: String): ResultActions = mvc.perform(
        patch("${Routes.PROJECTS_ROUTE}/${project.id}/settings")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body),
    )

    private companion object {
        @JvmStatic
        @BeforeAll
        fun startTestKoin() {
            val envReader = mockk<EnvReader>()
            every { envReader.env.miscellaneous.authBypassEnabled } returns false
            every { envReader.env.miscellaneous.profile } returns AppProfile.TESTING

            startKoin {
                modules(
                    module {
                        single<IProjectService> { mockk() }
                        single<IAuthenticationService> { mockk() }
                        single<IAuthenticationManager> { mockk() }
                        single<ICookieManager> { mockk() }
                        single<EnvReader> { envReader }
                        single<IUserService> { mockk() }
                        single<IInvitationService> { mockk() }
                        single<IExportService> { mockk() }
                        single<IProjectMemberService> { mockk() }
                        single<IReadingListService> { mockk() }
                        single<IProjectPaperService> { mockk() }
                        single<IReviewService> { mockk() }
                        single<ICriterionService> { mockk() }
                        single<IPaperService> { mockk() }
                        single<IFetcherService> { mockk() }
                    },
                )
            }
        }

        @JvmStatic
        @AfterAll
        fun stopTestKoin() = stopKoin()
    }
}
