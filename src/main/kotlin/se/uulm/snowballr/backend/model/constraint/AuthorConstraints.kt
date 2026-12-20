package se.uulm.snowballr.backend.model.constraint

import jakarta.validation.Constraint
import jakarta.validation.Payload
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import kotlin.reflect.KClass

object AuthorConstraints {
    const val FIRST_NAME_MAX_LENGTH = 100
    const val LAST_NAME_MAX_LENGTH = 100
}

@NotBlank
@Size(max = AuthorConstraints.FIRST_NAME_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class AuthorFirstName(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

@NotBlank
@Size(max = AuthorConstraints.LAST_NAME_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class AuthorLastName(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)
