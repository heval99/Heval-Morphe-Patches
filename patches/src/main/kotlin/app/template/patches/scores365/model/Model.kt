package app.template.patches.scores365.model

import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.resourceId
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.template.patches.shared.addInstructionsChecked
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

// Since 15.0.5 R8 renames the methods of the com.scores365.entitys model classes. The class names and the fields stay,
// because Gson fills the fields by name. So a getter is found by the field it returns, and a method that works something
// out by the fields and texts it uses. A member that is gone, or that two methods could be, fails the patch by name.

private fun entity(name: String) = "Lcom/scores365/entitys/$name;"

private val GAME = entity("GameObj")
private val STATUS = entity("StatusObj")
private val SCORE = entity("ScoreObj")
private val TEAM = entity("CompObj")
private val COMPETITION = entity("CompetitionObj")
private val COUNTRY = entity("CountryObj")
private val BASE = entity("BaseObj")
private val GAMES = entity("GamesObj")
private val TABLE = entity("TableObj")

private const val STRING = "Ljava/lang/String;"
private const val DATE = "Ljava/util/Date;"
private const val LIST = "Ljava/util/List;"
private const val ARRAY_LIST = "Ljava/util/ArrayList;"
private const val LINKED_HASH_MAP = "Ljava/util/LinkedHashMap;"

private val FIELD_READS = setOf(
    Opcode.IGET, Opcode.IGET_WIDE, Opcode.IGET_OBJECT, Opcode.IGET_BOOLEAN, Opcode.IGET_BYTE, Opcode.IGET_CHAR, Opcode.IGET_SHORT,
)
private val ANSWERS = setOf(Opcode.RETURN, Opcode.RETURN_WIDE, Opcode.RETURN_OBJECT)

/** The extension class that knows the names the patches found. */
internal const val MODEL = "Lapp/template/extension/scores365/Model;"

/**
 * One method of a model class of the app. [label] is its name up to 15.0.4: errors use it, and the extension asks for
 * [key]. With [field] it is the plain getter of that field; else [matches] tells it by what it does, in words [rule].
 */
internal class ModelMember(
    val owner: String,
    val label: String,
    val returns: String?,
    val parameters: String = "",
    val field: String? = null,
    /** The classes below [owner] the extension asks it on. */
    val heirs: List<String> = emptyList(),
    val rule: String = "the getter of $field",
    val matches: BytecodePatchContext.(Method) -> Boolean = { method -> method.isGetterOf(owner, field!!) },
) {
    val key get() = owner.substringAfterLast('/').removeSuffix(";") + "." + label
}

private fun getter(owner: String, label: String, field: String, returns: String?, heirs: List<String> = emptyList()) =
    ModelMember(owner, label, returns, field = field, heirs = heirs)

private fun Instruction.fieldRef() = (this as? ReferenceInstruction)?.reference as? FieldReference
private fun Instruction.methodRef() = (this as? ReferenceInstruction)?.reference as? MethodReference
private fun Method.code(): List<Instruction> = implementation?.instructions?.toList().orEmpty()
private fun Method.parameterText() = parameterTypes.joinToString("")

/** The names of the instance fields of [owner] this method reads. */
private fun Method.reads(owner: String): Set<String> =
    code().filter { it.opcode in FIELD_READS }.mapNotNull { insn -> insn.fieldRef()?.takeIf { it.definingClass == owner }?.name }.toSet()

/** The names of the methods of [owner] this method calls. */
private fun Method.calls(owner: String): Set<String> =
    code().mapNotNull { insn -> insn.methodRef()?.takeIf { it.definingClass == owner }?.name }.toSet()

private fun Method.strings(): Set<String> =
    code().mapNotNull { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string }.toSet()

private fun Method.isGetterOf(owner: String, field: String): Boolean {
    val code = code()
    return code.size == 2 && reads(owner) == setOf(field) && code[1].opcode in ANSWERS
}

/** The constant [name] of the enum [type], by the name its static initialiser gives it. */
private fun BytecodePatchContext.enumConstant(type: String, name: String): String {
    var last: String? = null
    for (insn in classDefBy(type).methods.single { it.name == "<clinit>" }.code()) {
        ((insn as? ReferenceInstruction)?.reference as? StringReference)?.let { last = it.string }
        if (insn.opcode == Opcode.SPUT_OBJECT && insn.fieldRef()?.type == type && last == name) return insn.fieldRef()!!.name
    }
    throw PatchException("$type has no constant $name")
}

/** Asks StatusObj for [answer] and nothing else. */
private fun BytecodePatchContext.asksStatusOnly(method: Method, answer: ModelMember): Boolean =
    method.calls(STATUS) == setOf(modelMethod(answer).name) && method.reads(STATUS).isEmpty() && method.reads(GAME).isEmpty()

/** The members the patches and the extension use. */
internal object ModelMembers {
    val GAME_ID = getter(GAME, "getID", "id", "I")
    val GAME_COMPETITION = getter(GAME, "getCompetitionID", "competitionId", "I")
    val GAME_START = getter(GAME, "getSTime", "sTime", DATE)
    val GAME_TEAMS = getter(GAME, "getComps", "comps", "[$TEAM")
    val GAME_SCORES = getter(GAME, "getScores", "scores", "[$SCORE")
    val GAME_VENUE = getter(GAME, "getVenueObj", "venueObj", entity("VenueObj"))
    val GAME_TITLE = getter(GAME, "getCompetitionDisplayNameTop", "competitionDisplayNameTop", STRING)
    val GAME_VIDEOS = getter(GAME, "getVideos", "videos", "[${entity("VideoObj")}")
    val GAME_GOALIES = getter(GAME, "getExpectedGoalies", "expectedGoalies", entity("TopPerformerObj"))
    val AGGREGATED_SCORE = getter(GAME, "getAggregatedScore", "aggregatedScore", ARRAY_LIST)
    val WINNER = getter(GAME, "getWinner", "winner", "I")
    val TO_QUALIFY = getter(GAME, "getToQualify", "toQualify", "I")
    val WIN_DESCRIPTION = getter(GAME, "getWinDescription", "WinDescription", STRING)
    val RED_CARDS = getter(GAME, "getRedCardsCount", "redCardsCount", "[I")
    val VAR_EVENTS = getter(GAME, "getActiveVarEvents", "activeVarEvents", ARRAY_LIST)
    val GAME_SUMMARY = getter(GAME, "getGameSummaryPopupUrl", "gameSummaryPopupUrl", STRING)
    val POSSESSION = getter(GAME, "getPossession", "Possession", "I")
    val BASEBALL_STATUS = getter(GAME, "getBaseballStatusObj", "baseballStatusObj", entity("BaseballStatusObj"))
    val HOCKEY_STRENGTH = getter(GAME, "getHockeyStrength", "hockeyStrength", entity("HockeyStrength"))
    val STATISTICS = getter(GAME, "getStatistics", "statistics", "[${entity("StatObj")}")

    // R8 renames the types of these two.
    val TEAM_FOULS = getter(GAME, "getTeamFoulsObj", "teamFoulsObj", null)
    val WINNING_CHANCES = getter(GAME, "getWinningProbabilityInsights", "winningProbabilityInsights", null)

    val STATUS_NOT_STARTED = getter(STATUS, "getIsNotStarted", "isNotStarted", "Z")
    val STATUS_ACTIVE = getter(STATUS, "getIsActive", "isActive", "Z")
    val STATUS_FINISHED = getter(STATUS, "getIsFinished", "isFinished", "Z")
    val STATUS_ALIAS = getter(STATUS, "getAliasName", "aliasName", STRING)

    /** Teams, competitions and countries inherit these two. */
    val ENTITY_ID = getter(BASE, "getID", "id", "I", heirs = listOf(TEAM, COMPETITION))
    val ENTITY_NAME = getter(BASE, "getName", "name", STRING, heirs = listOf(TEAM, COMPETITION, COUNTRY))

    val COMPETITION_COUNTRY = getter(COMPETITION, "getCid", "cid", "I")
    val COMPETITION_SPORT = getter(COMPETITION, "getSid", "sid", "I")
    val COMPETITION_HALF_EXPANDED = getter(COMPETITION, "isHalfExpanded", "halfExpanded", "Z")
    val COMPETITION_GAMES_COUNT = getter(COMPETITION, "getGamesCount", "gamesCount", "I")
    val COUNTRY_INTERNATIONAL = getter(COUNTRY, "isInternational", "isInternational", "Z")
    val COUNTRY_NOT_REAL = getter(COUNTRY, "isCountryNotReal", "isCountryNotReal", "Z")
    val COMPETITIONS = getter(GAMES, "getCompetitions", "competitions", LINKED_HASH_MAP)
    val COUNTRIES = getter(GAMES, "getCountries", "countries", LINKED_HASH_MAP)

    // The ones that do more than return a field.
    val GAMES_MAP = ModelMember(GAMES, "getGames", LINKED_HASH_MAP, rule = "reads only games") { it.reads(GAMES) == setOf("games") }
    val TABLE_ROWS = ModelMember(TABLE, "getCompetitionTable", LIST, rule = "reads only competitionTable") {
        it.reads(TABLE) == setOf("competitionTable")
    }
    val GAME_STATUS = ModelMember(GAME, "getStatusObj", STATUS, rule = "looks statusId up") { "statusId" in it.reads(GAME) }
    val GAME_FINISHED = ModelMember(GAME, "isFinished", "Z", rule = "asks only whether the status is finished") {
        asksStatusOnly(it, STATUS_FINISHED)
    }
    val GAME_NOT_STARTED = ModelMember(GAME, "isNotStarted", "Z", rule = "asks only whether the status is not started") {
        asksStatusOnly(it, STATUS_NOT_STARTED)
    }
    val GAME_ABNORMAL = ModelMember(GAME, "isAbnormal", "Z", rule = "reads only the status's isAbnormal") {
        it.reads(STATUS) == setOf("isAbnormal") && it.calls(STATUS).isEmpty() && it.reads(GAME).isEmpty()
    }
    val GAME_STATUS_NAME = ModelMember(GAME, "getGameStatusName", STRING, rule = "gameStatusTitle, else the status's name") {
        it.reads(GAME) == setOf("gameStatusTitle") && it.reads(BASE) == setOf("name")
    }
    val GAME_TIME = ModelMember(GAME, "getGameTimeToDisplay", STRING, rule = "gtd, else gt") { it.reads(GAME) == setOf("gtd", "gt") }
    val PRECISE_TIME = ModelMember(GAME, "getPreciseGameTimeAt", "D", "J", rule = "counts preciseGameTime on") {
        "preciseGameTime" in it.reads(GAME)
    }
    val SINGLE_SCORE = ModelMember(GAME, "getSingleScore", "I", "I", rule = "one of scores") { it.reads(GAME) == setOf("scores") }
    val SINGLE_STRING_SCORE = ModelMember(GAME, "getSingleStringScore", STRING, "I", rule = "one of scores") {
        it.reads(GAME) == setOf("scores")
    }
    val PENALTY_SCORE = ModelMember(GAME, "tournamentPenaltyScore", STRING, "I", rule = "one of penaltiesScore") {
        it.reads(GAME) == setOf("penaltiesScore")
    }
    val MAJOR_EVENTS = ModelMember(GAME, "getMajorEvents", ARRAY_LIST, rule = "the events whose type is Major") {
        "events" in it.reads(GAME) && "Major" in it.reads(entity("EventTypeObj"))
    }
    val LATEST_NOTIFICATION = ModelMember(
        GAME, "getLatestNotification", "Lcom/scores365/entitys/GameObj\$LatestNotifications;", rule = "one of _latestNotifications",
    ) { it.reads(GAME) == setOf("_latestNotifications") }
    val AVAILABILITY = ModelMember(GAME, "availabilitySignature", "I", rule = "a hash of what the match page can show") {
        it.reads(GAME).containsAll(listOf("haveLineUps", "haveStatistics", "hasNews", "hasBuzz", "showTracker"))
    }
    val LIVE_TRACKER = ModelMember(GAME, "shouldShowLiveMatchTracker", "Z", rule = "showTracker and USE_SPORTRADAR_WIDGET") {
        "showTracker" in it.reads(GAME) && "USE_SPORTRADAR_WIDGET" in it.strings()
    }
    val SCORE_NUMBER = ModelMember(SCORE, "getScore", "I", rule = "score as a whole number") { method ->
        method.reads(SCORE) == setOf("score") && method.code().any { it.opcode == Opcode.DOUBLE_TO_INT } && method.name != "hashCode"
    }
    val SCORE_TEXT = ModelMember(SCORE, "getStringScore", STRING, rule = "score as text") {
        it.reads(SCORE) == setOf("score") && it.name != "toString"
    }
    val COMPETITION_FEMALE = ModelMember(COMPETITION, "isFemale", "Z", rule = "gender is 2") { method ->
        method.reads(COMPETITION) == setOf("gender") && method.code().any { (it as? NarrowLiteralInstruction)?.narrowLiteral == 2 }
    }
    val COMPETITION_NATIONAL = ModelMember(COMPETITION, "isCompetitorTypeNational", "Z", rule = "competitorsType is NATIONAL") { method ->
        method.reads(COMPETITION) == setOf("competitorsType") && method.code().mapNotNull { insn ->
            insn.fieldRef()?.takeIf { insn.opcode == Opcode.SGET_OBJECT }
        }.map { it.name to it.type } == entity("CompObj\$eCompetitorType").let { listOf(enumConstant(it, "NATIONAL") to it) }
    }
}

/** The type of field [name] of [owner], or a PatchException. */
internal fun BytecodePatchContext.modelFieldType(owner: String, name: String): String =
    classDefBy(owner).fields.singleOrNull { it.name == name && !AccessFlags.STATIC.isSet(it.accessFlags) }?.type
        ?: throw PatchException("$owner has no field $name")

/** The method [member] is in this version, or null when no method fits; two that fit are an error. */
internal fun BytecodePatchContext.modelMethodOrNull(member: ModelMember): Method? {
    val returns = member.returns ?: modelFieldType(member.owner, member.field!!)
    val found = classDefBy(member.owner).methods.filter {
        // The static bridges of these patches are no members of the app.
        !AccessFlags.STATIC.isSet(it.accessFlags) && it.implementation != null && it.returnType == returns &&
            it.parameterText() == member.parameters && member.matches(this, it)
    }
    if (found.size > 1) throw PatchException("${member.owner} has ${found.size} methods that could be ${member.label} (${member.rule}): ${found.map { it.name }}")
    val method = found.singleOrNull() ?: return null
    if (!AccessFlags.PUBLIC.isSet(method.accessFlags)) throw PatchException("${member.owner}->${method.name} (${member.label}) is not public")
    return method
}

/** The method [member] is in this version, or a PatchException that names it. */
internal fun BytecodePatchContext.modelMethod(member: ModelMember): Method = modelMethodOrNull(member)
    ?: throw PatchException("${member.owner} has no ${member.label}(${member.parameters})${member.returns.orEmpty()} (${member.rule})")

/** [modelMethod], to be changed. */
internal fun BytecodePatchContext.mutableModelMethod(member: ModelMember): MutableMethod {
    val method = modelMethod(member)
    return mutableClassDefBy(member.owner).methods.single {
        it.name == method.name && it.returnType == method.returnType && it.parameterText() == method.parameterText()
    }
}

/** Whether this calls [method]. */
internal fun Instruction.callsMethod(method: Method): Boolean = methodRef()?.let {
    it.definingClass == method.definingClass && it.name == method.name && it.returnType == method.returnType &&
        it.parameterTypes.map(CharSequence::toString) == method.parameterTypes.map(CharSequence::toString)
} == true

/** Puts [entries] ("GameObj.getID=X") into the table the extension's Model reads. */
private fun BytecodePatchContext.addToTable(entries: List<String>) {
    val load = mutableClassDefBy(MODEL).methods.singleOrNull { it.name == "load" && it.parameterTypes.isEmpty() }
        ?: throw PatchException("$MODEL has no load()")
    load.addInstructionsChecked(
        0,
        """
            const-string v0, "${entries.joinToString(";")}"
            invoke-static { v0 }, $MODEL->add($STRING)V
        """,
    )
}

/** Tells the extension the ids of the app's [views], which it looks up below a view of the app. */
internal fun BytecodePatchContext.nameViews(views: Collection<String>) =
    addToTable(views.map { "id/$it=${resourceId(ResourceType.ID, it).toInt()}" })

/**
 * Tells the extension, which calls the model by reflection, what [members] are named in this version. Each patch names
 * what its own part of the extension asks for, so a member that is gone stops only the patches that need it.
 */
internal fun BytecodePatchContext.nameModelMembers(vararg members: ModelMember) {
    val names = members.map { member ->
        val name = modelMethod(member).name
        // Class.getMethod must find exactly this one: no other getter of the name above it or below.
        val lines = (member.heirs + member.owner).associateWith { withParents(it) }
        lines.entries.firstOrNull { (_, line) -> line.none { it.type == member.owner } }?.let {
            throw PatchException("${it.key} is no ${member.owner} any more (${member.label})")
        }
        val returns = lines.values.flatten().flatMap { type -> type.methods.filter { it.name == name && it.parameterTypes.isEmpty() } }
            .map { it.returnType }.toSet()
        if (returns.size != 1) throw PatchException("${member.key} is $name in this version, which is the name of getters of $returns")
        "${member.key}=$name"
    }
    addToTable(names)
}

/** The class [type] and the app's classes above it. */
private fun BytecodePatchContext.withParents(type: String): List<ClassDef> =
    generateSequence(classDefByOrNull(type)) { below -> below.superclass?.let { classDefByOrNull(it) } }.toList()
