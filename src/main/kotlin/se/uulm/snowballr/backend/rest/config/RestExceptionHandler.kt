package se.uulm.snowballr.backend.rest.config

import io.github.oshai.kotlinlogging.KotlinLogging
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import org.springframework.beans.TypeMismatchException
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.converter.HttpMessageConversionException
import org.springframework.validation.method.MethodValidationException
import org.springframework.web.ErrorResponse
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.async.AsyncRequestNotUsableException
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

private val logger = KotlinLogging.logger {}

private const val UNEXPECTED_ERROR_DETAIL = "An unexpected error occurred"

/**
 * Maps exceptions thrown by the service layer to [ProblemResponse]s, the same way
 * [se.uulm.snowballr.backend.grpc.interceptor.exceptionInterceptor] maps them to gRPC status codes. The [ErrorCode]
 * tells apart exception kinds that share an HTTP status.
 *
 * Outside [AppProfile.PRODUCTION], 500 responses carry the exception message to ease debugging. In production they
 * carry a generic detail, since the message may describe internal state.
 *
 * @param envReader Provides the active profile.
 */
@RestControllerAdvice
class RestExceptionHandler(envReader: EnvReader) {
    private val areInternalMessagesExposed = envReader.env.miscellaneous.profile != AppProfile.PRODUCTION

    @ExceptionHandler(SnowballRException::class)
    @ApiResponse(
        responseCode = "default",
        description = "The request failed. `errorCode` names the kind of error. Errors raised by the framework, " +
            "such as Spring Security's 401 or a malformed request body, have no problem body.",
        content = [
            Content(
                mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                schema = Schema(implementation = ProblemResponse::class),
            ),
        ],
    )
    fun handleSnowballRException(exception: SnowballRException): ProblemResponse {
        val status = HttpStatus.valueOf(exception.getStatus().code)

        logger.debug {
            "REST call failed due to ${exception::class.simpleName ?: "<unknown class>"} with status: $status. " +
                "Message: ${exception.message ?: "<no message>"}"
        }
        logger.trace { exception.stackTraceToString() }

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

        logger.warn(exception) {
            "REST call failed due to unexpected ${exception::class.simpleName ?: "<unknown class>"} " +
                "with message: ${exception.message ?: "<no message>"}."
        }

        return ProblemResponse(status, exception.message ?: status.reasonPhrase, errorCode)
    }

    /**
     * All other exceptions point to bugs or missing exception handling in this application, so they are logged as
     * error. Spring MVC's own exceptions, such as unreadable JSON or an unknown path, are rethrown so that Spring still
     * answers them with their 4xx status: a handler that rethrows its exception passes it on to the next resolver.
     */
    @ExceptionHandler(Exception::class)
    fun handleUnexpectedException(exception: Exception): ProblemResponse {
        if (isSpringMvcException(exception)) throw exception

        logger.error(exception) { "REST call failed due to an unexpected exception" }

        return ProblemResponse(HttpStatus.INTERNAL_SERVER_ERROR, internalDetail(exception), ErrorCode.UNKNOWN)
    }

    /**
     * Whether Spring MVC raised [exception] itself. These are the exceptions Spring's `ResponseEntityExceptionHandler`
     * handles: those that implement [ErrorResponse], and the few that do not.
     */
    private fun isSpringMvcException(exception: Exception): Boolean = exception is ErrorResponse ||
        exception is TypeMismatchException ||
        exception is HttpMessageConversionException ||
        exception is MethodValidationException ||
        exception is AsyncRequestNotUsableException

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
}
