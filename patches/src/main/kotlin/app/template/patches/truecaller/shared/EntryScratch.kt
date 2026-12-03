package app.template.patches.truecaller.shared

import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.template.patches.shared.addInstructionsChecked
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation

/**
 * Gives an entry gate a scratch local even in a method whose registers are all parameters.
 * Keep the original instruction register numbers, branches, try blocks and debug items. With
 * one extra register, incoming parameters move up by one; the stock path copies them down in
 * ascending order before executing the original instructions. The gate goes before the copies,
 * so its scratch v0 is dead on both paths. Constructors use value helpers instead.
 */
internal fun BytecodePatchContext.withEntryScratch(method: MutableMethod): MutableMethod {
    val code = method.implementation ?: throw PatchException("$method has no implementation")
    val types = buildList {
        if (!AccessFlags.STATIC.isSet(method.accessFlags)) add(method.definingClass)
        addAll(method.parameterTypes.map(CharSequence::toString))
    }
    val words = types.sumOf { if (it == "J" || it == "D") 2 else 1 }
    if (code.registerCount > words) return method
    if (code.registerCount != words || method.name == "<init>" || method.name == "<clinit>") {
        throw PatchException("$method cannot allocate an entry scratch register")
    }
    val expanded = ImmutableMethod(
        method.definingClass, method.name, method.parameters, method.returnType, method.accessFlags,
        method.annotations, method.hiddenApiRestrictions,
        ImmutableMethodImplementation(words + 1, code.instructions, code.tryBlocks, code.debugItems),
    ).toMutable()
    var register = 0
    val moves = types.joinToString("\n") { type ->
        val wide = type == "J" || type == "D"
        val opcode = when {
            wide -> "move-wide/16"
            type.startsWith("L") || type.startsWith("[") -> "move-object/16"
            else -> "move/16"
        }
        val move = "$opcode v$register, v${register + 1}"
        register += if (wide) 2 else 1
        move
    }
    if (moves.isNotEmpty()) expanded.addInstructionsChecked(0, moves)
    val owner = mutableClassDefBy(method.definingClass)
    if (!owner.methods.remove(method)) throw PatchException("$method is not in its mutable class")
    owner.methods.add(expanded)
    return expanded
}
