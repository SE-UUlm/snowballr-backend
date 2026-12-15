package se.uulm.snowballr.backend.rest.config

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import org.springdoc.core.providers.ObjectMapperProvider
import org.springdoc.core.utils.Constants.SPRINGDOC_ENABLED
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class OpenApiConfig {
    @Bean
    fun snowballROpenApi(): OpenAPI = OpenAPI().info(
        Info()
            .title("SnowballR API")
            .version("v1")
            .description("REST API for the SnowballR Application"),
    )

    /**
     * Only created when springdoc is, since it needs springdoc's [ObjectMapperProvider]. The condition mirrors
     * springdoc's own `SpringDocConfiguration`, so the context still starts with the REST API (and its docs) disabled.
     */
    @Bean
    @ConditionalOnBooleanProperty(SPRINGDOC_ENABLED, matchIfMissing = true)
    fun kotlinNullablePropertyCustomizer(objectMapperProvider: ObjectMapperProvider) =
        NullRejectionAwareNullablePropertyCustomizer(objectMapperProvider)
}
