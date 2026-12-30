package app.template.patches.truecaller.layout.theme

import app.morphe.patcher.Fingerprint
import app.template.patches.shared.addInstructionsChecked
import app.template.patches.shared.hevalcontrols.HevalPageFeature
import app.template.patches.shared.hevalcontrols.featurePatch
import app.template.patches.truecaller.controls.TruecallerControlsCategory
import app.template.patches.truecaller.controls.truecallerControls
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

internal const val THEME_COLOUR_CLASS = "Lapp/template/extension/truecaller/theme/ThemeColour;"
internal const val THEME_COLOUR_PAGE_CLASS = "app.template.extension.truecaller.theme.ThemeColourPage"

// Truecaller's Application class (named in the manifest, so never renamed).
internal object TruecallerAppCreateFingerprint : Fingerprint(
    definingClass = "Lcom/truecaller/TruecallerApp;",
    name = "onCreate",
    returnType = "V",
    parameters = listOf(),
)

private fun hasOpcodes(actual: Iterable<Opcode>?, vararg expected: Opcode) = actual?.toList() == expected.toList()

// Compose's Color(Int) and Color(Long) factories (bc30.e and bc30.g in 26.49.9, R8 names): nothing but
// the value shifted into the upper half of the long, and two unused reads of ColorSpaces and Color.
internal object ComposeColorIntFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    returnType = "J",
    parameters = listOf("I"),
    custom = { method, _ ->
        hasOpcodes(
            method.implementation?.instructions?.map { it.opcode },
            Opcode.INT_TO_LONG, Opcode.SGET_OBJECT, Opcode.CONST_16, Opcode.SHL_LONG_2ADDR, Opcode.SGET, Opcode.RETURN_WIDE,
        )
    },
)

internal object ComposeColorLongFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    returnType = "J",
    parameters = listOf("J"),
    custom = { method, _ ->
        hasOpcodes(
            method.implementation?.instructions?.map { it.opcode },
            Opcode.CONST_16, Opcode.SHL_LONG_2ADDR, Opcode.SGET_OBJECT, Opcode.SGET, Opcode.RETURN_WIDE,
        )
    },
)

internal val THEME_COLOUR_PAGE = HevalPageFeature(
    id = "truecaller.theme_colour_page",
    name = "Theme colour",
    description = "Changes Truecaller's blue to a colour you pick.",
    category = TruecallerControlsCategory.TABS,
    page = THEME_COLOUR_PAGE_CLASS,
    icon = "sliders",
    keywords = "accent color palette blue",
)

// Selected by default and stock until a colour is picked: ThemeColour.map returns its argument then.
@Suppress("unused")
val themeColourPatch = truecallerControls.featurePatch(THEME_COLOUR_PAGE, default = true) {
    classDefBy(THEME_COLOUR_CLASS)
    classDefBy("L${THEME_COLOUR_PAGE_CLASS.replace('.', '/')};")

    // Before anything of the app reads a colour; the Patch settings provider has already started.
    TruecallerAppCreateFingerprint.method.addInstructionsChecked(
        0,
        "invoke-static/range {p0 .. p0}, $THEME_COLOUR_CLASS->install(Landroid/app/Application;)V",
    )
    ComposeColorIntFingerprint.method.addInstructionsChecked(
        0,
        """
            invoke-static { p0 }, $THEME_COLOUR_CLASS->map(I)I
            move-result p0
        """,
    )
    ComposeColorLongFingerprint.method.addInstructionsChecked(
        0,
        """
            invoke-static { p0, p1 }, $THEME_COLOUR_CLASS->map(J)J
            move-result-wide p0
        """,
    )
}
