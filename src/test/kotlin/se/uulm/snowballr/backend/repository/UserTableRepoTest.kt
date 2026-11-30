package se.uulm.snowballr.backend.repository

import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertNotNull
import org.junit.jupiter.api.assertNull
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import se.uulm.snowballr.backend.DataBuilder
import se.uulm.snowballr.backend.isBetweenWithDelta
import se.uulm.snowballr.backend.isEqualToWithDelta
import se.uulm.snowballr.backend.model.dto.project.DecisionMatrixPattern
import se.uulm.snowballr.backend.model.dto.project.ProjectSettings
import se.uulm.snowballr.backend.model.dto.project.ReviewDecisionMatrix
import se.uulm.snowballr.backend.model.dto.project.SnowballingType
import se.uulm.snowballr.backend.model.dto.projectpaper.PaperDecision
import se.uulm.snowballr.backend.model.dto.user.NewVerificationToken
import se.uulm.snowballr.backend.model.dto.user.UserField
import se.uulm.snowballr.backend.model.dto.user.UserRole
import se.uulm.snowballr.backend.model.dto.user.UserStatus
import se.uulm.snowballr.backend.model.exception.NotFoundException
import se.uulm.snowballr.backend.model.exception.notfound.VerificationTokenNotFoundException
import se.uulm.snowballr.backend.model.fetcher.FetcherMap
import se.uulm.snowballr.backend.model.fetcher.FetcherOptions
import se.uulm.snowballr.backend.model.incoming.user.RegisterRequest
import se.uulm.snowballr.backend.repository.RepositoryHelper.assignUserToProject
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertPaperAndGetId
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertProjectAndGetId
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertUserAndGetId
import se.uulm.snowballr.backend.table.CriterionTable
import se.uulm.snowballr.backend.table.PaperTable
import se.uulm.snowballr.backend.table.ProjectTable
import se.uulm.snowballr.backend.table.UserTable
import se.uulm.snowballr.backend.table.VerificationTokenTable
import se.uulm.snowballr.backend.table.association.ProjectMemberTable
import se.uulm.snowballr.backend.utils.assertResultFailure
import se.uulm.snowballr.backend.utils.assertResultSuccess
import java.sql.SQLException
import java.time.OffsetDateTime
import java.util.UUID

class UserTableRepoTest :
    RepositoryTest(
        arrayOf(UserTable, CriterionTable, ProjectTable, ProjectMemberTable, PaperTable, VerificationTokenTable),
    ) {
    private val repo = UserTableRepo(db)
    private val verificationTokenRepo = VerificationTokenTableRepo(db, envReaderMock)
    private val criterionTableRepo = CriterionTableRepo(db)

    private val defaultThresholdDate = OffsetDateTime.now().minusDays(30)

    @Nested
    inner class GetUserById {
        @Test
        fun `When a user is found by their ID, then a successful result with the correct user is returned`() = runTest {
            val userId = insertUserAndGetId()
            val result = repo.getUserById(userId)

            val user = assertResultSuccess(result)
            assertEquals(userId, user.id)
            assertEquals("test.user@example.com", user.email)
            assertEquals("Test", user.firstName)
            assertEquals("User", user.lastName)
            assertEquals(UserRole.DEFAULT, user.role)
            assertEquals(UserStatus.ACTIVE, user.status)
        }

        @Test
        fun `When a user is not found by their ID, then a failed result with a NotFoundException is returned`() =
            runTest {
                val result = repo.getUserById(UUID.randomUUID())

                assertResultFailure<NotFoundException>(result)
            }
    }

    @Nested
    inner class GetUserByEmail {
        @Test
        fun `When a user is found by their email, then a successful result with the correct user is returned`() =
            runTest {
                val userId = insertUserAndGetId()
                val result = repo.getUserByEmail("test.user@example.com")

                val user = assertResultSuccess(result)
                assertEquals(userId, user.id)
                assertEquals("test.user@example.com", user.email)
                assertEquals("Test", user.firstName)
                assertEquals("User", user.lastName)
                assertEquals(UserRole.DEFAULT, user.role)
                assertEquals(UserStatus.ACTIVE, user.status)
            }

        @Test
        fun `When a user is not found by their email, then a failed result with a NotFoundException is returned`() =
            runTest {
                val result = repo.getUserByEmail("nonexistent email")

                assertResultFailure<NotFoundException>(result)
            }
    }

    @Nested
    inner class DoesUserExitsById {
        @Test
        fun `When a user with the given id exists, then true is returned`() = runTest {
            val userId = insertUserAndGetId()

            assertTrue(repo.doesUserExistById(userId))
        }

        @Test
        fun `When a user with the given id does not exist, then false is returned`() = runTest {
            assertFalse(repo.doesUserExistByEmail(UUID.randomUUID().toString()))
        }
    }

    @Nested
    inner class DoesUserExistByEmail {
        @Test
        fun `When a user with the given email exists, then true is returned`() = runTest {
            insertUserAndGetId()

            assertTrue(repo.doesUserExistByEmail("test.user@example.com"))
        }

        @Test
        fun `When a user with the given email does not exist, then false is returned`() = runTest {
            assertFalse(repo.doesUserExistByEmail("test.user@example.com"))
        }
    }

    @Nested
    inner class GetAllUsers {
        @Test
        fun `When users are found, then all users are returned`() = runTest {
            val userId1 = insertUserAndGetId(email = "test.user1@example.com", lastName = "User 2")
            val userId2 = insertUserAndGetId(email = "test.user2@example.com", lastName = "User 1")

            val users = repo.getAllUsers()

            assertThat(users).hasSize(2)
            val firstUser = users.find { it.id == userId1 }
            assertNotNull(firstUser)
            val secondUser = users.find { it.id == userId2 }
            assertNotNull(secondUser)
        }

        @Test
        fun `When permanently deleted users exist, then only the existent users are returned`() = runTest {
            val userId1 = insertUserAndGetId(email = "test.user1@example.com", lastName = "User 1")
            val userId2 = insertUserAndGetId(email = "", firstName = "", lastName = "")

            val users = repo.getAllUsers()

            assertThat(users).hasSize(1)
            val firstUser = users.find { it.id == userId1 }
            assertNotNull(firstUser)
            val secondUser = users.find { it.id == userId2 }
            assertNull(secondUser)
        }
    }

    @Nested
    inner class CreateUser {
        private val request = RegisterRequest(
            firstName = "Alice",
            lastName = "Smith",
            email = "alice.smith@example.com",
            password = "AAbb__00",
        )

        @Test
        fun `When a user is created with the status ACTIVE, then the user is stored as ACTIVE`() = runTest {
            val user = repo.createUser(request, "hashedPassword", UserStatus.ACTIVE)

            val storedUser = assertResultSuccess(repo.getUserById(user.id))
            assertEquals(UserStatus.ACTIVE, storedUser.status)
        }

        @Test
        fun `When a user is created with a verification token, then the token is stored for the user`() = runTest {
            val expiresAt = OffsetDateTime.now().plusDays(3)
            val verificationToken = NewVerificationToken("verification-token", expiresAt)

            val user = repo.createUser(request, "hashedPassword", UserStatus.ACTIVE_UNCONFIRMED, verificationToken)

            val token = assertResultSuccess(verificationTokenRepo.getVerificationTokenByValue("verification-token"))
            assertEquals(user.id, token.userId)
            assertThat(token.expiresAt).isEqualToWithDelta(expiresAt)
        }

        @Test
        fun `When saving the verification token fails, then the user is not created`() = runTest {
            val verificationToken = NewVerificationToken("duplicate-token", OffsetDateTime.now().plusDays(1))
            repo.createUser(request, "hashedPassword", UserStatus.ACTIVE_UNCONFIRMED, verificationToken)
            val otherRequest = request.copy(email = "bob.smith@example.com")

            // The token value is unique, so the second insert of the same token fails
            assertThrows<SQLException> {
                repo.createUser(otherRequest, "hashedPassword", UserStatus.ACTIVE_UNCONFIRMED, verificationToken)
            }

            assertFalse(repo.doesUserExistByEmail(otherRequest.email))
        }

        @Test
        fun `When a user is created, then the user is returned`() = runTest {
            val request = RegisterRequest(
                firstName = "Alice",
                lastName = "Smith",
                email = "alice.smith@example.com",
                password = "AAbb__00",
            )

            val user = repo.createUser(request, "hashedPassword", UserStatus.ACTIVE_UNCONFIRMED)

            assertEquals("alice.smith@example.com", user.email)
            assertEquals("Alice", user.firstName)
            assertEquals("Smith", user.lastName)
            assertEquals(UserRole.DEFAULT, user.role)
            assertEquals(UserStatus.ACTIVE_UNCONFIRMED, user.status)
        }

        @Test
        fun `When a user with an existent email is created, then an SQLException is thrown`() = runTest {
            val request = RegisterRequest(
                firstName = "Alice",
                lastName = "Smith",
                email = "alice.smith@example.com",
                password = "AAbb__00",
            )

            repo.createUser(request, "hashedPassword", UserStatus.ACTIVE_UNCONFIRMED)

            assertThrows<SQLException> {
                repo.createUser(request, "hashedPassword2", UserStatus.ACTIVE_UNCONFIRMED)
            }
        }

        @Test
        fun `When two users with different emails are created, then they have different IDs`() = runTest {
            val request1 = RegisterRequest(
                firstName = "Alice",
                lastName = "Smith",
                email = "alice.smith@example.com",
                password = "AAbb__00",
            )

            val user1 = repo.createUser(request1, "hashedPassword1", UserStatus.ACTIVE_UNCONFIRMED)

            val request2 = RegisterRequest(
                firstName = "John",
                lastName = "Smith",
                email = "john.smith@example.com",
                password = "BBaa__00",
            )

            val user2 = repo.createUser(request2, "hashedPassword2", UserStatus.ACTIVE_UNCONFIRMED)

            assertNotEquals(user2.id, user1.id)
        }
    }

    @Nested
    inner class DeleteUnconfirmedUser {
        private val request = RegisterRequest(
            firstName = "Alice",
            lastName = "Smith",
            email = "alice.smith@example.com",
            password = "AAbb__00",
        )

        @Test
        fun `When an unconfirmed user is deleted, then the user and their verification token are removed`() = runTest {
            val verificationToken = NewVerificationToken("verification-token", OffsetDateTime.now().plusDays(1))
            val user = repo.createUser(request, "hashedPassword", UserStatus.ACTIVE_UNCONFIRMED, verificationToken)

            val isDeleted = repo.deleteUnconfirmedUser(user.id)

            assertTrue(isDeleted)
            assertFalse(repo.doesUserExistById(user.id))
            assertResultFailure<VerificationTokenNotFoundException>(
                verificationTokenRepo.getVerificationTokenByValue("verification-token"),
            )
        }

        @Test
        fun `When a confirmed user is passed, then the user is not deleted`() = runTest {
            val user = repo.createUser(request, "hashedPassword", UserStatus.ACTIVE)

            val isDeleted = repo.deleteUnconfirmedUser(user.id)

            assertFalse(isDeleted)
            assertTrue(repo.doesUserExistById(user.id))
        }
    }

    @Nested
    inner class UpdateUser {
        @ParameterizedTest(name = "Update the field {0}")
        @EnumSource(UserField::class)
        @Suppress("CyclomaticComplexMethod", "LongMethod")
        fun `When a user is updated, then only the specified field is updated`(field: UserField) = runTest {
            val userId = insertUserAndGetId(email = "test.user@example.com")
            val fetchers: FetcherMap = mapOf(
                "foo" to emptyMap(),
            )
            val patterns = listOf(DecisionMatrixPattern(PaperDecision.ACCEPTED, emptyList()))
            // When updating this request choose different values than the default values in UserTable.
            val request = DataBuilder.createExampleUser(
                id = userId,
                firstName = "John",
                lastName = "Doe",
                email = "updated.user@example.com",
                role = UserRole.ADMIN,
                status = UserStatus.DELETED,
                areHotkeysShown = false,
                isReviewModeEnabled = true,
                defaultProjectSettings = ProjectSettings(
                    similarityThreshold = 0.5F,
                    snowballingType = SnowballingType.FORWARD,
                    reviewMaybeAllowed = false,
                    reviewDecisionMatrix = ReviewDecisionMatrix(1, patterns),
                    fetchers = fetchers,
                ),
            )

            val start = OffsetDateTime.now()
            val updatedUser = repo.updateUser(request, setOf(field))
            val updatedSettings = updatedUser.settings
            val updatedProjectSettings = updatedSettings.defaultProjectSettings
            val end = OffsetDateTime.now()

            val excluded = UserField.entries.filter { field != it }

            // Included
            when (field) {
                UserField.EMAIL -> assertEquals("updated.user@example.com", updatedUser.email)
                UserField.FIRST_NAME -> assertEquals("John", updatedUser.firstName)
                UserField.LAST_NAME -> assertEquals("Doe", updatedUser.lastName)
                UserField.ROLE -> assertEquals(UserRole.ADMIN, updatedUser.role)
                UserField.STATUS -> assertEquals(UserStatus.DELETED, updatedUser.status)
                UserField.ARE_HOTKEYS_SHOWN -> assertFalse(updatedSettings.areHotkeysShown)
                UserField.IS_REVIEW_MODE_ENABLED -> assertTrue(updatedSettings.isReviewModeEnabled)
                UserField.SIMILARITY_THRESHOLD -> assertEquals(0.5F, updatedProjectSettings.similarityThreshold)
                UserField.SNOWBALLING_TYPE ->
                    assertEquals(SnowballingType.FORWARD, updatedProjectSettings.snowballingType)
                UserField.REVIEW_MAYBE_ALLOWED -> assertFalse(updatedProjectSettings.reviewMaybeAllowed)
                UserField.FETCHERS -> assertEquals(fetchers, updatedProjectSettings.fetchers)
                UserField.NUMBER_OF_REVIEWERS ->
                    assertEquals(1, updatedProjectSettings.reviewDecisionMatrix.numberOfReviewers)
                UserField.DECISION_MATRIX_PATTERNS ->
                    assertEquals(patterns, updatedProjectSettings.reviewDecisionMatrix.patterns)
            }

            // Excluded
            for (excludedField in excluded) {
                when (excludedField) {
                    UserField.EMAIL -> assertEquals("test.user@example.com", updatedUser.email)
                    UserField.FIRST_NAME -> assertEquals("Test", updatedUser.firstName)
                    UserField.LAST_NAME -> assertEquals("User", updatedUser.lastName)
                    UserField.ROLE -> assertEquals(UserRole.DEFAULT, updatedUser.role)
                    UserField.STATUS -> assertEquals(UserStatus.ACTIVE, updatedUser.status)
                    UserField.ARE_HOTKEYS_SHOWN -> assertTrue(updatedSettings.areHotkeysShown)
                    UserField.IS_REVIEW_MODE_ENABLED -> assertFalse(updatedSettings.isReviewModeEnabled)
                    UserField.SIMILARITY_THRESHOLD -> assertEquals(0.85F, updatedProjectSettings.similarityThreshold)
                    UserField.SNOWBALLING_TYPE ->
                        assertEquals(SnowballingType.BOTH, updatedProjectSettings.snowballingType)
                    UserField.REVIEW_MAYBE_ALLOWED -> assertTrue(updatedProjectSettings.reviewMaybeAllowed)
                    UserField.FETCHERS ->
                        assertEquals(emptyMap<String, FetcherOptions>(), updatedProjectSettings.fetchers)
                    UserField.NUMBER_OF_REVIEWERS ->
                        assertEquals(2, updatedProjectSettings.reviewDecisionMatrix.numberOfReviewers)
                    UserField.DECISION_MATRIX_PATTERNS ->
                        assertThat(updatedProjectSettings.reviewDecisionMatrix.patterns).hasSize(4)
                }
            }

            assertThat(updatedUser.modifiedAt).isBetweenWithDelta(start, end)
        }

        @Test
        fun `When a user's email should be updated to an existent email, then an SQLException is thrown`() = runTest {
            insertUserAndGetId(email = "alice.smith@example.com")
            val userId2 = insertUserAndGetId(email = "bob.smith@example.com")

            val updateRequest = DataBuilder.createExampleUser(
                id = userId2,
                email = "alice.smith@example.com",
            )

            assertThrows<SQLException> {
                repo.updateUser(updateRequest, setOf(UserField.EMAIL))
            }
        }

        @Test
        fun `When a user is updated without any specified fields, then nothing is updated`() = runTest {
            val userId = insertUserAndGetId()
            val user = repo.getUserById(userId).getOrThrow()

            val updatedUser = repo.updateUser(user, emptySet())

            assertEquals(user, updatedUser)
            assertNull(updatedUser.modifiedAt)
        }
    }

    @Nested
    inner class SoftDeleteUser {
        @Test
        fun `When the user is found, then the status of the user is set to DELETED`() = runTest {
            val userId1 = insertUserAndGetId()
            val before = OffsetDateTime.now()

            repo.softDeleteUser(userId1)

            val after = OffsetDateTime.now()
            val deletedUser = repo.getUserById(userId1).getOrThrow()

            assertEquals(UserStatus.DELETED, deletedUser.status)
            assertThat(deletedUser.deletedAt).isBetweenWithDelta(before, after)
        }

        @Test
        fun `When a user is not found, then no exception is thrown`() = runTest {
            assertDoesNotThrow { repo.softDeleteUser(UUID.randomUUID()) }
        }
    }

    @Nested
    inner class ClearSoftDeletedUsers {
        @Test
        fun `When no soft-deleted users exist, then no users are cleared`() = runTest {
            val userId = insertUserAndGetId(status = UserStatus.ACTIVE)

            repo.clearSoftDeletedUsers(defaultThresholdDate)

            val user = assertResultSuccess(repo.getUserById(userId))
            assertEquals(UserStatus.ACTIVE, user.status)
            assertNull(user.deletedAt)
        }

        @Test
        fun `When soft-deleted users exist but their threshold date is not reached, then no users are cleared`() =
            runTest {
                val userId = insertUserAndGetId(status = UserStatus.ACTIVE)
                repo.softDeleteUser(userId)

                repo.clearSoftDeletedUsers(defaultThresholdDate)

                val user = assertResultSuccess(repo.getUserById(userId))
                assertEquals(UserStatus.DELETED, user.status)
                assertNotNull(user.deletedAt)
                assertThat(user.deletedAt).isAfter(defaultThresholdDate)
                assertThat(user.firstName).isNotEmpty()
            }

        @Test
        fun `When soft-deleted users exist and their threshold date is reached, then all soft-deleted users but their user-criteria are not cleared`() =
            runTest {
                // Manually "soft-delete" user to set the `deletedAt` date
                val userId1 = insertUserAndGetId(
                    email = "user1@test.de",
                    status = UserStatus.DELETED,
                    deletedAt = defaultThresholdDate.minusDays(1),
                )
                val userId2 = insertUserAndGetId(email = "user2@test.de", status = UserStatus.ACTIVE)
                val criteria1 = RepositoryHelper.insertCriterionAndGetId(createdBy = userId1)
                val criteria2 = RepositoryHelper.insertCriterionAndGetId(createdBy = userId2)

                repo.clearSoftDeletedUsers(defaultThresholdDate)

                val user1 = assertResultSuccess(repo.getUserById(userId1))
                assertEquals(UserStatus.CLEARED, user1.status)
                assertNotNull(user1.deletedAt)
                assertThat(user1.deletedAt).isBefore(defaultThresholdDate)
                assertThat(user1.firstName).isEmpty()
                assertResultSuccess(criterionTableRepo.getCriterionById(criteria1))

                val user2 = assertResultSuccess(repo.getUserById(userId2))
                assertEquals(UserStatus.ACTIVE, user2.status)
                assertNull(user2.deletedAt)
                assertThat(user2.firstName).isNotEmpty()
                assertResultSuccess(criterionTableRepo.getCriterionById(criteria2))
            }
    }

    @Nested
    inner class GetUserIdsToDelete {
        @Test
        fun `When no cleared users exist, then an empty list is returned`() = runTest {
            val userIdsToDelete = repo.getUserIdsToDelete()

            assertThat(userIdsToDelete).isEmpty()
        }

        @Test
        fun `When cleared users exist, then the IDs of the cleared users are returned`() = runTest {
            // Manually "soft-delete" user to set the `deletedAt` date
            val userId1 = insertUserAndGetId(
                email = "user1@test.de",
                status = UserStatus.DELETED,
                deletedAt = defaultThresholdDate.minusDays(1),
            )
            insertUserAndGetId(email = "user2@test.de", status = UserStatus.ACTIVE)
            repo.clearSoftDeletedUsers(defaultThresholdDate)

            val userIdsToDelete = repo.getUserIdsToDelete()

            assertThat(userIdsToDelete).hasSize(1)
            assertThat(userIdsToDelete).containsExactly(userId1)
        }
    }

    @Nested
    inner class HardDeleteClearedUsers {
        @Test
        fun `When no cleared users exist that have reached their threshold date to be cleared, then no users are hard-deleted`() =
            runTest {
                val userId1 = insertUserAndGetId(email = "user1@test.de", status = UserStatus.ACTIVE)
                val userId2 = insertUserAndGetId(email = "user2@test.de", status = UserStatus.ACTIVE)
                repo.softDeleteUser(userId1)
                val usersToDelete = repo.getUserIdsToDelete()

                repo.hardDeleteClearedUsers(usersToDelete)

                val user1 = assertResultSuccess(repo.getUserById(userId1))
                assertEquals(UserStatus.DELETED, user1.status)
                assertNotNull(user1.deletedAt)
                assertThat(user1.firstName).isNotEmpty()

                val user2 = assertResultSuccess(repo.getUserById(userId2))
                assertEquals(UserStatus.ACTIVE, user2.status)
                assertNull(user2.deletedAt)
                assertThat(user2.firstName).isNotEmpty()
            }

        @Test
        fun `When cleared users exist that have reached their threshold data to be cleared and are cleared, then they are hard-deleted`() =
            runTest {
                // Manually "soft-delete" user to set the `deletedAt` date
                val userId1 = insertUserAndGetId(
                    email = "user1@test.de",
                    status = UserStatus.DELETED,
                    deletedAt = defaultThresholdDate.minusDays(1),
                )
                val userId2 = insertUserAndGetId(email = "user2@test.de", status = UserStatus.ACTIVE)
                repo.clearSoftDeletedUsers(defaultThresholdDate)
                val usersToDelete = repo.getUserIdsToDelete()

                repo.hardDeleteClearedUsers(usersToDelete)

                assertResultFailure<NotFoundException>(repo.getUserById(userId1))

                val user2 = assertResultSuccess(repo.getUserById(userId2))
                assertEquals(UserStatus.ACTIVE, user2.status)
                assertNull(user2.deletedAt)
                assertThat(user2.firstName).isNotEmpty()
            }

        @Test
        fun `When a cleared user exists that is still referenced, then this user is not hard-deleted`() = runTest {
            // Manually "soft-delete" user to set the `deletedAt` date
            val userId = insertUserAndGetId(
                status = UserStatus.DELETED,
                deletedAt = defaultThresholdDate.minusDays(1),
            )
            insertProjectAndGetId(createdBy = userId)
            repo.clearSoftDeletedUsers(defaultThresholdDate)
            val usersToDelete = repo.getUserIdsToDelete()

            repo.hardDeleteClearedUsers(usersToDelete)

            val user = assertResultSuccess(repo.getUserById(userId))
            assertEquals(UserStatus.CLEARED, user.status)
            assertNotNull(user.deletedAt)
            assertThat(user.deletedAt).isBefore(defaultThresholdDate)
            assertThat(user.firstName).isEmpty()
        }

        @Test
        fun `When a cleared user is a project member, then the user is hard-deleted along with the membership`() =
            runTest {
                val creatorId = insertUserAndGetId(email = "creator@test.de")
                val projectId = insertProjectAndGetId(createdBy = creatorId)
                // Manually "soft-delete" user to set the `deletedAt` date
                val userId = insertUserAndGetId(
                    email = "member@test.de",
                    status = UserStatus.DELETED,
                    deletedAt = defaultThresholdDate.minusDays(1),
                )
                assignUserToProject(userId, projectId)
                repo.clearSoftDeletedUsers(defaultThresholdDate)

                repo.hardDeleteClearedUsers(repo.getUserIdsToDelete())

                assertResultFailure<NotFoundException>(repo.getUserById(userId))
                val membershipCount = db.query {
                    ProjectMemberTable.selectAll().where { ProjectMemberTable.userId eq userId }.count()
                }
                assertEquals(0L, membershipCount)
            }

        @Test
        fun `When a cleared user last modified a paper, then the user is hard-deleted and the reference is nulled`() =
            runTest {
                // Manually "soft-delete" user to set the `deletedAt` date
                val userId = insertUserAndGetId(
                    status = UserStatus.DELETED,
                    deletedAt = defaultThresholdDate.minusDays(1),
                )
                val paperId = insertPaperAndGetId()
                db.query {
                    PaperTable.update({ PaperTable.id eq paperId }) { it[modifiedBy] = userId }
                }
                repo.clearSoftDeletedUsers(defaultThresholdDate)

                repo.hardDeleteClearedUsers(repo.getUserIdsToDelete())

                assertResultFailure<NotFoundException>(repo.getUserById(userId))
                val modifiedBy = db.query {
                    PaperTable.selectAll().where { PaperTable.id eq paperId }.single()[PaperTable.modifiedBy]
                }
                assertNull(modifiedBy)
            }
    }

    @Nested
    inner class GetPasswordHashByEmail {
        @Test
        fun `When a user is found, then a successful result with the password hash is returned`() = runTest {
            val passwordHash = "hashedPassword"
            insertUserAndGetId(email = "test.user@example.com", passwordHash = passwordHash)
            val result = repo.getPasswordHashByEmail("test.user@example.com")

            val retrievedPasswordHash = assertResultSuccess(result)
            assertEquals(passwordHash, retrievedPasswordHash)
        }

        @Test
        fun `When a user is not found, then a failed result with a NotFoundException is returned`() = runTest {
            val result = repo.getPasswordHashByEmail("nonexistent email")

            assertResultFailure<NotFoundException>(result)
        }
    }

    @Nested
    inner class UpdatePasswordHash {
        @Test
        fun `When a user exists, then the password hash is updated`() = runTest {
            val userId = insertUserAndGetId(email = "test.user@example.com", passwordHash = "oldHash")
            val newHash = "newHash"

            repo.updatePasswordHash(userId, newHash)

            val updatedHash = assertResultSuccess(repo.getPasswordHashByEmail("test.user@example.com"))
            assertEquals(newHash, updatedHash)
        }

        @Test
        fun `When a user does not exist, then no exception is thrown`() = runTest {
            assertDoesNotThrow {
                repo.updatePasswordHash(UUID.randomUUID(), "newHash")
            }
        }
    }

    @Nested
    inner class GetUsersMatchingSearchQuery {
        @Test
        fun `When a user is matching the search query, then this user is returned`() = runTest {
            val userId1 = insertUserAndGetId(firstName = "Johnathan", email = "jonathan.doe@example.com")
            val userId2 = insertUserAndGetId(lastName = "John", email = "doe.john@example.com")
            val userId3 = insertUserAndGetId(email = "john@example.com")

            val matchingUsers = repo.getUsersMatchingSearchQuery("john", emptySet())

            assertThat(matchingUsers).hasSize(3)

            assertThat(matchingUsers.map { it.id }).containsExactlyInAnyOrder(userId1, userId2, userId3)
        }

        @Test
        fun `When a deleted user is matching the search query, then this user is not returned`() = runTest {
            insertUserAndGetId(firstName = "john", lastName = "doe", status = UserStatus.DELETED)

            val matchingUsers = repo.getUsersMatchingSearchQuery("john", emptySet())

            assertThat(matchingUsers).hasSize(0)
        }

        @Test
        fun `When no user is matching the search query, then an empty list is returned`() = runTest {
            insertUserAndGetId(firstName = "johnathan")

            val matchingUsers = repo.getUsersMatchingSearchQuery("nonexistent", emptySet())

            assertThat(matchingUsers).hasSize(0)
        }

        @Test
        fun `When more than 10 users match the search query, then only the first 10 matching users are returned`() =
            runTest {
                for (i in 1..15) {
                    insertUserAndGetId(firstName = "John the $i-th", email = "john$i@example.com")
                }

                val matchingUsers = repo.getUsersMatchingSearchQuery("john", emptySet())

                assertThat(matchingUsers).hasSize(10)
            }

        @Test
        fun `When a user is matching the search query but should be excluded, then this user is not returned`() =
            runTest {
                val userEmail = "johnathan@example.com"
                insertUserAndGetId(email = userEmail, firstName = "johnathan")

                val matchingUsers = repo.getUsersMatchingSearchQuery("john", setOf(userEmail))

                assertThat(matchingUsers).hasSize(0)
            }

        @Test
        fun `When an excluded email contains a quote, then it is matched as a value`() = runTest {
            val quotedEmail = "\"john'doe\"@example.com"
            insertUserAndGetId(email = quotedEmail, firstName = "johnathan")
            val otherUserId = insertUserAndGetId(email = "john@example.com", firstName = "johnathan")

            val matchingUsers = repo.getUsersMatchingSearchQuery("john", setOf(quotedEmail))

            assertThat(matchingUsers.map { it.id }).containsExactly(otherUserId)
        }
    }
}
