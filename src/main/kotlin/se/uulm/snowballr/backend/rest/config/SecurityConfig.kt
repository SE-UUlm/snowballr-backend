package se.uulm.snowballr.backend.rest.config

import jakarta.servlet.DispatcherType
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.web.servlet.HandlerExceptionResolver
import se.uulm.snowballr.backend.auth.IAuthenticationManager
import se.uulm.snowballr.backend.auth.ICookieManager
import se.uulm.snowballr.backend.env.EnvReader
import se.uulm.snowballr.backend.model.exception.UnauthenticatedException
import se.uulm.snowballr.backend.rest.controllers.Routes

@Configuration
@EnableWebSecurity
class SecurityConfig(
    private val authenticationManager: IAuthenticationManager,
    private val cookieManager: ICookieManager,
    private val envReader: EnvReader,
    @param:Qualifier("handlerExceptionResolver") private val exceptionResolver: HandlerExceptionResolver,
) {
    @Bean
    fun restSecurityFilterChain(http: HttpSecurity): SecurityFilterChain {
        val edgeFilter = RequestContextFilter(authenticationManager, cookieManager, envReader, exceptionResolver)
        http
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests {
                // Errors answered with sendError, e.g. by the firewall before this chain's filters run, are forwarded
                // to /error. That dispatch is not authenticated, so it must be public, or its 401 replaces the error.
                it.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()

                // Public Endpoints
                it.requestMatchers(HttpMethod.POST, Routes.USERS_ROUTE).permitAll()
                it.requestMatchers(HttpMethod.POST, "${Routes.AUTH_ROUTE}/login").permitAll()
                it.requestMatchers(HttpMethod.POST, "${Routes.AUTH_ROUTE}/verify-email").permitAll()
                it.requestMatchers(HttpMethod.GET, "${Routes.AUTH_ROUTE}/status").permitAll()
                it.requestMatchers(HttpMethod.POST, "${Routes.AUTH_ROUTE}/logout").permitAll()
                it.requestMatchers(HttpMethod.POST, "${Routes.INVITATIONS_ROUTE}/accept").permitAll()

                // Infra / docs endpoints are public. Only the actuator endpoints actually exposed today
                // (management.endpoints.web.exposure.include is not overridden) are listed explicitly, so that
                // exposing more endpoints later requires consciously widening this rule too.
                it.requestMatchers(
                    "/actuator/health",
                    "/api-docs",
                    "/api-docs.yaml",
                    "/swagger/**",
                    "/swagger-ui/**",
                    "/api-docs/swagger-config",
                    GrpcDocsConfig.GRPC_DOCS_ROUTE,
                    "${GrpcDocsConfig.GRPC_DOCS_ROUTE}/**",
                ).permitAll()
                it.anyRequest().authenticated()
            }
            .exceptionHandling { it.authenticationEntryPoint(unauthorizedEntryPoint()) }
            .addFilterBefore(edgeFilter, UsernamePasswordAuthenticationFilter::class.java)
        return http.build()
    }

    /**
     * Answers requests without a valid session like an [UnauthenticatedException] thrown by the service layer, so the
     * 401 carries a problem body instead of being written with `sendError`.
     */
    private fun unauthorizedEntryPoint(): AuthenticationEntryPoint = AuthenticationEntryPoint { request, response, _ ->
        exceptionResolver.resolveOrSendError(request, response, UnauthenticatedException(), HttpStatus.UNAUTHORIZED)
    }
}
