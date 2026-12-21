package se.uulm.snowballr.backend.model.incoming.user

import se.uulm.snowballr.backend.model.constraint.UserEmail
import se.uulm.snowballr.backend.model.constraint.UserFirstName
import se.uulm.snowballr.backend.model.constraint.UserLastName
import se.uulm.snowballr.backend.model.constraint.UserPassword

data class RegisterRequest(
    @field:UserFirstName
    val firstName: String,
    @field:UserLastName
    val lastName: String,
    @field:UserEmail
    val email: String,
    @field:UserPassword
    val password: String,
)
