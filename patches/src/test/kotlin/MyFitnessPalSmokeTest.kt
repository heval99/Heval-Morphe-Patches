import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

private const val PKG = "com.myfitnesspal.android"
private const val ENTITLEMENTS = "Lcom/myfitnesspal/queryenvoy/domain/model/subscriptions/entitlements/"

private val MFP_PATCHES = setOf(
    "Enable Premium+",
    "Disable telemetry",
)

private fun Instruction.stringValue(): String? =
    ((this as? ReferenceInstruction)?.reference as? StringReference)?.string

private fun List<ClassDef>.methodsWithString(matches: (String) -> Boolean): List<Method> =
    flatMap { it.methods }.filter { method -> method.instructions().any { it.stringValue()?.let(matches) == true } }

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

        // Disable telemetry 1: Crashlytics arbiter getter = the ()Z call after monitor-enter in the
        // registrar lambda that reads the collection flag; plus the Firebase switches.
        val registrar = classes.methodsWithString { it == "firebase_crashlytics_collection_enabled" }.single()
        // Found independently of the patch's monitor-enter window: of every ()Z virtual call in the
        // lambda, exactly one targets a synchronized instance method of an emitted class.
        val getters = registrar.instructions().mapNotNull {
            ((it as? ReferenceInstruction)?.reference as? MethodReference)
                ?.takeIf { ref -> it.opcode == Opcode.INVOKE_VIRTUAL && ref.returnType == "Z" && ref.parameterTypes.isEmpty() }
        }.distinct().flatMap { ref ->
            classes.filter { it.type == ref.definingClass }.flatMap { it.methods }.filter {
                it.name == ref.name && it.returnType == "Z" && it.parameterTypes.isEmpty() &&
                    AccessFlags.DECLARED_SYNCHRONIZED.isSet(it.accessFlags) && !AccessFlags.STATIC.isSet(it.accessFlags)
            }
        }
        assertTrue(getters.size == 1, "expected one synchronized Crashlytics getter called by the registrar lambda, found ${getters.map { it.name }}")
        val getter = getters.single()
        assertFirebaseSwitchesForced(
            classes,
            analytics = true,
            crashlytics = true,
            sessions = true,
            performance = true,
            crashlyticsGetter = getter,
        )

        // 2: Amplitude.process(event) returns at once (every concrete match).
        val amplitude = classes.methodsWithString { it.startsWith("Logged event with type: ") }
            .filter { it.returnType == "V" && it.params().size == 1 }
        assertTrue(amplitude.isNotEmpty(), "no Amplitude.process found")
        amplitude.forEach { assertReturnsEarlyVoid(it, "Amplitude.process ${it.definingClass}->${it.name}") }

        // 3: the Facebook SDK app-event funnel returns at once.
        val facebook = classes.methodsWithString { it.startsWith("KillSwitch is enabled and fail to log app event") }
            .filter {
                it.returnType == "V" &&
                    it.params() == listOf("Ljava/lang/String;", "Ljava/lang/Double;", "Landroid/os/Bundle;", "Z", "Ljava/util/UUID;")
            }
        assertTrue(facebook.size == 1, "expected one Facebook logEvent funnel, found ${facebook.size}")
        assertReturnsEarlyVoid(facebook.single(), "Facebook logEvent funnel")

        // 4: AppsFlyer reporting calls of the SDK's own AppsFlyerLib subclass return at once; the deep
        // link entry points stay untouched.
        val appsFlyer = classes.filter { it.superclass == "Lcom/appsflyer/AppsFlyerLib;" }.single().methods
            .filter { it.implementation != null }
        for (name in listOf("start", "logEvent", "setCustomerIdAndLogSession")) {
            val overloads = appsFlyer.filter { it.name == name && it.returnType == "V" }
            assertTrue(overloads.isNotEmpty(), "no concrete AppsFlyerLib.$name")
            overloads.forEach { assertReturnsEarlyVoid(it, "AppsFlyerLib.$name(${it.params()})") }
        }
        for (name in listOf("logSession", "logAdRevenue", "updateServerUninstallToken")) {
            appsFlyer.filter { it.name == name && it.returnType == "V" && !AccessFlags.STATIC.isSet(it.accessFlags) }
                .forEach { assertReturnsEarlyVoid(it, "AppsFlyerLib.$name(${it.params()})") }
        }
        for (name in listOf("performOnDeepLinking", "subscribeForDeepLink", "init")) {
            appsFlyer.filter { it.name == name }.forEach {
                assertTrue(
                    it.instructions().firstOrNull()?.opcode != Opcode.RETURN_VOID,
                    "AppsFlyerLib.$name must stay functional (deep links)",
                )
            }
        }
    }
}
