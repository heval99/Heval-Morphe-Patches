package app.template.patches.truecaller.layout

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.template.patches.shared.addInstructionsChecked
import app.template.patches.shared.hevalcontrols.HevalFeature
import app.template.patches.shared.hevalcontrols.featurePatch
import app.template.patches.truecaller.controls.TruecallerControlsCategory
import app.template.patches.truecaller.controls.truecallerControls
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val CARDS_CLASS = "Lapp/template/extension/truecaller/CallCards;"
private const val FUNCTION0 = "Lkotlin/jvm/functions/Function0;"
private const val FUNCTION1 = "Lkotlin/jvm/functions/Function1;"

private fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
private fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
private fun MethodReference.id() = "$definingClass->$name(${types().joinToString("")})$returnType"

// The round call (or other action) button at the end of a row, tagged "primary_action".
internal object PrimaryActionFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("I", "I", "J", "L", "L", FUNCTION0),
    strings = listOf("primary_action"),
)

// RoundedCornerShape keeps its name in toString.
internal object RoundedCornerShapeFingerprint : Fingerprint(
    name = "toString",
    returnType = "Ljava/lang/String;",
    parameters = listOf(),
    strings = listOf("RoundedCornerShape(topStart = "),
)

// Modifier.padding(horizontal, vertical): the only (Modifier, Float, Float) function that creates a
// padding element, whose constructor takes four floats and the inspector lambda.
internal object PaddingFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    returnType = "L",
    parameters = listOf("L", "F", "F"),
    custom = { method, _ ->
        method.returnType == method.parameterTypes.first().toString() &&
            method.implementation?.instructions?.any {
                val call = it.call()
                call?.name == "<init>" && call.types() == listOf("F", "F", "F", "F", FUNCTION1)
            } == true
    },
)

@Suppress("unused")
val callLogCardsPatch = truecallerControls.featurePatch(
    // CallCards.FEATURE must match the id.
    HevalFeature(
        id = "truecaller.call_log_cards",
        name = "Call log cards",
        description = "Shows each call in the call log as a flat rounded card.",
        category = TruecallerControlsCategory.CALL_LOG,
        restartRequired = true,
        default = false,
    ),
) {
    val padding = PaddingFingerprint.method
    val modifier = padding.returnType
    val shape = RoundedCornerShapeFingerprint.classDef.type

    val actionButton = PrimaryActionFingerprint.method.let { MethodKey(it.definingClass, it.name) }
    // One pass collects the static factory of the shape and, for each class, what the two passes below need.
    val shapeFactories = mutableListOf<String>()
    val actions = mutableSetOf<String>()
    classDefForEach { classDef ->
        classDef.methods.forEach { method ->
            val types = method.parameterTypes.map(CharSequence::toString)
            if (method.returnType == shape && types == listOf("F") && AccessFlags.STATIC.isSet(method.accessFlags)) {
                shapeFactories += "${classDef.type}->${method.name}(F)$shape"
            }
            // The row's action composable: (action, onClick, modifier, composer, changed).
            if (types.size == 5 && types[1] == FUNCTION0 && types[2] == modifier && types[4] == "I" &&
                method.implementation?.instructions?.any { it.call()?.let { c -> MethodKey(c.definingClass, c.name) } == actionButton } == true
            ) {
                actions += "${classDef.type}->${method.name}(${types.joinToString("")})V"
            }
        }
    }
    val shapeFactory = shapeFactories.singleOrNull()
        ?: throw PatchException("expected one RoundedCornerShape(Dp) function, found $shapeFactories")

    // The call log row: the only lambda that draws a row action and paints a background colour.
    fun Instruction.isBackground(): Boolean {
        val call = call() ?: return false
        val types = call.types()
        return opcode == Opcode.INVOKE_STATIC && call.returnType == modifier && types.size == 3 &&
            types[0] == modifier && types[1] == "J" && types[2].startsWith("L")
    }
    val rows = mutableListOf<Pair<String, String>>()
    classDefForEach { classDef ->
        classDef.methods.forEach { method ->
            val insns = method.implementation?.instructions ?: return@forEach
            if (insns.any { it.call()?.id() in actions } && insns.any { it.isBackground() }) rows += classDef.type to method.name
        }
    }
    val (rowClass, rowMethod) = rows.singleOrNull()
        ?: throw PatchException("expected one call log row with an action and a background, found $rows")
    val row = mutableClassDefBy(rowClass).methods.single { method ->
        method.name == rowMethod && method.implementation?.instructions?.any { it.isBackground() } == true
    }
    val index = row.instructions.toList().withIndex().filter { it.value.isBackground() }.singleOrNull()?.index
        ?: throw PatchException("$rowClass->$rowMethod does not paint exactly one background")

    val cards = mutableClassDefBy(CARDS_CLASS)
    cards.methods.single { it.name == "inset" }.addInstructionsChecked(
        0,
        """
            check-cast p0, $modifier
            invoke-static { p0, p1, p2 }, ${padding.definingClass}->${padding.name}(${modifier}FF)$modifier
            move-result-object p0
            return-object p0
        """,
    )
    cards.methods.single { it.name == "rounded" }.addInstructionsChecked(
        0,
        """
            invoke-static { p0 }, $shapeFactory
            move-result-object p0
            return-object p0
        """,
    )

    // background(vC, vD..vE, vF): the registers hold only this call's arguments.
    val background = row.instructions[index] as FiveRegisterInstruction
    val shapeType = row.instructions[index].call()!!.types()[2]
    val (m, c, s) = Triple(background.registerC, background.registerD, background.registerF)
    row.addInstructionsChecked(
        index,
        """
            invoke-static { v$m }, $CARDS_CLASS->modifier(Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object v$m
            check-cast v$m, $modifier
            invoke-static { v$c, v${c + 1} }, $CARDS_CLASS->colour(J)J
            move-result-wide v$c
            invoke-static { v$s }, $CARDS_CLASS->shape(Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object v$s
            check-cast v$s, $shapeType
        """,
    )
}

private data class MethodKey(val type: String, val name: String)
