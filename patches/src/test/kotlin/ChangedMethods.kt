import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.dexbacked.DexBackedClassDef
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method

/** A method of the app that differs from the stock app; [stock] is null when a patch added it. */
internal class ChangedMethod(val method: Method, val stock: Method?) {
    val name = "${method.definingClass}->${method.name}(${method.parameterTypes.joinToString("")})${method.returnType}"

    /** The instructions no stock instruction stands for, as runs of indices into the patched method. */
    val inserted: List<IntRange> by lazy {
        val own = lines(method)
        val old = stock?.let(::lines).orEmpty().map { it.second }
        val kept = commonLines(old, own.map { it.second })
        val new = own.indices.filterNot { it in kept }.map { own[it].first }
        new.fold(mutableListOf<IntRange>()) { runs, i ->
            if (runs.lastOrNull()?.last == i - 1) runs[runs.lastIndex] = runs.last().first..i else runs += i..i
            runs
        }
    }
}

/** (index, text) of every instruction but the alignment nops in front of payloads. */
private fun lines(method: Method): List<Pair<Int, String>> {
    val insns = method.instructions()
    return insns.indices.filter { insns[it].opcode != Opcode.NOP || insns.getOrNull(it + 1)?.opcode?.name?.endsWith("-payload") != true }
        .map { it to insns[it].code() }
}

/** The positions in [new] of a longest common subsequence with [old]. */
private fun commonLines(old: List<String>, new: List<String>): Set<Int> {
    var start = 0
    while (start < old.size && start < new.size && old[start] == new[start]) start++
    var end = 0
    while (end < old.size - start && end < new.size - start && old[old.size - 1 - end] == new[new.size - 1 - end]) end++
    val a = old.subList(start, old.size - end)
    val b = new.subList(start, new.size - end)
    val length = Array(a.size + 1) { IntArray(b.size + 1) }
    for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
        length[i][j] = if (a[i] == b[j]) length[i + 1][j + 1] + 1 else maxOf(length[i + 1][j], length[i][j + 1])
    }
    val kept = ((0 until start) + (new.size - end until new.size)).toMutableSet()
    var i = 0
    var j = 0
    while (i < a.size && j < b.size) when {
        a[i] == b[j] -> { kept += start + j; i++; j++ }
        length[i + 1][j] >= length[i][j + 1] -> i++
        else -> j++
    }
    return kept
}

/**
 * Every method of the app itself whose code a patch run changed or added; our extensions have their own tests. The patcher
 * writes the classes it changed to dex files of their own, so only those are compared.
 */
internal fun changedMethods(stock: List<ClassDef>, patched: List<ClassDef>): List<ChangedMethod> {
    val stockByType = stock.associateBy { it.type }
    return patched
        .filter { ((it as? DexBackedClassDef)?.dexFile as? SmokeDexFile)?.let { dex -> !StockApk.hasDex(dex.name) } ?: true }
        .filterNot { it.type.startsWith("Lapp/template/extension/") }
        .parallelStream().map { cls ->
            val before = stockByType[cls.type]?.methods?.associateBy { it.key() }.orEmpty()
            cls.methods.filter { it.implementation != null }.map { ChangedMethod(it, before[it.key()]) }
                .filter { it.stock == null || it.stock.code() != it.method.code() }
                .onEach { it.inserted }
        }.toList().flatten()
}

private fun Method.key() = name + parameterTypes.joinToString("", "(", ")") + returnType
