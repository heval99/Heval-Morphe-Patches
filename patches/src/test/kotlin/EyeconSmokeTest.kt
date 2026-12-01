import app.template.patches.shared.misc.ads.GMA_LOAD_HOOKS
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipFile

private const val PKG = "com.eyecon.global"
private const val GMA = "Lcom/google/android/gms/ads/"
private const val FB = "Lcom/facebook/ads/"
private const val HOUSE_AD_ACTIVITY = "Lcom/instabridge/houseads/HouseAdInterstitialActivity;"

class EyeconSmokeTest {

    @TempDir
    lateinit var workDir: File

    private fun Method.strings() =
        instructions().mapNotNull { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string }

    private fun Method.isStatic() = AccessFlags.STATIC.isSet(accessFlags)

    private fun Method.params() = parameterTypes.map(CharSequence::toString)

    @Test
    fun `Enable Premium and Disable ads change the real code`() {
        val root = repoRoot()
        val apk = File(root, "apks/eyecon/base.apk")

        // The APK lives in the gitignored apks/ directory. Skip rather than fail when it is absent.
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        // Locate the targets in the unpatched dex the same way the patches do (strings and shapes).
        val originalClasses: List<ClassDef> = ZipFile(apk).use { zip ->
            zip.entries().asSequence()
                .filter { Regex("classes\\d*\\.dex").matches(it.name) }
                .flatMap { entry ->
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    DexBackedDexFile(Opcodes.forApi(36), ByteBuffer.wrap(bytes)).classes.asSequence()
                }
                .toList()
        }
        fun find(label: String, predicate: (ClassDef, Method) -> Boolean): Pair<ClassDef, Method> {
            val hits = originalClasses.flatMap { cls -> cls.methods.filter { predicate(cls, it) }.map { cls to it } }
            check(hits.size == 1) { "expected one $label, found ${hits.map { (c, m) -> "${c.type}.${m.name}" }}" }
            return hits.single()
        }

        val (cachedClass, cached) = find("cached premium getter") { _, m ->
            m.returnType == "Ljava/lang/Boolean;" && m.params() == listOf("Ljava/lang/Boolean;") &&
                "isPremiumFromCache_ false, local cache not valid" in m.strings()
        }
        val freeClass = originalClasses.single { cls ->
            cls.methods.any { it.name == "<clinit>" && "SP_KEY_LAST_DATE_FOR_FREE_PREMIUM" in it.strings() }
        }
        val freeActive = freeClass.methods.single { m ->
            m.isStatic() && m.returnType == "Z" && m.parameterTypes.isEmpty() && m.implementation != null &&
                m.instructions().any {
                    val call = (it as? ReferenceInstruction)?.reference as? MethodReference
                    call?.definingClass == "Ljava/lang/System;" && call.name == "currentTimeMillis"
                }
        }
        val (purchaseClass, purchase) = find("feature purchase check") { _, m ->
            m.isStatic() && m.returnType == "Z" && m.params() == listOf("I") && "Did purchase " in m.strings()
        }
        val (adFreeClass, adFree) = find("ad-free phase gate") { _, m ->
            m.isStatic() && m.returnType == "Z" && m.parameterTypes.isEmpty() && "duration_without_ads_v2" in m.strings()
        }
        val (popupClass, popup) = find("popup ad gate") { _, m ->
            m.isStatic() && m.returnType == "Z" && m.parameterTypes.isEmpty() &&
                "duration_without_popup_and_aftercall" in m.strings()
        }
        val (loaderInitClass, loaderInit) = find("Instabridge loader init") { _, m ->
            m.returnType == "V" && m.params() == listOf("Landroid/content/Context;") &&
                m.strings().toSet().containsAll(listOf("ensureIsInitialized", "use_IB_ad_loading"))
        }
        val (loaderLoadClass, loaderLoad) = find("Instabridge loader load") { _, m ->
            m.returnType == "V" && m.params() == listOf("Ljava/lang/String;") && "ad_load_nativemed" in m.strings()
        }
        val (popupAdClass, popupAd) = find("in-call popup ad entry") { _, m ->
            m.returnType == "V" && m.params() == listOf("I") &&
                "showAdIfNeeded canceled, not IN_CALL_SCENE" in m.strings()
        }

        // Disable telemetry / Disable nags targets, found by string and shape.
        fun findAll(predicate: (ClassDef, Method) -> Boolean) =
            originalClasses.flatMap { cls -> cls.methods.filter { predicate(cls, it) }.map { cls to it } }
        val deactivatedReaders = findAll { _, m -> "firebase_analytics_collection_deactivated" in m.strings() }
        check(deactivatedReaders.isNotEmpty()) { "no firebase_analytics_collection_deactivated reader" }
        val (crashClass, crashGetter) = find("Crashlytics data collection getter") { _, m ->
            AccessFlags.DECLARED_SYNCHRONIZED.isSet(m.accessFlags) && !m.isStatic() && m.returnType == "Z" &&
                m.parameterTypes.isEmpty() && "FirebaseCrashlytics" in m.strings() && m.instructions().any {
                val call = (it as? ReferenceInstruction)?.reference as? MethodReference
                call?.definingClass == "Landroid/util/Log;" && call.name == "isLoggable"
            }
        }
        val (amplitudeClass, amplitudeEnabled) = find("Amplitude enable check") { _, m ->
            m.isStatic() && m.returnType == "Z" && m.strings().any { it.startsWith("calculateEnable result = true, countryCode") }
        }
        val (replayClass, replayStart) = find("Amplitude session replay start") { _, m ->
            m.returnType == "V" && m.params() == listOf("Ljava/lang/String;") && m.strings().any { it.startsWith("startSessionReplay:") }
        }
        val (workerClass, scheduler) = find("analytics worker scheduler") { _, m ->
            m.returnType == "V" && m.params() == listOf("Z") && "scheduleTask canceled, disabled by remote" in m.strings()
        }
        val doWork = workerClass.methods.single { it.name == "doWork" && it.implementation != null }
        val (rateClass, rateDialog) = find("rate us dialog") { _, m ->
            m.isStatic() && m.returnType == "Z" && m.parameterTypes.isEmpty() && "showRateUs" in m.strings()
        }
        val (popupEntryClass, popupEntry) = find("rate popup entry") { _, m ->
            m.isStatic() && m.returnType == "V" && m.params() == listOf("[Ljava/lang/String;") &&
                "showPopup canceled, isRateUsDone true, for " in m.strings()
        }
        val rateDoneRef = popupEntry.instructions().firstNotNullOf { insn ->
            ((insn as? ReferenceInstruction)?.reference as? MethodReference)?.takeIf { insn.opcode == Opcode.INVOKE_STATIC }
        }
        // The check the patch forces must be the "eia_done" rate-us state read.
        val stockRateDone = originalClasses.single { it.type == rateDoneRef.definingClass }.methods
            .single { it.name == rateDoneRef.name && it.returnType == "Z" && it.parameterTypes.isEmpty() }
        assertTrue("eia_done" in stockRateDone.strings(), "isRateUsDone check does not read \"eia_done\"")
        val (reviewClass, reviewComplete) = find("Google review listener") { _, m ->
            m.name == "onComplete" && m.returnType == "V" && "loadGoogleReviewPopup, success" in m.strings()
        }
        val (smsClass, smsPromo) = find("SMS promo refresh") { _, m ->
            m.returnType == "V" && m.params() == listOf("Z") && "default_sms_promo_card_enabled" in m.strings()
        }

        // Disable contact upload / Hide AI chat button / Disable update prompts targets.
        val (uploadClass, uploadGate) = find("contact upload gate") { _, m ->
            m.isStatic() && m.returnType == "Z" && m.params() == listOf("Ljava/lang/String;") &&
                "shouldUploadContactsListToServer[%s]: not Google Play - RC ignored, allow upload" in m.strings()
        }
        val (aiClass, aiButton) = find("AI chat button method") { cls, m ->
            cls.type == "Lcom/eyecon/global/MainScreen/MainFragment;" && m.returnType == "V" && m.parameterTypes.isEmpty() &&
                m.implementation != null && m.instructions().let { insns ->
                val names = insns.mapNotNull { ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name }
                val focused = names.indexOf("isFocused")
                focused >= 0 && names.drop(focused).contains("setVisibility")
            }
        }
        val (updateClass, updateQuery) = find("update query") { _, m ->
            !m.isStatic() && m.returnType == "V" && m.parameterTypes.size == 1 &&
                "queryForUpdate canceled, disabled by remote" in m.strings()
        }
        // The static ()Z check the AI button method reads first, and the register its result lands in.
        fun aiCheckIndex(insns: List<com.android.tools.smali.dexlib2.iface.instruction.Instruction>): Int {
            val focused = insns.indexOfFirst { ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "isFocused" }
            val at = insns.indexOfFirst {
                val ref = (it as? ReferenceInstruction)?.reference as? MethodReference
                it.opcode == Opcode.INVOKE_STATIC && ref != null && ref.returnType == "Z" && ref.parameterTypes.isEmpty()
            }
            check(at in 0 until focused && insns[at + 1].opcode == Opcode.MOVE_RESULT) { "stock AI button method changed shape" }
            return at
        }
        val stockAiInsns = aiButton.instructions()
        val stockAiAt = aiCheckIndex(stockAiInsns)
        val stockAiRegister = (stockAiInsns[stockAiAt + 1] as com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction).registerA
        check(stockAiInsns[stockAiAt + 2].opcode != Opcode.CONST_4) { "stock AI button already has a const after the check" }

        val patched = applyPatches(
            apk = apk, workDir = workDir, pkg = PKG, version = "4.2026.11.25.2040",
            patchNames = setOf(
                "Enable Premium", "Disable ads", "Disable telemetry", "Disable nags",
                "Disable contact upload", "Hide AI chat button", "Disable update prompts",
            ),
            allPatches = loadAllPatches(newestPatchBundle(root)),
        )
        val byType = patched.associateBy { it.type }
        fun patchedMethod(owner: ClassDef, method: Method) =
            (byType[owner.type] ?: error("${owner.type} not found")).method(method.name, method.params())

        // Disable contact upload: the gate returns false first (assertForcedBoolean also checks it changed).
        assertForcedBoolean(patchedMethod(uploadClass, uploadGate), expected = false, label = "${uploadClass.type}.${uploadGate.name}(String) (contact upload gate)")

        // Hide AI chat button: const 0 right after the first static ()Z check's move-result, with the
        // isFocused / setVisibility calls still there.
        val aiInsns = patchedMethod(aiClass, aiButton).instructions()
        val aiAt = aiCheckIndex(aiInsns)
        val forcedAi = aiInsns[aiAt + 2]
        check(
            aiInsns.size == stockAiInsns.size + 1 && aiAt == stockAiAt &&
                (forcedAi.opcode == Opcode.CONST_4 || forcedAi.opcode == Opcode.CONST_16) &&
                (forcedAi as NarrowLiteralInstruction).narrowLiteral == 0 &&
                (forcedAi as com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction).registerA == stockAiRegister
        ) { "${aiClass.type}.${aiButton.name} does not force the AI check result to 0" }
        val aiNames = aiInsns.mapNotNull { ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name }
        check("isFocused" in aiNames && "setVisibility" in aiNames) { "AI button method lost isFocused/setVisibility" }
        // The forced result feeds the stock branch on the same register (the patch refuses anything else).
        val aiBranch = aiInsns[aiAt + 3]
        check(
            (aiBranch.opcode == Opcode.IF_EQZ || aiBranch.opcode == Opcode.IF_NEZ) &&
                (aiBranch as com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction).registerA == stockAiRegister
        ) { "${aiClass.type}.${aiButton.name}: the forced AI check does not feed a branch on its register" }

        // Disable update prompts: the query returns at once.
        assertReturnsEarlyVoid(patchedMethod(updateClass, updateQuery), "${updateClass.type}.${updateQuery.name} (update query)")

        // Enable Premium: the cached getter returns Boolean.TRUE, the other two checks return true.
        val cachedInsns = patchedMethod(cachedClass, cached).instructions()
        val trueField = (cachedInsns.getOrNull(0) as? ReferenceInstruction)?.reference?.toString().orEmpty()
        check(
            cachedInsns.size >= 2 && cachedInsns[0].opcode == Opcode.SGET_OBJECT &&
                trueField.startsWith("Ljava/lang/Boolean;->TRUE") && cachedInsns[1].opcode == Opcode.RETURN_OBJECT
        ) { "${cachedClass.type}.${cached.name} (cached premium) does not return Boolean.TRUE first: ${cachedInsns.take(2).map { it.opcode }}" }
        assertForcedBoolean(patchedMethod(freeClass, freeActive), expected = true, label = "${freeClass.type}.${freeActive.name}() (free premium)")
        assertForcedBoolean(patchedMethod(purchaseClass, purchase), expected = true, label = "${purchaseClass.type}.${purchase.name}(I) (feature purchase)")

        // Disable ads: both gates answer true.
        assertForcedBoolean(patchedMethod(adFreeClass, adFree), expected = true, label = "${adFreeClass.type}.${adFree.name}() (ad-free phase)")
        assertForcedBoolean(patchedMethod(popupClass, popup), expected = true, label = "${popupClass.type}.${popup.name}() (popup ad gate)")

        // Google and Meta loads.
        for ((type, names) in GMA_LOAD_HOOKS) assertAllReturnEarly(patched, type, *names.toTypedArray())
        for (type in listOf("${FB}AdView;", "${FB}InterstitialAd;", "${FB}RewardedVideoAd;", "${FB}NativeAdBase;")) {
            assertAllReturnEarly(patched, type, "loadAd")
        }

        // Preloaders: every concrete start(...)Z returns false.
        for (type in listOf(
            "${GMA}interstitial/InterstitialAdPreloader;", "${GMA}appopen/AppOpenAdPreloader;", "${GMA}rewarded/RewardedAdPreloader;",
        )) {
            val owner = byType[type] ?: error("$type not found")
            val starts = owner.methods.filter { it.name == "start" && it.returnType == "Z" && it.implementation != null }
            check(starts.isNotEmpty()) { "$type has no concrete start(...)Z" }
            for (start in starts) assertForcedBoolean(start, expected = false, label = "$type.start(${start.params()})")
        }

        // Instabridge loader and in-call popup entry return at once.
        assertReturnsEarlyVoid(patchedMethod(loaderInitClass, loaderInit), "${loaderInitClass.type}.${loaderInit.name}(Context) (IB loader init)")
        assertReturnsEarlyVoid(patchedMethod(loaderLoadClass, loaderLoad), "${loaderLoadClass.type}.${loaderLoad.name}(String) (IB native load)")
        assertReturnsEarlyVoid(patchedMethod(popupAdClass, popupAd), "${popupAdClass.type}.${popupAd.name}(I) (in-call popup ad)")

        // House ad activity: finish() then return-void right after super.onCreate.
        val onCreate = (byType[HOUSE_AD_ACTIVITY] ?: error("$HOUSE_AD_ACTIVITY not found"))
            .method("onCreate", listOf("Landroid/os/Bundle;")).instructions()
        val superAt = onCreate.indexOfFirst {
            (it.opcode == Opcode.INVOKE_SUPER || it.opcode == Opcode.INVOKE_SUPER_RANGE) &&
                ((it as ReferenceInstruction).reference as MethodReference).name == "onCreate"
        }
        check(superAt >= 0) { "HouseAdInterstitialActivity.onCreate lost its super call" }
        val finish = (onCreate.getOrNull(superAt + 1) as? ReferenceInstruction)?.reference as? MethodReference
        check(finish?.name == "finish" && onCreate.getOrNull(superAt + 2)?.opcode == Opcode.RETURN_VOID) {
            "HouseAdInterstitialActivity.onCreate does not finish() right after super.onCreate"
        }

        // Disable telemetry: the analytics deactivated flag reads TRUE in every reader.
        for ((cls, m) in deactivatedReaders) {
            check(patchedMethod(cls, m).instructions().any {
                it.opcode == Opcode.SGET_OBJECT && (it as ReferenceInstruction).reference.toString().startsWith("Ljava/lang/Boolean;->TRUE")
            }) { "${cls.type}.${m.name} does not force Boolean.TRUE for the analytics deactivated flag" }
        }
        assertForcedBoolean(patchedMethod(crashClass, crashGetter), expected = false, label = "${crashClass.type}.${crashGetter.name}() (Crashlytics collection)")
        assertForcedBoolean(patchedMethod(amplitudeClass, amplitudeEnabled), expected = false, label = "${amplitudeClass.type}.${amplitudeEnabled.name} (Amplitude enabled)")
        assertReturnsEarlyVoid(patchedMethod(replayClass, replayStart), "${replayClass.type}.${replayStart.name}(String) (session replay)")
        assertReturnsEarlyVoid(patchedMethod(workerClass, scheduler), "${workerClass.type}.${scheduler.name}(Z) (analytics scheduler)")
        val workInsns = patchedMethod(workerClass, doWork).instructions()
        val success = (workInsns.getOrNull(0) as? ReferenceInstruction)?.reference as? MethodReference
        check(workInsns[0].opcode == Opcode.INVOKE_STATIC && success?.name == "success" && workInsns[2].opcode == Opcode.RETURN_OBJECT) {
            "EyeconAnalyticsWorker.doWork does not return Result.success() first"
        }
        // Singular: every concrete init/event/revenue Z returns false, the void hooks return at once.
        val singular = byType["Lcom/singular/sdk/Singular;"] ?: error("Singular not found")
        for (name in listOf("init", "event", "eventJSON", "revenue", "customRevenue")) {
            val methods = singular.methods.filter { it.name == name && it.returnType == "Z" && it.implementation != null }
            check(methods.isNotEmpty()) { "Singular.$name(...)Z missing" }
            for (m in methods) assertForcedBoolean(m, expected = false, label = "Singular.$name(${m.params()})")
        }
        check(singular.methods.count { it.name == "init" && it.returnType == "Z" } >= 2) { "Singular has fewer than two init overloads" }
        for (name in listOf(
            "adRevenue", "setFCMDeviceToken", "setGCMDeviceToken", "setCustomUserId", "setDeviceCustomUserId",
            "onActivityResumed", "onActivityPaused",
        )) {
            val methods = singular.methods.filter { it.name == name && it.returnType == "V" && it.implementation != null }
            check(methods.isNotEmpty()) { "Singular.$name(...)V missing" }
            for (m in methods) assertReturnsEarlyVoid(m, "Singular.$name(${m.params()})")
        }

        // Disable nags.
        assertForcedBoolean(patchedMethod(rateClass, rateDialog), expected = false, label = "${rateClass.type}.${rateDialog.name}() (rate us dialog)")
        val rateDoneClass = originalClasses.single { it.type == rateDoneRef.definingClass }
        val rateDone = rateDoneClass.methods.single { it.name == rateDoneRef.name && it.params().isEmpty() && it.returnType == "Z" }
        assertForcedBoolean(patchedMethod(rateDoneClass, rateDone), expected = true, label = "${rateDoneClass.type}.${rateDone.name}() (isRateUsDone)")
        check(popupEntryClass.type == rateDoneClass.type) { "popup entry and isRateUsDone moved apart" }
        assertReturnsEarlyVoid(patchedMethod(reviewClass, reviewComplete), "${reviewClass.type}.onComplete (Google review)")
        val smsInsns = patchedMethod(smsClass, smsPromo).instructions()
        for (key in listOf("default_sms_promo_card_enabled", "default_sms_promo_fullscreen_enabled")) {
            val at = smsInsns.indexOfFirst { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == key }
            check(at >= 0 && smsInsns[at + 2].opcode == Opcode.MOVE_RESULT) { "SMS promo: $key read changed shape" }
            val forced = smsInsns[at + 3]
            check((forced.opcode == Opcode.CONST_4 || forced.opcode == Opcode.CONST_16) && (forced as NarrowLiteralInstruction).narrowLiteral == 0) {
                "SMS promo: $key is not forced to false"
            }
        }
    }
}
