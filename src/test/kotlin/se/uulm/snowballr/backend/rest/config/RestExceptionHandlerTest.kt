package se.uulm.snowballr.backend.rest.config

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
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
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
    private val handler = RestExceptionHandler()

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
        fun `When an AlreadyExistsException is thrown, then the response has status 409 with the exception message as detail`() {
            val exception = DuplicateUserException("jane.doe@example.com")

            val problemDetail = handler.handleSnowballRException(exception)

            assertEquals(HttpStatus.CONFLICT.value(), problemDetail.status)
            assertEquals(exception.message, problemDetail.detail)
        }

        @Test
        fun `When a FailedPreconditionException is thrown, then the response has status 409 with the exception message as detail`() {
            val exception = EntityNotActiveException(EntityType.PROJECT, UUID.randomUUID())

            val problemDetail = handler.handleSnowballRException(exception)

            assertEquals(HttpStatus.CONFLICT.value(), problemDetail.status)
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
    }

    /**
     * Sends the handler's response through Spring MVC, so the tests see the JSON body a REST client receives.
     */
    @Nested
    inner class ResponseBody {
        private val controller = ThrowingController()
        private val mvc: MockMvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(handler).build()

        @ParameterizedTest(name = "{0} -> {1} {2}")
        @MethodSource("se.uulm.snowballr.backend.rest.config.RestExceptionHandlerTest#errorKinds")
        fun `When a SnowballRException is thrown, then the problem detail has the status and error code of its kind`(
            exception: SnowballRException,
            expectedStatus: Int,
            expectedErrorCode: String,
        ) {
            controller.exception = exception

            mvc.perform(get(ThrowingController.PATH))
                .andExpect(status().`is`(expectedStatus))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.detail").value(exception.message))
                .andExpect(jsonPath("$.errorCode").value(expectedErrorCode))
        }
    }

    companion object {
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
    class ThrowingController {
        var exception: SnowballRException? = null

        @GetMapping(PATH)
        fun fail(): Unit = throw checkNotNull(exception)

        companion object {
            const val PATH = "/fail"
        }
    }
}
