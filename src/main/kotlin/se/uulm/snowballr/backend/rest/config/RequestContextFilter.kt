package se.uulm.snowballr.backend.rest.config

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.HandlerExceptionResolver
import se.uulm.snowballr.backend.auth.ACCESS_TOKEN_COOKIE_NAME
import se.uulm.snowballr.backend.auth.DummyUser
import se.uulm.snowballr.backend.auth.IAuthenticationManager
import se.uulm.snowballr.backend.auth.ICookieManager
import se.uulm.snowballr.backend.auth.REFRESH_TOKEN_COOKIE_NAME
import se.uulm.snowballr.backend.context.RequestContext
import se.uulm.snowballr.backend.env.EnvReader
import se.uulm.snowballr.backend.model.auth.AuthenticationStatus
import se.uulm.snowballr.backend.rest.controllers.Routes

/**
 * Authenticates REST requests from their auth cookies and runs them in a [RequestContext].
 *
 * @param authenticationManager Checks the auth tokens and refreshes them.
 * @param cookieManager Parses the auth cookies and builds the ones to set.
 * @param envReader Tells whether the auth bypass is enabled.
 * @param exceptionResolver Answers a request rejected here, so the rejection is written like any error that
 * [RestExceptionHandler] answers, instead of with `sendError`.
 */
class RequestContextFilter(
    private val authenticationManager: IAuthenticationManager,
    private val cookieManager: ICookieManager,
    private val envReader: EnvReader,
    private val exceptionResolver: HandlerExceptionResolver,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val context = RequestContext()

        when {
            // Like gRPC's AUTH_BYPASS_METHODS, only whitelisted routes run as the dummy user. Every other request
            // stays unauthenticated: public routes still work, all others are answered 401 by SecurityConfig.
            envReader.env.miscellaneous.authBypassEnabled -> if (isAuthBypassRoute(request)) {
                context.userId = DummyUser.id
                context.authStatus = AuthenticationStatus.AUTHENTICATED
            }
            // CSRF defense-in-depth: SameSite=Strict already blocks classic cross-site requests, but it still
            // permits requests from a sibling subdomain. Requiring a custom header on cookie-authenticated,
            // state-changing requests defeats that gap, since forms/simple cross-site requests cannot set one.
            !passesCsrfDefenseInDepthCheck(request) -> {
                val rejection = ResponseStatusException(HttpStatus.FORBIDDEN, "Missing $REQUESTED_WITH_HEADER header")
                exceptionResolver.resolveOrSendError(request, response, rejection, HttpStatus.FORBIDDEN)
                return
            }
            else -> authenticate(request, context)
        }

        publishAuthentication(context)

        // Cookies queued above (pre-emptive token refresh / refresh-failure clearing) must be flushed before
        // the handler runs: Set-Cookie is silently dropped once the response has committed, which a handler
        // streaming a large body can do mid-write. Cookies queued by the handler itself (e.g. login, logout)
        // are flushed afterward, in the finally block; a cookie changed again by the handler is re-flushed.
        val cookiesWrittenBeforeHandler = writeQueuedCookies(context, response)

        try {
            RequestContext.with(context) {
                filterChain.doFilter(request, response)
            }
        } finally {
            writeQueuedCookies(context, response, alreadyWritten = cookiesWrittenBeforeHandler)
            SecurityContextHolder.clearContext()
        }
    }

    private fun authenticate(request: HttpServletRequest, context: RequestContext) {
        val cookies = cookieManager.parseCookies(request.getHeader(COOKIE_HEADER))
        val accessToken = cookies[ACCESS_TOKEN_COOKIE_NAME]
        val refreshToken = cookies[REFRESH_TOKEN_COOKIE_NAME]
        // Like gRPC, the status route only reports the status without renewing the session; POST /auth/renew does.
        authenticationManager
            .authenticate(
                accessToken,
                refreshToken,
                skipRefresh = request.matches(AUTH_STATUS_ROUTE),
                requestContext = context,
            )
            .onSuccess { claims -> context.userId = claims.userId }
    }

    private fun isAuthBypassRoute(request: HttpServletRequest): Boolean = AUTH_BYPASS_ROUTES.any { request.matches(it) }

    private fun HttpServletRequest.matches(route: Pair<HttpMethod, String>): Boolean =
        method == route.first.name() && requestURI.removePrefix(contextPath) == route.second

    private fun passesCsrfDefenseInDepthCheck(request: HttpServletRequest): Boolean {
        if (request.method in SAFE_HTTP_METHODS) return true
        val cookies = cookieManager.parseCookies(request.getHeader(COOKIE_HEADER))
        val hasAuthCookie = cookies[ACCESS_TOKEN_COOKIE_NAME] != null || cookies[REFRESH_TOKEN_COOKIE_NAME] != null
        if (!hasAuthCookie) return true
        return request.getHeader(REQUESTED_WITH_HEADER) == REQUESTED_WITH_VALUE
    }

    /**
     * Writes cookies queued on [context] that either weren't in [alreadyWritten] or whose value has changed
     * since. Returns the full current set of queued cookies, so a later call can pass it back as
     * [alreadyWritten] to avoid re-writing (or missing a change to) the same cookie.
     */
    private fun writeQueuedCookies(
        context: RequestContext,
        response: HttpServletResponse,
        alreadyWritten: Map<String, String?> = emptyMap(),
    ): Map<String, String?> {
        val currentCookies = context.cookies
        currentCookies.forEach { (name, value) ->
            if (!alreadyWritten.containsKey(name) || alreadyWritten[name] != value) {
                cookieManager.buildAuthCookieString(name, value)?.let { response.addHeader(SET_COOKIE_HEADER, it) }
            }
        }
        return currentCookies
    }

    private fun publishAuthentication(context: RequestContext) {
        val userId = context.userId ?: return
        SecurityContextHolder.getContext().authentication =
            UsernamePasswordAuthenticationToken(userId, null, emptyList())
    }

    private companion object {
        const val COOKIE_HEADER = "Cookie"
        const val SET_COOKIE_HEADER = "Set-Cookie"
        const val REQUESTED_WITH_HEADER = "X-Requested-With"
        const val REQUESTED_WITH_VALUE = "XMLHttpRequest"
        val AUTH_STATUS_ROUTE = HttpMethod.GET to "${Routes.AUTH_ROUTE}/status"
        val SAFE_HTTP_METHODS = setOf(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS, HttpMethod.TRACE)
            .map { it.name() }
            .toSet()

        /**
         * The routes the dummy user may call when `AUTH_BYPASS_ENABLED` is active, mirroring gRPC's
         * `AUTH_BYPASS_METHODS`. Keep both lists in sync.
         */
        val AUTH_BYPASS_ROUTES = setOf(AUTH_STATUS_ROUTE)
    }
}
