package se.uulm.snowballr.backend.rest.controllers

import jakarta.validation.Valid
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.model.dto.criterion.CriterionField
import se.uulm.snowballr.backend.model.incoming.criterion.CreateCriterionRequest
import se.uulm.snowballr.backend.model.incoming.criterion.UpdateCriterionRequest
import se.uulm.snowballr.backend.model.incoming.criterion.UpdateCriterionRequestBody
import se.uulm.snowballr.backend.model.outgoing.criterion.CriterionResponse
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.onRequest
import se.uulm.snowballr.backend.service.ICriterionService
import java.util.UUID

/**
 * No single class-level base route: `CreateCriterion` isn't nested under `/projects` since `projectId` is optional
 * (global vs. project-specific criteria), and `UpdateCriterion`/`DeleteCriterion` are case (a) exceptions (no project
 * ID in the request) - see docs/GRPC_TO_REST_MAPPING.md.
 */
@RestController
@ConditionalOnBooleanProperty(REST_API_ENABLED_PROPERTY)
class CriterionController(private val criterionService: ICriterionService) {
    @GetMapping("${Routes.PROJECTS_ROUTE}/{projectId}/criteria")
    fun getAllCriteriaForProject(@PathVariable projectId: UUID): List<CriterionResponse> = onRequest {
        criterionService.getAllCriteriaForProject(projectId).map(CriterionResponse::fromCriterion)
    }

    @PostMapping(Routes.CRITERIA_ROUTE)
    @ResponseStatus(HttpStatus.CREATED)
    fun createCriterion(@Valid @RequestBody request: CreateCriterionRequest): CriterionResponse = onRequest {
        CriterionResponse.fromCriterion(criterionService.createCriterion(request))
    }

    @PutMapping("${Routes.CRITERIA_ROUTE}/{criterionId}")
    fun updateCriterion(
        @PathVariable criterionId: UUID,
        @Valid @RequestBody requestBody: UpdateCriterionRequestBody,
    ): CriterionResponse = onRequest {
        val request = UpdateCriterionRequest.fromCriterionRequestBody(criterionId, requestBody)
        val criterion = criterionService.updateCriterion(request, CriterionField.entries.toSet())
        CriterionResponse.fromCriterion(criterion)
    }

    @DeleteMapping("${Routes.CRITERIA_ROUTE}/{criterionId}")
    fun deleteCriterion(@PathVariable criterionId: UUID) {
        onRequest { criterionService.deleteCriterion(criterionId) }
    }
}
