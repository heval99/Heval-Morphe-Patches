import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.jupiter.api.Assertions.assertEquals
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

internal fun Instruction.stringOf() = ((this as? ReferenceInstruction)?.reference as? StringReference)?.string
internal fun Instruction.typeOf() = ((this as? ReferenceInstruction)?.reference as? TypeReference)?.type
internal fun Instruction.fieldOf() = (this as? ReferenceInstruction)?.reference as? FieldReference
internal fun Instruction.registerOf() = (this as OneRegisterInstruction).registerA
internal fun Method.stringsOf() = instructions().mapNotNull { it.stringOf() }

/** The one method with code that matches [predicate]. */
internal fun List<ClassDef>.theMethod(label: String, predicate: (Method) -> Boolean): Method =
    flatMap { it.methods }.filter { it.implementation != null && predicate(it) }.let {
        assertEquals(1, it.size, "$label: ${it.map { m -> "${m.definingClass}->${m.name}" }}")
        it.single()
    }

internal fun stockOf(method: Method): Method =
    StockMethods.find(method) ?: error("no stock method for ${method.definingClass}->${method.name}")

/**
 * [patched] is its stock method plus [inserted] (stock index to the new lines in front of it), registers included.
 * With [takesJumps] a jump to that stock instruction now runs the new lines first; without, none may exist.
 */
internal fun assertInserted(label: String, patched: Method, inserted: Map<Int, List<String>>, takesJumps: Boolean = true) {
    val stock = stockOf(patched)
    val expected = stock.code().flatMapIndexed { i, line -> inserted[i].orEmpty() + line }
    assertEquals(expected, patched.code(), "$label: more or less than the expected lines changed")
    var shift = 0
    for ((index, lines) in inserted.toSortedMap()) {
        val before = branchesTo(stock.instructions(), index).size
        val insns = patched.instructions()
        assertEquals(0, branchesTo(insns, index + shift + lines.size).size, "$label: a jump skips the lines in front of stock instruction $index")
        assertEquals(if (takesJumps) before else 0, branchesTo(insns, index + shift).size, "$label: jumps to stock instruction $index")
        shift += lines.size
    }
}

/** [patched] is its stock method without the instructions at [removed] (stock indices). */
internal fun assertRemoved(label: String, patched: Method, removed: Set<Int>) = assertEquals(
    stockOf(patched).code().filterIndexed { i, _ -> i !in removed }, patched.code(), "$label: more or less than the expected lines went",
)

/** [method] answers false (or 0) before any stock code runs, and the stock code is all still there. */
internal fun assertAnswersFalse(label: String, method: Method) {
    assertForcedBoolean(method, false, label)
    assertEquals(stockOf(method).code(), method.code().drop(2), "$label: the stock code changed")
}

/** The elements of one decoded resource file, in document order. */
internal fun decodedViews(workDir: File, folder: String, name: String): List<Element> {
    val file = workDir.walkTopDown().singleOrNull { it.name == name && it.parentFile.name == folder } ?: error("res/$folder/$name was not decoded once under $workDir")
    val all = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("*")
    return (0 until all.length).map { all.item(it) as Element }
}

internal fun Element.idName(): String = getAttribute("android:id").substringAfter('/')

/** A bottom bar menu still holds every tab in stock order, and exactly the [hidden] ones are invisible. */
internal fun assertHiddenMenuItems(workDir: File, menu: String, tabs: List<String>, hidden: Set<String>) {
    val items = decodedViews(workDir, "menu", menu).filter { it.tagName == "item" }
    assertEquals(tabs, items.map { it.idName() }, "$menu: the tabs")
    assertEquals(hidden, items.filter { it.getAttribute("android:visible") == "false" }.map { it.idName() }.toSet(), "$menu: the hidden tabs")
}
