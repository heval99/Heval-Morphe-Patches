package app.template.patches.truecaller.layout

import app.template.patches.shared.hevalcontrols.HevalFeature
import app.template.patches.shared.hevalcontrols.featurePatch
import app.template.patches.truecaller.controls.TruecallerControlsCategory
import app.template.patches.truecaller.controls.truecallerControls

private const val FEATURE = "truecaller.hide_wear_os_settings"

@Suppress("unused")
val hideWearOsSettingsPatch = truecallerControls.featurePatch(
    HevalFeature(
        id = FEATURE,
        name = "Hide Wear OS settings",
        description = "Hides the Wear OS entry in settings.",
        category = TruecallerControlsCategory.TABS,
        default = true,
        restartRequired = false,
    ),
) {
    // Only the Settings row (#53). The "featurePromptWearApp" toggle behind it also gates the
    // menu's ANDROID_WATCH entry and a background work action, which are left alone.
    hideSettingsCategory("isWatchItemVisible", FEATURE)
}
