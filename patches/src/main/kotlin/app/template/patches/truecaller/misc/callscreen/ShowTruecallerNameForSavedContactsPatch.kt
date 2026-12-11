package app.template.patches.truecaller.misc.callscreen

import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.template.patches.shared.addInstructionsChecked
import app.template.patches.shared.hevalcontrols.HevalFeature
import app.template.patches.shared.hevalcontrols.featurePatch
import app.template.patches.truecaller.controls.TruecallerControlsCategory
import app.template.patches.truecaller.controls.truecallerControls
import app.template.patches.truecaller.shared.toStringFields
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22x
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val FEATURE = "truecaller.show_alt_name_saved_contacts"
private const val SHOW_ALT_NAME = "Lapp/template/extension/truecaller/ShowAltName;"
private const val W69 = "Lw69;"
private const val XU4 = "Lxu4;"
private const val GWN = "Lgwn;"
private const val STRING = "Ljava/lang/String;"
private val PHONEBOOK_PARAMETERS = listOf(XU4, STRING, STRING, "Z", "Z", GWN)
private val W69_PARAMETERS = listOf(XU4, STRING, STRING, "Z", STRING, "Z", "Ljava/lang/Integer;", "I", "Z")

/**
 * Issue #208: show the Truecaller name under a saved contact's name on the call screen.
 *
 * The call UI's caller-info model (CallUICallerInfo) keeps the Truecaller name as altName, but the
 * phonebook-contact model is built with a null altName, so the call screen shows only the saved
 * name. The patch adds a constructor that carries the altName into the base model's altName slot
 * and makes the phonebook factory use it, with the name passed through the extension helper so the
 * switch (and the blank/same-name checks) decide at runtime. The caller-info block shows the number,
 * then the altName, then the name. The b680.e composable is also used by a details view, so the
 * altName may appear wherever that composable shows the same model; this is not separately tested.
 * The caller-ID popup and the call log use other paths.
 */
@Suppress("unused")
val showTruecallerNameForSavedContactsPatch = truecallerControls.featurePatch(
    HevalFeature(
        id = FEATURE,
        name = "Show Truecaller name for saved contacts",
        description = "Shows the Truecaller name alongside your saved contact's name on the call screen.",
        category = TruecallerControlsCategory.CALL_SCREEN,
        default = false,
    ),
    default = false,
) {
    // 1. The call UI's caller-info model: its toString names the altName and profileName fields.
    val infoClass = CallerInfoToStringFingerprint.classDef
    val infoFields = toStringFields(CallerInfoToStringFingerprint.method, infoClass.type)
    val altName = infoFields.single(infoClass.type, "altName", STRING)
    val profileName = infoFields.single(infoClass.type, "profileName", STRING)

    // 2. The phonebook-contact factory and the one call that builds the model.
    val factory = PhoneBookContactFactoryFingerprint.method
    val factoryLabel = "${factory.definingClass}->${factory.name}(${factory.parameterTypes.joinToString("")})${factory.returnType}"
    val instructions = factory.instructions.toList()
    val calls = instructions.withIndex().filter { (_, instruction) -> instruction.isPhonebookConstructor() }
    val (callIndex, callInstruction) = calls.singleOrNull()
        ?: throw PatchException("$factoryLabel builds the phonebook-contact model ${calls.size} times, expected once")
    val constructorRef = (callInstruction as ReferenceInstruction).reference as MethodReference
    val contactClass = mutableClassDefBy(constructorRef.definingClass)
    if (contactClass.superclass != W69) {
        throw PatchException("${contactClass.type} extends ${contactClass.superclass}, not $W69")
    }

    // The model is built from five reads of the same caller-info object; use that register.
    if (callIndex < 5) throw PatchException("$factoryLabel has no room for the caller-info reads before the model")
    val reads = instructions.subList(callIndex - 5, callIndex)
    val expectedReads = listOf("c" to STRING, "b" to STRING, "n" to "Z", "s" to "Z", "t" to GWN)
    val infoRegisters = expectedReads.mapIndexed { index, (name, type) ->
        val read = reads.getOrNull(index)
            ?: throw PatchException("$factoryLabel: no ${infoClass.type}.$name read before the phonebook model")
        val field = (read as? ReferenceInstruction)?.reference as? FieldReference
        if (field?.definingClass != infoClass.type || field.name != name || field.type != type) {
            throw PatchException("$factoryLabel: the phonebook model is not built from ${infoClass.type}.$name ($type)")
        }
        (read as TwoRegisterInstruction).registerB
    }.toSet()
    val infoRegister = infoRegisters.singleOrNull()
        ?: throw PatchException("$factoryLabel: the phonebook model fields come from more than one object")

    // 3. The stock constructor clears the base class's altName slot. Copy it, keep every other
    //    instruction, and pass the new 7th parameter (p7) there instead.
    val stockConstructor = contactClass.methods.singleOrNull {
        it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == PHONEBOOK_PARAMETERS
    } ?: throw PatchException("${contactClass.type} has no (${PHONEBOOK_PARAMETERS.joinToString("")}) constructor")
    val stockLabel = "${contactClass.type}.<init>(${PHONEBOOK_PARAMETERS.joinToString("")})"
    val stockInstructions = stockConstructor.instructions.toList()
    val superCalls = stockInstructions.withIndex().filter { (_, instruction) -> instruction.isBaseConstructor() }
    val (superIndex, superInstruction) = superCalls.singleOrNull()
        ?: throw PatchException("$stockLabel calls $W69.<init> ${superCalls.size} times, expected once")
    val superRef = (superInstruction as ReferenceInstruction).reference as MethodReference
    if (superRef.parameterTypes.map(CharSequence::toString) != W69_PARAMETERS) {
        throw PatchException("$stockLabel calls $superRef")
    }
    val superRange = superInstruction as RegisterRangeInstruction
    // this + xu4 + String + String + Z = five registers before the altName; the slot is
    // start + 5 (the 5th argument, index 4).
    val altNameSlot = superRange.startRegister + 5
    val altNameWrites = stockInstructions.subList(0, superIndex).withIndex().filter { (_, instruction) ->
        instruction.writes(altNameSlot)
    }
    val (writeIndex, write) = altNameWrites.lastOrNull()
        ?: throw PatchException("$stockLabel never writes the altName slot v$altNameSlot")
    if (write.opcode != Opcode.CONST_4 || (write as NarrowLiteralInstruction).narrowLiteral != 0) {
        throw PatchException("$stockLabel writes the altName slot v$altNameSlot with ${write.opcode}, not null")
    }
    if (stockConstructor.implementation!!.tryBlocks.any()) {
        throw PatchException("$stockLabel has try blocks")
    }

    val stockRegisterCount = stockConstructor.implementation!!.registerCount
    val newParameterRegister = stockRegisterCount
    val copied = MutableMethodImplementation(stockConstructor.implementation!!)
    val newImplementation = MutableMethodImplementation(stockRegisterCount + 1)
    copied.instructions.forEach { newImplementation.addInstruction(it) }
    val copiedWrite = newImplementation.instructions.getOrNull(writeIndex)
    if (copiedWrite?.opcode != Opcode.CONST_4 || (copiedWrite as OneRegisterInstruction).registerA != altNameSlot) {
        throw PatchException("$stockLabel: the copied altName write moved")
    }
    newImplementation.replaceInstruction(
        writeIndex,
        BuilderInstruction22x(Opcode.MOVE_OBJECT_FROM16, altNameSlot, newParameterRegister),
    )

    val newParameters = PHONEBOOK_PARAMETERS + STRING
    contactClass.methods.add(
        ImmutableMethod(
            contactClass.type,
            "<init>",
            newParameters.map { ImmutableMethodParameter(it, null, null) },
            "V",
            stockConstructor.accessFlags,
            null,
            null,
            newImplementation,
        ).toMutable(),
    )

    // 4. At the factory, ask the extension for the altName and build the model with it.
    factory.addInstructionsChecked(
        callIndex,
        """
            iget-object v11, v$infoRegister, ${altName.smali()}
            iget-object v12, v$infoRegister, ${profileName.smali()}
            invoke-static {v11, v12}, $SHOW_ALT_NAME->altName($STRING$STRING)$STRING
            move-result-object v11
            invoke-direct/range {v4 .. v11}, ${contactClass.type}-><init>(${newParameters.joinToString("")})V
        """.trimIndent(),
    )
    factory.implementation!!.removeInstruction(callIndex + 5)
}

private fun Instruction.isPhonebookConstructor(): Boolean {
    val call = (this as? ReferenceInstruction)?.reference as? MethodReference ?: return false
    return (opcode == Opcode.INVOKE_DIRECT || opcode == Opcode.INVOKE_DIRECT_RANGE) &&
        call.name == "<init>" && call.parameterTypes.map(CharSequence::toString) == PHONEBOOK_PARAMETERS
}

private fun Instruction.isBaseConstructor(): Boolean {
    val call = (this as? ReferenceInstruction)?.reference as? MethodReference ?: return false
    return (opcode == Opcode.INVOKE_DIRECT || opcode == Opcode.INVOKE_DIRECT_RANGE) &&
        call.definingClass == W69 && call.name == "<init>" &&
        call.parameterTypes.map(CharSequence::toString) == W69_PARAMETERS
}

private fun Instruction.writes(register: Int): Boolean {
    if (!opcode.setsRegister()) return false
    val written = (this as? OneRegisterInstruction)?.registerA ?: return false
    return written == register || (opcode.setsWideRegister() && written + 1 == register)
}

private fun FieldReference.smali() = "$definingClass->$name:$type"

private fun List<Pair<String, FieldReference>>.single(owner: String, name: String, type: String): FieldReference {
    val fields = filter { it.first == name }.map { it.second }.distinctBy { it.smali() }
    val field = fields.singleOrNull() ?: throw PatchException("$owner.toString prints $name from fields ${fields.map { it.name }}")
    if (field.type != type) throw PatchException("$owner.$name (${field.name}) has type ${field.type}, expected $type")
    return field
}
