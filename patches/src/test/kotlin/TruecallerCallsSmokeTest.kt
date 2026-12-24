import app.template.patches.shared.hevalcontrols.HEVAL_SETTINGS_CLASS
import app.template.patches.truecaller.layout.CALL_LOG_TIME
import app.template.patches.truecaller.layout.CALL_LOG_TIME_HELPER
import app.template.patches.truecaller.misc.blocking.BLOCKING_MODEL
import app.template.patches.truecaller.misc.blocking.BLOCK_PATTERNS
import app.template.patches.truecaller.misc.blocking.BLOCK_PATTERNS_HELPER
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

private const val STRING = "Ljava/lang/String;"
private const val ARRAY_LIST = "Ljava/util/ArrayList;"
private const val CONTEXT = "Landroid/content/Context;"

/**
 * Focused test of "Block number patterns" and "Show the time on older calls" on Truecaller 26.49.9. The number series step
 * of the blocking engine passes its result through a helper that only adds a match to an empty result, and both callers
 * still leave before that step when the caller is a contact. The call log row builder asks a helper for its time text, which
 * passes the stock text through the extension.
 */
class TruecallerCallsSmokeTest {

    @TempDir
    lateinit var workDir: File

    private fun Method.params(): List<String> = parameterTypes.map(CharSequence::toString)

    private fun Instruction.call(): MethodReference? = (this as? ReferenceInstruction)?.reference as? MethodReference

    private fun Instruction.field(): FieldReference? = (this as? ReferenceInstruction)?.reference as? FieldReference

    private fun Instruction.string(): String? = ((this as? ReferenceInstruction)?.reference as? StringReference)?.string

    private fun Instruction.register(): Int = (this as OneRegisterInstruction).registerA

    private fun Instruction.arguments(): List<Int> = when (this) {
        is FiveRegisterInstruction -> listOf(registerC, registerD, registerE, registerF, registerG).take(registerCount)
        is RegisterRangeInstruction -> (startRegister until startRegister + registerCount).toList()
        else -> error("$opcode is no call")
    }

    private fun Instruction.shape(): String = buildString {
        append(opcode.name)
        if (this@shape is ReferenceInstruction) append(' ').append(reference.toString())
        if (this@shape is NarrowLiteralInstruction) append(' ').append(narrowLiteral)
        if (this@shape is OneRegisterInstruction) append(" v").append(registerA)
        if (this@shape is TwoRegisterInstruction) append(" v").append(registerB)
        if (this@shape is FiveRegisterInstruction || this@shape is RegisterRangeInstruction) append(' ').append(arguments())
    }

    /** Index of the instruction the branch at [from] jumps to, from code-unit offsets. */
    private fun List<Instruction>.branchTarget(from: Int): Int {
        val starts = runningFold(0) { offset, instruction -> offset + instruction.codeUnits }
        return starts.indexOf(starts[from] + (this[from] as OffsetInstruction).codeOffset)
            .also { assertTrue(it >= 0, "the branch at $from lands inside an instruction") }
    }

    private fun List<Instruction>.branches(): List<Int> = indices.filter { this[it] is OffsetInstruction }

    @Test
    fun `Patterns block after contacts and older calls show their time`() {
        val root = repoRoot()
        val apk = File(root, "apks/truecaller/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        val classes = applyPatches(
            apk = apk,
            workDir = workDir,
            pkg = "com.truecaller",
            version = "26.49.9",
            patchNames = setOf("Block number patterns", "Show the time on older calls"),
            allPatches = loadAllPatches(newestPatchBundle(root)),
        )
        for (type in listOf(BLOCK_PATTERNS, CALL_LOG_TIME, HEVAL_SETTINGS_CLASS)) {
            assertEquals(1, classes.count { it.type == type }, "$type in the patched APK")
        }
        assertBlockPatterns(classes)
        assertCallLogTime(classes)
    }

    private fun assertBlockPatterns(classes: List<ClassDef>) {
        // 1. The number series step, found the way the patch does.
        val series = classes.flatMap { it.methods }.single { m ->
            m.returnType == ARRAY_LIST && m.params() == listOf("I", STRING, STRING, "Ljava/util/List;") &&
                m.instructions().any { it.field()?.let { f -> f.definingClass == "$BLOCKING_MODEL/ActionSource;" && f.name == "BLACKLISTED_WILDCARD" } == true }
        }
        val engine = classes.single { it.type == series.definingClass }
        val stock = (StockMethods.find(series) ?: error("stock series step not found")).instructions()
        val patched = series.instructions()

        // 2. Three instructions before the one return; the rest is stock and both ways to the return run them.
        val end = stock.indices.single { stock[it].opcode == Opcode.RETURN_OBJECT }
        val result = stock[end].register()
        assertEquals(stock.size + 3, patched.size, "three instructions inserted")
        assertEquals(stock.map { it.shape() }, (patched.take(end) + patched.drop(end + 3)).map { it.shape() }, "the stock step changed")
        val self = series.implementation!!.registerCount - 5 // this, int, String, String, List
        assertEquals(Opcode.MOVE_OBJECT_FROM16, patched[end].opcode, "matches are not copied")
        assertEquals(self + 4, patched[end].register(), "matches do not go to the last parameter")
        assertEquals(result, (patched[end] as TwoRegisterInstruction).registerB, "another register is copied")
        assertEquals(Opcode.INVOKE_STATIC_RANGE, patched[end + 1].opcode, "helper call")
        assertEquals((self..self + 4).toList(), patched[end + 1].arguments(), "helper arguments")
        val helperCall = patched[end + 1].call()!!
        assertEquals("${engine.type}->$BLOCK_PATTERNS_HELPER(${engine.type}I$STRING$STRING$ARRAY_LIST)$ARRAY_LIST", helperCall.toString(), "helper")
        assertEquals(Opcode.MOVE_RESULT_OBJECT, patched[end + 2].opcode, "helper result")
        assertEquals(result, patched[end + 2].register(), "helper result register")
        val toReturn = stock.branches().filter { stock.branchTarget(it) == end }
        assertTrue(toReturn.isNotEmpty(), "the rule loop no longer branches to the return")
        toReturn.forEach { assertEquals(end, patched.branchTarget(it), "the branch at $it skips the helper") }

        // 3. The helper: a stock match or no pattern match returns the list untouched, else one FilterMatch is added.
        val helper = engine.methods.single { it.name == BLOCK_PATTERNS_HELPER }
        val h = helper.instructions()
        val p0 = helper.implementation!!.registerCount - 5
        val last = h.lastIndex
        assertTrue(h[last].opcode == Opcode.RETURN_OBJECT && h[last].register() == p0 + 4, "the helper does not return its list")
        assertEquals(1, h.count { it.opcode == Opcode.RETURN_OBJECT }, "helper returns")
        assertEquals("$ARRAY_LIST->isEmpty()Z", h[0].call().toString(), "the helper does not look at the stock matches first")
        assertEquals(listOf(p0 + 4), h[0].arguments(), "isEmpty argument")
        assertTrue(h[2].opcode == Opcode.IF_EQZ && h[2].register() == h[1].register(), "no branch on the stock matches")
        val ask = h.indices.single { h[it].call()?.definingClass == BLOCK_PATTERNS }
        assertEquals("$BLOCK_PATTERNS->blocks(Ljava/lang/Object;$STRING$STRING)Z", h[ask].call().toString(), "extension call")
        val (util, number, other) = h[ask].arguments()
        val source = h.subList(0, ask)
        val utilField = source.single { it.opcode == Opcode.IGET_OBJECT }
        assertEquals("Lcom/google/i18n/phonenumbers/PhoneNumberUtil;", utilField.field()!!.type, "first argument")
        assertEquals(util to p0, (utilField as TwoRegisterInstruction).let { it.registerA to it.registerB }, "PhoneNumberUtil registers")
        assertEquals(listOf(number to p0 + 2, other to p0 + 3), source.filter { it.opcode == Opcode.MOVE_OBJECT_FROM16 }
            .map { (it as TwoRegisterInstruction).registerA to it.registerB }, "number registers")
        assertTrue(h[ask + 2].opcode == Opcode.IF_EQZ && h[ask + 2].register() == h[ask + 1].register(), "no branch on the answer")
        assertEquals(listOf(2, ask + 2), h.branches(), "helper branches")
        h.branches().forEach { assertEquals(last, h.branchTarget(it), "the branch at $it does not leave the list as it is") }
        val init = h.indices.single { h[it].call()?.name == "<init>" }
        assertEquals("$BLOCKING_MODEL/FilterMatch;", h[init].call()!!.definingClass, "match type")
        assertEquals((0..13).toList(), h[init].arguments(), "match arguments")
        assertEquals(
            listOf(3 to "FILTER_BLACKLISTED", 4 to "BLACKLISTED_WILDCARD", 5 to "PRIVATE", 7 to "NONE_NEEDED", 9 to "CONTAIN"),
            h.filter { it.opcode == Opcode.SGET_OBJECT }.map { it.register() to it.field()!!.name }, "match constants",
        )
        assertEquals(-1L, (h.single { it.opcode == Opcode.CONST_WIDE_16 } as WideLiteralInstruction).wideLiteral, "match id")
        assertEquals(listOf(6, 8, 10, 11, 12, 13), h.filter { it.opcode == Opcode.CONST_4 && (it as NarrowLiteralInstruction).narrowLiteral == 0 }
            .map { it.register() }, "match without a label, count, category, time or flags")
        val add = h.indices.single { h[it].call()?.name == "add" }
        assertEquals(listOf(1, 0), h[add].arguments(), "add arguments")
        assertTrue(add > init && (h[add - 1] as TwoRegisterInstruction).let { it.registerA == 1 && it.registerB == p0 + 4 }, "the match goes to another list")

        // 4. Both callers ask the lazy contact check before the series step, and a contact returns without reaching it.
        val callers = engine.methods.filter { m -> m.instructions().any { it.call()?.let { c -> c.name == series.name && c.parameterTypes == series.parameterTypes && c.definingClass == engine.type } == true } }
        assertEquals(2, callers.size, "callers of the series step: ${callers.map { it.name }}")
        for (caller in callers) {
            val c = caller.instructions()
            val step = c.indexOfFirst { it.call()?.let { r -> r.name == series.name && r.parameterTypes == series.parameterTypes && r.definingClass == engine.type } == true }
            val contact = c.indexOfFirst { it.call()?.toString() == "Lkotlin/Lazy;->getValue()Ljava/lang/Object;" }
            assertTrue(contact in 0 until step, "${caller.name}: no contact check before the series step")
            val branch = (contact until step).first { c[it] is OffsetInstruction }
            assertTrue(branch - contact <= 5 && c.subList(contact, branch).any { it.call()?.name == "booleanValue" }, "${caller.name}: contact branch")
            var at = when (c[branch].opcode) {
                Opcode.IF_EQZ -> branch + 1
                Opcode.IF_NEZ -> c.branchTarget(branch)
                else -> error("${caller.name}: contact check followed by ${c[branch].opcode}")
            }
            while (c[at].opcode != Opcode.RETURN_OBJECT) {
                assertTrue(c[at].opcode == Opcode.SGET_OBJECT, "${caller.name}: a contact runs ${c[at].shape()} before the return")
                at++
            }
        }
    }

    private fun assertCallLogTime(classes: List<ClassDef>) {
        val row = classes.single { cls ->
            cls.methods.any { m -> m.name == "toString" && m.instructions().any { it.string()?.startsWith("CallLogHistoryEntryData(primaryHistoryEventId=") == true } }
        }.type
        val builder = classes.flatMap { it.methods }.single { m ->
            m.returnType == row && m.instructions().any { it.call()?.name == CALL_LOG_TIME_HELPER }
        }
        val stock = (StockMethods.find(builder) ?: error("stock row builder not found")).instructions()
        val patched = builder.instructions()

        // 1. Only the target of the one time call changed, with the stock registers.
        val at = stock.indices.single {
            stock[it].opcode == Opcode.INVOKE_STATIC && stock[it].call()!!.let { c -> c.returnType == STRING && c.parameterTypes.map(CharSequence::toString) == listOf(CONTEXT, "J") }
        }
        val stockCall = stock[at].call()!!
        assertEquals(stock.size, patched.size, "row builder size")
        for (i in stock.indices) if (i != at) assertEquals(stock[i].shape(), patched[i].shape(), "row builder instruction $i")
        assertEquals(Opcode.INVOKE_STATIC, patched[at].opcode, "time call")
        assertEquals("${builder.definingClass}->$CALL_LOG_TIME_HELPER(${CONTEXT}J)$STRING", patched[at].call().toString(), "time call target")
        assertEquals(stock[at].arguments(), patched[at].arguments(), "time call registers")

        // 2. The helper: stock text, then the extension with the same context and time plus that text.
        val helper = classes.single { it.type == builder.definingClass }.methods.single { it.name == CALL_LOG_TIME_HELPER }
        val h = helper.instructions()
        assertEquals(4, helper.implementation!!.registerCount, "helper registers")
        assertEquals(
            listOf(Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT_OBJECT, Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT_OBJECT, Opcode.RETURN_OBJECT),
            h.map { it.opcode }, "helper",
        )
        assertEquals(stockCall.toString(), h[0].call().toString(), "the helper does not ask the stock method")
        assertEquals(listOf(1, 2, 3), h[0].arguments(), "stock call arguments")
        assertEquals("$CALL_LOG_TIME->withTime(${CONTEXT}J$STRING)$STRING", h[2].call().toString(), "extension call")
        assertEquals(listOf(1, 2, 3, 0), h[2].arguments(), "extension arguments")
        assertEquals(listOf(0, 0, 0), listOf(h[1], h[3], h[4]).map { it.register() }, "helper result")

        // 3. The stock formatter's other caller is untouched.
        val others = classes.flatMap { it.methods }.filter { m -> m.name != CALL_LOG_TIME_HELPER && m.instructions().any { it.call()?.toString() == stockCall.toString() } }
        assertEquals(1, others.size, "other callers of the stock time text: ${others.map { "${it.definingClass}->${it.name}" }}")
    }
}
