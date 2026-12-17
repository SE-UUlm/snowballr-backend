package se.uulm.snowballr.backend.rest.config

import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springdoc.core.customizers.AbstractNullablePropertyCustomizer
import org.springdoc.core.providers.ObjectMapperProvider
import tools.jackson.databind.JavaType
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor

private val logger = KotlinLogging.logger {}

/**
 * Marks the schema properties of nullable (`Type?`) Kotlin properties as nullable, like springdoc's own
 * `KotlinNullablePropertyCustomizer`, which it replaces (disabled in `application.properties`).
 *
 * Unlike springdoc's, it leaves out properties that reject an explicit `null` with `@JsonSetter(nulls = Nulls.FAIL)`
 * on their constructor parameter. Such a property is nullable in Kotlin only so that it can be omitted, as in a
 * partial update, where an omitted field is left unchanged. Its schema is optional (not `required`) but not nullable,
 * so the generated client neither allows nor sends `null` for it.
 */
class NullRejectionAwareNullablePropertyCustomizer(
    objectMapperProvider: ObjectMapperProvider,
) : AbstractNullablePropertyCustomizer(objectMapperProvider) {
    override fun findNullableProperties(javaType: JavaType): Set<String> {
        val nullableKotlinNames = runCatching { findNullableKotlinNames(javaType) }.getOrElse { e ->
            logger.debug(e) { "Cannot read the Kotlin properties of $javaType, none is marked nullable" }
            return emptySet()
        }
        if (nullableKotlinNames.isEmpty()) return nullableKotlinNames

        // The schema properties are keyed by their JSON names, which differ from the Kotlin names when renamed with
        // @JsonProperty or @JsonNaming: map them through Jackson.
        val definitions = runCatching {
            objectMapperProvider.jsonMapper()._serializationContext().introspectBeanDescription(javaType)
                .findProperties()
        }.getOrElse { e ->
            logger.debug(e) { "Cannot introspect the JSON properties of $javaType, using the Kotlin property names" }
            return nullableKotlinNames
        }

        val mapped = definitions.filter { it.internalName in nullableKotlinNames }
        val unmappedKotlinNames = nullableKotlinNames - mapped.map { it.internalName }.toSet()
        return mapped.mapTo(LinkedHashSet()) { it.name } + unmappedKotlinNames
    }

    private fun findNullableKotlinNames(javaType: JavaType): Set<String> {
        val kotlinClass = javaType.rawClass.kotlin
        val nullRejectingNames = kotlinClass.primaryConstructor?.parameters.orEmpty()
            .filter { it.findAnnotation<JsonSetter>()?.nulls == Nulls.FAIL }
            .mapNotNullTo(HashSet()) { it.name }

        return kotlinClass.memberProperties
            .filter { it.returnType.isMarkedNullable && it.name !in nullRejectingNames }
            .mapTo(LinkedHashSet()) { it.name }
    }
}
