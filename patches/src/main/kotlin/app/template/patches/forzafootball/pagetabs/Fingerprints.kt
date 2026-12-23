package app.template.patches.forzafootball.pagetabs

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

// R8 renamed the classes and methods, but kept the names of the tab enums' constants.

/** The enum constant (`T.X` of type `T`) this instruction loads. */
internal fun Instruction.enumConstant(): FieldReference? = if (opcode != Opcode.SGET_OBJECT) null else
    ((this as ReferenceInstruction).reference as? FieldReference)?.takeIf { it.definingClass == it.type }

internal fun Instruction.methodRef() = (this as? ReferenceInstruction)?.reference as? MethodReference

/** The one enum outside [method]'s own class of which it loads every constant in [names]. */
internal fun enumWithConstants(method: Method, names: Set<String>): String? =
    method.implementation?.instructions?.toList().orEmpty().mapNotNull { it.enumConstant() }
        .filter { it.definingClass != method.definingClass && it.name in names }
        .groupBy({ it.definingClass }, { it.name })
        .filterValues { it.toSet() == names }.keys.singleOrNull()

internal val MATCH_TABS = setOf("Stats", "Tables", "Knockout", "MatchInfo", "Odds", "Videos", "Lineup")
internal val TOURNAMENT_FILTERED_TABS = setOf("Odds", "Playoff")

// The match page (7.0.1: e84.g): the only composable that loads every match tab; it adds one tab entry
// per tab to a list. The enum switch maps (<clinit>) load them too.
internal object MatchTabsFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    returnType = "V",
    custom = { method, _ -> method.name != "<clinit>" && enumWithConstants(method, MATCH_TABS) != null },
)

// The tournament page's tab list (7.0.1: vn2.invoke, one case of a merged lambda): every tab, without
// Odds when betting is off and without Playoff when there is no bracket.
internal object TournamentTabsFingerprint : Fingerprint(
    name = "invoke",
    returnType = "Ljava/lang/Object;",
    parameters = emptyList(),
    custom = { method, _ ->
        enumWithConstants(method, TOURNAMENT_FILTERED_TABS)?.let { type ->
            method.implementation!!.instructions.count { it.isEntriesOf(type) } == 1
        } == true
    },
)

internal fun Instruction.isEntriesOf(type: String) = opcode == Opcode.INVOKE_STATIC &&
    methodRef()?.let { it.definingClass == type && it.name == "getEntries" && it.parameterTypes.isEmpty() } == true
