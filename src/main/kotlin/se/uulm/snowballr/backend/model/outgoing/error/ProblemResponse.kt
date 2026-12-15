package se.uulm.snowballr.backend.model.outgoing.error

import io.swagger.v3.oas.annotations.media.Schema
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail

/**
 * A [ProblemDetail] (RFC 9457) that also names the [errorCode], so a client can tell apart errors with the same status.
 *
 * @param status The HTTP status of the response.
 * @param detail The human-readable explanation of the error.
 * @property errorCode The kind of error.
 */
class ProblemResponse(
    status: HttpStatus,
    detail: String,
    val errorCode: ErrorCode,
) : ProblemDetail(status.value()) {
    init {
        this.detail = detail
    }

    /**
     * Hidden from the OpenAPI schema: Spring writes these properties as top-level fields, never as a `properties`
     * object.
     */
    @Schema(hidden = true)
    override fun getProperties(): Map<String, Any>? = super.getProperties()
}
