import app.morphe.patcher.patch.Patch
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock
import org.junit.jupiter.api.Assertions.assertTrue
import java.io.File
import java.util.zip.ZipFile

// Checks applyPatches makes after every patch run, so that every app has them without asking.

private const val EXTENSION = "Lapp/template/extension/"

/**
 * What Android would refuse in the code the patches wrote, one line each. The registers of every changed method have to hold
 * what they are used as; every name in the inserted instructions has to exist, be open to its caller and be asked the right
 * way. Our own extension classes are checked whole, because patches fill in their stubs. What the stock method does too is
 * not the patch's.
 */
internal fun refusedByAndroid(patched: List<ClassDef>, changed: List<ChangedMethod>): List<String> {
    // Android uses its own class before an app's copy of it (R8 leaves an empty android.app.AppComponentFactory in some apps).
    val byType = patched.filter { !it.type.startsWith("Landroid/") && !it.type.startsWith("Ljava/") || Platform.find(it.type) == null }.associateBy { it.type }
    val types = RegisterTypes(byType)
    val references = References(byType)
    fun names(method: Method, at: Iterable<Int>): List<String> {
        val insns = method.instructions()
        return at.mapNotNull { i -> references.problem(method.definingClass, insns[i])?.let { "${method.definingClass}->${method.name} #$i ${insns[i].opcode.name}: $it" } }
    }
    val position = Regex(" #\\d+ ")
    val ours = patched.filter { it.type.startsWith(EXTENSION) }.flatMap { it.methods }.filter { it.implementation != null }
    // An extension arrives whole, so one patch alone also brings the classes of the others, with the settings screen they
    // ask missing. Only the ones the app gets to have to find it.
    val reached = reachedFrom(changed.map { it.method }.filterNot { it.definingClass.startsWith(EXTENSION) }, byType)
    fun ownNames(method: Method): List<String> {
        val insns = method.instructions()
        val at = if (method.definingClass in reached) insns.indices.toList() else insns.indices.filter { i -> insns[i].ownClass().let { it == null || it in byType } }
        return names(method, at)
    }
    return changed.parallelStream().map { change ->
        val registers = types.problems(change.method)
        val stocks = if (registers.isEmpty() || change.stock == null) mutableListOf() else types.problems(change.stock).map { it.replace(position, " ") }.toMutableList()
        registers.filterNot { stocks.remove(it.replace(position, " ")) } + names(change.method, change.inserted.flatten())
    }.toList().flatten() + ours.parallelStream().map { types.problems(it) + ownNames(it) }.toList().flatten()
}

/** The class of ours an instruction names. */
private fun Instruction.ownClass(): String? = when (val reference = (this as? ReferenceInstruction)?.reference) {
    is MethodReference -> reference.definingClass
    is FieldReference -> reference.definingClass
    is TypeReference -> reference.type.trimStart('[')
    else -> null
}?.takeIf { it.startsWith(EXTENSION) }

/** Our classes that [methods] name, and the ones those name in turn. */
private fun reachedFrom(methods: List<Method>, byType: Map<String, ClassDef>): Set<String> {
    val reached = HashSet<String>()
    val queue = ArrayDeque(methods)
    while (queue.isNotEmpty()) {
        for (type in queue.removeFirst().instructions().mapNotNull { it.ownClass() }) if (reached.add(type)) byType[type]?.methods?.forEach { queue += it }
    }
    return reached
}

internal fun assertAndroidAccepts(patched: List<ClassDef>, changed: List<ChangedMethod>) {
    val problems = refusedByAndroid(patched, changed)
    assertTrue(problems.isEmpty(), "Android would refuse ${problems.size} instructions the patches wrote:\n${problems.take(10).joinToString("\n")}")
}

/** Screens of ours that a Root Mount install really cannot open, with the reason. */
private val WITHOUT_MOUNT_HOST = mapOf(
    "app.template.extension.shazam.SpotifyRedirectReceiverActivity" to
        "the browser opens it by its link, which only a manifest entry can offer; a host answers for screens the app itself starts",
)

/**
 * A mount install keeps the stock manifest, so an activity a patch adds there does not exist for Android (#222, #289). It
 * needs a host: the app's component factory asks one of our classes which screen to make for a stock activity's name.
 */
internal fun assertAddedActivitiesHosted(apk: File, patchedApk: File, patched: List<ClassDef>) {
    fun manifest(file: File) = ZipFile(file).use { zip ->
        val manifest = zip.getInputStream(zip.getEntry("AndroidManifest.xml")).use(AndroidManifestBlock::load)
        val application = manifest.applicationElement
        val names = listOf("activity", "activity-alias").flatMap { manifest.listApplicationElementsByTag(it) }
            .mapNotNull { it.searchAttributeByName("name")?.valueString }
        names.toSet() to application?.searchAttributeByName("appComponentFactory")?.valueString
    }
    val (activities, factoryName) = manifest(patchedApk)
    val added = activities - manifest(apk).first - WITHOUT_MOUNT_HOST.keys
    if (added.isEmpty()) return
    val factory = patched.firstOrNull { it.type == "L${factoryName?.replace('.', '/')};" }
    val asks = factory?.methods?.filter { it.name == "instantiateActivity" }.orEmpty().flatMap { it.instructions() }
        .mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }
    assertTrue(
        asks.any { it.definingClass.startsWith(EXTENSION) && it.name == "className" },
        "$added are only in the manifest: a Root Mount install cannot open them. Give them a mount host (addMountHostFactory).",
    )
}

/** Patches that have nothing to change in today's version of their app, with the reason. */
private val MAY_BE_IDLE = mapOf(
    "Always use GIPHY" to "Samsung Keyboard 5.9.50.48 asks only GIPHY; its smoke test checks that there is no choice to change",
)

/** Counts every edit of a method or an instruction in this process: the patcher's own counter, which it does not offer. */
private fun codeEdits(): Long {
    val stamps = Class.forName("app.morphe.patcher.util.proxy.mutableTypes.ChangeStamps")
    return stamps.getMethod("getCurrent").invoke(stamps.getField("INSTANCE").get(null)) as Long
}

/**
 * Which patches ran without doing anything: a patch that looks for its place and shrugs when it is gone is "applied" all the
 * same. Tell it about every patch as it finishes, in order. One silent step beside others that work is not seen: that needs
 * an assertion of its own (Listonic's ad start-up, 24 November).
 */
internal class IdlePatches(private val workDir: File) {
    private val idle = HashSet<Patch>()
    private var edits = codeEdits()
    private var began = System.currentTimeMillis()

    fun ran(patch: Patch) {
        val now = codeEdits()
        if (now == edits && workDir.walkTopDown().none { it.isFile && it.lastModified() >= began }) idle += patch
        edits = now
        began = System.currentTimeMillis()
    }

    /** Neither [patch] nor an unnamed patch it is made of changed code or a file. */
    private fun isIdle(patch: Patch): Boolean = patch in idle && patch.dependencies.all { it.name != null || isIdle(it) }

    fun assertNoneAmong(patches: Iterable<Patch>) {
        // The patcher reports a patch another one depends on together with that one, so whose edits they are is not known.
        val needed = HashSet<Patch>()
        fun need(patch: Patch) { for (other in patch.dependencies) if (needed.add(other)) need(other) }
        patches.forEach(::need)
        val idle = patches.filter { it !in needed && isIdle(it) }.map { "${it.name}" } - MAY_BE_IDLE.keys
        assertTrue(idle.isEmpty(), "$idle ran without changing any code or file: they no longer find their place")
    }
}
