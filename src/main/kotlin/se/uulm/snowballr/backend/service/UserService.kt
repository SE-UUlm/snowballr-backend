package se.uulm.snowballr.backend.service

import io.github.oshai.kotlinlogging.KotlinLogging
import io.viascom.nanoid.NanoId
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import se.uulm.snowballr.backend.access.IProjectAccessChecker
import se.uulm.snowballr.backend.access.IUserAccessChecker
import se.uulm.snowballr.backend.auth.PasswordUtils
import se.uulm.snowballr.backend.env.EnvReader
import se.uulm.snowballr.backend.fetcher.IFetcherManager
import se.uulm.snowballr.backend.formatting.daysToHumanReadable
import se.uulm.snowballr.backend.grpc.SnowballRService
import se.uulm.snowballr.backend.mail.IEmailManager
import se.uulm.snowballr.backend.model.EntityType
import se.uulm.snowballr.backend.model.UserIdentifierType
import se.uulm.snowballr.backend.model.dto.project.ProjectStatus
import se.uulm.snowballr.backend.model.dto.user.NewVerificationToken
import se.uulm.snowballr.backend.model.dto.user.User
import se.uulm.snowballr.backend.model.dto.user.UserField
import se.uulm.snowballr.backend.model.dto.user.UserSettingsWithCriteria
import se.uulm.snowballr.backend.model.dto.user.UserStatus
import se.uulm.snowballr.backend.model.email.EmailData
import se.uulm.snowballr.backend.model.exception.alreadyexists.entity.DuplicateUserException
import se.uulm.snowballr.backend.model.exception.failedprecondition.EntityNotActiveException
import se.uulm.snowballr.backend.model.incoming.user.RegisterRequest
import se.uulm.snowballr.backend.model.incoming.user.UpdateUserRequest
import se.uulm.snowballr.backend.model.incoming.user.UpdateUserSettingsRequest
import se.uulm.snowballr.backend.repository.ICriterionTableRepo
import se.uulm.snowballr.backend.repository.IProjectTableRepo
import se.uulm.snowballr.backend.repository.IUserTableRepo
import java.time.OffsetDateTime
import java.util.UUID

private val logger = KotlinLogging.logger {}

interface IUserService {
    /**
     * Service implementation of [SnowballRService.getUserById].
     */
    suspend fun getUserById(userId: UUID): User

    /**
     * Service implementation of [SnowballRService.getUserByEmail].
     */
    suspend fun getUserByEmail(email: String): User

    /**
     * Service implementation of [SnowballRService.getAllUsers].
     */
    suspend fun getAllUsers(): List<User>

    /**
     * Service implementation of [SnowballRService.register].
     */
    suspend fun register(request: RegisterRequest)

    /**
     * Service implementation of [SnowballRService.updateUser].
     */
    suspend fun updateUser(request: UpdateUserRequest, fields: Set<UserField>): User

    /**
     * Service implementation of [SnowballRService.updateUserSettings].
     */
    suspend fun updateUserSettings(
        request: UpdateUserSettingsRequest,
        fields: Set<UserField>,
    ): UserSettingsWithCriteria

    /**
     * Service implementation of [SnowballRService.softDeleteUser].
     */
    suspend fun softDeleteUser(userId: UUID)

    /**
     * Service implementation of [SnowballRService.getUserSettings].
     */
    suspend fun getUserSettings(): UserSettingsWithCriteria

    /**
     * Service implementation of [SnowballRService.getCurrentUser].
     */
    suspend fun getCurrentUser(): User
}

/**
 * The [UserService] class handles operations related to users by implementing the [IUserService] interface.
 *
 * This class serves as a layer that abstracts the responsibility of user CRUD operations,
 * delegating the actual persistence operations to the [IUserTableRepo] repository.
 *
 * @constructor Initializes the [UserService] with a user repository.
 * @param userRepo The repository responsible for managing persistence operations for users.
 * @param projectRepo The repository responsible for managing persistence operations for projects.
 * @param criterionRepo The repository responsible for managing persistence operations for criteria.
 * @param emailManager The manager responsible for sending emails.
 * @param fetcherManager The manager that provides the available fetchers.
 * @param envReader The environment reader that provides access to configuration values.
 * @param accessChecker Interface for checking access permissions for users based on defined rules.
 * @param projectAccessChecker Interface for checking access permissions for projects based on defined rules.
 */
@Suppress("LongParameterList")
class UserService(
    private val userRepo: IUserTableRepo,
    private val projectRepo: IProjectTableRepo,
    private val criterionRepo: ICriterionTableRepo,
    private val emailManager: IEmailManager,
    private val fetcherManager: IFetcherManager,
    private val envReader: EnvReader,
    private val accessChecker: IUserAccessChecker,
    private val projectAccessChecker: IProjectAccessChecker,
) : IUserService {
    companion object {
        private const val VERIFICATION_TOKEN_LENGTH = 48
    }

    override suspend fun getUserById(userId: UUID): User = withUser(userRepo) { currentUser ->
        if (currentUser.id == userId) return@withUser currentUser

        val targetUser = userRepo.getUserById(userId).getOrThrow()

        accessChecker.isAllowedToReadUser(currentUser, targetUser, UserIdentifierType.ID)

        targetUser
    }

    override suspend fun getUserByEmail(email: String): User = withUser(userRepo) { currentUser ->
        if (currentUser.email == email) return@withUser currentUser

        // We have to request the user first to get the ID for the access checks
        val targetUser = userRepo.getUserByEmail(email).getOrThrow()

        accessChecker.isAllowedToReadUser(currentUser, targetUser, UserIdentifierType.EMAIL)

        targetUser
    }

    override suspend fun getAllUsers(): List<User> = withUser(userRepo) { currentUser ->
        accessChecker.isAllowedToReadAllUsers(currentUser)

        userRepo.getAllUsers()
    }

    override suspend fun register(request: RegisterRequest) {
        // Check whether a user with the given email already exists
        if (userRepo.doesUserExistByEmail(request.email)) {
            throw DuplicateUserException(request.email)
        }

        val passwordHash = PasswordUtils.hashPassword(request.password)

        if (envReader.env.miscellaneous.registrationAutoVerifyEnabled) {
            val user = userRepo.createUser(request, passwordHash, UserStatus.ACTIVE)
            logger.info {
                "User ${user.id} registered (${user.email}) and activated (registration auto-verify)"
            }
            return
        }

        // Create the user together with their verification token, so that either both or neither are stored. This must
        // not be cancelled: a cancellation can be reported after the transaction was committed, which would skip the
        // email or the undo below and leave the user unconfirmed for good.
        val verificationTokenLifeTimeInDays = envReader.env.lifetime.verificationTokenLifeTimeInDays.toLong()
        val verificationToken = NewVerificationToken(
            token = NanoId.generate(VERIFICATION_TOKEN_LENGTH),
            expiresAt = OffsetDateTime.now().plusDays(verificationTokenLifeTimeInDays),
        )
        val user = withContext(NonCancellable) {
            userRepo.createUser(request, passwordHash, UserStatus.ACTIVE_UNCONFIRMED, verificationToken)
        }

        // Send the verification email. Without it, the user cannot confirm their account, so undo the registration if
        // it fails. This lets the user register again.
        @Suppress("TooGenericExceptionCaught")
        try {
            sendVerificationEmail(user, verificationToken.token)
        } catch (e: Exception) {
            undoRegistration(user)
            throw e
        }
        logger.info { "User ${user.id} registered (${user.email})" }
    }

    private fun sendVerificationEmail(user: User, verificationToken: String) {
        val verificationLink = emailManager.createVerificationLink(verificationToken)
        val expirationTimeInDays = envReader.env.lifetime.verificationTokenLifeTimeInDays
        val data = EmailData.EmailVerification(
            user.firstName,
            verificationLink,
            daysToHumanReadable(expirationTimeInDays),
        )
        emailManager.sendVerificationEmail(user.email, data)
    }

    /**
     * Deletes the just registered [user] after a later registration step failed.
     *
     * This runs even if the request was cancelled. If the deletion fails, the account stays stuck in
     * [UserStatus.ACTIVE_UNCONFIRMED], so this is logged as an error. The failure is not rethrown, so that the caller
     * can rethrow the exception that caused the undo.
     */
    private suspend fun undoRegistration(user: User) {
        @Suppress("TooGenericExceptionCaught")
        try {
            val isDeleted = withContext(NonCancellable) { userRepo.deleteUnconfirmedUser(user.id) }
            if (isDeleted) {
                logger.info { "Registration of user ${user.id} (${user.email}) undone" }
            } else {
                logger.debug { "Registration of user ${user.id} not undone, the user is no longer unconfirmed" }
            }
        } catch (e: Exception) {
            logger.error(e) {
                "Failed to undo registration of user ${user.id} (${user.email}), the account stays unconfirmed"
            }
        }
    }

    override suspend fun updateUser(request: UpdateUserRequest, fields: Set<UserField>): User =
        withUser(userRepo) { currentUser ->
            val updateFields = fields.filter { it.isUserUpdateField }.toSet()

            val targetUser = userRepo.getUserById(request.userId).getOrThrow()

            accessChecker.isAllowedToUpdateUser(currentUser, targetUser)

            // If the role is changed, the requesting user must be a server admin.
            if (updateFields.contains(UserField.ROLE)) {
                accessChecker.isAllowedToUpdateUserRole(currentUser, request.userId)
            }

            // If the email is changed, there must not yet exist an account with that email address.
            if (updateFields.contains(UserField.EMAIL) && userRepo.doesUserExistByEmail(request.email)) {
                throw DuplicateUserException(request.email)
            }

            val updateData = mergeUserUpdateWithUser(targetUser, request)
            val updatedUser = userRepo.updateUser(updateData, updateFields)
            logger.info { "User ${targetUser.id} updated: ${updateFields.joinToString()}" }
            updatedUser
        }

    override suspend fun updateUserSettings(
        request: UpdateUserSettingsRequest,
        fields: Set<UserField>,
    ): UserSettingsWithCriteria = withUser(userRepo) { currentUser ->
        if (!currentUser.isActiveAndConfirmed) {
            throw EntityNotActiveException(EntityType.USER, currentUser.id)
        }

        val updateFields = fields.filter { it.isSettingsField }.toSet()
        var finalRequest = request

        // Default fetchers are copied into new projects, so they are sanitized the same way as project fetchers.
        if (updateFields.contains(UserField.FETCHERS)) {
            finalRequest = finalRequest.copy(fetchers = sanitizeFetchersMap(fetcherManager, request.fetchers))
        }

        val updateData = mergeUserSettingsUpdateWithUser(currentUser, finalRequest)
        val updatedUser = userRepo.updateUser(updateData, updateFields)
        val defaultUserCriteria = criterionRepo.getAllUserCriteria(updatedUser.id)

        logger.info { "User ${currentUser.id} updated: ${updateFields.joinToString()}" }

        UserSettingsWithCriteria(updatedUser.settings, defaultUserCriteria)
    }

    override suspend fun softDeleteUser(userId: UUID) = withUser(userRepo) { currentUser ->
        val targetUser = userRepo.getUserById(userId).getOrThrow()

        accessChecker.isAllowedToDeleteUser(currentUser, targetUser)

        // Verify that the user to be deleted is no project admin in any active or archived project anymore.
        val projectsOfTargetUser = projectRepo.getUserProjects(
            targetUser.id,
            setOf(
                ProjectStatus.ACTIVE,
                ProjectStatus.ACTIVE_LOCKED,
                ProjectStatus.ARCHIVED,
            ),
        )
        projectsOfTargetUser.forEach { project ->
            projectAccessChecker.isNotLastProjectAdmin(targetUser, project.id, "The user cannot be (soft-)deleted")
        }

        userRepo.softDeleteUser(targetUser.id)
        logger.info { "User ${targetUser.id} soft-deleted" }
    }

    override suspend fun getCurrentUser(): User = withUser(userRepo) { it }

    override suspend fun getUserSettings(): UserSettingsWithCriteria = withUser(userRepo) { currentUser ->
        val defaultUserCriteria = criterionRepo.getAllUserCriteria(currentUser.id)

        UserSettingsWithCriteria(currentUser.settings, defaultUserCriteria)
    }

    private fun mergeUserUpdateWithUser(user: User, request: UpdateUserRequest): User = user.copy(
        email = request.email,
        firstName = request.firstName,
        lastName = request.lastName,
        role = request.role,
        status = request.status,
    )

    private fun mergeUserSettingsUpdateWithUser(user: User, request: UpdateUserSettingsRequest): User {
        var userSettings = user.settings
        var projectSettings = userSettings.defaultProjectSettings

        projectSettings = projectSettings.copy(
            similarityThreshold = request.similarityThreshold,
            snowballingType = request.snowballingType,
            reviewMaybeAllowed = request.reviewMaybeAllowed,
            reviewDecisionMatrix = request.decisionMatrix,
            fetchers = request.fetchers,
        )
        userSettings = userSettings.copy(
            areHotkeysShown = request.areHotkeysShown,
            isReviewModeEnabled = request.isReviewModeEnabled,
            defaultProjectSettings = projectSettings,
        )

        return user.copy(settings = userSettings)
    }
}
