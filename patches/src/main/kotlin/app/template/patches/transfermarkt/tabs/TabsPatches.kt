package app.template.patches.transfermarkt.tabs

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.booleanOption
import app.morphe.patcher.patch.rawResourcePatch
import app.morphe.patcher.patch.stringOption
import app.template.patches.shared.Constants.COMPATIBILITY_TRANSFERMARKT
import app.template.patches.transfermarkt.shared.TABS_COMPONENT
import app.template.patches.transfermarkt.shared.addStyle
import app.template.patches.transfermarkt.shared.chunkWith
import app.template.patches.transfermarkt.shared.replaceIn

private const val HIDE = "Hide main tabs"
private const val START = "Default start tab"

/** A bottom tab "Hide main tabs" can remove: its `tab` attribute and its option. Home always stays. */
private class HideableTab(val tab: String, key: String, title: String, default: Boolean = false) {
    val option = booleanOption(
        key = key,
        default = default,
        title = "Hide $title",
        description = "Removes the $title tab from the bottom bar.",
        required = true,
    )
}

private val HIDEABLE_TABS = listOf(
    HideableTab("competitions", "hideCompetitions", "Competitions"),
    HideableTab("statistics", "hideStatistics", "Statistics"),
    HideableTab("rumors-and-transfers", "hideRumors", "Rumours and transfers"),
    HideableTab("compare", "hideCompare", "Compare", default = true),
)

internal fun hiddenTabsStyle(tabs: List<String>) =
    tabs.joinToString(",") { "ion-tab-button[tab=\"$it\"]" } + "{display:none!important}"

// 2026-12-23, 4.4.2: the bottom bar's buttons carry their page as a static `tab` attribute, so a style in
// index.html hides them. The buttons stay in the page: the app finds its live badge by button number.
@Suppress("unused")
val hideMainTabsPatch = rawResourcePatch(
    name = HIDE,
    description = "Hides the tabs you choose from the bottom bar.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_TRANSFERMARKT)
    HIDEABLE_TABS.forEach { it.option() }

    execute {
        val hidden = HIDEABLE_TABS.filter { it.option.value == true }.map { it.tab }
        if (hidden.isEmpty()) {
            throw PatchException("$HIDE: no tab is chosen; turn on at least one option or leave the patch off")
        }
        val bar = chunkWith(TABS_COMPONENT, HIDE).readText()
        hidden.forEach { if ("[\"tab\",\"$it\"," !in bar) throw PatchException("$HIDE: the bottom bar has no $it tab") }
        addStyle(hiddenTabsStyle(hidden), HIDE)
    }
}

private val START_TABS = mapOf(
    "Competitions" to "competitions",
    "Statistics" to "statistics",
    "Rumours and transfers" to "rumors-and-transfers",
)

internal const val START_REDIRECT = """redirectTo:"app/home""""

private val startTabOption = stringOption(
    key = "startTab",
    default = "competitions",
    values = START_TABS,
    title = "Start tab",
    description = "The tab the app opens on. If you hide it too, its page still opens but has no button.",
    required = true,
) { it in START_TABS.values }

// 2026-12-23, 4.4.2: the app starts at the empty route, which redirects to the home tab. Only that redirect
// changes; links and the home button go where they did, and the back button on these three tabs goes to home
// first, as in the stock app.
@Suppress("unused")
val defaultStartTabPatch = rawResourcePatch(
    name = START,
    description = "Opens the app on the tab you choose.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_TRANSFERMARKT)
    startTabOption()

    execute {
        val tab = startTabOption.value
        if (tab !in START_TABS.values) throw PatchException("$START: unknown tab \"$tab\"")
        val routes = chunkWith(TABS_COMPONENT, START)
        if ("{path:\"$tab\",children:" !in routes.readText()) throw PatchException("$START: there is no $tab page")
        replaceIn(routes, START, START_REDIRECT to "redirectTo:\"app/$tab\"")
    }
}
