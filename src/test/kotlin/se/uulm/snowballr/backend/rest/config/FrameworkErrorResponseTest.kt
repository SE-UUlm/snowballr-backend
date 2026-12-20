package se.uulm.snowballr.backend.rest.config

import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.http.MediaType
import se.uulm.snowballr.backend.auth.ACCESS_TOKEN_COOKIE_NAME
import se.uulm.snowballr.backend.auth.IAuthenticationManager
import se.uulm.snowballr.backend.auth.ICookieManager
import se.uulm.snowballr.backend.model.exception.UnauthenticatedException
import se.uulm.snowballr.backend.model.jwt.ParsedJwtAuthClaims
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.RestApplicationTest
import se.uulm.snowballr.backend.rest.SnowballRApplication
import se.uulm.snowballr.backend.rest.controllers.Routes
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID

/**
 * Checks that errors raised by Spring itself, rather than by the service layer, keep their status and carry a problem
 * body for a logged-in user.
 *
 * The requests go to a real server, since MockMvc does not perform the servlet container's error dispatch to `/error`:
 * an error answered with `sendError` only turns into an empty 401 there.
 */
@SpringBootTest(
    classes = [SnowballRApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.grpc.server.port=0",
        "$REST_API_ENABLED_PROPERTY=true",
    ],
)
class FrameworkErrorResponseTest(
    @Autowired private val authenticationManager: IAuthenticationManager,
    @Autowired private val cookieManager: ICookieManager,
    @LocalServerPort private val port: Int,
) : RestApplicationTest() {
    override val authBypassEnabled = false

    private val client = HttpClient.newHttpClient()

    /**
     * A request with the auth cookie is logged in; one without it has no session.
     */
    @BeforeEach
    fun acceptAuthCookie() {
        every { cookieManager.parseCookies(any()) } answers {
            if (firstArg<String?>() == null) emptyMap() else mapOf(ACCESS_TOKEN_COOKIE_NAME to "token")
        }
        every { authenticationManager.authenticate(null, null, any(), any()) } returns
            Result.failure(UnauthenticatedException())
        every { authenticationManager.authenticate("token", any(), any(), any()) } returns
            Result.success(mockk<ParsedJwtAuthClaims> { every { userId } returns UUID.randomUUID() })
    }

    /**
     * Errors that Spring MVC raises before a request reaches a service.
     */
    @Nested
    inner class SpringMvcErrors {
        @Test
        fun `When a path variable is not a UUID, then the response is 400 with an invalid-argument problem`() {
            val response = send("GET", "${Routes.PROJECTS_ROUTE}/not-a-uuid")

            assertProblem(response, 400, "invalid-argument")
        }

        @ParameterizedTest(name = "{0} {1} -> {3}")
        @MethodSource("se.uulm.snowballr.backend.rest.config.FrameworkErrorResponseTest#springMvcErrors")
        fun `When Spring MVC rejects a request, then the response keeps its status and has a problem body`(
            method: String,
            path: String,
            body: String?,
            expectedStatus: Int,
            expectedErrorCode: String,
        ) {
            val response = send(method, path, body)

            assertProblem(response, expectedStatus, expectedErrorCode)
        }
    }

    /**
     * Requests that the security filter chain rejects before Spring MVC.
     */
    @Nested
    inner class SecurityRejections {
        @Test
        fun `When a state-changing request has an auth cookie but no X-Requested-With header, then the response is 403 with a permission-denied problem`() {
            val response = send(
                "POST",
                Routes.PROJECTS_ROUTE,
                """{"name":"Project"}""",
                withRequestedWithHeader = false,
            )

            assertProblem(response, 403, "permission-denied")
        }

        @Test
        fun `When a request without a session calls a protected route, then the response is 401 with an unauthenticated problem`() {
            val response = send("GET", Routes.PROJECTS_ROUTE, withSession = false)

            assertProblem(response, 401, "unauthenticated")
        }
    }

    /**
     * Errors answered with `sendError`, which the servlet container forwards to `/error`.
     */
    @Nested
    inner class ErrorDispatch {
        @Test
        fun `When the firewall rejects a request before Spring MVC, then the response keeps its status`() {
            val response = send("GET", "${Routes.PROJECTS_ROUTE};x=1")

            assertEquals(400, response.statusCode(), "status, body: ${response.body()}")
        }
    }

    private fun send(
        method: String,
        path: String,
        body: String? = null,
        withRequestedWithHeader: Boolean = true,
        withSession: Boolean = true,
    ): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI.create("http://localhost:$port$path"))
            .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
            .method(
                method,
                body?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody(),
            )
        if (withSession) request.header("Cookie", "$ACCESS_TOKEN_COOKIE_NAME=token")
        if (withRequestedWithHeader) request.header("X-Requested-With", "XMLHttpRequest")
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun assertProblem(response: HttpResponse<String>, expectedStatus: Int, expectedErrorCode: String) {
        assertEquals(expectedStatus, response.statusCode(), "status, body: ${response.body()}")
        assertEquals(
            MediaType.APPLICATION_PROBLEM_JSON_VALUE,
            response.headers().firstValue("Content-Type").orElse(null),
            "content type",
        )
        val problem: JsonNode = JSON_MAPPER.readTree(response.body())
        assertEquals(expectedStatus, problem["status"].asInt(), "problem status")
        assertEquals(expectedErrorCode, problem["errorCode"].asString(), "problem error code")
    }

    companion object {
        private val ID = UUID.randomUUID()
        private val JSON_MAPPER = JsonMapper.builder().build()

        /**
         * Requests that Spring MVC rejects before they reach a service, with the status and error code expected for
         * each.
         */
        @JvmStatic
        fun springMvcErrors(): List<Arguments> = listOf(
            Arguments.of("POST", Routes.PROJECTS_ROUTE, "{not json", 400, "invalid-argument"),
            Arguments.of("POST", Routes.PROJECTS_ROUTE, "{}", 400, "invalid-argument"),
            Arguments.of("POST", Routes.PROJECTS_ROUTE, """{"name":null}""", 400, "invalid-argument"),
            Arguments.of(
                "PUT",
                "${Routes.PROJECTS_ROUTE}/$ID/members/$ID/role",
                """{"role":"OWNER"}""",
                400,
                "invalid-argument",
            ),
            Arguments.of("GET", "${Routes.EXPORT_ROUTE}/projects/$ID?format=XML", null, 400, "invalid-argument"),
            Arguments.of("GET", "${Routes.EXPORT_ROUTE}/projects/$ID", null, 400, "invalid-argument"),
            Arguments.of(
                "PUT",
                "${Routes.USERS_ROUTE}/me",
                """{"firstName":"A","lastName":"B"}""",
                400,
                "invalid-argument",
            ),
            Arguments.of("GET", "${Routes.BASE_ROUTE}/nope", null, 404, "not-found"),
            Arguments.of("DELETE", Routes.PROJECTS_ROUTE, null, 405, "unknown"),
        )
    }
}
