package app.template.patches.truecaller.layout.navigation

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.template.patches.truecaller.layout.BOTTOM_BAR_VIEW
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val TRUECALLER_INIT = "Lcom/truecaller/ui/TruecallerInit;"

// TruecallerInit.onCreate (kept class and method): it inflates the main screen binding, calls
// setContentView(View) with its root, then stores the bottom bar builder (the class of
// BottomBarTabsFingerprint, sr6 in 26.48.7) in the BottomBarView (kept type, R8-named field). The
// setContentView call is matched without its defining class, since R8 may name any superclass in it.
internal object MainScreenBottomBarFingerprint : Fingerprint(
    definingClass = TRUECALLER_INIT,
    name = "onCreate",
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;"),
    filters = listOf(
        methodCall(name = "setContentView", parameters = listOf("Landroid/view/View;"), returnType = "V"),
        fieldAccess(opcode = Opcode.IPUT_OBJECT, definingClass = BOTTOM_BAR_VIEW),
    ),
)

/** Compose's `Modifier.shadow(elevation, shape, ambientColor, spotColor)` with its defaults mask. */
internal fun Instruction.isShadowModifier(): Boolean {
    if (opcode != Opcode.INVOKE_STATIC_RANGE) return false
    val call = (this as ReferenceInstruction).reference as? MethodReference ?: return false
    val types = call.parameterTypes.map(CharSequence::toString)
    return types.size == 6 && types[0] == call.returnType && types[1] == "F" && types[2].startsWith("L") &&
        types.drop(3) == listOf("J", "J", "I")
}

// The Calls screen's header composable (ju9.g in 26.49.9, R8 names). It hands its search bar slot a
// modifier with the only shadow in the method.
internal object CallLogHeaderFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(
        "Z", "Z", "Z", "F", "L", "Lkotlin/jvm/functions/Function1;", "Lkotlin/jvm/functions/Function0;",
        "Lkotlin/jvm/functions/Function0;", "Lkotlin/jvm/functions/Function0;", "L", "L", "I",
    ),
    custom = { method, _ -> method.implementation?.instructions?.count { it.isShadowModifier() } == 1 },
)
