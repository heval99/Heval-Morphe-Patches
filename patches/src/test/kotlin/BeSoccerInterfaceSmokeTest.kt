import app.template.patches.besoccer.nags.FEATURES_DIALOG
import app.template.patches.besoccer.nags.REVIEWED_KEY
import app.template.patches.besoccer.nags.SUBSCRIPTION_DIALOG
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

private const val HOME = "Lcom/rdf/resultados_futbol/ui/home/BeSoccerHomeActivity;"
private const val MENU_ITEM = "Landroid/view/MenuItem;"

class BeSoccerInterfaceSmokeTest {

    @TempDir
    lateinit var workDir: File

    private fun Instruction.string() = ((this as? ReferenceInstruction)?.reference as? StringReference)?.string
    private fun Method.strings() = instructions().mapNotNull { it.string() }
    private fun List<ClassDef>.method(label: String, predicate: (Method) -> Boolean): Method =
        flatMap { it.methods }.filter { it.implementation != null && predicate(it) }.let {
            assertEquals(1, it.size, "$label: ${it.map { m -> "${m.definingClass}->${m.name}" }}")
            it.single()
        }

    private fun stock(method: Method) = StockMethods.find(method) ?: error("no stock ${method.definingClass}->${method.name}")

    @Test
    fun `Disable nags and Hide main tabs change only the popup tests and the tab loop`() {
        val root = repoRoot()
        val apk = File(root, "apks/besoccer/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        // News and Transfers are the defaults; Explore is added, Favorites stays.
        val classes = applyPatches(
            apk = apk, workDir = workDir, pkg = "com.resultadosfutbol.mobile", version = "6.8.0",
            patchNames = setOf("Disable nags", "Hide main tabs"),
            allPatches = loadAllPatches(newestPatchBundle(root)),
            options = mapOf("Hide main tabs" to mapOf("hideExplore" to true)),
        )

        // Home popups: each test's own register is false right before the test, and a jump to the test runs that too.
        val markers = listOf(FEATURES_DIALOG, SUBSCRIPTION_DIALOG, REVIEWED_KEY)
        val home = classes.method("home popups") { m -> m.name == "invoke" && m.strings().containsAll(markers) }
        val stockCode = stock(home).instructions()
        val patched = home.instructions()
        val added = markers.map { marker ->
            val stockAt = stockCode.indexOfFirst { it.string() == marker }
            val stockTest = (stockAt downTo 0).first { stockCode[it].opcode == Opcode.IF_EQZ }
            val at = patched.indexOfFirst { it.string() == marker }
            val test = (at downTo 0).first { patched[it].opcode == Opcode.IF_EQZ }
            assertEquals(stockCode[stockTest].code(), patched[test].code(), "$marker: the test changed")
            val register = (stockCode[stockTest] as OneRegisterInstruction).registerA
            val force = patched[test - 1]
            assertTrue(
                force.opcode == Opcode.CONST_4 && (force as OneRegisterInstruction).registerA == register &&
                    (force as NarrowLiteralInstruction).narrowLiteral == 0,
                "$marker: v$register is not set to false before its test: ${force.code()}",
            )
            assertEquals(emptyList<Int>(), branchesTo(patched, test), "$marker: a jump skips the change")
            assertEquals(branchesTo(stockCode, stockTest).size, branchesTo(patched, test - 1).size, "$marker: jumps to the test")
            test - 1
        }
        assertEquals(3, added.toSet().size, "each popup has its own test")
        assertEquals(stock(home).code(), patched.filterIndexed { i, _ -> i !in added }.let { rest ->
            rest.filterIndexed { i, insn -> insn.opcode != Opcode.NOP || rest.getOrNull(i + 1)?.opcode?.name?.endsWith("-payload") != true }
        }.map { it.code() }, "the rest of the home popups method")
        // The skipped subscription popup still leads to the write that marks the home screen as ready.
        val ready = patched.indices.filter { patched[it].opcode == Opcode.IPUT_BOOLEAN && HOME in patched[it].code() }
        val skip = branchTargetOf(patched, added[1] + 1)
        assertTrue(ready.any { it in skip..skip + 8 }, "the skipped popup does not reach the ready flag: $ready, $skip")

        val survey = classes.method("survey") { m -> m.returnType == "V" && m.parameterTypes.isEmpty() && "SurveyDialogFragment" in m.strings() }
        assertEquals(Opcode.RETURN_VOID, survey.instructions().first().opcode, "the survey is still shown")
        assertEquals(stock(survey).code(), survey.code().drop(1), "the rest of the survey method")

        // Tabs: a block in front of the loop's title lookup, built from the loop's own registers.
        val onCreate = classes.single { it.type == HOME }.methods.single { it.name == "onCreate" }
        val before = stock(onCreate).code()
        val after = onCreate.code()
        val get = before.indexOfFirst { it.startsWith("invoke-interface") && "Landroid/view/Menu;->getItem(I)" in it }
        val item = before[get + 1].substringAfter(" v").toInt()
        val a = before[get + 3].substringAfter(" v").substringBefore(' ').toInt()
        val b = before[get + 5].substringAfter(" v").toInt()
        val size = after.size - before.size
        val block = after.subList(get + 2, get + 2 + size)
        assertEquals(before, after.take(get + 2) + after.drop(get + 2 + size), "the rest of onCreate")
        assertEquals("invoke-interface[$item] $MENU_ITEM->getItemId()I", block[0])
        assertEquals("move-result v$a", block[1])
        val ids = Regex("const v$b #(-?\\d+)").let { r -> block.mapNotNull { r.matchEntire(it)?.groupValues?.get(1)?.toInt() } }
        assertEquals(3, ids.toSet().size, "Explore, Transfers and News: $block")
        assertTrue(ids.all { it ushr 24 == 0x7f }, "not app resource ids: $ids")
        assertEquals(3, block.count { it == "if-ne v$a v$b" }, "one comparison per tab: $block")
        assertEquals(3, block.count { it == "invoke-interface[$item, $b] $MENU_ITEM->setVisible(Z)$MENU_ITEM" }, "one hide per tab: $block")
        // An item that is no match skips exactly its own hide.
        val insns = onCreate.instructions()
        val start = insns.indexOfFirst { it.calledMethod()?.let { m -> m.definingClass == MENU_ITEM && m.name == "getItemId" } == true }
        insns.indices.filter { it > start && it < start + size && insns[it].opcode == Opcode.IF_NE }.forEach { test ->
            assertEquals(test + 3, branchTargetOf(insns, test), "a tab that is kept does not skip its hide")
        }
    }
}
