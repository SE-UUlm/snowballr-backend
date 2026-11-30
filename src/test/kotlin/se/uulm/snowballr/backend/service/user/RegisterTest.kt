package se.uulm.snowballr.backend.service.user

import io.mockk.coEvery
import io.mockk.coJustRun
import io.mockk.coVerify
import io.mockk.every
import io.mockk.slot
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import se.uulm.snowballr.backend.DataBuilder
import se.uulm.snowballr.backend.TestSpecificException
import se.uulm.snowballr.backend.isEqualToWithDelta
import se.uulm.snowballr.backend.model.dto.user.NewVerificationToken
import se.uulm.snowballr.backend.model.dto.user.User
import se.uulm.snowballr.backend.model.dto.user.UserStatus
import se.uulm.snowballr.backend.model.email.EmailData
import se.uulm.snowballr.backend.model.exception.alreadyexists.entity.DuplicateUserException
import se.uulm.snowballr.backend.model.incoming.user.RegisterRequest
import java.time.OffsetDateTime

class RegisterTest : UserServiceTest() {
    private fun getExampleRequest(user: User) = RegisterRequest(
        firstName = user.firstName,
        lastName = user.lastName,
        email = user.email,
        password = "VALIDPassword__1234",
    )

    @Test
    fun `When a user with the given email already exists, then a DuplicateUserException is thrown`() = runTest {
        val existentEmail = "existent-email"
        val request = getExampleRequest(DataBuilder.createExampleUser()).copy(email = existentEmail)

        coEvery { userRepoMock.doesUserExistByEmail(existentEmail) } returns true

        assertThrows<DuplicateUserException> { service.register(request) }
    }

    @Test
    fun `When sending the verification email fails, then the new user is deleted and the exception is rethrown`() =
        runTest {
            val user = DataBuilder.createExampleUser(status = UserStatus.ACTIVE_UNCONFIRMED)
            val verificationLink = "verification-link"
            val userData = EmailData.EmailVerification(user.firstName, verificationLink, "tomorrow")

            coEvery { userRepoMock.doesUserExistByEmail(user.email) } returns false
            coEvery { userRepoMock.createUser(getExampleRequest(user), any(), any(), any()) } returns user
            every { envReaderMock.env.miscellaneous.registrationAutoVerifyEnabled } returns false
            every { emailManagerMock.createVerificationLink(any()) } returns verificationLink
            every { envReaderMock.env.lifetime.verificationTokenLifeTimeInDays } returns 1
            coEvery { emailManagerMock.sendVerificationEmail(user.email, userData) } throws TestSpecificException()
            coEvery { userRepoMock.deleteUnconfirmedUser(user.id) } returns true

            assertThrows<TestSpecificException> { service.register(getExampleRequest(user)) }
            coVerify(exactly = 1) { userRepoMock.deleteUnconfirmedUser(user.id) }
        }

    @Test
    fun `When the request is cancelled while the user is created, then the verification email is still sent`() =
        runTest {
            val user = DataBuilder.createExampleUser(status = UserStatus.ACTIVE_UNCONFIRMED)
            lateinit var registration: Job

            coEvery { userRepoMock.doesUserExistByEmail(user.email) } returns false
            every { envReaderMock.env.miscellaneous.registrationAutoVerifyEnabled } returns false
            // The request is cancelled after the user has been stored. Like the database layer, the mock then hits a
            // cancellation check before it returns.
            coEvery { userRepoMock.createUser(getExampleRequest(user), any(), any(), any()) } coAnswers {
                registration.cancel()
                yield()
                user
            }
            every { emailManagerMock.createVerificationLink(any()) } returns "verification-link"
            every { envReaderMock.env.lifetime.verificationTokenLifeTimeInDays } returns 1
            coJustRun { emailManagerMock.sendVerificationEmail(user.email, any()) }

            registration = launch { service.register(getExampleRequest(user)) }
            registration.join()

            coVerify(exactly = 1) { emailManagerMock.sendVerificationEmail(user.email, any()) }
        }

    @Test
    fun `When undoing the registration fails, then only the exception of the verification email is thrown`() = runTest {
        val user = DataBuilder.createExampleUser(status = UserStatus.ACTIVE_UNCONFIRMED)

        coEvery { userRepoMock.doesUserExistByEmail(user.email) } returns false
        coEvery { userRepoMock.createUser(getExampleRequest(user), any(), any(), any()) } returns user
        every { envReaderMock.env.miscellaneous.registrationAutoVerifyEnabled } returns false
        every { emailManagerMock.createVerificationLink(any()) } returns "verification-link"
        every { envReaderMock.env.lifetime.verificationTokenLifeTimeInDays } returns 1
        coEvery { emailManagerMock.sendVerificationEmail(user.email, any()) } throws TestSpecificException()
        coEvery { userRepoMock.deleteUnconfirmedUser(user.id) } throws IllegalStateException("DB unavailable")

        val exception = assertThrows<TestSpecificException> { service.register(getExampleRequest(user)) }
        // The failed undo is logged on its own, so it must not be attached to the rethrown exception, which is
        // logged again by the exception interceptor
        assertEquals(0, exception.suppressed.size)
    }

    @Test
    fun `When a user provides valid registration data, then the user is created and a verification email is sent`() =
        runTest {
            val user = DataBuilder.createExampleUser()
            val testFrontendURL = "https://example.com"

            val tokenSlot = slot<NewVerificationToken>()
            val emailDataSlot = slot<EmailData.EmailVerification>()

            coEvery { userRepoMock.doesUserExistByEmail(user.email) } returns false
            coEvery {
                userRepoMock.createUser(
                    getExampleRequest(user),
                    any(),
                    UserStatus.ACTIVE_UNCONFIRMED,
                    capture(tokenSlot),
                )
            } returns user
            every { emailManagerMock.createVerificationLink(any()) } answers {
                val token = firstArg<String>()
                "$testFrontendURL/verifyemail?token=$token"
            }
            every { envReaderMock.env.lifetime.verificationTokenLifeTimeInDays } returns 7
            every { envReaderMock.env.miscellaneous.registrationAutoVerifyEnabled } returns false
            coJustRun { emailManagerMock.sendVerificationEmail(user.email, capture(emailDataSlot)) }

            service.register(getExampleRequest(user))

            val capturedToken = tokenSlot.captured.token
            assertThat(capturedToken).isNotBlank()
            assertThat(tokenSlot.captured.expiresAt).isEqualToWithDelta(OffsetDateTime.now().plusDays(7))

            val capturedEmailData = emailDataSlot.captured
            val expectedVerificationLink = "$testFrontendURL/verifyemail?token=$capturedToken"

            assertEquals(user.firstName, capturedEmailData.firstName)
            assertEquals(expectedVerificationLink, capturedEmailData.verificationLink)
        }

    @Test
    fun `When registration auto-verify is enabled, then the user is created as active without a token or email`() =
        runTest {
            val user = DataBuilder.createExampleUser(status = UserStatus.ACTIVE)

            coEvery { userRepoMock.doesUserExistByEmail(user.email) } returns false
            every { envReaderMock.env.miscellaneous.registrationAutoVerifyEnabled } returns true
            coEvery {
                userRepoMock.createUser(getExampleRequest(user), any(), UserStatus.ACTIVE, null)
            } returns user

            service.register(getExampleRequest(user))

            coVerify(exactly = 1) { userRepoMock.createUser(getExampleRequest(user), any(), UserStatus.ACTIVE, null) }
            coVerify(exactly = 0) { userRepoMock.updateUser(any(), any()) }
            coVerify(exactly = 0) { emailManagerMock.sendVerificationEmail(any(), any()) }
        }
}
