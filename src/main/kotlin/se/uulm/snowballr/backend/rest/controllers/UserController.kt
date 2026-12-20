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
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.model.constraint.UserInvitationQuery
import se.uulm.snowballr.backend.model.dto.user.UserField
import se.uulm.snowballr.backend.model.incoming.user.RegisterRequest
import se.uulm.snowballr.backend.model.incoming.user.UpdateUserProfileRequest
import se.uulm.snowballr.backend.model.incoming.user.UpdateUserRequest
import se.uulm.snowballr.backend.model.incoming.user.UpdateUserRoleRequest
import se.uulm.snowballr.backend.model.incoming.user.UpdateUserSettingsRequest
import se.uulm.snowballr.backend.model.outgoing.user.UserResponse
import se.uulm.snowballr.backend.model.outgoing.user.UserSettingsResponse
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.onRequest
import se.uulm.snowballr.backend.service.IInvitationService
import se.uulm.snowballr.backend.service.IUserService
import java.util.UUID

@RestController
@ConditionalOnBooleanProperty(REST_API_ENABLED_PROPERTY)
@RequestMapping(Routes.USERS_ROUTE)
class UserController(
    private val userService: IUserService,
    private val invitationService: IInvitationService,
) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun register(@Valid @RequestBody request: RegisterRequest) {
        onRequest { userService.register(request) }
    }

    /**
     * Invite candidates for a project that doesn't exist yet, so only the current user is excluded. The response is a
     * list of users, so this is a search over the user resource - see docs/GRPC_TO_REST_MAPPING.md.
     */
    @GetMapping("/invite-candidates")
    fun getInviteCandidates(@UserInvitationQuery @RequestParam query: String): List<UserResponse> = onRequest {
        invitationService.getInviteCandidates(null, query).map(UserResponse::fromUser)
    }

    @GetMapping("/me")
    fun getCurrentUser(): UserResponse = onRequest { UserResponse.fromUser(userService.getCurrentUser()) }

    @GetMapping("/me/settings")
    fun getUserSettings(): UserSettingsResponse = onRequest {
        UserSettingsResponse.fromUserSettingsWithCriteria(userService.getUserSettings())
    }

    /**
     * Replaces all settings. The default criteria returned alongside them are managed through the criterion routes.
     */
    @PutMapping("/me/settings")
    fun updateUserSettings(@Valid @RequestBody request: UpdateUserSettingsRequest): UserSettingsResponse = onRequest {
        val settings = userService.updateUserSettings(request, UserField.entries.filter { it.isSettingsField }.toSet())
        UserSettingsResponse.fromUserSettingsWithCriteria(settings)
    }

    @GetMapping("/{userId}")
    fun getUser(@PathVariable userId: UUID): UserResponse = onRequest {
        UserResponse.fromUser(userService.getUserById(userId))
    }

    /**
     * Replaces the user's profile. The role has its own intent route, and the email and status are not exposed.
     */
    @PutMapping("/{userId}")
    fun updateUser(@PathVariable userId: UUID, @Valid @RequestBody request: UpdateUserProfileRequest): UserResponse =
        updateUserFields(userId, setOf(UserField.FIRST_NAME, UserField.LAST_NAME)) {
            it.copy(firstName = request.firstName, lastName = request.lastName)
        }

    @PutMapping("/{userId}/role")
    fun updateUserRole(@PathVariable userId: UUID, @Valid @RequestBody request: UpdateUserRoleRequest): UserResponse =
        updateUserFields(userId, setOf(UserField.ROLE)) { it.copy(role = request.role) }

    /**
     * The service takes a whole [UpdateUserRequest] but only writes the given [fields], so the request is built from
     * the stored user and only the [fields] are replaced by [update].
     */
    private fun updateUserFields(
        userId: UUID,
        fields: Set<UserField>,
        update: (UpdateUserRequest) -> UpdateUserRequest,
    ): UserResponse = onRequest {
        val user = userService.getUserById(userId)
        UserResponse.fromUser(userService.updateUser(update(UpdateUserRequest.fromUser(user)), fields))
    }
}
