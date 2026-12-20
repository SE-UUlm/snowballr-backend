package se.uulm.snowballr.backend.rest.controllers

import jakarta.validation.Valid
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.model.constraint.ProjectPaperRelativeId
import se.uulm.snowballr.backend.model.incoming.projectpaper.AddPaperToProjectRequest
import se.uulm.snowballr.backend.model.outgoing.projectpaper.ProjectPaperResponse
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.onRequest
import se.uulm.snowballr.backend.service.IProjectPaperService
import java.util.UUID

/**
 * A project paper is addressed by its project ID and the paper's own ID, so every route nests under
 * [Routes.PROJECTS_ROUTE]. The project-paper ID is internal and never exposed - see docs/GRPC_TO_REST_MAPPING.md.
 */
@RestController
@ConditionalOnBooleanProperty(REST_API_ENABLED_PROPERTY)
@RequestMapping("${Routes.PROJECTS_ROUTE}/{projectId}")
class ProjectPaperController(private val projectPaperService: IProjectPaperService) {
    @GetMapping("/papers-to-review")
    fun getPapersToReviewForProject(@PathVariable projectId: UUID): List<ProjectPaperResponse> = onRequest {
        projectPaperService.getPapersToReviewForProject(projectId)
    }

    @GetMapping("/papers")
    fun getAllProjectPapersForProject(@PathVariable projectId: UUID): List<ProjectPaperResponse> = onRequest {
        projectPaperService.getAllProjectPapersForProject(projectId)
    }

    @PostMapping("/papers")
    @ResponseStatus(HttpStatus.CREATED)
    fun addPaperToProject(
        @PathVariable projectId: UUID,
        @Valid @RequestBody request: AddPaperToProjectRequest,
    ): ProjectPaperResponse = onRequest {
        projectPaperService.addPaperToProject(projectId, request.paperId, request.stage)
    }

    @GetMapping("/papers/by-relative-id/{relativeId}")
    fun getProjectPaperByRelativeId(
        @PathVariable projectId: UUID,
        @ProjectPaperRelativeId @PathVariable relativeId: Int,
    ): ProjectPaperResponse = onRequest { projectPaperService.getProjectPaperByRelativeId(projectId, relativeId) }

    @GetMapping("/papers/{paperId}/next")
    fun getNextPaper(@PathVariable projectId: UUID, @PathVariable paperId: UUID): ProjectPaperResponse = onRequest {
        projectPaperService.getNextPaper(projectId, paperId)
    }

    @GetMapping("/papers/{paperId}/next-to-review")
    fun getNextPaperToReview(@PathVariable projectId: UUID, @PathVariable paperId: UUID): ProjectPaperResponse =
        onRequest { projectPaperService.getNextPaperToReview(projectId, paperId) }

    @GetMapping("/papers/{paperId}/previous")
    fun getPreviousPaper(@PathVariable projectId: UUID, @PathVariable paperId: UUID): ProjectPaperResponse =
        onRequest { projectPaperService.getPreviousPaper(projectId, paperId) }
}
