package se.uulm.snowballr.backend.rest.controllers

import jakarta.validation.Valid
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.model.dto.paper.PaperField
import se.uulm.snowballr.backend.model.incoming.paper.CreatePaperRequest
import se.uulm.snowballr.backend.model.incoming.paper.UpdatePaperRequest
import se.uulm.snowballr.backend.model.outgoing.paper.PaperResponse
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.onRequest
import se.uulm.snowballr.backend.service.IPaperService
import java.util.UUID

/**
 * Flat throughout, and not a nesting-rule exception: `Paper` has no owning resource in the domain model - papers
 * exist independently of any project - see docs/GRPC_TO_REST_MAPPING.md.
 */
@RestController
@ConditionalOnBooleanProperty(REST_API_ENABLED_PROPERTY)
@RequestMapping(Routes.PAPERS_ROUTE)
class PaperController(private val paperService: IPaperService) {
    @GetMapping("/{paperId}")
    fun getPaperById(@PathVariable paperId: UUID): PaperResponse = onRequest { paperService.getPaperById(paperId) }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun createPaper(@Valid @RequestBody request: CreatePaperRequest): PaperResponse = onRequest {
        paperService.createPaper(request)
    }

    @PutMapping("/{paperId}")
    fun updatePaper(@PathVariable paperId: UUID, @Valid @RequestBody request: UpdatePaperRequest): PaperResponse =
        onRequest {
            paperService.updatePaper(request.copy(paperId = paperId), PaperField.entries.toSet())
        }

    @GetMapping("/{paperId}/forward-references")
    fun getForwardReferencedPapers(@PathVariable paperId: UUID): List<PaperResponse> = onRequest {
        paperService.getForwardReferencedPapers(paperId)
    }

    @GetMapping("/{paperId}/backward-references")
    fun getBackwardReferencedPapers(@PathVariable paperId: UUID): List<PaperResponse> = onRequest {
        paperService.getBackwardReferencedPapers(paperId)
    }
}
