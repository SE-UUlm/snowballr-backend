package se.uulm.snowballr.backend.rest.controllers

import jakarta.validation.Valid
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.model.constraint.ProjectStage
import se.uulm.snowballr.backend.model.dto.project.ProjectField
import se.uulm.snowballr.backend.model.dto.project.ProjectStatus
import se.uulm.snowballr.backend.model.incoming.project.CreateProjectRequest
import se.uulm.snowballr.backend.model.incoming.project.PatchProjectSettingsRequest
import se.uulm.snowballr.backend.model.incoming.project.UpdateProjectDataRequest
import se.uulm.snowballr.backend.model.incoming.project.UpdateProjectRequest
import se.uulm.snowballr.backend.model.incoming.project.UpdateProjectStatusRequest
import se.uulm.snowballr.backend.model.outgoing.project.ProjectDecisionStatistics
import se.uulm.snowballr.backend.model.outgoing.project.ProjectInformation
import se.uulm.snowballr.backend.model.outgoing.project.ProjectResponse
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.onRequest
import se.uulm.snowballr.backend.service.IProjectService
import java.util.UUID

@RestController
@ConditionalOnBooleanProperty(REST_API_ENABLED_PROPERTY)
@RequestMapping(Routes.PROJECTS_ROUTE)
class ProjectController(private val projectService: IProjectService) {
    /**
     * Lists the projects of the user with the ID [userId], or all projects if it is omitted (server admins only).
     * [status] may be repeated and lists only the projects with one of these statuses; without it (or with an empty
     * one), [ProjectStatus.ACTIVE_STATUSES] are listed.
     */
    @GetMapping
    fun getProjects(@RequestParam userId: UUID?, @RequestParam status: Set<ProjectStatus>?): List<ProjectResponse> =
        onRequest { projectService.getProjects(userId, status.orEmpty().ifEmpty { ProjectStatus.ACTIVE_STATUSES }) }

    @GetMapping("/{projectId}")
    fun getProject(@PathVariable projectId: UUID): ProjectResponse = onRequest {
        projectService.getProjectById(projectId)
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun createProject(@Valid @RequestBody request: CreateProjectRequest): ProjectResponse = onRequest {
        projectService.createProject(request)
    }

    @PutMapping("/{projectId}")
    fun updateProject(
        @PathVariable projectId: UUID,
        @Valid @RequestBody request: UpdateProjectDataRequest,
    ): ProjectResponse = updateProjectFields(projectId, setOf(ProjectField.NAME)) { it.copy(name = request.name) }

    @PutMapping("/{projectId}/status")
    fun updateProjectStatus(
        @PathVariable projectId: UUID,
        @Valid @RequestBody request: UpdateProjectStatusRequest,
    ): ProjectResponse = updateProjectFields(projectId, setOf(ProjectField.STATUS)) { it.copy(status = request.status) }

    @PatchMapping("/{projectId}/settings")
    fun patchProjectSettings(
        @PathVariable projectId: UUID,
        @Valid @RequestBody request: PatchProjectSettingsRequest,
    ): ProjectResponse = updateProjectFields(projectId, request.toProjectFields()) {
        it.copy(settings = request.toUpdateProjectSettingRequest(it.settings))
    }

    @DeleteMapping("/{projectId}")
    fun deleteProject(@PathVariable projectId: UUID) {
        onRequest {
            projectService.softDeleteProject(projectId)
        }
    }

    @GetMapping("/{projectId}/information")
    fun getProjectInformation(@PathVariable projectId: UUID): ProjectInformation = onRequest {
        // Empty paths means "no mask", i.e. every field is included - see ProjectService.getProjectInformation.
        projectService.getProjectInformation(projectId, emptySet())
    }

    @GetMapping("/{projectId}/stages/{stage}/decision-statistics")
    fun getDecisionStatisticsForStage(
        @PathVariable projectId: UUID,
        @ProjectStage @PathVariable stage: Int,
    ): ProjectDecisionStatistics = onRequest { projectService.getDecisionStatisticsForStage(projectId, stage) }

    /**
     * The service takes a whole [UpdateProjectRequest] but only writes the given [fields], so the request is built
     * from the stored project and only the [fields] are replaced by [update]. With no [fields] nothing changes, so the
     * stored project is returned without calling the update: that would reject an archived project and log an update
     * that did not happen.
     */
    private fun updateProjectFields(
        projectId: UUID,
        fields: Set<ProjectField>,
        update: (UpdateProjectRequest) -> UpdateProjectRequest,
    ): ProjectResponse = onRequest {
        val project = projectService.getProjectById(projectId)
        if (fields.isEmpty()) {
            project
        } else {
            projectService.updateProject(update(UpdateProjectRequest.fromProjectResponse(project)), fields)
        }
    }
}
