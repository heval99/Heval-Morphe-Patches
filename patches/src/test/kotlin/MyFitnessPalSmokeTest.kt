import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

private const val PKG = "com.myfitnesspal.android"
private const val ENTITLEMENTS = "Lcom/myfitnesspal/queryenvoy/domain/model/subscriptions/entitlements/"

private val MFP_PATCHES = setOf(
    "Enable Premium+",
)

class MyFitnessPalSmokeTest {

    @TempDir
    lateinit var workDir: File

    private fun Method.params(): List<String> = parameterTypes.map(CharSequence::toString)

    private fun ReferenceInstruction?.field(): FieldReference? = this?.reference as? FieldReference

    private fun assertReturnsEnumConstant(
        method: Method,
        enumType: String,
        field: String,
        label: String,
    ) {
        val insns = method.instructions()
        val first = insns.getOrNull(0) as? ReferenceInstruction
        val ref = first.field()
        assertTrue(
            first != null && first.opcode == Opcode.SGET_OBJECT &&
                ref != null && ref.definingClass == enumType && ref.name == field,
            "$label does not return $enumType.$field; first instruction is ${first?.opcode} $ref",
        )
        assertTrue(
            insns.getOrNull(1)?.opcode == Opcode.RETURN_OBJECT,
            "$label does not return immediately; second instruction is ${insns.getOrNull(1)?.opcode}",
        )
    }

    /** The companion's static (String) -> enum parser, found by shape like the patch does. */
    private fun List<ClassDef>.companionParser(enumType: String): Method =
        filter { it.type.startsWith(enumType.removeSuffix(";") + "\$") }
            .flatMap { it.methods }
            .filter {
                AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == enumType &&
                    it.params() == listOf("Ljava/lang/String;")
            }
            .singleOrNull() ?: error("no single (String) -> $enumType companion parser")

    @Test
    fun `MyFitnessPal patches force the entitlement parsers`() {
        val root = repoRoot()
        val apk = File(root, "apks/myfitnesspal/base.apk")

        // The APK lives in the gitignored apks/ directory. Skip rather than fail when it is
        // absent, so CI stays green; locally it is present and the test really runs.
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        val classes = applyPatches(
            apk = apk,
            workDir = workDir,
            pkg = PKG,
            version = "26.47.0",
            patchNames = MFP_PATCHES,
            allPatches = loadAllPatches(newestPatchBundle(root)),
        )

        // Enable Premium+: both server-string parsers return the top constant at once.
        assertReturnsEnumConstant(
            classes.companionParser("${ENTITLEMENTS}Entitlement;"),
            enumType = "${ENTITLEMENTS}Entitlement;",
            field = "Entitled",
            label = "Entitlement parser",
        )
        assertReturnsEnumConstant(
            classes.companionParser("${ENTITLEMENTS}Tier;"),
            enumType = "${ENTITLEMENTS}Tier;",
            field = "PremiumPlus",
            label = "Tier parser",
        )
    }
}
