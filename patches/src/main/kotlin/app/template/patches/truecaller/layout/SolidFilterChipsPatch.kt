package app.template.patches.truecaller.layout

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.template.patches.shared.addInstructionsChecked
import app.template.patches.shared.hevalcontrols.HevalFeature
import app.template.patches.shared.hevalcontrols.featurePatch
import app.template.patches.truecaller.controls.TruecallerControlsCategory
import app.template.patches.truecaller.controls.truecallerControls
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val CHIPS_CLASS = "Lapp/template/extension/truecaller/FilterChips;"

// ChipColors(fill, selectedFill, border, selectedIcon, text, selectedText, Color?, Color?).
private fun Instruction.createsChipColours(): Boolean {
    if (opcode != Opcode.INVOKE_DIRECT_RANGE) return false
    val call = (this as ReferenceInstruction).reference as? MethodReference ?: return false
    val types = call.parameterTypes.map(CharSequence::toString)
    return call.name == "<init>" && types.size == 8 && types.take(6).all { it == "J" } && types.drop(6).all { it.startsWith("L") }
}

// The filter chip composable (c580.x in 26.49.9, an R8 name): FilterChip(tag, modifier, text, icons,
// trailing, selected, onClick, composer, changed, default). It reads the theme's colours into one
// register range, creates ChipColors from it and draws from the same registers.
internal object FilterChipFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(
        "Ljava/lang/String;", "L", "Ljava/lang/String;", "L", "L", "Z", "Lkotlin/jvm/functions/Function1;", "L", "I", "I",
    ),
    custom = { method, _ -> method.implementation?.instructions?.any { it.createsChipColours() } == true },
)

@Suppress("unused")
val solidFilterChipsPatch = truecallerControls.featurePatch(
    // FilterChips.FEATURE must match the id.
    HevalFeature(
        id = "truecaller.solid_filter_chips",
        name = "Solid filter chips",
        description = "Makes the selected filter chip solid black or white instead of a colour tint.",
        category = TruecallerControlsCategory.TABS,
        restartRequired = true,
        default = false,
    ),
) {
    classDefBy(CHIPS_CLASS)

    val chip = FilterChipFingerprint.method
    val calls = chip.instructions.toList().withIndex().filter { it.value.createsChipColours() }
    val (index, call) = calls.singleOrNull()
        ?: throw PatchException("The filter chip creates its colours ${calls.size} times, expected once")
    val first = (call as RegisterRangeInstruction).startRegister + 1 // after the new object
    val colours = "{ v$first .. v${first + 11} }"
    val selectedFill = first + 2
    val selectedIcon = first + 6
    val selectedText = first + 10
    // The ink is read before the fill changes; both replace only the selected chip's registers.
    chip.addInstructionsChecked(
        index,
        """
            invoke-static/range $colours, $CHIPS_CLASS->selectedInk(JJJJJJ)J
            move-result-wide v$selectedText
            move-wide/from16 v$selectedIcon, v$selectedText
            invoke-static/range $colours, $CHIPS_CLASS->selectedFill(JJJJJJ)J
            move-result-wide v$selectedFill
        """,
    )
}
