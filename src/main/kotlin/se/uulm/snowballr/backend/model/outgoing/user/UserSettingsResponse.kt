package se.uulm.snowballr.backend.model.outgoing.user

import se.uulm.snowballr.backend.model.dto.user.UserSettings
import se.uulm.snowballr.backend.model.dto.user.UserSettingsWithCriteria
import se.uulm.snowballr.backend.model.outgoing.criterion.CriterionResponse

/**
 * The current user's own settings, together with their default criteria.
 *
 * Only for the current user: [UserSettings.defaultProjectSettings] holds their fetcher options, including API keys.
 */
data class UserSettingsResponse(
    val settings: UserSettings,
    val criteria: List<CriterionResponse>,
) {
    companion object {
        fun fromUserSettingsWithCriteria(settings: UserSettingsWithCriteria) = UserSettingsResponse(
            settings = settings.settings,
            criteria = settings.criteria.map(CriterionResponse::fromCriterion),
        )
    }
}
