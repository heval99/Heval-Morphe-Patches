import app.template.patches.myfitnesspal.misc.streaks.MFP_PENDING_STREAK
import app.template.patches.myfitnesspal.misc.streaks.showsStreak
import app.template.patches.myfitnesspal.tabs.isTabListBuilder
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class MyFitnessPalInterfaceSmokeTest {

    @TempDir
    lateinit var workDir: File

    @Test
    fun `Hide main tabs takes the chosen tabs out and Disable streak popups shows none`() {
        val root = repoRoot()
        val apk = File(root, "apks/myfitnesspal/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        val classes = applyPatches(
            apk = apk, workDir = workDir, pkg = "com.myfitnesspal.android", version = "26.50.0",
            patchNames = setOf("Hide main tabs", "Disable streak popups"),
            allPatches = loadAllPatches(newestPatchBundle(root)),
            options = mapOf("Hide main tabs" to mapOf("hideCoach" to true)),
        )

        // Plan is the default; Coach is added.
        val builder = classes.theMethod("tab list") { it.isTabListBuilder() }
        assertTrue(classes.single { it.type == builder.returnType }.methods.any { m -> m.stringsOf().any { it.startsWith("MainUiState(") } }, "not the main screen's state")
        val stock = stockOf(builder).instructions()
        val store = stock.indexOfFirst { it.opcode == Opcode.IPUT_OBJECT && it.fieldOf()!!.type == "Ljava/util/ArrayList;" }
        val list = (stock[store] as TwoRegisterInstruction).registerA
        fun tab(id: String) = stock.mapNotNull { it.fieldOf() }.first { field ->
            field.type == field.definingClass && classes.single { it.type == field.type }.methods.any { it.name == "<init>" && id in it.stringsOf() }
        }
        assertInserted(
            "tab list", builder,
            mapOf(store to listOf("meal_planner", "coach").flatMap { listOf("sget-object v0 ${tab(it)}", "invoke-virtual[$list, 0] Ljava/util/ArrayList;->remove(Ljava/lang/Object;)Z") }),
            takesJumps = false,
        )
        assertTrue(stock.drop(store).none { line -> Regex("""\bv?0\b""").containsMatchIn(line.code().substringBefore(" L").substringAfter(' ')) }, "stock still reads v0 after the list")

        val save = classes.theMethod("save") { it.returnType == "V" && it.parameterTypes.size == 1 && it.stringsOf().containsAll(MFP_PENDING_STREAK) }
        assertInserted("celebration", classes.theMethod("celebration") { it.definingClass == save.definingClass && stockOf(it).showsStreak(save) }, mapOf(0 to listOf("return-void")))
        assertEquals(stockOf(save).code(), save.code(), "the saved celebration")
    }
}
