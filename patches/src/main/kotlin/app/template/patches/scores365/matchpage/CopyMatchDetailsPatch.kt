package app.template.patches.scores365.matchpage

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.template.patches.scores365.controls.SCORES365_EXTENSION
import app.template.patches.scores365.controls.Scores365ControlsCategory
import app.template.patches.scores365.controls.scores365Controls
import app.template.patches.scores365.model.ModelMembers
import app.template.patches.scores365.model.callsMethod
import app.template.patches.scores365.model.modelMethod
import app.template.patches.scores365.model.nameModelMembers
import app.template.patches.shared.Constants.COMPATIBILITY_365SCORES
import app.template.patches.shared.addInstructionsChecked
import app.template.patches.shared.addInstructionsWithLabelsChecked
import app.template.patches.shared.hevalcontrols.HevalFeature
import app.template.patches.shared.requireNoBranchTargetAt
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal const val SCORES365_MATCH_COPY = "Lapp/template/extension/scores365/MatchCopy;"
internal const val COPY_HELPER = "morpheCopyMatch"
private const val GAME = "Lcom/scores365/entitys/GameObj;"
private const val COMPETITION = "Lcom/scores365/entitys/CompetitionObj;"
private const val VIEW_GROUP = "Landroid/view/ViewGroup;"

internal val COPY_MATCH = HevalFeature(
    id = "scores365.copy_match",
    name = "Copy match details",
    description = "Adds a button to the top of match pages that copies the teams, score, date and link.",
    category = Scores365ControlsCategory.MATCH_PAGE,
    default = false,
    keywords = "share text clipboard",
)

/**
 * Shows the follow bell for a match that is not finished and takes it away otherwise (15.0.4:
 * GameCenterBaseActivity.W0). The page runs it after its first build and on every update, also for finished
 * matches; the method that adds the bell (MatchToolbarFingerprint) only runs for the others. The patch checks that the
 * question it asks the match is GameObj.isFinished().
 */
internal object MatchBellFingerprint : Fingerprint(
    definingClass = GAME_CENTER,
    returnType = "V",
    parameters = listOf(),
    filters = listOf(
        methodCall(definingClass = GAME, parameters = listOf(), returnType = "Z"),
        methodCall(definingClass = VIEW_GROUP, name = "removeView"),
    ),
)

private fun Instruction.method() = (this as? ReferenceInstruction)?.reference as? MethodReference

private fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference

private val FieldReference.smali get() = "$definingClass->$name:$type"

/** The members the extension uses by reflection: one that is gone fails the patch instead of the button. */
private fun BytecodePatchContext.requireModel() {
    nameModelMembers(
        ModelMembers.GAME_ID, ModelMembers.GAME_START, ModelMembers.GAME_NOT_STARTED, ModelMembers.GAME_TEAMS, ModelMembers.GAME_SCORES,
        ModelMembers.GAME_VENUE, ModelMembers.GAME_TITLE, ModelMembers.ENTITY_NAME, ModelMembers.SCORE_NUMBER, ModelMembers.SCORE_TEXT,
    )
    val venue = classDefBy("Lcom/scores365/entitys/VenueObj;").fields
    if (venue.none { it.name == "venueName" && it.type == "Ljava/lang/String;" && AccessFlags.PUBLIC.isSet(it.accessFlags) }) {
        throw PatchException("VenueObj has no public venueName")
    }
}

// 2026-12-24, 15.0.4: the bell method has three registers and reuses them, so a new method of the page reads the
// current match, its competition and the toolbar group and hands them to MatchCopy. It runs at the start, and once
// more after the bell was added, because adding the bell empties the group first.
@Suppress("unused")
val copyMatchDetails365Patch = bytecodePatch(
    name = "Copy match details",
    description = "Adds a button to match pages that copies the match as text.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_365SCORES)

    dependsOn(scores365Controls.patch)

    extendWith(SCORES365_EXTENSION)

    execute {
        requireModel()
        val bell = MatchBellFingerprint.method
        val where = "${bell.definingClass}->${bell.name}"
        val code = bell.instructions.toList()
        val finished = modelMethod(ModelMembers.GAME_FINISHED)
        if (code.none { it.callsMethod(finished) }) throw PatchException("$where does not ask whether the match is finished")

        // The page's view model and its current match: the first two reads.
        val model = code[0].field() ?: throw PatchException("$where does not start with a field read")
        val game = code[1].field() ?: throw PatchException("$where does not start with two field reads")
        if (code[0].opcode != Opcode.IGET_OBJECT || code[1].opcode != Opcode.IGET_OBJECT ||
            model.definingClass != GAME_CENTER || game.definingClass != model.type || game.type != GAME
        ) {
            throw PatchException("$where does not start with the page's current match")
        }
        val competition = classDefBy(model.type).fields.singleOrNull {
            it.type == COMPETITION && AccessFlags.PUBLIC.isSet(it.accessFlags) && !AccessFlags.STATIC.isSet(it.accessFlags)
        } ?: throw PatchException("${model.type} has no single competition")

        // The toolbar group: what the bell is added to.
        val added = code.indices.singleOrNull { index ->
            code[index].method()?.let { it.definingClass == GAME_CENTER && it.parameterTypes.map(CharSequence::toString) == listOf(VIEW_GROUP) } == true
        } ?: throw PatchException("$where does not add the bell once")
        val binding = code[added - 2].field() ?: throw PatchException("$where: the toolbar is not read before the bell is added")
        val group = code[added - 1].field() ?: throw PatchException("$where: the toolbar group is not read before the bell is added")
        if (binding.definingClass != GAME_CENTER || group.definingClass != binding.type || code[added + 1].opcode != Opcode.RETURN_VOID) {
            throw PatchException("$where: the bell's toolbar group is not read right before the bell is added")
        }

        mutableClassDefBy(GAME_CENTER).methods.add(
            ImmutableMethod(
                GAME_CENTER, COPY_HELPER, listOf(ImmutableMethodParameter(GAME_CENTER, null, null)), "V",
                AccessFlags.PRIVATE.value or AccessFlags.STATIC.value or AccessFlags.SYNTHETIC.value,
                null, null, MutableMethodImplementation(5),
            ).toMutable().apply {
                addInstructionsWithLabelsChecked(
                    0,
                    """
                        iget-object v0, p0, ${model.smali}
                        if-eqz v0, :done
                        iget-object v1, v0, ${game.smali}
                        iget-object v2, v0, ${model.type}->${competition.name}:$COMPETITION
                        iget-object v3, p0, ${binding.smali}
                        if-eqz v3, :done
                        iget-object v3, v3, ${group.smali}
                        invoke-static { v3, v1, v2 }, $SCORES365_MATCH_COPY->update(${VIEW_GROUP}Ljava/lang/Object;Ljava/lang/Object;)V
                        :done
                        return-void
                    """,
                )
            },
        )
        val call = "invoke-static { p0 }, $GAME_CENTER->$COPY_HELPER($GAME_CENTER)V"
        bell.requireNoBranchTargetAt(added + 1, COPY_MATCH.name)
        bell.requireNoBranchTargetAt(0, COPY_MATCH.name)
        bell.addInstructionsChecked(added + 1, call)
        bell.addInstructionsChecked(0, call)

        scores365Controls.register(COPY_MATCH)
    }
}
