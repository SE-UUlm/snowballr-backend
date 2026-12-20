package se.uulm.snowballr.backend.repository

import io.github.oshai.kotlinlogging.KotlinLogging
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.notInList
import org.jetbrains.exposed.v1.core.statements.UpdateStatement
import org.jetbrains.exposed.v1.core.stringParam
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import se.uulm.snowballr.backend.db.IDatabase
import se.uulm.snowballr.backend.model.EntityType
import se.uulm.snowballr.backend.model.IdentifierType
import se.uulm.snowballr.backend.model.dto.project.ProjectSettings
import se.uulm.snowballr.backend.model.dto.user.NewVerificationToken
import se.uulm.snowballr.backend.model.dto.user.User
import se.uulm.snowballr.backend.model.dto.user.UserField
import se.uulm.snowballr.backend.model.dto.user.UserRole
import se.uulm.snowballr.backend.model.dto.user.UserStatus
import se.uulm.snowballr.backend.model.exception.NotFoundException
import se.uulm.snowballr.backend.model.incoming.user.RegisterRequest
import se.uulm.snowballr.backend.table.UserTable
import se.uulm.snowballr.backend.table.VerificationTokenTable
import se.uulm.snowballr.backend.table.toUser
import java.time.OffsetDateTime
import java.util.UUID

private val logger = KotlinLogging.logger { }

/**
 * Defines an interface for repository operations related to the [UserTable].
 *
 * This interface is used to handle persistence and retrieval operations for users by providing
 * abstraction over the underlying database implementation. By using this interface, the logic
 * for creating and managing users can remain decoupled from the specifics of the database layer.
 */
@Suppress("ComplexInterface", "TooManyFunctions")
interface IUserTableRepo {
    /**
     * Returns a [Result] containing the user by their id or a [NotFoundException] if the user with the passed [id]
     * doesn't exist.
     */
    suspend fun getUserById(id: UUID): Result<User>

    /**
     * Returns a [Result] containing the user by their email or a [NotFoundException] if the user with the passed
     * [email] doesn't exist.
     */
    suspend fun getUserByEmail(email: String): Result<User>

    /**
     * Checks if a user exists in the database by their email address.
     *
     * @param email The email address to check for existence.
     * @return True if a user with the given email exists, false otherwise.
     */
    suspend fun doesUserExistByEmail(email: String): Boolean

    /**
     * Checks if a user exists in the database by their id.
     *
     * @param id The unique identifier to check for existence.
     * @return True if a user with the given id exists, false otherwise.
     */
    suspend fun doesUserExistById(id: UUID): Boolean

    /**
     * Returns all users stored on the server.
     */
    suspend fun getAllUsers(): List<User>

    /**
     * Retrieves a list of users whose name or email partially or fully match the [searchQuery].
     *
     * Only users who are active (not deleted or marked for deletion) and not present in the list of [excludedUsers]
     * are included in the results. The number of returned users is limited to a maximum of 10.
     * The search string is matched against the firstname, lastname, and email address of the user using
     * the `similarity()` function from the `pg_trgm` extension. Furthermore, the matching users are sorted by
     * their similarity to the search query.
     *
     * @param searchQuery The query against which the firstnames, lastnames, and emails of the users are checked.
     * @param excludedUsers A list of user emails to be excluded from the results.
     * @return A list of up to 10 matching users.
     */
    suspend fun getUsersMatchingSearchQuery(searchQuery: String, excludedUsers: Set<String>): List<User>

    /**
     * Creates a new user with the status [UserStatus.ACTIVE], i.e., a user who does not need to verify their email
     * address.
     *
     * @param request The registration request containing user details such as email, first name, and last name.
     * @param passwordHash The hashed password for the user.
     * @return The created [User] object representing the newly registered user.
     */
    suspend fun createActiveUser(request: RegisterRequest, passwordHash: String): User

    /**
     * Creates a new user with the status [UserStatus.ACTIVE_UNCONFIRMED] together with their [verificationToken]. Both
     * are saved in the same transaction, so either both or neither are stored.
     *
     * @param request The registration request containing user details such as email, first name, and last name.
     * @param passwordHash The hashed password for the user.
     * @param verificationToken The token with which the user verifies their email address.
     * @return The created [User] object representing the newly registered user.
     */
    suspend fun createUnconfirmedUser(
        request: RegisterRequest,
        passwordHash: String,
        verificationToken: NewVerificationToken,
    ): User

    /**
     * Updates an existent user in the database with the provided new information.
     *
     * @param userData A user DTO with the new information.
     * @param fields The fields that should be updated.
     * @return The updated [User] object reflecting the changes from the [userData].
     */
    suspend fun updateUser(userData: User, fields: Set<UserField>): User

    /**
     * Hard-deletes the user with the given [id] if their status is still [UserStatus.ACTIVE_UNCONFIRMED]. Their
     * verification token is deleted with them.
     *
     * This undoes a registration that could not be completed. A user who has confirmed their email address in the
     * meantime is kept.
     *
     * @param id The ID of the user to delete.
     * @return Whether the user was deleted.
     */
    suspend fun deleteUnconfirmedUser(id: UUID): Boolean

    /**
     * Performs a soft-delete meaning the user with the given [id] is not removed from the database, but only the
     * status is set to [UserStatus.DELETED].
     */
    suspend fun softDeleteUser(id: UUID)

    /**
     * Clears all soft-deleted users whose deletion date is older than the given [thresholdDate].
     *
     * @param thresholdDate The date up to which soft-deleted users are to be cleared.
     */
    suspend fun clearSoftDeletedUsers(thresholdDate: OffsetDateTime)

    /**
     * Retrieves a list of user IDs that are eligible for hard deletion.
     *
     * @return A list of user IDs that are eligible for hard deletion.
     */
    suspend fun getUserIdsToDelete(): List<UUID>

    /**
     * Tries to hard-delete the users in the given [userIdsToDelete] list.
     *
     * @param userIdsToDelete The list of user IDs to be hard-deleted.
     */
    suspend fun hardDeleteClearedUsers(userIdsToDelete: List<UUID>)

    /**
     * Returns a [Result] containing the password hash for a user by their email address or a [NotFoundException] if the
     * user with the passed [email] doesn't exist.
     *
     * @param email The email address of the user whose password hash is to be retrieved.
     * @return The password hash as a [String] for the user with the specified email.
     */
    suspend fun getPasswordHashByEmail(email: String): Result<String>

    /**
     * Updates the password hash of the user with the given [userId].
     */
    suspend fun updatePasswordHash(userId: UUID, passwordHash: String)
}

/**
 * Repository implementation for managing the [UserTable] in the database.
 *
 * This class handles the persistence and retrieval of user data by integrating
 * with the underlying database through the [IDatabase] interface. It provides
 * concrete methods for CRUD operations on user records within the database.
 *
 * @param db The database abstraction used for executing queries within a transaction.
 */
@Suppress("TooManyFunctions")
class UserTableRepo(
    private val db: IDatabase,
) : IUserTableRepo {
    companion object {
        private const val MAXIMUM_NUMBER_OF_INVITE_CANDIDATES = 10
        private const val MINIMUM_SIMILARITY_SCORE = 0.2f
        private val INVITABLE_USER_STATUSES = setOf(UserStatus.ACTIVE, UserStatus.ACTIVE_UNCONFIRMED)
    }

    private fun getUserByIdOrNull(id: UUID): User? = UserTable.getEntityByIdOrNull(id, ResultRow::toUser)

    private fun getUserByEmailOrNull(email: String): User? =
        UserTable.getEntityOrNull(ResultRow::toUser) { UserTable.email eq email }

    private fun getPasswordHashByUserMailOrNull(email: String): String? = UserTable.select(UserTable.passwordHash)
        .where { UserTable.email eq email }
        .map { it[UserTable.passwordHash] }
        .singleOrNull()

    /**
     * Retrieves a list of user IDs that are eligible for clearing sensitive data.
     *
     * @param thresholdDate The date up to which users are to be cleared.
     * @return A list of user IDs that are eligible for clearing sensitive data.
     */
    private suspend fun getUserIdsToClear(thresholdDate: OffsetDateTime): List<UUID> = db.query {
        UserTable.selectAll()
            .where {
                (UserTable.status eq UserStatus.DELETED).and(UserTable.deletedAt lessEq thresholdDate)
            }
            .map { it[UserTable.id].value }
    }

    /**
     * Attempts to delete a single user by their ID.
     *
     * @param userId The ID of the user to be deleted.
     * @return `true` if the user was successfully deleted, `false` otherwise.
     */
    private suspend fun attemptToDeleteUser(userId: UUID): Boolean = try {
        db.query {
            val deletedRows = UserTable.deleteWhere { UserTable.id eq userId }
            deletedRows > 0
        }
    } catch (e: ExposedSQLException) {
        logger.debug(e) { "Failed to hard-delete user $userId, likely due to existing references." }
        false
    }

    override suspend fun deleteUnconfirmedUser(id: UUID): Boolean = db.query {
        val deletedRows = UserTable.deleteWhere {
            (UserTable.id eq id) and (status eq UserStatus.ACTIVE_UNCONFIRMED)
        }
        deletedRows > 0
    }

    override suspend fun getUserById(id: UUID): Result<User> = db.query {
        getEntityByKeyAsResult(::getUserByIdOrNull, EntityType.USER, id)
    }

    override suspend fun getUserByEmail(email: String): Result<User> = db.query {
        getEntityByKeyAsResult(::getUserByEmailOrNull, EntityType.USER, email, IdentifierType.EMAIL)
    }

    override suspend fun doesUserExistById(id: UUID): Boolean = db.query {
        UserTable.doesEntityExistById(id)
    }

    override suspend fun doesUserExistByEmail(email: String): Boolean = db.query {
        UserTable.doesEntityExist { UserTable.email eq email }
    }

    override suspend fun getAllUsers(): List<User> = db.query {
        UserTable.getEntities(ResultRow::toUser) { UserTable.email neq "" }
    }

    override suspend fun getUsersMatchingSearchQuery(searchQuery: String, excludedUsers: Set<String>): List<User> =
        db.query {
            val searchParam = stringParam(searchQuery)
            val bestSimilarity = greatest(
                similarity(UserTable.firstName, searchParam),
                similarity(UserTable.lastName, searchParam),
                similarity(UserTable.email, searchParam),
            )

            UserTable
                .selectAll()
                .where { UserTable.status inList INVITABLE_USER_STATUSES }
                .andWhere { UserTable.email notInList excludedUsers }
                .andWhere { bestSimilarity greaterEq MINIMUM_SIMILARITY_SCORE }
                .orderBy(bestSimilarity, SortOrder.DESC)
                .limit(MAXIMUM_NUMBER_OF_INVITE_CANDIDATES)
                .map(ResultRow::toUser)
        }

    override suspend fun createActiveUser(request: RegisterRequest, passwordHash: String): User = db.query {
        insertUser(request, passwordHash, UserStatus.ACTIVE)
    }

    override suspend fun createUnconfirmedUser(
        request: RegisterRequest,
        passwordHash: String,
        verificationToken: NewVerificationToken,
    ): User = db.query {
        val user = insertUser(request, passwordHash, UserStatus.ACTIVE_UNCONFIRMED)
        insertVerificationToken(user.id, verificationToken)
        user
    }

    private fun insertUser(request: RegisterRequest, passwordHash: String, status: UserStatus): User =
        UserTable.insertAndGet(ResultRow::toUser) {
            it[email] = request.email
            it[firstName] = request.firstName
            it[lastName] = request.lastName
            it[UserTable.passwordHash] = passwordHash
            it[role] = UserRole.DEFAULT
            it[UserTable.status] = status
        }

    private fun insertVerificationToken(userId: UUID, token: NewVerificationToken) {
        VerificationTokenTable.insert {
            it[VerificationTokenTable.userId] = userId
            it[VerificationTokenTable.token] = token.token
            it[VerificationTokenTable.expiresAt] = token.expiresAt
        }
    }

    @Suppress("CognitiveComplexMethod", "CyclomaticComplexMethod")
    override suspend fun updateUser(userData: User, fields: Set<UserField>): User = db.query {
        if (fields.isEmpty()) {
            return@query getUserById(userData.id).getOrThrow()
        }

        val isUpdatingDecisionMatrix = isUpdatingDecisionMatrix(fields)
        val currentUserSettings = if (isUpdatingDecisionMatrix) getUserByIdOrNull(userData.id)?.settings else null

        val settings = userData.settings
        val projectSettings = settings.defaultProjectSettings
        UserTable.updateByIdAndGet(userData.id, ResultRow::toUser) {
            for (field in fields) {
                when (field) {
                    UserField.EMAIL -> it[email] = userData.email
                    UserField.FIRST_NAME -> it[firstName] = userData.firstName
                    UserField.LAST_NAME -> it[lastName] = userData.lastName
                    UserField.ROLE -> it[role] = userData.role
                    UserField.STATUS -> it[status] = userData.status
                    UserField.ARE_HOTKEYS_SHOWN -> it[areHotkeysShown] = settings.areHotkeysShown
                    UserField.IS_REVIEW_MODE_ENABLED -> it[reviewModeEnabled] = settings.isReviewModeEnabled
                    UserField.SIMILARITY_THRESHOLD -> it[similarityThreshold] = projectSettings.similarityThreshold
                    UserField.SNOWBALLING_TYPE -> it[snowballingType] = projectSettings.snowballingType
                    UserField.REVIEW_MAYBE_ALLOWED -> it[reviewMaybeAllowed] = projectSettings.reviewMaybeAllowed
                    UserField.FETCHERS -> it[fetchers] = projectSettings.fetchers

                    UserField.NUMBER_OF_REVIEWERS,
                    UserField.DECISION_MATRIX_PATTERNS,
                    -> { /* decision matrix is handled below */ }
                }
            }

            if (isUpdatingDecisionMatrix && currentUserSettings != null) {
                it.applyDecisionMatrixUpdate(currentUserSettings.defaultProjectSettings, projectSettings, fields)
            }

            it[modifiedAt] = OffsetDateTime.now()
        }
    }

    override suspend fun softDeleteUser(id: UUID) {
        db.query {
            UserTable.update({ UserTable.id eq id }) {
                it[status] = UserStatus.DELETED
                it[deletedAt] = OffsetDateTime.now()
            }
        }
    }

    override suspend fun clearSoftDeletedUsers(thresholdDate: OffsetDateTime) = db.query {
        val usersToBeCleared = getUserIdsToClear(thresholdDate)

        val clearedUsers = UserTable.update(
            {
                UserTable.id inList usersToBeCleared
            },
        ) {
            it[email] = ""
            it[firstName] = ""
            it[lastName] = ""
            it[passwordHash] = ""
            it[role] = UserRole.DEFAULT
            it[status] = UserStatus.CLEARED
            it[fetchers] = emptyMap()
            it[modifiedAt] = OffsetDateTime.now()
        }

        logger.info { "Cleared $clearedUsers soft-deleted users older than $thresholdDate." }
    }

    override suspend fun getUserIdsToDelete(): List<UUID> = db.query {
        UserTable
            .selectAll()
            .where {
                (UserTable.status eq UserStatus.CLEARED).and(UserTable.deletedAt.isNotNull())
            }
            .map { it[UserTable.id].value }
    }

    override suspend fun hardDeleteClearedUsers(userIdsToDelete: List<UUID>) {
        if (userIdsToDelete.isEmpty()) {
            logger.info { "No users to hard-delete." }
            return
        }

        val (successfulDeletedIds, failedToDeleteIds) = userIdsToDelete.partition { userId ->
            attemptToDeleteUser(userId)
        }

        logger.info {
            "Hard-deleted ${successfulDeletedIds.size} users, failed to delete ${failedToDeleteIds.size} users."
        }
    }

    override suspend fun getPasswordHashByEmail(email: String): Result<String> = db.query {
        getEntityByKeyAsResult(::getPasswordHashByUserMailOrNull, EntityType.USER, email, IdentifierType.EMAIL)
    }

    override suspend fun updatePasswordHash(userId: UUID, passwordHash: String) {
        db.query {
            UserTable.update({ UserTable.id eq userId }) {
                it[UserTable.passwordHash] = passwordHash
                it[modifiedAt] = OffsetDateTime.now()
            }
        }
    }

    private fun isUpdatingDecisionMatrix(fields: Set<UserField>) = fields.any { it.isDecisionMatrixField }

    private fun UpdateStatement.applyDecisionMatrixUpdate(
        currentProjectSettings: ProjectSettings,
        newProjectSettings: ProjectSettings,
        fields: Set<UserField>,
    ) {
        var reviewDecisionMatrix = currentProjectSettings.reviewDecisionMatrix
        if (UserField.NUMBER_OF_REVIEWERS in fields) {
            reviewDecisionMatrix = reviewDecisionMatrix.copy(
                numberOfReviewers = newProjectSettings.reviewDecisionMatrix.numberOfReviewers,
            )
        }
        if (UserField.DECISION_MATRIX_PATTERNS in fields) {
            reviewDecisionMatrix = reviewDecisionMatrix.copy(
                patterns = newProjectSettings.reviewDecisionMatrix.patterns,
            )
        }
        this[UserTable.reviewDecisionMatrix] = reviewDecisionMatrix.toByteArray()
    }
}
