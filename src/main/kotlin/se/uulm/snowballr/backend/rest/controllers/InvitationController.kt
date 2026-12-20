package se.uulm.snowballr.backend.rest.controllers

import jakarta.validation.Valid
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.model.constraint.UserInvitationQuery
import se.uulm.snowballr.backend.model.incoming.invitation.AcceptInvitationRequest
import se.uulm.snowballr.backend.model.incoming.invitation.InviteUserRequest
import se.uulm.snowballr.backend.model.outgoing.invitation.InvitationResponse
import se.uulm.snowballr.backend.model.outgoing.user.UserResponse
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.onRequest
import se.uulm.snowballr.backend.service.IInvitationService
import java.util.UUID

/**
 * No single class-level base route: [InviteUserToProject][IInvitationService.inviteUserToProject] and
 * [GetPendingInvitationsForProject][IInvitationService.getPendingInvitationsForProject] nest under
 * [Routes.PROJECTS_ROUTE], while [AcceptProjectInvitation][IInvitationService.acceptProjectInvitation] is keyed only
 * by an opaque token and can't nest under a project at all - see docs/GRPC_TO_REST_MAPPING.md.
 */
@RestController
@ConditionalOnBooleanProperty(REST_API_ENABLED_PROPERTY)
class InvitationController(private val invitationService: IInvitationService) {
    /**
     * Invite candidates for an existing project. Candidates for a project that doesn't exist yet are served under
     * [Routes.USERS_ROUTE] by [UserController].
     */
    @GetMapping("${Routes.PROJECTS_ROUTE}/{projectId}/invite-candidates")
    fun getInviteCandidatesForProject(
        @PathVariable projectId: UUID,
        @UserInvitationQuery @RequestParam query: String,
    ): List<UserResponse> =
        onRequest { invitationService.getInviteCandidates(projectId, query).map(UserResponse::fromUser) }

    @PostMapping("${Routes.PROJECTS_ROUTE}/{projectId}/invitations")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun inviteUserToProject(@PathVariable projectId: UUID, @Valid @RequestBody request: InviteUserRequest) {
        onRequest { invitationService.inviteUserToProject(projectId, request.userEmail) }
    }

    @GetMapping("${Routes.PROJECTS_ROUTE}/{projectId}/invitations")
    fun getPendingInvitationsForProject(@PathVariable projectId: UUID): List<InvitationResponse> = onRequest {
        invitationService.getPendingInvitationsForProject(projectId)
    }

    @PostMapping("${Routes.INVITATIONS_ROUTE}/accept")
    fun acceptProjectInvitation(@Valid @RequestBody request: AcceptInvitationRequest) {
        onRequest { invitationService.acceptProjectInvitation(request.token) }
    }
}
