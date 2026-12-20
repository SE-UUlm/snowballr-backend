package se.uulm.snowballr.backend.rest.config

import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertNull
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.servlet.HandlerExceptionResolver
import se.uulm.snowballr.backend.auth.DummyUser
import se.uulm.snowballr.backend.auth.IAuthenticationManager
import se.uulm.snowballr.backend.auth.ICookieManager
import se.uulm.snowballr.backend.env.EnvReader
import se.uulm.snowballr.backend.rest.controllers.Routes

class RequestContextFilterTest {
    @Nested
    inner class AuthBypass {
        private val envReader = mockk<EnvReader> {
            every { env.miscellaneous.authBypassEnabled } returns true
        }

        // Strict mocks: with bypass active, the filter must not touch cookies or tokens at all.
        private val filter = RequestContextFilter(
            mockk<IAuthenticationManager>(),
            mockk<ICookieManager>(),
            envReader,
            mockk<HandlerExceptionResolver>(),
        )

        @Test
        fun `When auth bypass is enabled and the status route is called, then the dummy user is authenticated`() {
            assertEquals(DummyUser.id, principalDuring("GET", "${Routes.AUTH_ROUTE}/status"))
        }

        @Test
        fun `When auth bypass is enabled and a non-whitelisted route is called, then the request is unauthenticated`() {
            assertNull(principalDuring("DELETE", "${Routes.PROJECTS_ROUTE}/1"))
        }

        @Test
        fun `When auth bypass is enabled and the status route is called with another method, then it is unauthenticated`() {
            assertNull(principalDuring("POST", "${Routes.AUTH_ROUTE}/status"))
        }

        private fun principalDuring(method: String, path: String): Any? {
            var principal: Any? = null
            filter.doFilter(MockHttpServletRequest(method, path), MockHttpServletResponse()) { _, _ ->
                principal = SecurityContextHolder.getContext().authentication?.principal
            }
            return principal
        }
    }
}
