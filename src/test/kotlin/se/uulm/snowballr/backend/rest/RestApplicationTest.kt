package se.uulm.snowballr.backend.rest

import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.test.web.servlet.MockMvc
import se.uulm.snowballr.backend.auth.IAuthenticationManager
import se.uulm.snowballr.backend.auth.ICookieManager
import se.uulm.snowballr.backend.env.AppProfile
import se.uulm.snowballr.backend.env.EnvReader
import se.uulm.snowballr.backend.service.IAuthenticationService
import se.uulm.snowballr.backend.service.ICriterionService
import se.uulm.snowballr.backend.service.IExportService
import se.uulm.snowballr.backend.service.IFetcherService
import se.uulm.snowballr.backend.service.IInvitationService
import se.uulm.snowballr.backend.service.IPaperService
import se.uulm.snowballr.backend.service.IProjectMemberService
import se.uulm.snowballr.backend.service.IProjectPaperService
import se.uulm.snowballr.backend.service.IProjectService
import se.uulm.snowballr.backend.service.IReadingListService
import se.uulm.snowballr.backend.service.IReviewService
import se.uulm.snowballr.backend.service.IUserService

/**
 * Base class for tests that start the REST application, [SnowballRApplication], with every service mocked, and send
 * requests to it through [mvc].
 *
 * The application context is pinned to [SnowballRApplication], whose component scan is confined to the `rest`
 * package, so it is cheap to start. It still needs Koin running: `KoinBridge` exposes the Koin-backed services as
 * Spring beans, and `SecurityConfig` requires them eagerly at startup. So Koin is started with a module of mocks before
 * the context is created, which happens when JUnit creates the test instance. That is why the Koin lifecycle lives in
 * static `@BeforeAll`/`@AfterAll` methods, and why this class can't use `@TestInstance(PER_CLASS)`.
 *
 * Rules for subclasses:
 * - Get a mocked service with `@Autowired`, never from Koin. Spring reuses one context across test classes with the
 *   same configuration, and that context keeps the mocks of the Koin started for the first of them.
 * - Stub mocks in a `@BeforeEach`: every mock is cleared after each test.
 * - The REST API is enabled. To test other properties, redeclare `@SpringBootTest` on the subclass.
 */
@SpringBootTest(
    classes = [SnowballRApplication::class],
    properties = [
        // Bind the gRPC server to a free port, so the test doesn't depend on 9090 being available
        "spring.grpc.server.port=0",
        "$REST_API_ENABLED_PROPERTY=true",
    ],
)
@AutoConfigureMockMvc
open class RestApplicationTest {
    @Autowired
    protected lateinit var mvc: MockMvc

    @Autowired
    protected lateinit var envReader: EnvReader

    /**
     * Whether the auth bypass is on. It is by default, so that a request never reaches the mocked
     * [IAuthenticationManager] or [ICookieManager]; with it, only the bypass routes are authenticated. Override it with
     * `false` to test routes that need a session, and stub those two mocks to authenticate.
     */
    protected open val authBypassEnabled: Boolean = true

    @BeforeEach
    fun stubAuthBypass() {
        every { envReader.env.miscellaneous.authBypassEnabled } returns authBypassEnabled
    }

    @AfterEach
    fun clearMocks() = clearAllMocks()

    private companion object {
        @JvmStatic
        @BeforeAll
        fun startTestKoin() {
            startKoin {
                modules(
                    module {
                        single<IProjectService> { mockk() }
                        single<IAuthenticationService> { mockk() }
                        single<IAuthenticationManager> { mockk() }
                        single<ICookieManager> { mockk() }
                        // RestExceptionHandler reads the profile once, when the Spring context is created.
                        single<EnvReader> {
                            mockk { every { env.miscellaneous.profile } returns AppProfile.TESTING }
                        }
                        single<IUserService> { mockk() }
                        single<IInvitationService> { mockk() }
                        single<IExportService> { mockk() }
                        single<IProjectMemberService> { mockk() }
                        single<IReadingListService> { mockk() }
                        single<IProjectPaperService> { mockk() }
                        single<IReviewService> { mockk() }
                        single<ICriterionService> { mockk() }
                        single<IPaperService> { mockk() }
                        single<IFetcherService> { mockk() }
                    },
                )
            }
        }

        @JvmStatic
        @AfterAll
        fun stopTestKoin() = stopKoin()
    }
}
