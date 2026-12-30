package app.template.patches.scores365.spoiler

import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.findFreeRegister
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import app.template.patches.scores365.matchpage.fillStub
import app.template.patches.scores365.matchpage.matchTabFilter
import app.template.patches.scores365.matchpage.refuseTabLinks
import app.template.patches.scores365.matchpage.tabEnum
import app.template.patches.scores365.model.ModelMember
import app.template.patches.scores365.model.ModelMembers
import app.template.patches.scores365.model.callsMethod
import app.template.patches.scores365.model.modelFieldType
import app.template.patches.scores365.model.modelMethod
import app.template.patches.scores365.model.modelMethodOrNull
import app.template.patches.scores365.model.mutableModelMethod
import app.template.patches.shared.addInstructionsChecked
import app.template.patches.shared.addInstructionsWithLabelsChecked
import app.template.patches.shared.requireNoBranchTargetAt
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal const val SPOILER_TABS = "Lapp/template/extension/scores365/SpoilerTabs;"
internal const val SPOILER_SCORES = "Lapp/template/extension/scores365/SpoilerScores;"
internal const val SPOILER_TABLES = "Lapp/template/extension/scores365/SpoilerTables;"

private const val SCORE_OBJ = "Lcom/scores365/entitys/ScoreObj;"
private const val TABLE_OBJ = "Lcom/scores365/entitys/TableObj;"
private const val TABLE_ROW_OBJ = "Lcom/scores365/entitys/TableRowObj;"
private const val GAME_EXTENSIONS = "Lcom/scores365/entitys/extensions/GameExtensionsKt;"
private const val OBJECT = "Ljava/lang/Object;"
private const val STRING = "Ljava/lang/String;"
private const val ARRAY_LIST = "Ljava/util/ArrayList;"
private const val COMPETITION_OBJ = "Lcom/scores365/entitys/CompetitionObj;"
private const val CHAR_SEQUENCE = "Ljava/lang/CharSequence;"

/**
 * One answer of GameObj the other classes read through a static bridge in GameObj instead: the bridge asks for [member]
 * and hands the game and the answer to [hook] of [owner], which takes and returns [erased].
 */
internal class ScoreRead(val member: ModelMember, val hook: String, val erased: String = member.returns!!, val owner: String = SPOILER_SCORES) {
    val bridge = "morphe" + hook.replaceFirstChar(Char::uppercase)
}

internal val SCORE_READS = listOf(
    ScoreRead(ModelMembers.GAME_SCORES, "scores", erased = "[$OBJECT"),
    ScoreRead(ModelMembers.AGGREGATED_SCORE, "aggregatedScore"),
    ScoreRead(ModelMembers.SINGLE_SCORE, "singleScore"),
    ScoreRead(ModelMembers.SINGLE_STRING_SCORE, "singleStringScore"),
    ScoreRead(ModelMembers.WINNER, "winner"),
    ScoreRead(ModelMembers.TO_QUALIFY, "toQualify"),
    ScoreRead(ModelMembers.WIN_DESCRIPTION, "winDescription"),
    ScoreRead(ModelMembers.MAJOR_EVENTS, "majorEvents", erased = "Ljava/util/List;"),
    // What the app shows when the ones above answer nothing, or next to them.
    ScoreRead(ModelMembers.RED_CARDS, "redCards"),
    ScoreRead(ModelMembers.LATEST_NOTIFICATION, "latestNotification", erased = OBJECT),
    ScoreRead(ModelMembers.VAR_EVENTS, "varEvents"),
    ScoreRead(ModelMembers.PENALTY_SCORE, "penaltyScore"),
    ScoreRead(ModelMembers.GAME_SUMMARY, "gameSummary"),
    // What the match page header draws next to the score; the first two are in match rows too.
    ScoreRead(ModelMembers.POSSESSION, "possession"),
    ScoreRead(ModelMembers.BASEBALL_STATUS, "baseballStatus", erased = OBJECT),
    ScoreRead(ModelMembers.HOCKEY_STRENGTH, "hockeyStrength", erased = OBJECT),
    // Basketball's fouls and "BONUS", in the header only.
    ScoreRead(ModelMembers.TEAM_FOULS, "teamFouls", erased = OBJECT),
)

/** Hockey's shots: only the match page header, which is the reader of getHockeyStrength, reads them through the bridge. */
internal val HEADER_STATISTICS = ScoreRead(ModelMembers.STATISTICS, "headerStatistics", erased = "[$OBJECT")

/** The status name, which the rows with set scores write themselves; every other reader keeps the real one. */
internal val SET_ROW_STATUS = ScoreRead(ModelMembers.GAME_STATUS_NAME, "statusName")

/** The lists of GameObj the other classes read from the field, and the SpoilerScores method that gets (game, list). */
internal val SCORE_FIELDS = mapOf("extraScore" to "extraScore", "stories" to "stories")

/** The ones whose later reads in a method only run when the first one answered a list. */
internal val ASKED_ONCE = setOf("stories")

internal const val ADD_VIDEO = "$SPOILER_SCORES->addVideo($ARRAY_LIST$OBJECT)Z"
private const val ADD_TO_LIST = "$ARRAY_LIST->add($OBJECT)Z"

/** GameObj.getWinningProbabilityInsights; only the Details cards read it through the bridge. */
internal val INSIGHTS = ScoreRead(ModelMembers.WINNING_CHANCES, "insights", erased = OBJECT, owner = SPOILER_TABS)

private fun Method.parameterText() = parameterTypes.joinToString("")
private fun Instruction.fieldRef() = (this as? ReferenceInstruction)?.reference as? FieldReference

/**
 * A [ScoreRead] in this version. R8 inlines a getter of a public field and drops it (15.0.5: getToQualify and
 * getTeamFoulsObj), so its readers read the field: those reads go to the bridge too.
 */
private class FoundRead(val read: ScoreRead, val getter: Method?, val returns: String) {
    val parameters = read.member.parameters
    val bridge = "$GAME_OBJ->${read.bridge}($GAME_OBJ$parameters)$returns"
    val kind = if (returns.length == 1) "" else "-object"

    /** What the bridge asks the game in p0, into v0. */
    val question = if (getter == null) "iget$kind v0, p0, $GAME_OBJ->${read.member.field}:$returns" else """
        invoke-virtual { ${if (parameters.isEmpty()) "p0" else "p0, p1"} }, $GAME_OBJ->${getter.name}($parameters)$returns
        move-result$kind v0
    """

    fun isCall(insn: Instruction) = (insn.opcode == Opcode.INVOKE_VIRTUAL || insn.opcode == Opcode.INVOKE_VIRTUAL_RANGE) &&
        getter != null && insn.callsMethod(getter)

    fun isFieldRead(insn: Instruction) = (insn.opcode == Opcode.IGET || insn.opcode == Opcode.IGET_OBJECT) &&
        read.member.field != null && insn.fieldRef()?.let { it.definingClass == GAME_OBJ && it.name == read.member.field } == true

    fun isIn(insn: Instruction) = isCall(insn) || isFieldRead(insn)
}

private fun BytecodePatchContext.locate(read: ScoreRead): FoundRead {
    val field = read.member.field
    val getter = if (field == null) modelMethod(read.member) else modelMethodOrNull(read.member)
    if (getter == null) {
        val open = classDefBy(GAME_OBJ).fields.any {
            it.name == field && AccessFlags.PUBLIC.isSet(it.accessFlags) && !AccessFlags.STATIC.isSet(it.accessFlags) &&
                (read.member.returns ?: it.type) == it.type
        }
        if (!open) throw PatchException("$GAME_OBJ has no ${read.member.label}() and no public field $field")
    }
    return FoundRead(read, getter, read.member.returns ?: modelFieldType(GAME_OBJ, field!!))
}

/** Adds the bridge of [found] to GameObj. */
private fun BytecodePatchContext.addBridge(found: FoundRead) {
    val read = found.read
    val kind = found.kind
    val cast = if (found.returns == read.erased) "" else "check-cast v0, ${found.returns}"
    mutableClassDefBy(GAME_OBJ).methods.add(
        ImmutableMethod(
            GAME_OBJ, read.bridge,
            (listOf(GAME_OBJ) + found.parameters.map(Char::toString)).map { ImmutableMethodParameter(it, null, null) }, found.returns,
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value or AccessFlags.SYNTHETIC.value,
            null, null, MutableMethodImplementation(2 + found.parameters.length),
        ).toMutable().apply {
            addInstructionsChecked(
                0,
                """
                    ${found.question}
                    invoke-static { p0, v0 }, ${read.owner}->${read.hook}($OBJECT${read.erased})${read.erased}
                    move-result$kind v0
                    $cast
                    return$kind v0
                """.lines().filter(String::isNotBlank).joinToString("\n"),
            )
        },
    )
}

/** Sends every read of [found] in this method to its bridge, with the same registers. Returns the number of reads. */
private fun MutableMethod.useBridge(found: FoundRead): Int {
    val reads = instructions.withIndex().filter { found.isIn(it.value) }.map { it.index }
    // Last first: a field read becomes two instructions. A jump behind it brings its own answer, so it skips the second one.
    for (index in reads.asReversed()) {
        val insn = getInstruction(index)
        if (found.isCall(insn)) {
            callInstead(index, found.bridge)
            continue
        }
        val field = insn as TwoRegisterInstruction
        val (answer, game) = field.registerA to field.registerB
        replaceInstruction(index, "invoke-static { v$game }, ${found.bridge}")
        addInstructionsChecked(index + 1, "move-result${found.kind} v$answer")
    }
    return reads.size
}

/** Asks [call] (a boolean) at entry; when it says yes, [answer] (which returns) runs instead of the stock code. */
private fun MutableMethod.answerFirst(call: String, answer: String) {
    requireLocal()
    addInstructionsWithLabelsChecked(
        0,
        "$call\nmove-result v0\nif-eqz v0, :spoiler_stock\n$answer",
        ExternalLabel("spoiler_stock", getInstruction(0)),
    )
}

/** Asks [call] (a text) at entry; an answer is returned instead of running the stock code. */
private fun MutableMethod.textFirst(call: String) {
    requireLocal()
    addInstructionsWithLabelsChecked(
        0,
        "$call\nmove-result-object v0\nif-eqz v0, :spoiler_stock\nreturn-object v0",
        ExternalLabel("spoiler_stock", getInstruction(0)),
    )
}

private fun Method.passing(parameter: Int) = "invoke-static/range { v${p(parameter)} .. v${p(parameter)} }"

// 7. The match page of a hidden match (surface 2).
//    a. The tab groups are filtered before they become pages, like "Hide match tabs" does; a link to a dropped tab
//       does nothing. Both patches work alone and together.
//    b. The page rebuilds its tabs when GameObj.availabilitySignature() changes, which it compares after every
//       live update and on resume. The signature gets the hidden state added, so the tabs come back at full time.
//       The toggle runs the same update at once.
//    c. Details picks its cards by match state; a hidden match takes the branch of a match that has not started.
//       What that branch still shows of the match (news, league position, winning chances, player cards) is left
//       out. The player cards say "season leaders" there, but the server sends the numbers of the running match.
//    d. The live tracker counts as not available.
internal fun BytecodePatchContext.hideMatchPage() {
    val tab = tabEnum()
    val filter = matchTabFilter(tab)
    val builder = filter.builder
    val game = builder.p(2)
    builder.requireUnwritten(game..game, "game")
    val scratch = builder.findFreeRegister(filter.index, filter.groups)
    if (scratch > 15) throw PatchException("${builder.where()}: free register v$scratch does not fit a 35c call")
    fillStub(SPOILER_TABS, "tabOf", filter.tabOf)
    builder.addInstructionsChecked(
        filter.index,
        """
            move-object/from16 v$scratch, v$game
            invoke-static { v${filter.groups}, v$scratch }, $SPOILER_TABS->filter(Ljava/util/Map;$OBJECT)V
        """,
    )
    refuseTabLinks(tab, "p0, p1", "$SPOILER_TABS->refusesLink(${OBJECT}Ljava/lang/Enum;)Z")

    val update = single(MatchPageUpdateFingerprint, "the match page update")
    if (!AccessFlags.PUBLIC.isSet(update.accessFlags)) throw PatchException("${update.where()} is not public")
    fillStub(
        SPOILER_TABS, "refreshPage",
        """
            check-cast p0, $GAME_CENTER_ACTIVITY
            check-cast p1, $GAME_OBJ
            invoke-virtual { p0, p1 }, $GAME_CENTER_ACTIVITY->${update.name}($GAME_OBJ)V
        """,
    )

    val signature = mutableModelMethod(ModelMembers.AVAILABILITY)
    if (update.instructions.none { it.callsMethod(signature) }) {
        throw PatchException("${update.where()} does not compare the availability signature")
    }
    signature.requireUnwritten(signature.p(0)..signature.p(0), "this")
    val end = signature.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN }.map { it.index }.singleOrNull()
        ?: throw PatchException("${signature.where()} has more than one return")
    val hash = (signature.getInstruction(end) as OneRegisterInstruction).registerA
    val extra = if (hash == 0) 1 else 0
    if (hash > 15 || extra >= signature.p(0)) throw PatchException("${signature.where()}: no registers for the hidden state (v$hash)")
    signature.requireNoBranchTargetAt(end, "hidden state in the signature")
    signature.addInstructionsChecked(
        end,
        """
            ${signature.passing(0)}, $SPOILER_TABS->signature($OBJECT)I
            move-result v$extra
            add-int/2addr v$hash, v$extra
        """,
    )

    val tracker = mutableModelMethod(ModelMembers.LIVE_TRACKER)
    tracker.answerFirst("${tracker.passing(0)}, $SPOILER_TABS->hides($OBJECT)Z", "const/4 v0, 0x0\nreturn v0")

    val details = single(DetailsListFingerprint, "the Details card list")
    val code = details.instructions.toList()
    val notStarted = modelMethod(ModelMembers.STATUS_NOT_STARTED)
    val asked = code.indexOfFirst { it.callsMethod(notStarted) }
    val gameRead = (0 until maxOf(asked, 0)).lastOrNull { code[it].opcode == Opcode.IGET_OBJECT && code[it].fieldRef()?.type == GAME_OBJ }
        ?: throw PatchException("${details.where()} does not ask the match state")
    val answer = (code[asked + 1] as? OneRegisterInstruction)?.takeIf { code[asked + 1].opcode == Opcode.MOVE_RESULT }?.registerA
    if (answer == null || code[asked + 2].opcode != Opcode.IF_EQZ || (code[asked + 2] as OneRegisterInstruction).registerA != answer) {
        throw PatchException("${details.where()} does not branch on the match state")
    }
    val detailsGame = (code[gameRead] as TwoRegisterInstruction).registerA
    if (answer > 15 || detailsGame > 15 || (gameRead + 1..asked + 1).any { code[it].opcode.setsRegister() && (code[it] as? OneRegisterInstruction)?.registerA == detailsGame }) {
        throw PatchException("${details.where()}: the game is not in a usable register (v$detailsGame, v$answer)")
    }
    details.requireNoBranchTargetAt(asked + 2, "match state of a hidden match")
    details.addInstructionsChecked(
        asked + 2,
        """
            invoke-static { v$answer, v$detailsGame }, $SPOILER_TABS->detailsNotStarted(Z$OBJECT)Z
            move-result v$answer
        """,
    )
    val insights = locate(INSIGHTS)
    addBridge(insights)
    if (details.useBridge(insights) == 0) throw PatchException("${details.where()} does not read the winning chances")

    for ((fingerprint, what) in listOf(
        DetailsNewsFingerprint to "the Details news cards", DetailsStandingFingerprint to "the Details league position card",
        DetailsPlayersFingerprint to "the Details player cards",
    )) {
        val cards = single(fingerprint, what)
        if (fingerprint == DetailsPlayersFingerprint) {
            val goalies = modelMethod(ModelMembers.GAME_GOALIES)
            if (cards.instructions.none { it.callsMethod(goalies) }) throw PatchException("${cards.where()} does not show the goalies")
        }
        val parameter = cards.parameterTypes.indexOfFirst { it.toString() == GAME_OBJ }
        if (parameter < 0) throw PatchException("${cards.where()} does not take the game")
        cards.answerFirst(
            "${cards.passing(parameter + 1)}, $SPOILER_TABS->hides($OBJECT)Z",
            "new-instance v0, $ARRAY_LIST\ninvoke-direct { v0 }, $ARRAY_LIST-><init>()V\nreturn-object v0",
        )
    }
}

// 8. The scores on every other screen (surface 5; the winner reads surface 4, the row's red cards surface 1).
//    About 50 methods read a score with GameObj's getters, each with its own text. Every such call outside GameObj
//    goes to a bridge that answers "no score yet" for a hidden match, which those screens know from matches before
//    kickoff. GameObj itself keeps the real values, so updates and full time work. The list row formatter and
//    ScoreBoxView keep reading the real score: they have hooks and switches of their own.
//    The match page header (15.0.4: c2b.j) also draws fouls, power play, shots, bases and who has the ball: the same
//    bridges answer "none" for them, which leaves the header of a sport without them.
//    A getter R8 dropped (15.0.5: who goes through, team fouls) is read as a public field; those reads go to the bridge too.
//    Two lists are read from GameObj's field in every version (a set's tie-break points, the stories button): each read
//    hands the list over right after it.
//    A missing score is -1 to the app. Its text is made empty, the shared "a - b" text shows only the dash, and the one
//    text that turns -1 into 0 (GameExtensionsKt) shows the kickoff time. A screen that writes the number into a text
//    itself gets a dash for it (ScoreTexts.kt).
internal fun BytecodePatchContext.maskScoreReads(rowFormatter: Method) {
    if (classDefBy(SCORE_OBJ).methods.none { it.name == "<init>" && it.parameterText() == "D" && AccessFlags.PUBLIC.isSet(it.accessFlags) }) {
        throw PatchException("$SCORE_OBJ has no public (double) constructor")
    }
    val scoreReads = SCORE_READS.map { locate(it) }
    val number = modelMethod(ModelMembers.SCORE_NUMBER)
    val readers = mutableListOf<String>()
    val writers = mutableListOf<String>()
    classDefForEach { classDef ->
        if (classDef.type != GAME_OBJ && classDef.type != SCORE_BOX && classDef.methods.any { method ->
                method.implementation?.instructions?.any { it.callsMethod(number) } == true
            }
        ) writers += classDef.type
        if (classDef.type != GAME_OBJ && classDef.type != SCORE_BOX && classDef.methods.any { method ->
                method.implementation?.instructions?.any { insn -> scoreReads.any { it.isIn(insn) } } == true
            }
        ) readers += classDef.type
    }
    scoreReads.forEach { addBridge(it) }
    val statistics = locate(HEADER_STATISTICS)
    addBridge(statistics)
    val hockey = scoreReads.single { it.read.member === ModelMembers.HOCKEY_STRENGTH }
    val headers = mutableListOf<String>()
    val counts = scoreReads.associateWith { 0 }.toMutableMap()
    for (type in readers) {
        for (method in mutableClassDefBy(type).methods) {
            if (method.implementation == null) continue
            if (type == rowFormatter.definingClass && method.name == rowFormatter.name && method.parameterText() == rowFormatter.parameterText()) continue
            if (method.instructions.any { hockey.isIn(it) }) {
                if (method.useBridge(statistics) == 0) throw PatchException("${method.where()} shows no hockey shots")
                headers += method.where()
            }
            for (read in scoreReads) counts[read] = counts.getValue(read) + method.useBridge(read)
        }
    }
    counts.filterValues { it == 0 }.keys.firstOrNull()?.let { throw PatchException("nothing reads $GAME_OBJ->${it.read.member.label}") }
    if (headers.size != 1) throw PatchException("$headers show hockey's power play, expected the match page header only")

    var texts = 0
    for (type in writers) {
        for (method in mutableClassDefBy(type).methods) {
            if (method.implementation == null) continue
            for ((index, text) in scoreTexts(method.instructions.toList(), number)) {
                method.callInstead(index, text.masked)
                texts++
            }
        }
    }
    if (texts == 0) throw PatchException("no screen writes a score into a text")
    SCORE_FIELDS.forEach { (field, hook) -> maskField(field, hook) }

    val scoreText = mutableClassDefBy(GAME_EXTENSIONS).methods.singleOrNull {
        AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == STRING && it.parameterText() == "${GAME_OBJ}Z"
    } ?: throw PatchException("$GAME_EXTENSIONS has no single (GameObj, boolean) score text")
    val pairText = scoreText.instructions.mapNotNull { it.methodRef() }
        .filter { it.returnType == STRING && it.parameterTypes.joinToString("") == "II$STRING" }.distinctBy { "${it.definingClass}->${it.name}" }.singleOrNull()
        ?: throw PatchException("${scoreText.where()} does not use one shared \"a - b\" text")
    scoreText.textFirst("${scoreText.passing(0)}, $SPOILER_SCORES->text($OBJECT)$STRING")
    val pair = mutableClassDefBy(pairText.definingClass).methods.single {
        it.name == pairText.name && it.returnType == STRING && it.parameterText() == "II$STRING"
    }
    if (!AccessFlags.STATIC.isSet(pair.accessFlags)) throw PatchException("${pair.where()} is not static")
    pair.answerFirst("invoke-static/range { v${pair.p(0)} .. v${pair.p(1)} }, $SPOILER_SCORES->bothHidden(II)Z", "return-object p2")

    val stringScore = mutableModelMethod(ModelMembers.SCORE_TEXT)
    stringScore.answerFirst("${stringScore.passing(0)}, $SPOILER_SCORES->isHidden($OBJECT)Z", "const-string v0, \"\"\nreturn-object v0")
}

/** Hands every read of GameObj's list [field] outside GameObj, with the game, to SpoilerScores.[hook], which answers what the screen gets. */
private fun BytecodePatchContext.maskField(field: String, hook: String) {
    requireField(GAME_OBJ, field, ARRAY_LIST)
    fun Instruction.readsField() = opcode == Opcode.IGET_OBJECT && fieldRef()?.let { it.definingClass == GAME_OBJ && it.name == field } == true
    val readers = mutableListOf<String>()
    classDefForEach { classDef ->
        if (classDef.type != GAME_OBJ && classDef.methods.any { it.implementation?.instructions?.any { insn -> insn.readsField() } == true }) {
            readers += classDef.type
        }
    }
    if (readers.isEmpty()) throw PatchException("nothing reads $GAME_OBJ->$field")
    for (type in readers) {
        for (method in mutableClassDefBy(type).methods) {
            if (method.implementation == null) continue
            val reads = method.instructions.withIndex().filter { it.value.readsField() }.map { it.index }
            if (field in ASKED_ONCE && reads.size > 1) {
                val list = (method.getInstruction(reads[0]) as TwoRegisterInstruction).registerA
                val check = method.getInstruction(reads[0] + 1)
                if (check.opcode != Opcode.IF_EQZ || (check as OneRegisterInstruction).registerA != list ||
                    (check as BuilderOffsetInstruction).target.location.index in reads[0]..reads.last()
                ) throw PatchException("${method.where()} reads $field again without a check of the first read")
            }
            // The stories button reads its list again after the check that it is there. Only the first read is asked, so a
            // match that starts in between does not take the list away. Last first, so the earlier indexes stay valid.
            for (index in (if (field in ASKED_ONCE) reads.take(1) else reads).asReversed()) {
                val read = method.getInstruction(index) as TwoRegisterInstruction
                if (read.registerA == read.registerB) throw PatchException("${method.where()}: the read of $field overwrites the game")
                method.requireNoBranchTargetAt(index + 1, field)
                method.addInstructionsChecked(
                    index + 1,
                    """
                        invoke-static { v${read.registerB}, v${read.registerA} }, $SPOILER_SCORES->$hook($OBJECT$ARRAY_LIST)$ARRAY_LIST
                        move-result-object v${read.registerA}
                    """,
                )
            }
        }
    }
}

// 8a. The status (surface 3) outside the row binder of 5.: the match page header, the rows of the other lists and the
//     updates that write into a row later. All of them take GameExtensionsKt's status text, which is blank for a hidden
//     match; so is its variant with baseball's inning. Two methods write a running clock themselves and are asked too,
//     and the row with set scores (15.0.4: oy7.b, tennis and volleyball) writes the status name. The clock of a
//     suspended match is in texts of its own.
internal fun BytecodePatchContext.hideStatus() {
    fun Method.calls(called: Method) = implementation?.instructions?.any { it.callsMethod(called) } == true
    val time = modelMethod(ModelMembers.GAME_TIME)
    val runningClock = modelMethod(ModelMembers.PRECISE_TIME)
    val texts = mutableClassDefBy(GAME_EXTENSIONS).methods.filter {
        AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == CHAR_SEQUENCE && it.parameterText() == GAME_OBJ
    }
    val status = texts.singleOrNull { it.calls(time) } ?: throw PatchException("$GAME_EXTENSIONS has no single status text")
    texts.firstOrNull { it != status && !it.calls(status) }?.let { throw PatchException("${it.where()} is no status text") }
    val headerClock = single(HeaderClockFingerprint, "the match page header's clock")
    if (!headerClock.calls(runningClock)) throw PatchException("${headerClock.where()} does not write the running clock")
    val rowClock = single(RowClockFingerprint, "the match rows' clock")

    for (text in texts) text.textFirst("${text.passing(0)}, $SPOILER_FREE->statusText($OBJECT)$CHAR_SEQUENCE")
    fun MutableMethod.blankClock(game: Int, clock: Int) =
        answerFirst("invoke-static { v${p(game)}, v${p(clock)} }, $SPOILER_FREE->blanksClock($OBJECT$TEXT_VIEW)Z", "return-void")
    headerClock.blankClock(game = 2, clock = 1)
    rowClock.blankClock(game = 0, clock = 2)

    val statusName = locate(SET_ROW_STATUS)
    addBridge(statusName)
    fun Method.isSetRow() = parameterTypes.take(2).map(CharSequence::toString) == listOf(GAME_OBJ, COMPETITION_OBJ) &&
        implementation?.instructions?.any { statusName.isIn(it) } == true
    val setRows = mutableListOf<String>()
    classDefForEach { classDef -> if (classDef.methods.any { it.isSetRow() }) setRows += classDef.type }
    val setRow = setRows.singleOrNull()?.let { type -> mutableClassDefBy(type).methods.singleOrNull { it.isSetRow() } }
        ?: throw PatchException("expected one row with set scores, found them in $setRows")
    if (setRow.useBridge(statusName) != 1) throw PatchException("${setRow.where()} reads its status more than once")
    hideSuspendedClock(time)
}

/**
 * The texts of a suspended match (AbnormalGameStatusTexts, for the match page header) hold its clock since 15.0.5: from
 * [time], or in football from the running clock. A hidden match gets the kickoff time there, which 15.0.4 showed.
 */
private fun BytecodePatchContext.hideSuspendedClock(time: Method) {
    fun Method.makesTexts() = AccessFlags.STATIC.isSet(accessFlags) && returnType == ABNORMAL_TEXTS &&
        parameterText() == "${GAME_OBJ}Z" && implementation != null
    val owners = mutableListOf<String>()
    classDefForEach { classDef -> if (classDef.methods.any { it.makesTexts() }) owners += classDef.type }
    val texts = owners.singleOrNull()?.let { type -> mutableClassDefBy(type).methods.singleOrNull { it.makesTexts() } }
        ?: throw PatchException("expected one maker of $ABNORMAL_TEXTS, found them in $owners")
    val code = texts.instructions.toList()
    val named = code.indices.filter { code[it].callsMethod(time) }
    val running = code.indices.filter { index ->
        code[index].methodRef()?.let { it.definingClass == GAME_EXTENSIONS && it.returnType == STRING && it.parameterTypes.joinToString("") == "D" } == true
    }
    if (named.size != 1 || running.size != 1) throw PatchException("${texts.where()} asks the clock ${named.size} and ${running.size} times, expected once each")
    val game = texts.p(0)
    for (index in (named + running).sortedDescending()) {
        val text = (code[index + 1] as? OneRegisterInstruction)?.takeIf { code[index + 1].opcode == Opcode.MOVE_RESULT_OBJECT }?.registerA
        if (text == null || text == game || (0..index).any { code[it].writes(game) }) {
            throw PatchException("${texts.where()}: the game or its clock is not in a usable register at $index")
        }
        // The two ways to the text join right behind it; a jump to there brings its own answer.
        texts.addInstructionsChecked(
            index + 2,
            """
                invoke-static { v$game, v$text }, $SPOILER_SCORES->suspendedClock($OBJECT$STRING)$STRING
                move-result-object v$text
            """,
        )
    }
}

// 8b. The video highlights lists (surface 5): a card shows a match's video, its picture and its score. The card is the one
//     class that reads both the videos and the scores of a game; wherever a list gets one, SpoilerScores adds it only
//     when its match is not hidden. The list keeps its games, so loading more works as before. Runs before the score
//     reads are redirected, because it looks for them.
internal fun BytecodePatchContext.hideVideoCards() {
    val videos = modelMethod(ModelMembers.GAME_VIDEOS)
    val scores = modelMethod(ModelMembers.GAME_SCORES)
    fun Method.asksGame(question: Method) = implementation?.instructions?.any { it.callsMethod(question) } == true
    val found = mutableListOf<String>()
    classDefForEach { classDef ->
        if (classDef.type != GAME_OBJ && classDef.methods.any { it.asksGame(videos) && it.asksGame(scores) }) found += classDef.type
    }
    val card = found.singleOrNull() ?: throw PatchException("${found.size} video highlight cards, expected one")
    if (classDefBy(card).fields.count { it.type == GAME_OBJ && !AccessFlags.STATIC.isSet(it.accessFlags) } != 1) {
        throw PatchException("the video highlight card $card does not hold one game")
    }
    fun Instruction.makesCard() = methodRef()?.let { it.definingClass == card && it.name == "<init>" } == true
    val makers = mutableListOf<String>()
    classDefForEach { classDef ->
        if (classDef.type != card && classDef.methods.any { it.implementation?.instructions?.any { insn -> insn.makesCard() } == true }) makers += classDef.type
    }
    if (makers.isEmpty()) throw PatchException("nothing makes a video highlight card ($card)")
    for (type in makers) {
        for (method in mutableClassDefBy(type).methods) {
            if (method.implementation == null) continue
            val code = method.instructions.toList()
            for ((index, make) in code.withIndex().filter { it.value.makesCard() }) {
                val row = make.callRegisters().first()
                val add = (index + 1 until code.size).takeWhile { !code[it].writes(row) }
                    .firstOrNull { code[it].callee() == ADD_TO_LIST && code[it].callRegisters()[1] == row }
                    ?: throw PatchException("${method.where()} does not add its video highlight card to a list")
                method.callInstead(add, ADD_VIDEO)
            }
        }
    }
}

/** The bridge in TableObj that hands its rows to SpoilerTables. */
internal const val TABLE_ROWS_BRIDGE = "morpheRows"

/** The method in TableObj that answers the real rows, for the one reader that only looks which groups have rows. */
internal const val TABLE_GROUPS_BRIDGE = "morpheGroupRows"

// 9. Standings (surface 6): TableObj.getCompetitionTable() is the only way to the rows of a table (the class keeps
//    them in a private field), for the standings pages, the table cards and the match page. A hidden table has no
//    rows; every reader handles that, as a table can come without them. The page of a table with groups (zzi.a)
//    leaves out each group without a row, so a hidden table was a blank page. It reads nothing but the group number
//    of the rows, so it gets the real ones and shows the groups' headers; the rows below them are still asked.
internal fun BytecodePatchContext.hideStandings() {
    requireField(TABLE_OBJ, "competitionId", "I")
    requireField(TABLE_ROW_OBJ, "liveGameId", "I")
    requireField(TABLE_ROW_OBJ, "competitor", "Lcom/scores365/entitys/CompObj;")
    val table = mutableClassDefBy(TABLE_OBJ)
    val getter = mutableModelMethod(ModelMembers.TABLE_ROWS)
    val read = getter.getInstruction(0) as? TwoRegisterInstruction
    val rows = getter.getInstruction(0).fieldRef()
    if (read == null || rows == null || rows.type != ARRAY_LIST || read.registerB != getter.p(0) ||
        getter.instructions.count { it.fieldRef() != null } != 1
    ) throw PatchException("${getter.where()} is not the known getter")
    getter.requireNoBranchTargetAt(1, "standings rows")
    val groups = single(GroupedStandingsFingerprint, "the standings page with groups")
    val asked = groups.instructions.withIndex().filter { it.value.callee() == "$TABLE_OBJ->${getter.name}()Ljava/util/List;" }.map { it.index }
    val used = groups.instructions.mapNotNull { insn -> insn.fieldRef()?.takeIf { it.definingClass == TABLE_ROW_OBJ }?.name ?: insn.methodRef()?.takeIf { it.definingClass == TABLE_ROW_OBJ }?.name }
    if (asked.size != 1 || used != listOf("group")) throw PatchException("${groups.where()} reads more than the groups of the rows ($used)")
    table.methods.add(
        ImmutableMethod(
            TABLE_OBJ, TABLE_GROUPS_BRIDGE, listOf(ImmutableMethodParameter(TABLE_OBJ, null, null)), "Ljava/util/List;",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value or AccessFlags.SYNTHETIC.value,
            null, null, MutableMethodImplementation(2),
        ).toMutable().apply {
            addInstructionsChecked(0, "iget-object v0, p0, $TABLE_OBJ->${rows.name}:$ARRAY_LIST\nreturn-object v0")
        },
    )
    groups.callInstead(asked.single(), "$TABLE_OBJ->$TABLE_GROUPS_BRIDGE($TABLE_OBJ)Ljava/util/List;")
    table.methods.add(
        ImmutableMethod(
            TABLE_OBJ, TABLE_ROWS_BRIDGE, listOf(ImmutableMethodParameter(TABLE_OBJ, null, null)), ARRAY_LIST,
            AccessFlags.PRIVATE.value or AccessFlags.STATIC.value or AccessFlags.SYNTHETIC.value,
            null, null, MutableMethodImplementation(2),
        ).toMutable().apply {
            addInstructionsChecked(
                0,
                """
                    iget-object v0, p0, $TABLE_OBJ->${rows.name}:$ARRAY_LIST
                    invoke-static { p0, v0 }, $SPOILER_TABLES->rows($OBJECT$ARRAY_LIST)$ARRAY_LIST
                    move-result-object v0
                    return-object v0
                """,
            )
        },
    )
    val target = read.registerA
    getter.replaceInstruction(0, "${getter.passing(0)}, $TABLE_OBJ->$TABLE_ROWS_BRIDGE($TABLE_OBJ)$ARRAY_LIST")
    getter.addInstructionsChecked(1, "move-result-object v$target")
}
