package app.template.patches.shazam.layout

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.template.patches.shared.Constants.COMPATIBILITY_SHAZAM
import app.template.patches.shared.addInstructionsAtControlFlowLabelChecked
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

// SharedPreferences key the card use case reads (and the card's close button writes), so the use
// case is found by it whatever R8 names its class.
private const val UPSELL_DISMISSED_KEY = "my_shazam_am_upsell_dismissed"

/**
 * The Library tab asks one use case for the Apple Music card. It returns the card when Apple Music
 * is not connected and the card was not closed in the last 365 days, otherwise null. Both callers
 * (the Recent Shazams row and its item provider) already handle null by putting the latest Shazam
 * first, as after the card's close button. The use case now returns null where it would build the
 * card.
 */
@Suppress("unused")
val hidePromotionsPatch = bytecodePatch(
    name = "Hide promotions",
    description = "Hides the Apple Music trial card in the library.",
) {
    compatibleWith(COMPATIBILITY_SHAZAM)

    execute {
        val cardType = AppleMusicUpsellCardItemToStringFingerprint.classDef.type

        // The only place that builds the card: new-instance of its class, in a class that reads the
        // dismissed key. Exactly one, or the patch fails rather than report Applied for nothing.
        val sites = classDefByStrings(UPSELL_DISMISSED_KEY).flatMap { classDef ->
            classDef.methods.mapNotNull { method ->
                val index = method.implementation?.instructions?.indexOfFirst { instruction ->
                    instruction.opcode == Opcode.NEW_INSTANCE &&
                        ((instruction as ReferenceInstruction).reference as TypeReference).type == cardType
                } ?: -1
                if (index < 0) null else Triple(classDef, method, index)
            }
        }
        val (classDef, method, index) = sites.singleOrNull() ?: throw PatchException(
            "Hide promotions: expected one method building $cardType next to \"$UPSELL_DISMISSED_KEY\", found ${sites.size}",
        )
        if (!method.returnType.startsWith("L")) {
            throw PatchException("Hide promotions: the method building $cardType returns ${method.returnType}, not an object")
        }

        val mutableMethod = mutableClassDefBy(classDef).methods.single {
            it.name == method.name && it.parameterTypes == method.parameterTypes && it.returnType == method.returnType
        }
        // The new-instance register is free at this point: it is about to receive the card.
        val register = (mutableMethod.implementation!!.instructions[index] as OneRegisterInstruction).registerA
        mutableMethod.addInstructionsAtControlFlowLabelChecked(
            index,
            """
                const/16 v$register, 0x0
                return-object v$register
            """.trimIndent(),
        )
    }
}
