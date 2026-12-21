package se.uulm.snowballr.backend.model.constraint

import jakarta.validation.Constraint
import jakarta.validation.Payload
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import kotlin.reflect.KClass

object CriterionConstraints {
    const val TAG_MAX_LENGTH = 10
    const val NAME_MAX_LENGTH = 50
    const val DESCRIPTION_MAX_LENGTH = 200
}

@NotBlank
@Size(min = 1, max = CriterionConstraints.TAG_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class CriterionTag(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@NotBlank
@Size(min = 1, max = CriterionConstraints.NAME_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class CriterionName(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@NotBlank
@Size(min = 1, max = CriterionConstraints.DESCRIPTION_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class CriterionDescription(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)
