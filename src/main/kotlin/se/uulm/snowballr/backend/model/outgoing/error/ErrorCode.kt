package se.uulm.snowballr.backend.model.outgoing.error

import com.fasterxml.jackson.annotation.JsonValue
import io.swagger.v3.oas.annotations.media.Schema

/**
 * Names the kind of error in a [ProblemResponse], so clients can branch on it instead of on the HTTP status, which
 * several kinds share. The values are the error kinds the frontend tells apart.
 *
 * @property value The value sent to the client.
 */
@Schema(enumAsRef = true)
enum class ErrorCode(@get:JsonValue val value: String) {
    UNAUTHENTICATED("unauthenticated"),
    PERMISSION_DENIED("permission-denied"),
    NOT_FOUND("not-found"),
    ALREADY_EXISTS("already-exists"),
    FAILED_PRECONDITION("failed-precondition"),
    INVALID_ARGUMENT("invalid-argument"),

    /** Not sent by any exception yet. Kept, so the generated client knows every kind the frontend handles. */
    UNAVAILABLE("unavailable"),
    UNKNOWN("unknown"),
}
