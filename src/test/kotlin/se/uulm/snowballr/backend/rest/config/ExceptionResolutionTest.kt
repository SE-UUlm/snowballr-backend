package se.uulm.snowballr.backend.rest.config

import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.servlet.HandlerExceptionResolver
import org.springframework.web.servlet.ModelAndView
import se.uulm.snowballr.backend.model.exception.UnauthenticatedException

class ExceptionResolutionTest {
    private val request = MockHttpServletRequest()
    private val response = MockHttpServletResponse()

    @Test
    fun `When the resolver answers the exception, then its response is kept`() {
        val resolver = mockk<HandlerExceptionResolver> {
            every { resolveException(any(), any(), any(), any()) } answers {
                secondArg<MockHttpServletResponse>().status = HttpStatus.UNAUTHORIZED.value()
                ModelAndView()
            }
        }

        resolver.resolveOrSendError(request, response, UnauthenticatedException(), HttpStatus.FORBIDDEN)

        assertEquals(HttpStatus.UNAUTHORIZED.value(), response.status)
        assertEquals(null, response.errorMessage)
    }

    @Test
    fun `When no resolver answers the exception, then the fallback status is sent`() {
        val resolver = mockk<HandlerExceptionResolver> {
            every { resolveException(any(), any(), any(), any()) } returns null
        }

        resolver.resolveOrSendError(request, response, UnauthenticatedException(), HttpStatus.UNAUTHORIZED)

        assertEquals(HttpStatus.UNAUTHORIZED.value(), response.status)
    }

    @Test
    fun `When no resolver answers the exception and the response is committed, then it is left as it is`() {
        val resolver = mockk<HandlerExceptionResolver> {
            every { resolveException(any(), any(), any(), any()) } returns null
        }
        response.status = HttpStatus.OK.value()
        response.setCommitted(true)

        resolver.resolveOrSendError(request, response, UnauthenticatedException(), HttpStatus.UNAUTHORIZED)

        assertEquals(HttpStatus.OK.value(), response.status)
    }
}
