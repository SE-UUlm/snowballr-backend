package se.uulm.snowballr.backend.model.incoming.paper

import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import se.uulm.snowballr.backend.model.constraint.AuthorList
import se.uulm.snowballr.backend.model.constraint.PaperAbstract
import se.uulm.snowballr.backend.model.constraint.PaperPublicationName
import se.uulm.snowballr.backend.model.constraint.PaperPublicationType
import se.uulm.snowballr.backend.model.constraint.PaperPublisher
import se.uulm.snowballr.backend.model.constraint.PaperTitle
import se.uulm.snowballr.backend.model.constraint.PaperYear
import se.uulm.snowballr.backend.model.constraint.UniqueExternalIdTypes
import se.uulm.snowballr.backend.model.dto.paper.Author
import se.uulm.snowballr.backend.model.dto.paper.ExternalId
import se.uulm.snowballr.backend.model.dto.paper.Paper
import se.uulm.snowballr.backend.model.outgoing.paper.PaperResponse
import java.util.UUID

data class UpdatePaperRequest(
    val paperId: UUID,
    @field:PaperTitle
    val title: String,
    @field:Valid
    @field:UniqueExternalIdTypes
    @field:ArraySchema(arraySchema = Schema(description = "At most one external ID per type."))
    val externalIds: List<ExternalId>,
    @field:PaperAbstract
    val abstract: String,
    @field:PaperYear
    val year: Int,
    @field:PaperPublisher
    val publisher: String,
    @field:PaperPublicationName
    val publicationName: String,
    @field:PaperPublicationType
    val publicationType: String,
    @field:Valid
    @field:AuthorList
    val authors: List<Author>,
) {
    companion object {
        fun fromPaper(paper: Paper) = UpdatePaperRequest(
            paperId = paper.id,
            title = paper.title,
            externalIds = paper.externalIds,
            abstract = paper.abstract,
            year = paper.year,
            publisher = paper.publisher,
            publicationName = paper.publicationName,
            publicationType = paper.publicationType,
            authors = paper.authors,
        )

        fun fromPaperResponse(paper: PaperResponse) = UpdatePaperRequest(
            paperId = paper.id,
            title = paper.title,
            externalIds = paper.externalIds,
            abstract = paper.abstract,
            year = paper.year,
            publisher = paper.publisher,
            publicationName = paper.publicationName,
            publicationType = paper.publicationType,
            authors = paper.authors,
        )
    }
}
