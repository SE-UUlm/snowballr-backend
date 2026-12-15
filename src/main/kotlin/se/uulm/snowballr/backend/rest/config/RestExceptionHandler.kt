package se.uulm.snowballr.backend.rest.config

import io.github.oshai.kotlinlogging.KotlinLogging
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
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

/**
 * Maps [SnowballRException]s thrown by the service layer to [ProblemResponse]s. Like the gRPC status codes in
 * [se.uulm.snowballr.backend.grpc.interceptor.exceptionInterceptor], the [ErrorCode] tells apart exception kinds that
 * share an HTTP status.
 */
@RestControllerAdvice
class RestExceptionHandler {
    @ExceptionHandler(SnowballRException::class)
    @ApiResponse(
        responseCode = "default",
        description = "The request failed in the application. `errorCode` names the kind of error. Errors raised by " +
            "the framework, such as Spring Security's 401, have no problem body.",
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

        return ProblemResponse(status, exception.message ?: status.reasonPhrase, errorCodeFor(exception))
    }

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
