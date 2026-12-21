package se.uulm.snowballr.backend.model.dto.paper

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import se.uulm.snowballr.backend.model.constraint.AuthorFirstName
import se.uulm.snowballr.backend.model.constraint.AuthorLastName
import se.uulm.snowballr.backend.model.constraint.AuthorNotBlank
import se.uulm.snowballr.backend.table.PaperTable

/**
 * Author DTO of [PaperTable].
 */
@Serializable
@AuthorNotBlank
data class Author(
    @SerialName("first_name")
    @field:AuthorFirstName
    val firstName: String,
    @SerialName("last_name")
    @field:AuthorLastName
    val lastName: String,
)

fun Author.isNotBlank() = firstName.isNotBlank() || lastName.isNotBlank()
