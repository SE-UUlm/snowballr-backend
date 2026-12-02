package se.uulm.snowballr.backend.model.outgoing.projectmember

import se.uulm.snowballr.backend.model.dto.projectmember.MemberRole
import se.uulm.snowballr.backend.model.dto.projectmember.ProjectMemberWithUser
import se.uulm.snowballr.backend.model.outgoing.user.UserResponse

data class ProjectMemberResponse(
    val role: MemberRole,
    val user: UserResponse,
) {
    companion object {
        fun fromProjectMemberWithUser(member: ProjectMemberWithUser) = ProjectMemberResponse(
            role = member.projectMember.role,
            user = UserResponse.fromUser(member.user),
        )
    }
}
