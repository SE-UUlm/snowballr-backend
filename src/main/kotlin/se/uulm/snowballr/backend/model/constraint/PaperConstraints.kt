package se.uulm.snowballr.backend.model.constraint

import jakarta.validation.Constraint
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.Payload
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Year
import kotlin.reflect.KClass

object PaperConstraints {
    const val TITLE_MAX_LENGTH = 250
    const val ABSTRACT_MAX_LENGTH = 3500
    const val YEAR_MIN_VALUE = 0L
    const val YEAR_MAX_YEARS_AHEAD = 1
    const val PUBLISHER_MAX_LENGTH = 200
    const val PUBLICATION_TYPE_MAX_LENGTH = 200
    const val PUBLICATION_NAME_MAX_LENGTH = 200
    const val MAX_AUTHOR_COUNT = 500
}

@NotBlank
@Size(min = 1, max = PaperConstraints.TITLE_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class PaperTitle(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@Size(max = PaperConstraints.ABSTRACT_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class PaperAbstract(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@Min(PaperConstraints.YEAR_MIN_VALUE)
@Constraint(validatedBy = [YearValidator::class])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class PaperYear(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

class YearValidator : ConstraintValidator<PaperYear, Int> {
    override fun isValid(value: Int?, context: ConstraintValidatorContext): Boolean {
        if (value == null) return true // null is @NotNull's job, by convention
        val currentYear = Year.now(context.clockProvider.clock).value
        return value <= currentYear + PaperConstraints.YEAR_MAX_YEARS_AHEAD
    }
}

@Size(max = PaperConstraints.PUBLISHER_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class PaperPublisher(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@Size(max = PaperConstraints.PUBLICATION_NAME_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class PaperPublicationName(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@Size(max = PaperConstraints.PUBLICATION_TYPE_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class PaperPublicationType(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@Size(max = PaperConstraints.MAX_AUTHOR_COUNT)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class AuthorList(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)
