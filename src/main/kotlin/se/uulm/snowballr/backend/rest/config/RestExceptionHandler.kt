package se.uulm.snowballr.backend.rest.config

import io.github.oshai.kotlinlogging.KotlinLogging
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.MediaType
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.validation.FieldError
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.WebRequest
import org.springframework.web.method.annotation.HandlerMethodValidationException
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler
import se.uulm.snowballr.backend.env.AppProfile
import se.uulm.snowballr.backend.env.EnvReader
import se.uulm.snowballr.backend.model.exception.AlreadyExistsException
import se.uulm.snowballr.backend.model.exception.FailedPreconditionException
import se.uulm.snowballr.backend.model.exception.InternalException
import se.uulm.snowballr.backend.model.exception.InvalidArgumentException
import se.uulm.snowballr.backend.model.exception.NotFoundException
import se.uulm.snowballr.backend.model.exception.SnowballRException
import se.uulm.snowballr.backend.model.exception.UnauthenticatedException
import se.uulm.snowballr.backend.model.exception.UnauthorizedException
import se.uulm.snowballr.backend.model.exception.UnauthorizedFetcherPathException
import se.uulm.snowballr.backend.model.outgoing.error.ErrorCode
import se.uulm.snowballr.backend.model.outgoing.error.ProblemResponse

private val restLogger = KotlinLogging.logger {}

private const val UNEXPECTED_ERROR_DETAIL = "An unexpected error occurred"

/**
 * Maps exceptions thrown by the service layer to [ProblemResponse]s, the same way
 * [se.uulm.snowballr.backend.grpc.interceptor.exceptionInterceptor] maps them to gRPC status codes. The [ErrorCode]
 * tells apart exception kinds that share an HTTP status.
 *
 * Errors that Spring MVC raises itself, such as unreadable JSON, a path variable of the wrong type or an unknown path,
 * are handled by [ResponseEntityExceptionHandler] and answered with the same [ProblemResponse] format, with the
 * [ErrorCode] derived from their status. Answering them here, instead of letting Spring call `sendError`, keeps them
 * from being forwarded to `/error`, where Spring Security would replace them with an empty 401.
 *
 * Outside [AppProfile.PRODUCTION], 500 responses carry the exception message to ease debugging. In production, they
 * carry a generic detail, since the message may describe internal state.
 *
 * @param envReader Provides the active profile.
 */
@RestControllerAdvice
class RestExceptionHandler(envReader: EnvReader) : ResponseEntityExceptionHandler() {
    private val areInternalMessagesExposed = envReader.env.miscellaneous.profile != AppProfile.PRODUCTION

    @ExceptionHandler(SnowballRException::class)
    @ApiResponse(
        responseCode = "default",
        description = "The request failed. `errorCode` names the kind of error.",
        content = [
            Content(
                mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                schema = Schema(implementation = ProblemResponse::class),
            ),
        ],
    )
    fun handleSnowballRException(exception: SnowballRException): ProblemResponse {
        val status = HttpStatus.valueOf(exception.getStatus().code)

        restLogger.debug {
            "REST call failed due to ${exception::class.simpleName ?: "<unknown class>"} with status: $status. " +
                "Message: ${exception.message ?: "<no message>"}"
        }
        restLogger.trace { exception.stackTraceToString() }

        val detail = when (exception) {
            is InternalException, is UnauthorizedFetcherPathException -> internalDetail(exception)
            is UnauthenticatedException,
            is UnauthorizedException,
            is NotFoundException,
            is AlreadyExistsException,
            is FailedPreconditionException,
            is InvalidArgumentException,
            -> exception.message ?: status.reasonPhrase
        }
        return ProblemResponse(status, detail, errorCodeFor(exception))
    }

    /**
     * Exceptions from `require`, `check`/`error` and `first()`/`single()` point to missing exception handling in this
     * application, so they are logged as warning.
     */
    @ExceptionHandler(IllegalArgumentException::class, NoSuchElementException::class, IllegalStateException::class)
    fun handleSpecificUnexpectedException(exception: RuntimeException): ProblemResponse {
        val (status, errorCode) = when (exception) {
            is IllegalArgumentException -> HttpStatus.BAD_REQUEST to ErrorCode.INVALID_ARGUMENT
            is NoSuchElementException -> HttpStatus.NOT_FOUND to ErrorCode.NOT_FOUND
            else -> HttpStatus.CONFLICT to ErrorCode.FAILED_PRECONDITION
        }

        restLogger.warn(exception) {
            "REST call failed due to unexpected ${exception::class.simpleName ?: "<unknown class>"} " +
                "with message: ${exception.message ?: "<no message>"}."
        }

        return ProblemResponse(status, exception.message ?: status.reasonPhrase, errorCode)
    }

    /**
     * All other exceptions point to bugs or missing exception handling in this application, so they are logged as
     * error. Spring MVC's own exceptions do not reach this handler: the more specific handlers inherited from
     * [ResponseEntityExceptionHandler] take precedence.
     */
    @ExceptionHandler(Exception::class)
    fun handleUnexpectedException(exception: Exception): ProblemResponse {
        restLogger.error(exception) { "REST call failed due to an unexpected exception" }

        return ProblemResponse(HttpStatus.INTERNAL_SERVER_ERROR, internalDetail(exception), ErrorCode.UNKNOWN)
    }

    override fun handleMethodArgumentNotValid(
        ex: MethodArgumentNotValidException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any>? {
        ex.body.detail = ex.bindingResult.fieldErrors.joinToString("; ") { violation(it.field, it.defaultMessage) }
        return super.handleMethodArgumentNotValid(ex, headers, status, request)
    }

    override fun handleHandlerMethodValidationException(
        ex: HandlerMethodValidationException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any>? {
        ex.body.detail = ex.parameterValidationResults.flatMap { result ->
            result.resolvableErrors.map { error ->
                violation((error as? FieldError)?.field ?: result.methodParameter.parameterName, error.defaultMessage)
            }
        }.joinToString("; ")
        return super.handleHandlerMethodValidationException(ex, headers, status, request)
    }

    /**
     * Logs Spring MVC's own exceptions before they are answered: a 5xx points to a bug in this application, so it is
     * logged as error with the exception, a 4xx is a rejected request and logged for diagnostics only,
     * without the exception message, since it may quote the request body.
     */
    override fun handleExceptionInternal(
        ex: Exception,
        body: Any?,
        headers: HttpHeaders,
        statusCode: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any>? {
        if (statusCode.is5xxServerError) {
            restLogger.error(ex) { "REST call failed in Spring MVC with status: $statusCode" }
        } else {
            // Not the exception message: for unreadable JSON, for example, it quotes parts of the request body.
            restLogger.debug {
                "REST call failed in Spring MVC due to ${ex::class.simpleName ?: "<unknown class>"} with status: " +
                    "$statusCode"
            }
        }
        return super.handleExceptionInternal(ex, body, headers, statusCode, request)
    }

    /**
     * Replaces the [ProblemDetail] that [ResponseEntityExceptionHandler] builds for Spring MVC's own exceptions with a
     * [ProblemResponse], so that they carry an [ErrorCode] like every other error.
     */
    override fun createResponseEntity(
        body: Any?,
        headers: HttpHeaders,
        statusCode: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> {
        val problem = body as? ProblemDetail ?: return super.createResponseEntity(body, headers, statusCode, request)
        val status = HttpStatus.resolve(statusCode.value()) ?: HttpStatus.INTERNAL_SERVER_ERROR

        val detail = problem.detail ?: status.reasonPhrase
        val response = ProblemResponse(status, detail, ERROR_CODES_BY_STATUS[status] ?: ErrorCode.UNKNOWN)
        return ResponseEntity.status(status).headers(headers).body(response)
    }

    private fun internalDetail(exception: Exception): String =
        exception.message?.takeIf { areInternalMessagesExposed } ?: UNEXPECTED_ERROR_DETAIL

    private fun errorCodeFor(exception: SnowballRException): ErrorCode = when (exception) {
        is UnauthenticatedException -> ErrorCode.UNAUTHENTICATED
        is UnauthorizedException -> ErrorCode.PERMISSION_DENIED
        is NotFoundException -> ErrorCode.NOT_FOUND
        is AlreadyExistsException -> ErrorCode.ALREADY_EXISTS
        is FailedPreconditionException -> ErrorCode.FAILED_PRECONDITION
        is InvalidArgumentException -> ErrorCode.INVALID_ARGUMENT
        is InternalException, is UnauthorizedFetcherPathException -> ErrorCode.UNKNOWN
    }

    private fun violation(field: String?, message: String?): String =
        "${field ?: "<unknown field>"}: ${message ?: "<no message>"}"

    private companion object {
        /**
         * The [ErrorCode] of a Spring MVC error with the given status, like the one of the [SnowballRException] kind
         * with that status. Any other status has [ErrorCode.UNKNOWN].
         */
        val ERROR_CODES_BY_STATUS = mapOf(
            HttpStatus.BAD_REQUEST to ErrorCode.INVALID_ARGUMENT,
            HttpStatus.UNAUTHORIZED to ErrorCode.UNAUTHENTICATED,
            HttpStatus.FORBIDDEN to ErrorCode.PERMISSION_DENIED,
            HttpStatus.NOT_FOUND to ErrorCode.NOT_FOUND,
            HttpStatus.CONFLICT to ErrorCode.FAILED_PRECONDITION,
            HttpStatus.SERVICE_UNAVAILABLE to ErrorCode.UNAVAILABLE,
        )
    }
}
