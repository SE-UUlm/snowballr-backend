@file:Suppress("TooManyFunctions")

package se.uulm.snowballr.backend.grpc

import se.uulm.snowballr.backend.model.dto.criterion.CriterionCategory
import se.uulm.snowballr.backend.model.dto.criterion.CriterionField
import se.uulm.snowballr.backend.model.dto.paper.PaperField
import se.uulm.snowballr.backend.model.dto.project.DecisionMatrixPattern
import se.uulm.snowballr.backend.model.dto.project.DecisionMatrixPatternEntry
import se.uulm.snowballr.backend.model.dto.project.ProjectField
import se.uulm.snowballr.backend.model.dto.project.ProjectInfoField
import se.uulm.snowballr.backend.model.dto.project.ProjectStatus
import se.uulm.snowballr.backend.model.dto.project.ReviewDecisionMatrix
import se.uulm.snowballr.backend.model.dto.project.SnowballingType
import se.uulm.snowballr.backend.model.dto.projectmember.MemberRole
import se.uulm.snowballr.backend.model.dto.projectpaper.PaperDecision
import se.uulm.snowballr.backend.model.dto.review.ReviewDecision
import se.uulm.snowballr.backend.model.dto.user.UserField
import se.uulm.snowballr.backend.model.dto.user.UserRole
import se.uulm.snowballr.backend.model.dto.user.UserStatus
import se.uulm.snowballr.backend.validation.CriterionValidator
import se.uulm.snowballr.backend.validation.PaperValidator
import se.uulm.snowballr.backend.validation.ProjectValidator
import se.uulm.snowballr.backend.validation.UserValidator
import snowballr.CriterionOuterClass
import snowballr.ProjectOuterClass
import snowballr.ReviewOuterClass
import snowballr.UserOuterClass

private const val INVALID_CONVERSION_MESSAGE = "Invalid conversion"

fun criterionCategoryFromGrpc(category: CriterionOuterClass.CriterionCategory): CriterionCategory = when (category) {
    CriterionOuterClass.CriterionCategory.CRITERION_CATEGORY_INCLUSION -> CriterionCategory.INCLUSION
    CriterionOuterClass.CriterionCategory.CRITERION_CATEGORY_EXCLUSION -> CriterionCategory.EXCLUSION
    CriterionOuterClass.CriterionCategory.CRITERION_CATEGORY_HARD_EXCLUSION -> CriterionCategory.HARD_EXCLUSION
    CriterionOuterClass.CriterionCategory.UNRECOGNIZED,
    CriterionOuterClass.CriterionCategory.CRITERION_CATEGORY_UNSPECIFIED,
    ->
        @Suppress("UseCheckOrError")
        throw IllegalStateException(INVALID_CONVERSION_MESSAGE)
}

fun decisionMatrixPatternFromGrpc(pattern: ProjectOuterClass.ReviewDecisionMatrix.Pattern) = DecisionMatrixPattern(
    decision = paperDecisionFromGrpc(pattern.decision),
    entries = pattern.entriesList.map { decisionMatrixPatternEntryFromGrpc(it) },
)

fun decisionMatrixPatternEntryFromGrpc(entry: ProjectOuterClass.ReviewDecisionMatrix.Pattern.Entry) =
    DecisionMatrixPatternEntry(
        decision = reviewDecisionFromGrpc(entry.reviewDecision),
        count = entry.count.toInt(),
    )

/**
 * Converts the passed [reviewDecisionMatrix] from gRPC.
 *
 * If [includePatterns] is false, the patterns are not converted and left empty. Use this when the patterns are not part
 * of the update, since they are only validated if they are.
 */
fun reviewDecisionMatrixFromGrpc(
    reviewDecisionMatrix: ProjectOuterClass.ReviewDecisionMatrix,
    includePatterns: Boolean = true,
): ReviewDecisionMatrix {
    val patterns = if (includePatterns) {
        reviewDecisionMatrix.patternsList.map(
            ::decisionMatrixPatternFromGrpc,
        )
    } else {
        emptyList()
    }
    return ReviewDecisionMatrix(numberOfReviewers = reviewDecisionMatrix.numberOfReviewers, patterns = patterns)
}

fun projectStatusFromGrpc(status: ProjectOuterClass.ProjectStatus): ProjectStatus = when (status) {
    ProjectOuterClass.ProjectStatus.PROJECT_STATUS_ACTIVE -> ProjectStatus.ACTIVE
    ProjectOuterClass.ProjectStatus.PROJECT_STATUS_ARCHIVED -> ProjectStatus.ARCHIVED
    ProjectOuterClass.ProjectStatus.PROJECT_STATUS_DELETED -> ProjectStatus.DELETED
    ProjectOuterClass.ProjectStatus.PROJECT_STATUS_ACTIVE_LOCKED -> ProjectStatus.ACTIVE_LOCKED
    ProjectOuterClass.ProjectStatus.UNRECOGNIZED,
    ProjectOuterClass.ProjectStatus.PROJECT_STATUS_UNSPECIFIED,
    ->
        @Suppress("UseCheckOrError")
        throw IllegalStateException(INVALID_CONVERSION_MESSAGE)
}

fun snowballingTypeFromGrpc(type: ProjectOuterClass.SnowballingType): SnowballingType = when (type) {
    ProjectOuterClass.SnowballingType.SNOWBALLING_TYPE_FORWARD -> SnowballingType.FORWARD
    ProjectOuterClass.SnowballingType.SNOWBALLING_TYPE_BACKWARD -> SnowballingType.BACKWARD
    ProjectOuterClass.SnowballingType.SNOWBALLING_TYPE_BOTH -> SnowballingType.BOTH
    ProjectOuterClass.SnowballingType.UNRECOGNIZED,
    ProjectOuterClass.SnowballingType.SNOWBALLING_TYPE_UNSPECIFIED,
    ->
        @Suppress("UseCheckOrError")
        throw IllegalStateException(INVALID_CONVERSION_MESSAGE)
}

fun memberRoleFromGrpc(role: ProjectOuterClass.MemberRole): MemberRole = when (role) {
    ProjectOuterClass.MemberRole.MEMBER_ROLE_DEFAULT -> MemberRole.DEFAULT
    ProjectOuterClass.MemberRole.MEMBER_ROLE_ADMIN -> MemberRole.ADMIN
    ProjectOuterClass.MemberRole.UNRECOGNIZED, ProjectOuterClass.MemberRole.MEMBER_ROLE_UNSPECIFIED ->
        @Suppress("UseCheckOrError")
        throw IllegalStateException(INVALID_CONVERSION_MESSAGE)
}

fun paperDecisionFromGrpc(decision: ProjectOuterClass.PaperDecision): PaperDecision = when (decision) {
    ProjectOuterClass.PaperDecision.PAPER_DECISION_UNREVIEWED -> PaperDecision.UNREVIEWED
    ProjectOuterClass.PaperDecision.PAPER_DECISION_IN_REVIEW -> PaperDecision.IN_REVIEW
    ProjectOuterClass.PaperDecision.PAPER_DECISION_DECLINED -> PaperDecision.DECLINED
    ProjectOuterClass.PaperDecision.PAPER_DECISION_ACCEPTED -> PaperDecision.ACCEPTED
    ProjectOuterClass.PaperDecision.UNRECOGNIZED, ProjectOuterClass.PaperDecision.PAPER_DECISION_UNSPECIFIED,
    ->
        @Suppress("UseCheckOrError")
        throw IllegalStateException(INVALID_CONVERSION_MESSAGE)
}

fun reviewDecisionFromGrpc(decision: ReviewOuterClass.ReviewDecision): ReviewDecision = when (decision) {
    ReviewOuterClass.ReviewDecision.REVIEW_DECISION_DECLINED -> ReviewDecision.DECLINED
    ReviewOuterClass.ReviewDecision.REVIEW_DECISION_MAYBE -> ReviewDecision.MAYBE
    ReviewOuterClass.ReviewDecision.REVIEW_DECISION_ACCEPTED -> ReviewDecision.ACCEPTED
    ReviewOuterClass.ReviewDecision.UNRECOGNIZED,
    ReviewOuterClass.ReviewDecision.REVIEW_DECISION_UNSPECIFIED,
    ->
        @Suppress("UseCheckOrError")
        throw IllegalStateException(INVALID_CONVERSION_MESSAGE)
}

fun userRoleFromGrpc(role: UserOuterClass.UserRole): UserRole = when (role) {
    UserOuterClass.UserRole.USER_ROLE_DEFAULT -> UserRole.DEFAULT
    UserOuterClass.UserRole.USER_ROLE_ADMIN -> UserRole.ADMIN
    UserOuterClass.UserRole.UNRECOGNIZED, UserOuterClass.UserRole.USER_ROLE_UNSPECIFIED ->
        @Suppress("UseCheckOrError")
        throw IllegalStateException(INVALID_CONVERSION_MESSAGE)
}

fun userStatusFromGrpc(status: UserOuterClass.UserStatus): UserStatus = when (status) {
    UserOuterClass.UserStatus.USER_STATUS_ACTIVE -> UserStatus.ACTIVE
    UserOuterClass.UserStatus.USER_STATUS_DELETED -> UserStatus.DELETED
    UserOuterClass.UserStatus.USER_STATUS_ACTIVE_UNCONFIRMED -> UserStatus.ACTIVE_UNCONFIRMED
    UserOuterClass.UserStatus.UNRECOGNIZED, UserOuterClass.UserStatus.USER_STATUS_UNSPECIFIED ->
        @Suppress("UseCheckOrError")
        throw IllegalStateException(INVALID_CONVERSION_MESSAGE)
}

fun paperFieldFromGrpc(fieldMaskPath: String) =
    PaperField.entries.associateBy { PaperValidator.getGrpcPathsForPaperField(it) }.getValue(fieldMaskPath)

fun projectFieldFromGrpc(fieldMaskPath: String) =
    ProjectField.entries.associateBy { ProjectValidator.getGrpcPathsForProjectField(it) }.getValue(fieldMaskPath)

fun criterionFieldFromGrpc(fieldMaskPath: String) =
    CriterionField.entries.associateBy { CriterionValidator.getGrpcPathsForCriterionField(it) }.getValue(fieldMaskPath)

fun userFieldFromGrpc(fieldMaskPath: String) =
    UserField.entries.associateBy { UserValidator.getGrpcPathsForUserField(it) }.getValue(fieldMaskPath)

fun projectInfoFieldFromGrpc(fieldMaskPath: String) =
    ProjectInfoField.entries.associateBy { ProjectValidator.getGrpcPathsForProjectInfoField(it) }
        .getValue(fieldMaskPath)
