package se.uulm.snowballr.backend.rest.controllers

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.model.constraint.ProjectPaperSearchQuery
import se.uulm.snowballr.backend.model.fetcher.FetcherInformationWithId
import se.uulm.snowballr.backend.model.outgoing.paper.FetcherPaperResponse
import se.uulm.snowballr.backend.model.outgoing.paper.PaperResponse
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.onRequest
import se.uulm.snowballr.backend.service.IFetcherService
import java.util.UUID

/**
 * No single class-level base route: `GetAvailableFetchers` is a global, non-nesting registry, while the paper
 * candidate searches nest under a project - see docs/GRPC_TO_REST_MAPPING.md.
 */
@RestController
@ConditionalOnBooleanProperty(REST_API_ENABLED_PROPERTY)
class FetcherController(private val fetcherService: IFetcherService) {
    @GetMapping(Routes.FETCHERS_ROUTE)
    fun getAvailableFetchers(): Set<FetcherInformationWithId> = onRequest { fetcherService.getAvailableFetchers() }

    @GetMapping("${Routes.PROJECTS_ROUTE}/{projectId}/paper-candidates/local")
    fun searchLocalProjectPaperCandidates(
        @PathVariable projectId: UUID,
        @ProjectPaperSearchQuery @RequestParam query: String,
    ): List<PaperResponse> = onRequest { fetcherService.searchLocalProjectPaperCandidates(projectId, query) }

    @GetMapping("${Routes.PROJECTS_ROUTE}/{projectId}/paper-candidates/fetcher")
    fun searchFetcherProjectPaperCandidates(
        @PathVariable projectId: UUID,
        @ProjectPaperSearchQuery @RequestParam query: String,
    ): List<FetcherPaperResponse> = onRequest { fetcherService.searchFetcherProjectPaperCandidates(projectId, query) }
}
