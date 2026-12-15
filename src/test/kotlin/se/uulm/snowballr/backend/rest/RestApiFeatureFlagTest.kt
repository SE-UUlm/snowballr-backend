package se.uulm.snowballr.backend.rest

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import se.uulm.snowballr.backend.rest.controllers.Routes

/**
 * Checks that the REST API and its docs are not served unless [REST_API_ENABLED_PROPERTY] is set, while the actuator
 * health endpoint stays available. The property is deliberately not set here, so the default is tested: this class
 * redeclares the `@SpringBootTest` of [RestApplicationTest] without it.
 */
@SpringBootTest(
    classes = [SnowballRApplication::class],
    // Bind the gRPC server to a free port, so the test doesn't depend on 9090 being available
    properties = ["spring.grpc.server.port=0"],
)
class RestApiFeatureFlagTest : RestApplicationTest() {
    @Test
    fun `When the REST API is disabled by default, then a public REST endpoint is not found`() {
        mvc.perform(post("${Routes.AUTH_ROUTE}/login"))
            .andExpect(status().isNotFound)
    }

    @Test
    fun `When the REST API is disabled by default, then the OpenAPI docs are not found`() {
        mvc.perform(get("/api-docs"))
            .andExpect(status().isNotFound)
    }

    @Test
    fun `When the REST API is disabled by default, then the Swagger UI is not found`() {
        mvc.perform(get("/swagger"))
            .andExpect(status().isNotFound)
    }

    @Test
    fun `When the REST API is disabled by default, then the health endpoint is still available`() {
        mvc.perform(get("/actuator/health"))
            .andExpect(status().isOk)
    }
}
