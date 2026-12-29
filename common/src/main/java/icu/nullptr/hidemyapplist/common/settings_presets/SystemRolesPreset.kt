package icu.nullptr.hidemyapplist.common.settings_presets

import icu.nullptr.hidemyapplist.common.Constants

class SystemRolesPreset : BasePreset(NAME) {
    companion object {
        const val NAME = "system_roles"
    }

    override val settingsKVPairs = listOf(
        ReplacementItem(
            "autofill_service",
            null,
            Constants.SETTINGS_SECURE,
        ),
        ReplacementItem(
            "voice_interaction_service",
            null,
            Constants.SETTINGS_SECURE,
        ),
        ReplacementItem(
            "assistant",
            null,
            Constants.SETTINGS_SECURE,
        ),
        ReplacementItem(
            "sms_default_application",
            null,
            Constants.SETTINGS_SECURE,
        ),
        ReplacementItem(
            "dialer_default_application",
            null,
            Constants.SETTINGS_SECURE,
        ),
        ReplacementItem(
            "screensaver_components",
            null,
            Constants.SETTINGS_SECURE,
        ),
    )
}
