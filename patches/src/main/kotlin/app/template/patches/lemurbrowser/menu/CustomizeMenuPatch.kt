package app.template.patches.lemurbrowser.menu

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.booleanOption
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.stringOption
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.template.patches.shared.Constants.COMPATIBILITY_LEMUR_BROWSER
import app.template.patches.shared.addInstructionChecked
import app.template.patches.shared.addInstructionsChecked
import app.template.patches.shared.requireNoBranchTargetAt
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val PATCH = "Customize menu"
internal const val LEMUR_MENU_EDITOR = "Lapp/template/extension/lemurmenu/MenuEditor;"
internal const val TOOLBAR_BUTTON_BEAN = "Lorg/chromium/chrome/lemur/bean/BottomMenuSettingBean;"
private const val DIALOG = "Landroid/app/Dialog;"

/**
 * A menu entry. [id] is its view id's name, or "type_" and the button's number for the rows the app adds in code.
 * [button] is the number of the toolbar button with the same text: put on a toolbar without room for it, it gets a second
 * row here. Only a [row] of the list can move to the top; the others are the icons above it and the card below it.
 */
internal class MenuEntry(
    id: String, key: String, val title: String, hide: Boolean = false, button: Int? = null, val row: Boolean = true, where: String = "",
) {
    val ids = listOfNotNull(id, button?.let { "type_$it" })
    val option = booleanOption(
        key = key,
        default = hide,
        title = "Hide $title",
        description = "Removes $title$where from the menu.",
        required = true,
    )
}

/** The names are those of the English app, without "Show" or "Hide" before Reading mode. Those that start hidden, and the entries at the top, are what #321 asked for. */
internal val MENU_ENTRIES = listOf(
    MenuEntry("action_chrome_style", "hideUseDesktopMode", "Use desktop mode", hide = true),
    MenuEntry("action_reader_mode", "hideReadingMode", "Reading mode", hide = true),
    MenuEntry("action_immersive_mode", "hideImmersiveMode", "Immersive mode", hide = true),
    MenuEntry("action_video_enhance", "hideSuperVideo", "Super Video", hide = true, button = 122),
    MenuEntry("action_window", "hideWindowManagement", "Window Management", hide = true, button = 120),
    MenuEntry("type_8", "hideCommunity", "Community", hide = true),
    MenuEntry("action_extensions", "hideExtensions", "Extensions"),
    MenuEntry("action_open_incognito", "hideOpenInIncognito", "Open in Incognito"),
    MenuEntry("action_bookmark_page", "hideBookmarkPage", "Bookmark page"),
    MenuEntry("action_add_home_shortcut", "hideAddToHomeShortcuts", "Add to home shortcuts"),
    MenuEntry("action_copy_link", "hideCopyLink", "Copy link"),
    MenuEntry("action_add_homescreen", "hideAddToScreen", "Add to screen", button = 121),
    MenuEntry("action_devtools", "hideDevtools", "Devtools", button = 126),
    MenuEntry("type_1", "hideHome", "Home"),
    MenuEntry("type_2", "hideTabs", "Tabs"),
    MenuEntry("type_6", "hideBack", "Back"),
    MenuEntry("type_7", "hideForward", "Forward"),
    MenuEntry("type_128", "hideOpenInApp", "Open in app"),
    MenuEntry("action_new_tab", "hideNewTab", "New Tab"),
    MenuEntry("action_incognito", "hideIncognitoMode", "Incognito Mode"),
    MenuEntry("action_dark_mode", "hideDarkMode", "Dark Mode"),
    MenuEntry("action_password", "hidePasswordManagement", "Password Management"),
    MenuEntry("action_clear_history", "hideClearBrowsingHistory", "Clear Browsing History", row = false),
    MenuEntry("shortcut_bookmark", "hideBookmarksIcon", "Bookmarks", row = false, where = " (the icon)"),
    MenuEntry("shortcut_history", "hideHistoryIcon", "History", row = false, where = " (the icon)"),
    MenuEntry("shortcut_download", "hideDownloadIcon", "Download", row = false, where = " (the icon)"),
    MenuEntry("shortcut_desktop", "hideDesktopModeIcon", "Desktop mode", row = false, where = " (the icon)"),
    MenuEntry("shortcut_translate", "hideTranslateIcon", "Translate", row = false, where = " (the icon)"),
    MenuEntry("shortcut_find", "hideFindInPageIcon", "Find in page", row = false, where = " (the icon)"),
    MenuEntry("shortcut_zoom", "hideZoomIcon", "Zoom", row = false, where = " (the icon)"),
)

private val topOption = stringOption(
    key = "topEntries",
    default = "Extensions, Bookmark page, Copy link, Back, Forward, Add to home shortcuts",
    title = "Entries at the top",
    description = "Entries to show first in the list, in this order, separated by commas. Use the English names of the options above. A hidden entry stays hidden, and the icons cannot move.",
    required = false,
) { true }

/** The entry ids for the names the user typed. */
internal fun topEntries(names: String): List<String> = names.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { name ->
    MENU_ENTRIES.singleOrNull { it.row && it.title.equals(name, ignoreCase = true) }?.ids ?: throw PatchException(
        "$PATCH: \"$name\" is not an entry that can move to the top. Use: ${MENU_ENTRIES.filter { it.row }.joinToString { it.title }}",
    )
}.flatten().distinct()

// The menu button's click handler builds the phone menu and shows it. The handler is a lambda R8 merged with others, so
// only the analytics event names it. Tablets and custom tabs use Chromium's own menu, which stays as it is.
internal object ShowMenuFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/view/View;"),
    filters = listOf(string("bottom_toolbar_menu"), methodCall(definingClass = DIALOG, name = "show")),
)

// Adds a row for Home, Tabs, Community, Back, Forward and Open in app unless it is on the toolbar, and for each button the
// user chose for the toolbar that has no room there.
internal object ToolbarButtonRowsFingerprint : Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    filters = listOf(
        methodCall(definingClass = TOOLBAR_BUTTON_BEAN, name = "<init>"),
        methodCall(definingClass = TOOLBAR_BUTTON_BEAN, name = "isNeedRotationY"),
        methodCall(definingClass = TOOLBAR_BUTTON_BEAN, name = "getLabel"),
    ),
)

private fun MutableMethod.callAt(index: Int) = (getInstruction(index) as? ReferenceInstruction)?.reference as? MethodReference

@Suppress("unused")
val customizeMenuPatch = bytecodePatch(
    name = PATCH,
    description = "Hides menu entries you choose and moves others to the top.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_LEMUR_BROWSER)
    extendWith("extensions/lemurmenu.mpe")
    MENU_ENTRIES.forEach { it.option() }
    topOption()

    execute {
        val hidden = MENU_ENTRIES.filter { it.option.value == true }.flatMap { it.ids }
        val top = topEntries(topOption.value.orEmpty())
        if (hidden.isEmpty() && top.isEmpty()) {
            throw PatchException("$PATCH: no entry is chosen; choose at least one or leave the patch off")
        }

        // 1. Name the rows the app adds in code, once their text is set: findViewById on the row, then getLabel, setText.
        ToolbarButtonRowsFingerprint.method.apply {
            val (created, _, labelled) = ToolbarButtonRowsFingerprint.instructionMatches.map { it.index }
            val type = getInstruction<FiveRegisterInstruction>(created).registerD
            val lookup = (labelled - 1 downTo created).firstOrNull { callAt(it)?.name == "findViewById" }
                ?: throw PatchException("$PATCH: the row's text view was not found")
            val row = getInstruction<FiveRegisterInstruction>(lookup).registerC
            if (callAt(labelled + 2)?.name != "setText") throw PatchException("$PATCH: the row's text is not set after getLabel")
            requireNoBranchTargetAt(labelled + 3, PATCH)
            addInstructionChecked(labelled + 3, "invoke-static { v$row, v$type }, $LEMUR_MENU_EDITOR->tag(Landroid/view/View;I)V")
        }

        // 2. Change the finished menu right before it shows. The method returns right after, so two registers are free.
        ShowMenuFingerprint.method.apply {
            val show = ShowMenuFingerprint.instructionMatches.last().index
            val menu = getInstruction<FiveRegisterInstruction>(show).registerC
            if (getInstruction(show + 1).opcode != Opcode.RETURN_VOID) throw PatchException("$PATCH: the menu button does more after it opens the menu")
            val (first, second) = (0..15).filter { it != menu }
            requireNoBranchTargetAt(show, PATCH)
            addInstructionsChecked(
                show,
                """
                    const-string v$first, "${hidden.joinToString(",")}"
                    const-string v$second, "${top.joinToString(",")}"
                    invoke-static { v$menu, v$first, v$second }, $LEMUR_MENU_EDITOR->customize(${DIALOG}Ljava/lang/String;Ljava/lang/String;)V
                """,
            )
        }
    }
}
