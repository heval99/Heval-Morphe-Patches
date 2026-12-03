package app.template.patches.truecaller.misc.verification

import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.smali.ExternalLabel
import app.template.patches.shared.addInstructionsWithLabelsChecked
import app.template.patches.shared.hevalcontrols.HEVAL_SETTINGS_CLASS
import app.template.patches.shared.hevalcontrols.HevalFeature
import app.template.patches.shared.hevalcontrols.featurePatch
import app.template.patches.shared.requireNoBranchTargetAt
import app.template.patches.truecaller.controls.TruecallerControlsCategory
import app.template.patches.truecaller.controls.truecallerControls
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val FEATURE = "truecaller.use_sms_verification"

@Suppress("unused")
val useSmsVerificationPatch = truecallerControls.featurePatch(
    HevalFeature(
        id = FEATURE,
        name = "Use SMS for verification codes",
        description = "Reads the verification code from SMS. Verification can still fail on patched apps.",
        category = TruecallerControlsCategory.PRIVACY,
        default = false,
        restartRequired = true,
    ),
) {
    OtpSmsApiSelectionFingerprint.method.apply {
        val instructions = implementation!!.instructions.toList()
        val googleReads = instructions.withIndex().filter { (_, instruction) ->
            val field = (instruction as? ReferenceInstruction)?.reference as? FieldReference
            instruction.opcode == Opcode.SGET_OBJECT && field?.definingClass == OTP_SMS_API && field.name == "GOOGLE"
        }
        if (googleReads.size != 1) {
            throw PatchException("$definingClass.$name reads OtpSmsApi.GOOGLE ${googleReads.size} times, expected 1")
        }
        // The selection branch loads GOOGLE to compare the configured value with it. Load SMS
        // there instead and return it while the feature is enabled. The branch's earlier
        // instructions only read the configured value; nothing else in the method changes.
        val (index, instruction) = googleReads.single()
        val register = (instruction as OneRegisterInstruction).registerA
        requireNoBranchTargetAt(index, "SMS verification selection")
        // The original SGET_OBJECT overwrites this register on the stock path, even if
        // it is a reused parameter; the enabled path returns immediately.
        addInstructionsWithLabelsChecked(
            index,
            """
                const-string v$register, "$FEATURE"
                invoke-static/range {v$register .. v$register}, $HEVAL_SETTINGS_CLASS->isEnabled(Ljava/lang/String;)Z
                move-result v$register
                if-eqz v$register, :stock_sms
                sget-object v$register, $OTP_SMS_API->SMS:$OTP_SMS_API
                return-object v$register
            """,
            ExternalLabel("stock_sms", getInstruction(index)),
        )
    }
}
