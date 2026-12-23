import app.template.patches.castbox.tabs.CASTBOX_MAIN
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class CastboxInterfaceSmokeTest {

    @TempDir
    lateinit var workDir: File

    @Test
    fun `Hide Community tab hides one button and no page`() {
        val root = repoRoot()
        val apk = File(root, "apks/castbox/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        val classes = applyPatches(
            apk = apk, workDir = workDir, pkg = "fm.castbox.audiobook.radio.podcast", version = "11.27.0-261014339",
            patchNames = setOf("Hide Community tab"),
            allPatches = loadAllPatches(newestPatchBundle(root)),
        )

        val button = classes.theMethod("button") { it.definingClass == CASTBOX_MAIN && it.returnType == "Landroid/view/View;" && it.parameterTypes.size == 3 && "Invalid position: " in it.stringsOf() }
        val stock = stockOf(button).instructions()
        // The branch for position 1 (the second page) is the Community one: "if (position == 1) goto".
        val one = stock.indexOfFirst { it.opcode == Opcode.CONST_4 && (it as NarrowLiteralInstruction).narrowLiteral == 1 }
        val test = stock[one + 1]
        assertEquals(Opcode.IF_EQ, test.opcode, "the test for position 1")
        assertEquals(stock[one].registerOf(), (test as TwoRegisterInstruction).registerB, "the test for position 1")
        val branch = branchTargetOf(stock, one + 1)
        val end = (branch until stock.size).first { stock[it].opcode == Opcode.RETURN_OBJECT }
        val view = stock[end].registerOf()
        val scratch = stock[branch].registerOf()
        assertInserted(
            "button", button,
            mapOf(end to listOf("const/16 v$scratch #8", "invoke-virtual[$view, $scratch] Landroid/view/View;->setVisibility(I)V")),
            takesJumps = false,
        )
    }
}
