package se.uulm.snowballr.backend.model.constraint

import jakarta.validation.Constraint
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.Payload
import jakarta.validation.constraints.Min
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
        return currentYear <= currentYear + PaperConstraints.YEAR_MAX_YEARS_AHEAD
    }
}
