package se.uulm.snowballr.backend.rest.config

import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.env.AppProfile
import se.uulm.snowballr.backend.env.EnvReader
import se.uulm.snowballr.backend.model.AccessType
import se.uulm.snowballr.backend.model.EntityType
import se.uulm.snowballr.backend.model.exception.SnowballRException
import se.uulm.snowballr.backend.model.exception.UnauthenticatedException
import se.uulm.snowballr.backend.model.exception.UnauthorizedFetcherPathException
import se.uulm.snowballr.backend.model.exception.alreadyexists.entity.DuplicateUserException
import se.uulm.snowballr.backend.model.exception.failedprecondition.EntityNotActiveException
import se.uulm.snowballr.backend.model.exception.internal.missingcontext.MissingUserIdException
import se.uulm.snowballr.backend.model.exception.invalidargument.IncorrectOldPasswordException
import se.uulm.snowballr.backend.model.exception.notfound.InvitationTokenNotFoundException
import se.uulm.snowballr.backend.model.exception.unauthorized.UnauthorizedActionException
import java.util.UUID

class RestExceptionHandlerTest {
    private val handler = RestExceptionHandler(envReaderWith(AppProfile.DEVELOPMENT))
    private val productionHandler = RestExceptionHandler(envReaderWith(AppProfile.PRODUCTION))

    @Nested
    inner class HandleSnowballRException {
        @Test
        fun `When a NotFoundException is thrown, then the response has status 404 with the exception message as detail`() {
            val exception = InvitationTokenNotFoundException()

            val problemDetail = handler.handleSnowballRException(exception)

            assertEquals(HttpStatus.NOT_FOUND.value(), problemDetail.status)
            assertEquals(exception.message, problemDetail.detail)
        }

        @Test
        fun `When an InvalidArgumentException is thrown, then the response has status 400 with the exception message as detail`() {
            val exception = IncorrectOldPasswordException()

            val problemDetail = handler.handleSnowballRException(exception)

            assertEquals(HttpStatus.BAD_REQUEST.value(), problemDetail.status)
            assertEquals(exception.message, problemDetail.detail)
        }

        @Test
        fun `When an UnauthenticatedException is thrown, then the response has status 401 with the exception message as detail`() {
            val exception = UnauthenticatedException()

            val problemDetail = handler.handleSnowballRException(exception)

            assertEquals(HttpStatus.UNAUTHORIZED.value(), problemDetail.status)
            assertEquals(exception.message, problemDetail.detail)
        }

        @Test
        fun `When an InternalException is thrown, then the response has status 500 with the exception message as detail`() {
            val exception = MissingUserIdException()

            val problemDetail = handler.handleSnowballRException(exception)

            assertEquals(HttpStatus.INTERNAL_SERVER_ERROR.value(), problemDetail.status)
            assertEquals(exception.message, problemDetail.detail)
        }

        @ParameterizedTest
        @MethodSource("se.uulm.snowballr.backend.rest.config.RestExceptionHandlerTest#internalExceptions")
        fun `When an internal exception is thrown in production, then the detail is generic`(
            exception: SnowballRException,
        ) {
            val problemDetail = productionHandler.handleSnowballRException(exception)

            assertEquals(HttpStatus.INTERNAL_SERVER_ERROR.value(), problemDetail.status)
            assertEquals(UNEXPECTED_ERROR_DETAIL, problemDetail.detail)
        }

        @Test
        fun `When a client error is thrown in production, then the detail is the exception message`() {
            val exception = IncorrectOldPasswordException()

            val problemDetail = productionHandler.handleSnowballRException(exception)

            assertEquals(exception.message, problemDetail.detail)
        }
    }

    @Nested
    inner class HandleUnexpectedException {
        @Test
        fun `When an unexpected exception is thrown outside production, then the detail is the exception message`() {
            val problemDetail = handler.handleUnexpectedException(RuntimeException("Broken invariant"))

            assertEquals(HttpStatus.INTERNAL_SERVER_ERROR.value(), problemDetail.status)
            assertEquals("Broken invariant", problemDetail.detail)
        }

        @Test
        fun `When an unexpected exception is thrown in production, then the detail is generic`() {
            val problemDetail = productionHandler.handleUnexpectedException(RuntimeException("Broken invariant"))

            assertEquals(HttpStatus.INTERNAL_SERVER_ERROR.value(), problemDetail.status)
            assertEquals(UNEXPECTED_ERROR_DETAIL, problemDetail.detail)
        }
    }

    /**
     * Sends the handler's response through Spring MVC, so the tests see the JSON body a REST client receives.
     */
    @Nested
    inner class ResponseBody {
        private val controller = ThrowingController()
        private val mvc: MockMvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(handler).build()

        @ParameterizedTest(name = "{0} -> {1} {2}")
        @MethodSource(
            "se.uulm.snowballr.backend.rest.config.RestExceptionHandlerTest#errorKinds",
            "se.uulm.snowballr.backend.rest.config.RestExceptionHandlerTest#unexpectedErrorKinds",
        )
        fun `When an exception is thrown, then the problem detail has the status and error code of its kind`(
            exception: Exception,
            expectedStatus: Int,
            expectedErrorCode: String,
        ) {
            controller.exception = exception

            mvc.perform(get(THROWING_PATH))
                .andExpect(status().`is`(expectedStatus))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.detail").value(exception.message))
                .andExpect(jsonPath("$.errorCode").value(expectedErrorCode))
                .andExpect(jsonPath("$.properties").doesNotExist())
        }

        @Test
        fun `When the request body is malformed, then the response is 400 with an invalid-argument problem`() {
            mvc.perform(post(ECHO_PATH).contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest)
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("invalid-argument"))
                .andExpect(jsonPath("$.properties").doesNotExist())
        }

        @Test
        fun `When a path variable has the wrong type, then the response is 400 with an invalid-argument problem`() {
            mvc.perform(get("$ECHO_PATH/not-a-uuid"))
                .andExpect(status().isBadRequest)
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("invalid-argument"))
        }

        @Test
        fun `When the method is not supported, then the response is 405 with an unknown problem`() {
            mvc.perform(post(THROWING_PATH))
                .andExpect(status().isMethodNotAllowed)
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("unknown"))
        }
    }

    companion object {
        private const val THROWING_PATH = "/fail"
        private const val ECHO_PATH = "/echo"
        private const val UNEXPECTED_ERROR_DETAIL = "An unexpected error occurred"

        private fun envReaderWith(profile: AppProfile): EnvReader = mockk {
            every { env.miscellaneous.profile } returns profile
        }

        @JvmStatic
        fun internalExceptions(): List<Arguments> = listOf(
            Arguments.of(MissingUserIdException()),
            Arguments.of(UnauthorizedFetcherPathException("../outside")),
        )

        /**
         * Exceptions not deliberately thrown by this application, mapped like the gRPC exceptionInterceptor maps them.
         */
        @JvmStatic
        fun unexpectedErrorKinds(): List<Arguments> = listOf(
            Arguments.of(IllegalArgumentException("Invalid status transition"), 400, "invalid-argument"),
            Arguments.of(NoSuchElementException("List is empty."), 404, "not-found"),
            Arguments.of(IllegalStateException("Project is archived"), 409, "failed-precondition"),
            Arguments.of(RuntimeException("Broken invariant"), 500, "unknown"),
        )

        /**
         * One exception of each kind with the status and error code a REST client must receive for it. No two kinds
         * the frontend distinguishes share both.
         */
        @JvmStatic
        fun errorKinds(): List<Arguments> = listOf(
            Arguments.of(UnauthenticatedException(), 401, "unauthenticated"),
            Arguments.of(
                UnauthorizedActionException(
                    EntityType.PROJECT,
                    UUID.randomUUID(),
                    AccessType.UPDATE,
                    UUID.randomUUID(),
                ),
                403,
                "permission-denied",
            ),
            Arguments.of(InvitationTokenNotFoundException(), 404, "not-found"),
            Arguments.of(DuplicateUserException("jane.doe@example.com"), 409, "already-exists"),
            Arguments.of(EntityNotActiveException(EntityType.PROJECT, UUID.randomUUID()), 409, "failed-precondition"),
            Arguments.of(IncorrectOldPasswordException(), 400, "invalid-argument"),
            Arguments.of(MissingUserIdException(), 500, "unknown"),
            Arguments.of(UnauthorizedFetcherPathException("../outside"), 500, "unknown"),
        )
    }

    @RestController
    inner class ThrowingController {
        var exception: Exception? = null

        @GetMapping(THROWING_PATH)
        fun fail(): Unit = throw checkNotNull(exception)

        @PostMapping(ECHO_PATH)
        fun echo(@RequestBody body: Map<String, String>): Map<String, String> = body

        @GetMapping("$ECHO_PATH/{id}")
        fun echoId(@PathVariable id: UUID): UUID = id
    }
}
