package se.uulm.snowballr.backend.model.constraint

import jakarta.validation.Constraint
import jakarta.validation.Payload
import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import kotlin.reflect.KClass

object ProjectConstraints {
    const val NAME_MAX_LENGTH = 100

    // settings
    const val SIMILARITY_THRESHOLD_MIN_VALUE = 0.2f
    const val SIMILARITY_THRESHOLD_MAX_VALUE = 1.0f
    const val NUMBER_OF_REVIEWERS_MIN_VALUE = 1L
    const val NUMBER_OF_REVIEWERS_MAX_VALUE = 10L
}

@NotBlank
@Size(min = 1, max = ProjectConstraints.NAME_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class ProjectName(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@Min(0)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class ProjectStage(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@DecimalMin(ProjectConstraints.SIMILARITY_THRESHOLD_MIN_VALUE.toString())
@DecimalMax(ProjectConstraints.SIMILARITY_THRESHOLD_MAX_VALUE.toString())
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class SimilarityThreshold(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@Min(ProjectConstraints.NUMBER_OF_REVIEWERS_MIN_VALUE)
@Max(ProjectConstraints.NUMBER_OF_REVIEWERS_MAX_VALUE)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class NumberOfReviewers(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)
