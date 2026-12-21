package se.uulm.snowballr.backend.rest.controllers

import jakarta.validation.Valid
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.context.RequestContext
import se.uulm.snowballr.backend.model.auth.AuthenticationStatus
import se.uulm.snowballr.backend.model.incoming.authentication.ChangePasswordRequest
import se.uulm.snowballr.backend.model.incoming.authentication.LoginRequest
import se.uulm.snowballr.backend.model.incoming.authentication.VerifyEmailRequest
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.onRequest
import se.uulm.snowballr.backend.service.IAuthenticationService

@RestController
@ConditionalOnBooleanProperty(REST_API_ENABLED_PROPERTY)
@RequestMapping(Routes.AUTH_ROUTE)
class AuthController(private val authService: IAuthenticationService) {
    @PostMapping("/login")
    fun login(@Valid @RequestBody request: LoginRequest) {
        onRequest { authService.login(request) }
    }

    @PostMapping("/logout")
    fun logout() {
        onRequest { authService.logout() }
    }

    @GetMapping("/status")
    fun getAuthStatus(): AuthenticationStatus = RequestContext.current().authStatus

    /**
     * Empty on purpose, like gRPC's `RenewSession`: `RequestContextFilter` renews the session before the handler
     * runs, and an invalid refresh token leaves the request unauthenticated, which is answered with 401.
     */
    @PostMapping("/renew")
    fun renewSession() = Unit

    @PostMapping("/verify-email")
    fun verifyEmail(@Valid @RequestBody request: VerifyEmailRequest) {
        onRequest { authService.verifyEmail(request.token) }
    }

    @PostMapping("/change-password")
    fun changePassword(@Valid @RequestBody request: ChangePasswordRequest) {
        onRequest { authService.changePassword(request) }
    }
}
