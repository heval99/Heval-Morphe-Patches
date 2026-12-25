import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The check [applyPatches] makes over the code the patches wrote, on a small stock app and a patched one. */
class PatchRunChecksTest {
    private val public = AccessFlags.PUBLIC.value
    private val static = public or AccessFlags.STATIC.value

    private fun method(owner: String, name: String, flags: Int, returns: String, vararg parameters: String) =
        ImmutableMethod(owner, name, parameters.map { ImmutableMethodParameter(it, null, null) }, returns, flags, null, null, null)

    private fun type(name: String, flags: Int, vararg methods: ImmutableMethod, parent: String = "Ljava/lang/Object;") =
        ImmutableClassDef(name, flags, parent, null, null, null, null, methods.toList())

    /** Lprobe/App; with `target(I)V` holding [smali] (v0..v3 are free, p0 = v4, p1 = v5) and a small app around it. */
    private fun app(smali: String): List<ClassDef> {
        val code = ImmutableMethodImplementation(6, listOf(ImmutableInstruction10x(Opcode.RETURN_VOID)), null, null)
        val target = MutableMethod(
            ImmutableMethod("Lprobe/App;", "target", listOf(ImmutableMethodParameter("I", null, null)), "V", public, null, null, code),
        )
        target.addInstructionsWithLabels(0, smali)
        return listOf(
            type("Lprobe/App;", public, ImmutableMethod.of(target), parent = "Landroid/app/AppComponentFactory;"),
            type("Lprobe/Face;", public or AccessFlags.INTERFACE.value or AccessFlags.ABSTRACT.value, method("Lprobe/Face;", "go", public or AccessFlags.ABSTRACT.value, "V")),
            type("Lprobe/Tool;", public, method("Lprobe/Tool;", "help", static, "V")),
            type(
                "Lprobe/Log;", public,
                method("Lprobe/Log;", "number", static, "V", "I"), method("Lprobe/Log;", "text", static, "V", "Ljava/lang/String;"),
                method("Lprobe/Log;", "wide", static, "V", "J"), method("Lprobe/Log;", "count", static, "I"),
            ),
            // What R8 leaves of the framework's class in some apps.
            type("Landroid/app/AppComponentFactory;", public),
        )
    }

    private fun refused(stock: String, patched: String) = app(patched).let { refusedByAndroid(it, changedMethods(app(stock), it)) }

    private fun assertFound(expected: String, smali: String) {
        val found = refused("nop", smali)
        assertTrue(found.size == 1 && expected in found.single(), "wanted \"$expected\", got $found")
        assertTrue("Lprobe/App;->target #" in found.single(), "the method is not named: $found")
    }

    @Test
    fun `finds registers that do not hold what they are used as`() {
        assertFound("v2 is not set on every path", "invoke-static {v2}, Lprobe/Log;->number(I)V")
        assertFound("v5 is a number, not an object", "invoke-static {p1}, Lprobe/Log;->text(Ljava/lang/String;)V")
        assertFound("v4 is a Lprobe/App;, not a number", "invoke-static {p0}, Lprobe/Log;->number(I)V")
        assertFound("does not follow a call", "invoke-static {}, Lprobe/Log;->count()I\nnop\nmove-result v0")
        assertFound("passes 1 registers", "invoke-static {p1}, Lprobe/Log;->wide(J)V")
        assertFound(
            "different kinds of value",
            "if-eqz p1, :object\nconst/16 v0, 0x5\ngoto :use\n:object\nmove-object v0, p0\n:use\ninvoke-static {v0}, Lprobe/Log;->number(I)V",
        )
    }

    @Test
    fun `finds calls that do not fit their target`() {
        assertFound("is an interface", "const/4 v0, 0x0\ninvoke-virtual {v0}, Lprobe/Face;->go()V")
        assertFound("does not exist", "invoke-interface {p0}, Lprobe/App;->target()V")
        assertFound("is a class", "invoke-interface {p0, p1}, Lprobe/App;->target(I)V")
        assertFound("is static", "const/4 v0, 0x0\ninvoke-virtual {v0}, Lprobe/Tool;->help()V")
        assertFound("Lprobe/Tool;->gone()V does not exist", "invoke-static {}, Lprobe/Tool;->gone()V")
    }

    @Test
    fun `accepts correct code and what the app itself does`() {
        assertEquals(
            emptyList<String>(),
            refused(
                "nop",
                "const/4 v0, 0x0\ninvoke-static {v0}, Lprobe/Log;->text(Ljava/lang/String;)V\ninvoke-static {}, Lprobe/Tool;->help()V\n" +
                    "invoke-virtual {p0}, Ljava/lang/Object;->hashCode()I\nmove-result v0\nif-eqz v0, :end\n" +
                    "invoke-virtual {p0, p1}, Lprobe/App;->target(I)V\n:end\nnop",
            ),
        )
        val quirk = "invoke-static {v2}, Lprobe/Log;->number(I)V"
        assertEquals(emptyList<String>(), refused(quirk, "nop\n$quirk"))
        assertTrue(refused(quirk, "nop\n$quirk\n$quirk").size == 1, "a second one is the patch's")
    }

    /** A patch run alone brings the whole extension: a class nobody asks may miss the settings screen, a hooked one may not. */
    @Test
    fun `finds a missing class of ours only behind a hook`() {
        val name = "Lapp/template/extension/probe/Screen;"
        val ask = app("invoke-static {}, Lapp/template/extension/Missing;->isOn()V").first().methods.single().implementation!!
        val screen = type(name, public, ImmutableMethod(name, "open", emptyList(), "V", static, null, null, ask))
        fun refusedWith(smali: String) = (app(smali) + screen).let { refusedByAndroid(it, changedMethods(app("nop"), it)) }
        assertEquals(emptyList<String>(), refusedWith("nop\nnop"))
        val found = refusedWith("invoke-static {}, $name->open()V")
        assertTrue(found.size == 1 && "Lapp/template/extension/Missing; does not exist" in found.single(), "$found")
    }

    @Test
    fun `asks Android's class, not the app's empty copy of it`() = assertEquals(
        emptyList<String>(),
        refused(
            "nop",
            "const/4 v0, 0x0\ninvoke-super {p0, v0, v0, v0}, Landroid/app/AppComponentFactory;->instantiateActivity" +
                "(Ljava/lang/ClassLoader;Ljava/lang/String;Landroid/content/Intent;)Landroid/app/Activity;\nmove-result-object v0",
        ),
    )
}
