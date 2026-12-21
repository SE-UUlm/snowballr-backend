package se.uulm.snowballr.backend.rest.controllers

import jakarta.validation.Valid
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.model.incoming.review.CreateReviewRequest
import se.uulm.snowballr.backend.model.incoming.review.CreateReviewRequestBody
import se.uulm.snowballr.backend.model.outgoing.review.ReviewResponse
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.onRequest
import se.uulm.snowballr.backend.service.IReviewService
import java.util.UUID

/**
 * Reviews nest under the project paper they review, which is addressed by project ID and paper ID - see
 * docs/GRPC_TO_REST_MAPPING.md.
 */
@RestController
@ConditionalOnBooleanProperty(REST_API_ENABLED_PROPERTY)
@RequestMapping(Routes.PROJECT_PAPER_REVIEWS_ROUTE)
class ReviewController(private val reviewService: IReviewService) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun createReview(
        @PathVariable projectId: UUID,
        @PathVariable paperId: UUID,
        @Valid @RequestBody requestBody: CreateReviewRequestBody,
    ): ReviewResponse = onRequest {
        val request = CreateReviewRequest.fromCreateReviewRequestBody(projectId, paperId, requestBody)
        reviewService.createReview(request)
    }
}
