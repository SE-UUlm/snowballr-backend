package se.uulm.snowballr.backend.rest.config

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.web.servlet.HandlerExceptionResolver

/**
 * Answers a request rejected outside a handler, such as in a filter, through this resolver, so the rejection is written
 * like any error that [RestExceptionHandler] answers.
 *
 * If no resolver answers [exception], for example because writing the problem body failed, the request is answered
 * with `sendError` and [fallbackStatus] instead, so it never ends as an empty 200.
 */
fun HandlerExceptionResolver.resolveOrSendError(
    request: HttpServletRequest,
    response: HttpServletResponse,
    exception: Exception,
    fallbackStatus: HttpStatus,
) {
    val resolved = resolveException(request, response, null, exception)
    if (resolved == null && !response.isCommitted) {
        response.sendError(fallbackStatus.value())
    }
}
