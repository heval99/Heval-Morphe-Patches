import app.template.patches.guardian.tabs.GUARDIAN_TAB
import app.template.patches.guardian.tabs.guardianTab
import com.android.tools.smali.dexlib2.Opcode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class GuardianInterfaceSmokeTest {

    @TempDir
    lateinit var workDir: File

    @Test
    fun `Hide main tabs leaves the chosen tabs out of the list`() {
        val root = repoRoot()
        val apk = File(root, "apks/guardian/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        val classes = applyPatches(
            apk = apk, workDir = workDir, pkg = "com.guardian", version = "6.244.23717",
            patchNames = setOf("Hide main tabs"),
            allPatches = loadAllPatches(newestPatchBundle(root)),
            options = mapOf("Hide main tabs" to mapOf("hidePodcasts" to true)),
        )

        // Puzzles is the default; Podcasts is added. The constants are renamed: "name", then its field.
        val clinit = classes.single { it.type == GUARDIAN_TAB }.method("<clinit>").instructions()
        fun field(tab: String) = clinit.drop(clinit.indexOfFirst { it.stringOf() == tab }).first { it.opcode == Opcode.SPUT_OBJECT }.fieldOf()!!.name

        val model = classes.theMethod("home model") { m ->
            m.name == "<init>" && m.definingClass != GUARDIAN_TAB && m.instructions().any { it.guardianTab() != null }
        }
        val stock = stockOf(model).instructions()
        assertEquals(listOf("Home", "MyGuardian", "Podcasts", "Puzzles", "Menu").map { field(it) }, stock.mapNotNull { it.guardianTab() }, "stock tabs")
        val adds = listOf("Podcasts", "Puzzles").map { tab -> stock.indexOfFirst { it.guardianTab() == field(tab) } + 2 }
        adds.forEach { assertEquals("add", stock[it].calledMethod()?.name, "what follows the tab") }
        assertRemoved("home model", model, adds.toSet())
    }
}
