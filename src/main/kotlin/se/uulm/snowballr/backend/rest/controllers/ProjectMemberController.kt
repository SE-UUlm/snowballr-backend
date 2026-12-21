package se.uulm.snowballr.backend.rest.controllers

import jakarta.validation.Valid
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.model.incoming.projectmember.RemoveProjectMemberRequest
import se.uulm.snowballr.backend.model.incoming.projectmember.UpdateMemberRoleRequest
import se.uulm.snowballr.backend.model.incoming.projectmember.UpdateProjectMemberRoleRequest
import se.uulm.snowballr.backend.model.outgoing.projectmember.ProjectMemberResponse
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.onRequest
import se.uulm.snowballr.backend.service.IProjectMemberService
import java.util.UUID

@RestController
@ConditionalOnBooleanProperty(REST_API_ENABLED_PROPERTY)
@RequestMapping(Routes.PROJECT_MEMBERS_ROUTE)
class ProjectMemberController(private val projectMemberService: IProjectMemberService) {
    @GetMapping
    fun getProjectMembers(@PathVariable projectId: UUID): List<ProjectMemberResponse> = onRequest {
        projectMemberService.getProjectMembers(projectId).map(ProjectMemberResponse::fromProjectMemberWithUser)
    }

    @PutMapping("/{userId}/role")
    fun updateProjectMemberRole(
        @PathVariable projectId: UUID,
        @PathVariable userId: UUID,
        @Valid @RequestBody request: UpdateMemberRoleRequest,
    ) {
        onRequest {
            projectMemberService.updateProjectMemberRole(
                UpdateProjectMemberRoleRequest(projectId = projectId, userId = userId, newRole = request.role),
            )
        }
    }

    @DeleteMapping
    fun removeProjectMember(@PathVariable projectId: UUID, @Valid @RequestBody request: RemoveProjectMemberRequest) {
        onRequest { projectMemberService.removeProjectMember(projectId, request.email) }
    }
}
