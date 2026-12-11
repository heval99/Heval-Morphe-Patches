import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

internal const val ADGUARD_PKG = "com.adguard.android"
internal const val ADGUARD_VERSION = "4.16.2"

/** AdGuard for phones and tablets (issue #221's "mobile app"; official CDN APK). */
private const val ADGUARD_PHONE_VERSION_CODE = 42422001

class AdGuardSmokeTest {

    @TempDir
    lateinit var workDir: File

    @Test
    fun `AdGuard premium state is forced to a lifetime license`() {
        val root = repoRoot()
        val apk = File(root, "apks/adguard/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")
        assertAdGuardPremium(root, workDir, apk, ADGUARD_PHONE_VERSION_CODE, expectActivateLicenseKey = true)
    }
}

/**
 * The "Enable Premium" assertions for one AdGuard fixture. Shared with AdGuardTvSmokeTest: the two
 * builds are separate R8 runs (PlusManager LK0/b vs LE0/b), so nothing here may name an obfuscated
 * class, method or field - every check finds its target by the shape and strings the patch itself
 * relies on.
 */
internal fun assertAdGuardPremium(
    root: File,
    workDir: File,
    apk: File,
    versionCode: Int,
    expectActivateLicenseKey: Boolean,
) {
    val classes = applyPatches(
        apk = apk,
        workDir = workDir,
        pkg = ADGUARD_PKG,
        version = ADGUARD_VERSION,
        patchNames = setOf("Enable Premium"),
        allPatches = loadAllPatches(newestPatchBundle(root)),
        versionCode = versionCode,
    )
    val methods = classes.flatMap { it.methods }
    val diagnostics = "$apk: emitted classes=${classes.size}, methods=${methods.size}"

    val helper = methods.firstOrNull { it.name == "getPaidLicense" }
    assertTrue(helper != null, "the injected getPaidLicense helper was not found ($diagnostics)")
    helper!!

    val helperInstructions = helper.instructions()
    assertTrue(
        helperInstructions.firstOrNull()?.opcode == Opcode.NEW_INSTANCE,
        "getPaidLicense does not construct the PaidLicense first ($diagnostics)",
    )
    assertTrue(
        helperInstructions.lastOrNull()?.opcode == Opcode.RETURN_OBJECT,
        "getPaidLicense does not return the PaidLicense ($diagnostics)",
    )

    val helperClass = helper.definingClass
    val callers = methods.filter { method ->
        method.instructions().any { instruction ->
            val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            reference?.definingClass == helperClass && reference.name == "getPaidLicense"
        }
    }
    assertTrue(
        callers.size >= 3,
        "expected getCachedPlusState, fetchAndUpdatePlusState and fetchPlusStateForPromo to call " +
            "the helper; found ${callers.size} caller(s) ($diagnostics)",
    )

    val returningCallers = callers.filter { method ->
        val instructions = method.instructions()
        instructions.getOrNull(0)?.opcode == Opcode.INVOKE_STATIC &&
            instructions.getOrNull(1)?.opcode == Opcode.MOVE_RESULT_OBJECT &&
            instructions.getOrNull(2)?.opcode == Opcode.RETURN_OBJECT
    }
    assertTrue(
        returningCallers.size >= 3,
        "expected at least three methods to return the helper immediately; found " +
            "${returningCallers.size} ($diagnostics)",
    )

    val setter = methods.firstOrNull { method ->
        method.returnType == "V" &&
            method.parameterTypes.size == 1 &&
            method.instructions().getOrNull(0)?.opcode == Opcode.INVOKE_STATIC &&
            method.instructions().getOrNull(1)?.opcode == Opcode.MOVE_RESULT_OBJECT
    }
    assertTrue(
        setter != null,
        "the one-argument setPlusState overload does not overwrite its state with the helper " +
            "($diagnostics)",
    )

    // activateLicenseKey is resolved by shape, not by a fingerprint, and is absent from the TV
    // build: when it exists it must return straight away, and when it does not the patch must
    // still apply (the three returning callers above prove it did). Same shape as the patch:
    // one String parameter, void, and a backend call through INVOKE_INTERFACE.
    val activate = methods.filter { method ->
        method.returnType == "V" &&
            method.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;") &&
            method.definingClass == helperClass &&
            method.instructions().any { it.opcode == Opcode.INVOKE_INTERFACE }
    }
    // The phone build has exactly one and the TV build none, so a build that silently loses the
    // method (a rename of the shape) fails here instead of passing on an empty match.
    assertEquals(
        if (expectActivateLicenseKey) 1 else 0,
        activate.size,
        "unexpected number of activateLicenseKey-shaped methods in PlusManager ($diagnostics)",
    )
    activate.forEach { method ->
        assertTrue(
            method.instructions().firstOrNull()?.opcode == Opcode.RETURN_VOID,
            "activateLicenseKey was not made to return early ($diagnostics)",
        )
    }
}
