import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

private const val PKG = "com.intsig.camscanner"
private const val VERSION = "7.29.6.2611250000"
private const val VERSION_CODE = 72961

private val PATCHES = setOf(
    "Disable ads",
    "Enable Premium",
    "Remove PDF watermark",
    "Hide piracy warning",
    "Disable telemetry",
)

private const val CONTEXT = "Landroid/content/Context;"
private const val OBJECT = "Ljava/lang/Object;"

class CamScannerSmokeTest {

    @TempDir
    lateinit var workDir: File

    @Test
    fun `CamScanner ads, premium, watermark, piracy and telemetry are patched`() {
        val root = repoRoot()
        val apk = File(root, "apks/camscanner/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        val classes = applyPatches(
            apk = apk,
            workDir = workDir,
            pkg = PKG,
            version = VERSION,
            patchNames = PATCHES,
            allPatches = loadAllPatches(newestPatchBundle(root)),
            versionCode = VERSION_CODE,
        )
        val byType = classes.associateBy { it.type }
        val diagnostics = "emitted classes=${classes.size}"

        fun klass(type: String) = byType[type] ?: error("$type not found\n$diagnostics")
        fun method(type: String, name: String, params: List<String> = emptyList()) =
            klass(type).method(name, params)

        // Ads: every interceptor bridge returns true.
        for (type in listOf(
            "Lcom/intsig/advertisement/interfaces/interceptor/AppInterceptor;",
            "Lcom/intsig/advertisement/interfaces/interceptor/PositionInterceptor;",
            "Lcom/intsig/advertisement/interfaces/interceptor/ItemHolderInterceptor;",
            "Lcom/intsig/advertisement/interfaces/interceptor/SourceInterceptor;",
        )) {
            val bridge = klass(type).methods.firstOrNull {
                it.returnType == "Z" && it.parameterTypes == listOf(CONTEXT, OBJECT, OBJECT)
            } ?: error("$type ad bridge not found\n$diagnostics")
            assertForcedBoolean(bridge, expected = true, label = type, diagnostics = diagnostics)
        }

        // Premium: local vip boolean/status/expiry, VipUtil, the Flutter query and KEY_SYNC.
        val account = klass("Lcom/intsig/comm/account_data/AccountPreference;")
        assertForcedBoolean(
            methodWithString(account, "qp3sdjd30renew02sd", "Z", emptyList()),
            true,
            "AccountPreference.o8",
            diagnostics,
        )
        assertReturnsWide(
            methodWithString(account, "qp3sdjd79xhdas02sd", "J", emptyList()),
            1L,
            "AccountPreference.status",
            diagnostics,
        )
        assertReturnsWide(
            methodWithString(account, "tkreds3sdvv22ccsx3xd3", "J", emptyList()),
            9999999999L,
            "AccountPreference.expiry",
            diagnostics,
        )
        assertForcedBoolean(
            methodWithString(account, "account_state", "Z", listOf(CONTEXT)),
            true,
            "AccountPreference.accountState",
            diagnostics,
        )
        assertForcedBoolean(
            methodWithString(account, "KEY_SYNC", "Z", emptyList()),
            true,
            "AccountPreference.keySync",
            diagnostics,
        )
        assertForcedBoolean(
            methodWithString(
                klass("Lcom/intsig/camscanner/util/VipUtil;"),
                "5c65f9ecd002f4af",
                "Z",
                listOf(CONTEXT),
            ),
            true,
            "VipUtil",
            diagnostics,
        )

        // Watermark, piracy dialog and toast, and the LogAgent Init overloads.
        assertForcedBoolean(
            methodWithString(
                klass("Lcom/intsig/camscanner/share/rights/ShareRightsUtil;"),
                "checkWatermarkHidden -> watermarkFreeSwitch = ",
                "Z",
                listOf("Lkotlin/jvm/functions/Function0;"),
            ),
            true,
            "ShareRightsUtil.checkWatermarkHidden",
            diagnostics,
        )
        assertForcedBoolean(
            method(
                "Lcom/intsig/camscanner/business/PirateAppControl;",
                "O8",
                listOf(CONTEXT, "Lcom/intsig/callback/DialogDismissListener;"),
            ),
            true,
            "PirateAppControl.O8",
            diagnostics,
        )
        assertReturnsEarlyVoid(
            method("Lcom/intsig/camscanner/business/PirateAppControl;", "Oo08", listOf(CONTEXT)),
            "PirateAppControl.Oo08",
            diagnostics,
        )

        val initMethods = klass("Lcom/intsig/logagent/LogAgent;").methods.filter {
            it.name == "Init" && it.returnType == "I"
        }
        assertEquals(3, initMethods.size, "expected three LogAgent.Init overloads\n$diagnostics")
        initMethods.forEachIndexed { index, method ->
            assertReturnsInt(method, 0, "LogAgent.Init#$index", diagnostics)
        }
    }
}

private fun assertReturnsWide(
    method: Method,
    expected: Long,
    label: String,
    diagnostics: String,
) {
    val instructions = method.instructions()
    val first = instructions.getOrNull(0) as? WideLiteralInstruction
    assertTrue(
        first != null && first.wideLiteral == expected,
        "$label was not forced to $expected; first instruction is ${instructions.getOrNull(0)?.opcode}\n$diagnostics",
    )
    assertTrue(
        instructions.getOrNull(1)?.opcode == Opcode.RETURN_WIDE,
        "$label does not return the wide constant; second instruction is ${instructions.getOrNull(1)?.opcode}\n$diagnostics",
    )
}

private fun methodWithString(
    klass: ClassDef,
    value: String,
    returnType: String,
    parameters: List<String>,
): Method = klass.methods
    .filter { it.returnType == returnType && it.parameterTypes == parameters }
    .firstOrNull { method ->
        method.instructions().any { instruction ->
            val reference = (instruction as? ReferenceInstruction)?.reference as? StringReference
            reference?.string == value
        }
    }
    ?: error("no $returnType ${klass.type} method with \"$value\"")
