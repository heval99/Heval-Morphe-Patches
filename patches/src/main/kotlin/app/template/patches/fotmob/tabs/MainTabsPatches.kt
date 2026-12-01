package app.template.patches.fotmob.tabs

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.template.patches.shared.Constants.COMPATIBILITY_FOTMOB
import app.template.patches.shared.addInstructionsChecked
import app.template.patches.shared.hevalcontrols.HevalFeature
import app.template.patches.shared.hevalcontrols.featurePatch
import app.template.patches.shared.requireNoBranchTargetAt
import app.template.patches.fotmob.controls.FOTMOB_EXTENSION
import app.template.patches.fotmob.controls.FotMobControlsCategory
import app.template.patches.fotmob.controls.fotMobActivityHooksPatch
import app.template.patches.fotmob.controls.fotMobControls
import com.android.tools.smali.dexlib2.AccessFlags

internal const val MAIN_TABS = "Lapp/template/extension/fotmob/MainTabs;"

/** One switch per hideable bottom tab, off by default. Matches and More have none: one tab always stays. */
internal val MAIN_TAB_FEATURES: List<HevalFeature> = listOf(
    Triple("news", "News", "News tab"),
    Triple("leagues", "Leagues", "Leagues tab"),
    Triple("following", "Following", "Following tab"),
).map { (id, title, what) ->
    HevalFeature(
        id = "fotmob.hide_main_tab_$id",
        name = "Hide $title tab",
        description = "Hides the $what from the bottom bar.",
        category = FotMobControlsCategory.TABS,
        default = false,
    )
}

internal val START_ON_FOLLOWING = HevalFeature(
    id = "fotmob.start_on_following",
    name = "Start on Following",
    description = "Opens FotMob on the Following tab.",
    category = FotMobControlsCategory.TABS,
    default = false,
)

/**
 * Calls MainTabs.prepareIntent(activity) first thing in MainActivity's tab-from-intent method (p0 is
 * the activity). It runs from onCreate and onNewIntent, so a requested hidden tab becomes Matches and a
 * launcher start can go to Following before the stock code reads the "tab_number" extra. Unnamed; the
 * tab patches depend on it.
 */
private val mainTabsHookPatch = bytecodePatch(
    description = "Registers the FotMob main tab hook.",
) {
    compatibleWith(COMPATIBILITY_FOTMOB)

    dependsOn(fotMobControls.patch, fotMobActivityHooksPatch)

    extendWith(FOTMOB_EXTENSION)

    execute {
        // Loud failure when extensions/fotmob.mpe lacks the class.
        classDefBy(MAIN_TABS)

        val method = MainActivityTabFromIntentFingerprint.method
        if (method.implementation == null || AccessFlags.STATIC.isSet(method.accessFlags)) {
            throw PatchException("${method.definingClass}->${method.name} is not an instance method with code")
        }
        method.requireNoBranchTargetAt(0, "main tab hook")
        method.addInstructionsChecked(
            0,
            "invoke-static/range {p0 .. p0}, $MAIN_TABS->prepareIntent(Landroid/app/Activity;)V",
        )
    }
}

// Several Patch settings features in one patch: they are registered once the hook is in place. The
// hiding itself is the extension's: ActivityHooks.onActivityResumed -> MainTabs.onResumed sets the
// bottom bar's menu items (navigation_news, navigation_leagues, navigation_favorites, by name) invisible.
@Suppress("unused")
val hideMainTabsPatch = bytecodePatch(
    name = "Hide main tabs",
    description = "Adds switches to hide tabs from the bottom bar.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_FOTMOB)

    dependsOn(fotMobControls.patch, mainTabsHookPatch)

    execute {
        MAIN_TAB_FEATURES.forEach { fotMobControls.register(it) }
    }
}

@Suppress("unused")
val startOnFollowingPatch = fotMobControls.featurePatch(
    START_ON_FOLLOWING,
    default = false,
    dependencies = setOf(mainTabsHookPatch),
) {
    // Loud failure when the hook patch did not bring the extension.
    classDefBy(MAIN_TABS)
}
