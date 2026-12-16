package app.template.patches.brave.userscripts

import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.template.patches.shared.Constants.COMPATIBILITY_BRAVE_EXPERIMENTAL
import app.template.patches.shared.addInstructionsChecked
import app.template.patches.shared.addInstructionsWithLabelsChecked
import app.template.patches.shared.requireNoBranchTargetAt
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.util.ReferenceUtil
import org.w3c.dom.Element

private const val EXTENSION = "Lapp/template/extension/bravemonkey/BraveMonkey;"
private const val EXTENSION_PACKAGE = "app.template.extension.bravemonkey"
// The patcher cannot resolve ids of resources a patch adds, so the row id is a fixed value outside the app's
// 0x7f resource range (Brave only compares it and turns its entry name into a pref key, which falls back
// to "shown" on NotFoundException) and the title is looked up by name at runtime (BraveMonkey.titleId).
private const val MENU_ID = 0x0b3a1001
private const val MENU_TITLE_NAME = "bravemonkey_userscripts"
private const val MANIFEST = "AndroidManifest.xml"
private const val STRINGS = "res/values/strings.xml"
private const val NO_ACTION_BAR = "@android:style/Theme.Material.NoActionBar"

private fun Instruction.ref() = (this as? ReferenceInstruction)?.reference

/**
 * Declares the extension's three screens in the manifest (the install screen answers
 * `bravemonkey-install://install` links) and adds the menu row's title. Names are fully
 * qualified, so the app's own package does not matter.
 */
private val userscriptsResourcePatch = resourcePatch {
    compatibleWith(COMPATIBILITY_BRAVE_EXPERIMENTAL)

    execute {
        document(MANIFEST).use { doc ->
            val applications = doc.getElementsByTagName("application")
            if (applications.length == 0) throw PatchException("$MANIFEST has no <application>")
            val application = applications.item(0) as Element

            fun activity(name: String, exported: Boolean): Element =
                doc.createElement("activity").also {
                    it.setAttribute("android:name", "$EXTENSION_PACKAGE.$name")
                    it.setAttribute("android:exported", exported.toString())
                    it.setAttribute("android:theme", NO_ACTION_BAR)
                    it.setAttribute("android:excludeFromRecents", "true")
                    it.setAttribute("android:windowSoftInputMode", "adjustResize")
                    application.appendChild(it)
                }

            val install = activity("UserscriptInstallActivity", exported = true)
            val filter = doc.createElement("intent-filter").also { install.appendChild(it) }
            filter.appendChild(doc.createElement("action").also {
                it.setAttribute("android:name", "android.intent.action.VIEW")
            })
            filter.appendChild(doc.createElement("category").also {
                it.setAttribute("android:name", "android.intent.category.DEFAULT")
            })
            filter.appendChild(doc.createElement("category").also {
                it.setAttribute("android:name", "android.intent.category.BROWSABLE")
            })
            filter.appendChild(doc.createElement("data").also {
                it.setAttribute("android:scheme", "bravemonkey-install")
                it.setAttribute("android:host", "install")
            })
            activity("UserscriptManagerActivity", exported = false)
            activity("UserscriptEditorActivity", exported = false)
        }

        decode(STRINGS)
        document(STRINGS).use { strings ->
            val resources = strings.getElementsByTagName("resources").item(0) as Element
            resources.appendChild(strings.createElement("string").also {
                it.setAttribute("name", MENU_TITLE_NAME)
                it.textContent = "Userscripts"
            })
        }
    }
}

@Suppress("unused")
val userscriptsPatch = bytecodePatch(
    name = "Userscripts",
    description = "Adds a userscript manager to the Brave menu that runs scripts on the pages you visit.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_BRAVE_EXPERIMENTAL)

    dependsOn(userscriptsResourcePatch)
    extendWith("extensions/bravemonkey.mpe")

    execute {
        // ── 1. App start: install the extension before any activity or tab exists ──────────
        ApplicationOnCreateFingerprint.method.addInstructionsChecked(
            0,
            "invoke-static {p0}, $EXTENSION->install(Landroid/app/Application;)V",
        )

        // ── 2. Page loaded: hand the finished tab to the extension ─────────────────────────
        //  Chromium's primary-main-frame load callback. The method has no free register, but the
        //  tab observer dispatch it makes already holds the TabImpl in the register it passes as
        //  the Tab argument, so that register is read, not overwritten. The call goes in right
        //  after the TabImpl is loaded and before the observers run; the extension only reads the
        //  tab and filters on http/https and incognito itself.
        val load = PageLoadFinishedFingerprint.method
        val loadInsns = load.instructions.toList()
        val dispatch = loadInsns.indexOfFirst {
            val ref = it.ref()
            it.opcode == Opcode.INVOKE_INTERFACE && ref is MethodReference && ref.returnType == "V" &&
                ref.parameterTypes.map(CharSequence::toString) == listOf(TAB_TYPE, GURL_TYPE)
        }
        if (dispatch < 0) throw PatchException("${load.name}: the TabObserver dispatch is gone")
        val tabRegister = (loadInsns[dispatch] as FiveRegisterInstruction).registerD
        val tabLoad = (0 until dispatch).lastOrNull {
            val ref = loadInsns[it].ref()
            loadInsns[it].opcode == Opcode.IGET_OBJECT && ref is FieldReference && ref.type == TAB_IMPL_TYPE &&
                (loadInsns[it] as TwoRegisterInstruction).registerA == tabRegister
        } ?: throw PatchException("${load.name}: nothing loads the TabImpl into v$tabRegister before the dispatch")
        if (tabRegister >= 16) throw PatchException("${load.name}: the tab register v$tabRegister does not fit")
        load.requireNoBranchTargetAt(tabLoad + 1, "page-loaded hook")
        load.addInstructionsChecked(
            tabLoad + 1,
            "invoke-static {v$tabRegister}, $EXTENSION->onPageLoad(Ljava/lang/Object;)V",
        )

        // ── 3. Menu row: "Userscripts" before Exit in the page menu ─────────────────────────
        //  The row is a verbatim copy of the Exit row's instructions (same registers, field and method
        //  references) with only the item id, title and icon replaced, so R8 renumbering and register
        //  allocation cannot make it invalid. 2026-12-16 (#250): the Play (Mono) build of 1.101.63 loads the
        //  Context from a field and writes the enabled flag inside every row, unlike the GitHub Universal
        //  build, so the row is no longer rebuilt from a fixed template. The copy writes only registers the
        //  Exit row itself writes right after, and none the Exit row reads before writing (checked), so the
        //  stock row still sees its own inputs. When another patch has changed the Exit row, the last earlier
        //  row that still passes these checks is copied instead (the row then sits before that one).
        val menuId = MENU_ID
        val factory = MenuItemFactoryFingerprint.method
        val menu = PageMenuBuilderFingerprint.method
        val menuInsns = menu.instructions.toList()

        val rowCalls = menuInsns.indices.filter {
            val ref = menuInsns[it].ref()
            menuInsns[it].opcode == Opcode.INVOKE_STATIC_RANGE && ref is MethodReference &&
                ref.definingClass == factory.definingClass && ref.name == factory.name
        }
        if (rowCalls.isEmpty()) throw PatchException("${menu.name}: no menu row is made with ${factory.name}")

        fun refString(insn: Instruction) = ReferenceUtil.getReferenceString(insn.ref()!!)
        fun fiveRegs(insn: FiveRegisterInstruction) =
            listOf(insn.registerC, insn.registerD, insn.registerE, insn.registerF, insn.registerG).take(insn.registerCount)

        fun cloneRow(loadIndex: Int): Pair<Int, String> {
            val start = (0 until loadIndex).lastOrNull { menuInsns[it].opcode == Opcode.NEW_INSTANCE }
                ?: throw PatchException("${menu.name}: no row object is made before index $loadIndex")
            val end = (loadIndex until menuInsns.size).firstOrNull { menuInsns[it].opcode == Opcode.INVOKE_VIRTUAL }
                ?: throw PatchException("${menu.name}: the row at index $loadIndex is never added to the list")
            if (menuInsns.getOrNull(start - 1)?.opcode != Opcode.INVOKE_VIRTUAL) {
                throw PatchException("${menu.name}: the row before the cloned row is not added to the list")
            }
            val call = menuInsns[loadIndex] as RegisterRangeInstruction
            val first = call.startRegister
            if (call.registerCount != 6) throw PatchException("${menu.name}: the row factory at $loadIndex takes ${call.registerCount} registers")
            val idReg = first + 2
            val titleReg = first + 3
            val iconReg = first + 4

            // Registers the row reads before writing them (its inputs) and every register it writes.
            val written = mutableSetOf<Int>()
            val inputs = mutableSetOf<Int>()
            fun reads(vararg regs: Int) = regs.forEach { if (it !in written) inputs += it }
            val constWrites = mutableListOf<Int>()
            val lines = mutableListOf<String>()
            for (index in start..end) {
                val insn = menuInsns[index]
                val op = insn.opcode
                when (op) {
                    Opcode.NEW_INSTANCE, Opcode.SGET_OBJECT -> {
                        val a = (insn as OneRegisterInstruction).registerA
                        written += a
                        lines += "${op.name} v$a, ${refString(insn)}"
                    }
                    Opcode.CONST, Opcode.CONST_16, Opcode.CONST_4, Opcode.CONST_HIGH16 -> {
                        val a = (insn as OneRegisterInstruction).registerA
                        written += a
                        if (index < loadIndex) constWrites += a
                        val value = (insn as NarrowLiteralInstruction).narrowLiteral
                        // Only the factory's arguments are swapped; constants after the call are copied as they are.
                        lines += when (if (index < loadIndex) a else -1) {
                            idReg -> "const v$a, 0x${menuId.toString(16)}"
                            titleReg -> continue // looked up right before the factory call
                            iconReg -> "${op.name} v$a, 0x0" // 0 skips the icon; every const width takes 0
                            else -> "${op.name} v$a, $value"
                        }
                    }
                    Opcode.IGET_OBJECT, Opcode.MOVE_OBJECT, Opcode.MOVE_OBJECT_FROM16, Opcode.MOVE_OBJECT_16 -> {
                        val two = insn as TwoRegisterInstruction
                        reads(two.registerB)
                        written += two.registerA
                        lines += if (op == Opcode.IGET_OBJECT) {
                            "iget-object v${two.registerA}, v${two.registerB}, ${refString(insn)}"
                        } else {
                            "${op.name} v${two.registerA}, v${two.registerB}"
                        }
                    }
                    Opcode.INVOKE_STATIC_RANGE -> {
                        if (index != loadIndex) throw PatchException("${menu.name}: a second range call in the menu row at $loadIndex")
                        reads(*(first until first + 6).toList().toIntArray())
                        lines += "invoke-static/range {v$first .. v$first}, $EXTENSION->titleId(Landroid/content/Context;)I"
                        lines += "move-result v$titleReg"
                        lines += "invoke-static/range {v$first .. v${first + 5}}, ${refString(insn)}"
                    }
                    Opcode.MOVE_RESULT_OBJECT -> {
                        if (index != loadIndex + 1) throw PatchException("${menu.name}: the row factory result at $loadIndex is not taken right away")
                        val a = (insn as OneRegisterInstruction).registerA
                        written += a
                        lines += "move-result-object v$a"
                    }
                    Opcode.INVOKE_DIRECT, Opcode.INVOKE_VIRTUAL -> {
                        val regs = fiveRegs(insn as FiveRegisterInstruction)
                        reads(*regs.toIntArray())
                        lines += "${op.name} {${regs.joinToString(", ") { "v$it" }}}, ${refString(insn)}"
                    }
                    else -> throw PatchException("${menu.name}: unexpected ${insn.opcode} in the menu row at $loadIndex")
                }
            }
            // The factory's id, title and icon arguments are each set by a constant before the call.
            if (!constWrites.containsAll(listOf(idReg, titleReg, iconReg))) {
                throw PatchException("${menu.name}: the menu row at $loadIndex no longer has the expected shape")
            }
            // The title register is written by the lookup instead of the constant; the stock row writes it too.
            written += titleReg
            // The copy writes only what the stock row writes after it; none of those may be a stock-row input.
            val clobbered = inputs intersect written
            if (clobbered.isNotEmpty()) {
                throw PatchException("${menu.name}: the menu row at $loadIndex reads ${clobbered.sorted().map { "v$it" }} it also writes")
            }
            menu.requireNoBranchTargetAt(start, "menu row")
            return start to lines.joinToString("\n")
        }

        var exitRowFailure: PatchException? = null
        val (start, row) = rowCalls.asReversed().firstNotNullOfOrNull { loadIndex ->
            try {
                cloneRow(loadIndex)
            } catch (failure: PatchException) {
                if (exitRowFailure == null) exitRowFailure = failure
                null
            }
        } ?: throw exitRowFailure!!
        menu.addInstructionsChecked(start, row)

        // ── 4. Menu click: open the manager when the row's id is chosen ────────────────────
        //  BraveActivity.onMenuOrKeyboardAction(id, ...): v0 is a free local at the head (the first
        //  original instruction writes it).
        MenuActionFingerprint.method.addInstructionsWithLabelsChecked(
            0,
            """
                const v0, 0x${menuId.toString(16)}
                if-ne p1, v0, :skip
                invoke-static {p0}, $EXTENSION->openManager(Landroid/app/Activity;)V
                const/4 v0, 0x1
                return v0
                :skip
                nop
            """.trimIndent(),
        )
    }
}
