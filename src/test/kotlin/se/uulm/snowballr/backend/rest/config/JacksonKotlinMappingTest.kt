package se.uulm.snowballr.backend.rest.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration
import org.springframework.boot.test.context.SpringBootTest
import se.uulm.snowballr.backend.DataBuilder
import se.uulm.snowballr.backend.model.dto.project.ReviewDecisionMatrix
import se.uulm.snowballr.backend.model.dto.project.SnowballingType
import se.uulm.snowballr.backend.model.incoming.user.UpdateUserSettingsRequest
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode

/**
 * Checks that the JSON mapper Spring Boot configures for the REST API keeps the Kotlin name of `is`-prefixed boolean
 * properties. Without jackson-module-kotlin, `isReviewModeEnabled` is written as `reviewModeEnabled` but read as
 * `isReviewModeEnabled`, so settings sent back as read lose the review mode.
 */
@SpringBootTest(classes = [JacksonAutoConfiguration::class])
class JacksonKotlinMappingTest(@Autowired private val mapper: JsonMapper) {
    @Test
    fun `When user settings are serialized, then the review mode keeps its Kotlin property name`() {
        val settings = DataBuilder.createExampleUserSettings(reviewMode = true)

        val json = mapper.valueToTree<ObjectNode>(settings)

        assertTrue(json.get("isReviewModeEnabled").asBoolean())
        assertFalse(json.has("reviewModeEnabled"))
    }

    @Test
    fun `When an update user settings request is serialized and read back, then the review mode is kept`() {
        val request = UpdateUserSettingsRequest(
            areHotkeysShown = true,
            isReviewModeEnabled = true,
            similarityThreshold = 0.7f,
            reviewDecisionMatrix = ReviewDecisionMatrix(1, emptyList()),
            fetchers = emptyMap(),
            snowballingType = SnowballingType.BACKWARD,
            reviewMaybeAllowed = true,
        )

        val readBack = mapper.readValue(mapper.writeValueAsString(request), UpdateUserSettingsRequest::class.java)

        assertEquals(request, readBack)
    }
}
