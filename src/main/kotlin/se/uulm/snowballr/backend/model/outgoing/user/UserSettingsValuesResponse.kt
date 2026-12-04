package se.uulm.snowballr.backend.model.outgoing.user

import se.uulm.snowballr.backend.model.dto.user.UserSettings
import se.uulm.snowballr.backend.model.outgoing.project.ProjectSettingsResponse

/**
 * The settings values of the current user, without their default criteria.
 */
data class UserSettingsValuesResponse(
    val areHotkeysShown: Boolean,
    val isReviewModeEnabled: Boolean,
    val defaultProjectSettings: ProjectSettingsResponse,
) {
    companion object {
        fun fromUserSettings(settings: UserSettings) = UserSettingsValuesResponse(
            areHotkeysShown = settings.areHotkeysShown,
            isReviewModeEnabled = settings.isReviewModeEnabled,
            defaultProjectSettings = ProjectSettingsResponse.fromProjectSettings(settings.defaultProjectSettings),
        )
    }
}
