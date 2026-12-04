package se.uulm.snowballr.backend.model.outgoing.user

import se.uulm.snowballr.backend.model.dto.user.UserSettingsWithCriteria
import se.uulm.snowballr.backend.model.outgoing.criterion.CriterionResponse

/**
 * The current user's own settings, together with their default criteria.
 *
 * Only for the current user: [UserSettingsValuesResponse.defaultProjectSettings] holds their fetcher options,
 * including API keys.
 */
data class UserSettingsResponse(
    val settings: UserSettingsValuesResponse,
    val criteria: List<CriterionResponse>,
) {
    companion object {
        fun fromUserSettingsWithCriteria(settings: UserSettingsWithCriteria) = UserSettingsResponse(
            settings = UserSettingsValuesResponse.fromUserSettings(settings.settings),
            criteria = settings.criteria.map(CriterionResponse::fromCriterion),
        )
    }
}
