package se.uulm.snowballr.backend.validation

import arrow.core.raise.Raise
import se.uulm.snowballr.backend.model.ValidationIssue
import se.uulm.snowballr.backend.model.constraint.ProjectConstraints
import snowballr.ProjectOuterClass.Project
import snowballr.ProjectOuterClass.ReviewDecisionMatrix

object ProjectSettingsValidator {
    fun Raise<ValidationIssue>.validateSnowballingType(
        projectSettings: Project.Settings,
        selectedFields: Set<String>,
        fieldName: String,
    ) {
        if (fieldName in selectedFields) {
            ensureEnumNotUnspecified(fieldName, projectSettings.snowballingType)
        }
    }

    fun Raise<ValidationIssue>.validateSimilarityThreshold(
        projectSettings: Project.Settings,
        selectedFields: Set<String>,
        fieldName: String,
    ) {
        if (fieldName in selectedFields) {
            ensureNumberFieldInRange(
                fieldName,
                projectSettings.similarityThreshold,
                ProjectConstraints.SIMILARITY_THRESHOLD_MIN_VALUE,
                ProjectConstraints.SIMILARITY_THRESHOLD_MAX_VALUE,
            )
        }
    }

    fun Raise<ValidationIssue>.validateDecisionMatrix(
        projectSettings: Project.Settings,
        selectedFields: Set<String>,
        fieldName: String,
    ) {
        val decisionMatrixFields = selectedFields.filter { it.startsWith(fieldName) }
        if (decisionMatrixFields.isNotEmpty()) {
            ensureDecisionMatrixValidity(decisionMatrixFields, projectSettings.decisionMatrix, fieldName)
        }
    }

    private fun Raise<ValidationIssue>.ensureDecisionMatrixValidity(
        selectedFields: List<String>,
        reviewDecisionMatrix: ReviewDecisionMatrix,
        fieldName: String,
    ) {
        val decisionMatrixFields = selectedFields.map { it.substringAfter("$fieldName.") }.toSet()

        if ("number_of_reviewers" in decisionMatrixFields) {
            ensureNumberFieldInRange(
                "$fieldName.number_of_reviewers",
                reviewDecisionMatrix.numberOfReviewers.toLong(),
                ProjectConstraints.NUMBER_OF_REVIEWERS_MIN_VALUE,
                ProjectConstraints.NUMBER_OF_REVIEWERS_MAX_VALUE,
            )
        }

        if ("patterns" in decisionMatrixFields) {
            reviewDecisionMatrix.patternsList.forEachIndexed { i, pattern ->
                val patternFieldName = "$fieldName.patterns[$i]"
                ensureEnumNotUnspecified("$patternFieldName.decision", pattern.decision)
                pattern.entriesList.forEachIndexed { j, entry ->
                    ensureEnumNotUnspecified("$patternFieldName.entries[$j].review_decision", entry.reviewDecision)
                }
            }
        }
    }
}
