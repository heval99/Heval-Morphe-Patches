import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipFile

private const val LEMUR_PKG = "com.lemurbrowser.exts"
private const val NEWS_ARTICLE = "Lorg/chromium/chrome/lemur/bean/NewsArticleBean;"
private const val HOME_TILE = "Lorg/chromium/chrome/lemur/bean/HomeTileBean;"
private const val MENU_EDITOR = "Lapp/template/extension/lemurmenu/MenuEditor;"
private const val BUTTON_BEAN = "Lorg/chromium/chrome/lemur/bean/BottomMenuSettingBean;"
private const val UMENG = "Lcom/umeng/commonsdk/UMConfigure;"

class LemurBrowserSmokeTest {

    @TempDir
    lateinit var workDir: File

    private fun Method.strings(): Set<String> =
        instructions().mapNotNull { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string }.toSet()

    private fun Instruction.shape(): String = buildString {
        append(opcode.name)
        if (this@shape is ReferenceInstruction) append(' ').append(reference.toString())
        if (this@shape is NarrowLiteralInstruction) append(' ').append(narrowLiteral)
    }

    private fun List<ClassDef>.single(label: String, predicate: (Method) -> Boolean): Method {
        val hits = flatMap { cls -> cls.methods.filter(predicate) }
        assertEquals(1, hits.size, "$label: ${hits.map { "${it.definingClass}->${it.name}" }}")
        return hits.single()
    }

    private fun List<ClassDef>.method(type: String, name: String, params: List<String> = emptyList()): Method =
        single("$type->$name$params") { it.definingClass == type && it.name == name && it.params() == params }

    private fun assertStockTail(patched: Method, stock: Method, from: Int, label: String) {
        assertEquals(
            stock.instructions().map { it.shape() },
            patched.instructions().drop(from).map { it.shape() },
            "$label: the stock body after the inserted code changed",
        )
    }

    @Test
    fun `Disable ads and Disable telemetry change the intended Lemur methods`() {
        val root = repoRoot()
        val apk = File(root, "apks/lemurbrowser/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        val stock = patchedApkClasses(apk)
        val classes = applyPatches(
            apk = apk,
            workDir = workDir,
            pkg = LEMUR_PKG,
            version = "2.7.6.049",
            patchNames = setOf("Disable ads", "Disable telemetry"),
            allPatches = loadAllPatches(newestPatchBundle(root)),
        )
        val diagnostics = "emitted classes=${classes.size}"
        val bannerStrings = setOf("search_banner", "app_popup", "community_top_banner", "install_plugin_banner")
        fun Method.isBannerLookup() = returnType == "Ljava/util/List;" && params() == listOf("Ljava/lang/String;") &&
            strings().containsAll(bannerStrings)

        // --- Disable ads ---
        // 1. The placement lookup returns Collections.emptyList() first; the stock body follows unchanged.
        val banners = classes.single("placement lookup") { it.isBannerLookup() }
        val stockBanners = stock.single("stock placement lookup") { it.isBannerLookup() }
        val b = banners.instructions()
        assertTrue(b[0].opcode == Opcode.INVOKE_STATIC &&
            ((b[0] as ReferenceInstruction).reference as MethodReference).let { it.definingClass == "Ljava/util/Collections;" && it.name == "emptyList" },
            "placement lookup does not start with Collections.emptyList()\n$diagnostics")
        assertEquals(Opcode.MOVE_RESULT_OBJECT, b[1].opcode)
        assertEquals(Opcode.RETURN_OBJECT, b[2].opcode)
        assertEquals((b[1] as OneRegisterInstruction).registerA, (b[2] as OneRegisterInstruction).registerA)
        assertStockTail(banners, stockBanners, 3, "placement lookup")

        // 2. isRenderable answers false for an ad (isAd() on p0), otherwise runs the stock body.
        val renderable = classes.method(NEWS_ARTICLE, "isRenderable")
        val stockRenderable = stock.method(NEWS_ARTICLE, "isRenderable")
        val r = renderable.instructions()
        val p0 = renderable.implementation!!.registerCount - 1
        val isAd = r[0] as Instruction35c
        assertTrue(isAd.opcode == Opcode.INVOKE_VIRTUAL && isAd.registerC == p0 &&
            (isAd.reference as MethodReference).let { it.definingClass == NEWS_ARTICLE && it.name == "isAd" },
            "isRenderable does not call isAd() on the article first\n$diagnostics")
        val flag = (r[1] as OneRegisterInstruction).registerA
        assertEquals(Opcode.MOVE_RESULT, r[1].opcode)
        assertTrue(r[2].opcode == Opcode.IF_EQZ && (r[2] as OneRegisterInstruction).registerA == flag, "isRenderable: no if-eqz on the isAd result")
        assertTrue(r[3].opcode == Opcode.CONST_4 && (r[3] as NarrowLiteralInstruction).narrowLiteral == 0 &&
            (r[3] as OneRegisterInstruction).registerA == flag, "isRenderable: an ad is not answered with false")
        assertTrue(r[4].opcode == Opcode.RETURN && (r[4] as OneRegisterInstruction).registerA == flag, "isRenderable: no return of false")
        // The branch skips to the nop before the stock body: if-eqz (2) + const/4 (1) + return (1) = 4 code units.
        assertEquals(4, (r[2] as OffsetInstruction).codeOffset, "isRenderable: the non-ad branch does not reach the stock body")
        assertEquals(Opcode.NOP, r[5].opcode)
        assertStockTail(renderable, stockRenderable, 6, "isRenderable")

        // 3. No server home tile is displayable.
        assertForcedBoolean(classes.method(HOME_TILE, "isDisplayable"), false, "HomeTileBean.isDisplayable", diagnostics)

        // --- Disable telemetry ---
        // 1. The analytics gate answers false.
        val gate = classes.single("canCollectAnalytics") {
            it.name == "canCollectAnalytics" && it.returnType == "Z" && it.params().isEmpty() && "first_run_tos_accepted" in it.strings()
        }
        assertForcedBoolean(gate, false, "canCollectAnalytics", diagnostics)

        // 2. Umeng never starts.
        assertReturnsEarlyVoid(classes.method(UMENG, "preInit", listOf("Landroid/content/Context;", "Ljava/lang/String;", "Ljava/lang/String;")), "UMConfigure.preInit", diagnostics)
        assertReturnsEarlyVoid(classes.method(UMENG, "init", listOf("Landroid/content/Context;", "Ljava/lang/String;", "Ljava/lang/String;", "I", "Ljava/lang/String;")), "UMConfigure.init(5)", diagnostics)
        assertReturnsEarlyVoid(classes.method(UMENG, "init", listOf("Landroid/content/Context;", "I", "Ljava/lang/String;")), "UMConfigure.init(3)", diagnostics)

        // 3. Firebase Analytics, Crashlytics and Sessions switches are forced off; Performance is not bundled.
        assertFirebaseSwitchesForced(classes, analytics = true, crashlytics = true, sessions = true, performance = false)

        // 4. The search beacon (not its one-line delegate) and the launch beacon return at once.
        val search = classes.single("search beacon") {
            it.name == "analyzeSearch" && it.params() == listOf("Lorg/chromium/url/GURL;", "Z") && "baidu.com" in it.strings()
        }
        assertReturnsEarlyVoid(search, "analyzeSearch", diagnostics)
        assertReturnsEarlyVoid(classes.method("Lorg/chromium/chrome/lemur/analyze/AnalyzeMode;", "toAnalyze"), "AnalyzeMode.toAnalyze", diagnostics)
        // The delegate and the country lookup in load() stay stock.
        val delegate = classes.single("search delegate") {
            it.name == "analyzeSearch" && it.params() == listOf("Lorg/chromium/url/GURL;", "Z") && it.definingClass != search.definingClass
        }
        assertEquals(Opcode.INVOKE_STATIC, delegate.instructions().first().opcode, "the analyzeSearch delegate was changed")
        val load = classes.method("Lorg/chromium/chrome/lemur/analyze/AnalyzeMode;", "load")
        assertEquals(stock.method("Lorg/chromium/chrome/lemur/analyze/AnalyzeMode;", "load").instructions().map { it.shape() },
            load.instructions().map { it.shape() }, "AnalyzeMode.load (country lookup) changed")
    }

    /** Applies Customize menu with [options] and checks both calls; [hidden] and [top] are what the menu call must hold. */
    private fun checkCustomizeMenu(options: Map<String, Any?>, hidden: String, top: String) {
        val root = repoRoot()
        val apk = File(root, "apks/lemurbrowser/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")
        val stock = patchedApkClasses(apk)
        val allPatches = loadAllPatches(newestPatchBundle(root))
        // The tests share the loaded patches, so another test's options would still be set.
        allPatches.filter { it.name == "Customize menu" }.forEach { patch -> patch.options.values.forEach { it.reset() } }
        val classes = applyPatches(
            apk = apk, workDir = workDir, pkg = LEMUR_PKG, version = "2.7.6.049",
            patchNames = setOf("Customize menu"), allPatches = allPatches,
            options = mapOf("Customize menu" to options),
        )
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Method.menuCode(call: String) = instructions().map { it to it.call() }.filter { it.second?.definingClass == MENU_EDITOR && it.second?.name == call }

        // 1. The rows added in code: tag(row, type) between the row's setText and the check of its type.
        fun Method.addsToolbarRows() = returnType == "V" && params().isEmpty() && instructions().any { it.call()?.name == "isNeedRotationY" }
        val rows = classes.single("toolbar button rows") { it.definingClass.startsWith("L") && it.addsToolbarRows() }
        val stockRows = stock.single("stock toolbar button rows") { it.addsToolbarRows() }
        val r = rows.instructions()
        val tagAt = r.indexOfFirst { it.call()?.definingClass == MENU_EDITOR }
        assertEquals(1, rows.menuCode("tag").size, "the rows are not named once")
        val tag = r[tagAt] as Instruction35c
        val created = r.single { it.opcode == Opcode.INVOKE_DIRECT && it.call()?.definingClass == BUTTON_BEAN } as Instruction35c
        // Stock: the row that the layout inflater made is what addView puts into the card.
        val inflated = r.indexOfFirst { it.call()?.name == "inflate" }
        assertEquals((r[inflated + 1] as OneRegisterInstruction).registerA, tag.registerC, "tag() does not get the inflated row")
        assertEquals(created.registerD, tag.registerD, "tag() does not get the button's number")
        assertEquals("setText", r[tagAt - 1].call()?.name)
        assertTrue(r[tagAt + 1].opcode == Opcode.IF_NE && (r[tagAt + 1] as TwoRegisterInstruction).registerA == tag.registerD, "tag() is not before the check of the type")
        assertEquals(stockRows.instructions().map { it.shape() }, r.filterIndexed { i, _ -> i != tagAt }.map { it.shape() }, "the row code changed")

        // 2. The finished menu: two strings and customize(menu, hidden, top) right before the only show().
        fun Method.showsMenu() = "bottom_toolbar_menu" in strings()
        val menu = classes.single("menu button") { it.showsMenu() }
        val m = menu.instructions()
        val show = m.indices.single { m[it].call()?.toString() == "Landroid/app/Dialog;->show()V" }
        val customize = m[show - 1] as Instruction35c
        assertEquals("$MENU_EDITOR->customize(Landroid/app/Dialog;Ljava/lang/String;Ljava/lang/String;)V", customize.reference.toString())
        assertEquals((m[show] as Instruction35c).registerC, customize.registerC, "customize() does not get the menu that shows")
        assertEquals(3, setOf(customize.registerC, customize.registerD, customize.registerE).size, "a string overwrites the menu")
        for ((at, register, text) in listOf(Triple(show - 3, customize.registerD, hidden), Triple(show - 2, customize.registerE, top))) {
            assertEquals(register, (m[at] as OneRegisterInstruction).registerA)
            assertEquals(text, ((m[at] as ReferenceInstruction).reference as StringReference).string)
        }
        assertEquals(Opcode.RETURN_VOID, m[show + 1].opcode)
        // A nop only aligns the switch table at the end, so it comes and goes with the length of the code.
        fun List<Instruction>.withoutPadding() = filter { it.opcode != Opcode.NOP }.map { it.shape() }
        assertEquals(
            stock.single("stock menu button") { it.showsMenu() }.instructions().withoutPadding(),
            (m.take(show - 3) + m.drop(show)).withoutPadding(),
            "the menu button's code changed",
        )

        // 3. The extension finds the entries by the names of their view ids, so the app must still have each one.
        val ids = stock.flatMap { it.staticFields }.filter { it.type == "I" }.groupBy({ it.definingClass }, { it.name }).values.map { it.toSet() }.single { "ll_menu_actions_card" in it && "menu_scroll" in it }
        val source = File(root, "patches/src/main/kotlin/app/template/patches/lemurbrowser/menu/CustomizeMenuPatch.kt").readText()
        val names = Regex("""MenuEntry\("((?:action|shortcut)_\w+)"""").findAll(source).map { it.groupValues[1] }.toList()
        assertEquals(24, names.size, "entries with a view id: $names")
        assertEquals(emptyList<String>(), names.filter { it !in ids }, "entries without a view id in the app")
        // At run time the names come from the resource table, where this app has already lost its layout and string names.
        val table = ZipFile(apk).use { zip -> zip.getInputStream(zip.getEntry("resources.arsc")).readBytes() }.toString(Charsets.ISO_8859_1)
        // A UTF-8 string pool holds each name between its length and a zero byte.
        val lost = (names + listOf("ll_menu_actions_card", "menu_scroll")).filter { "${it.length.toChar()}$it\u0000" !in table }
        assertEquals(emptyList<String>(), lost, "names missing from the resource table")
    }

    @Test
    fun `Customize menu hides and moves the default entries`() = checkCustomizeMenu(
        options = emptyMap(),
        hidden = "action_chrome_style,action_reader_mode,action_immersive_mode,action_video_enhance,type_122,action_window,type_120,type_8",
        top = "action_extensions,action_bookmark_page,action_copy_link,type_6,type_7,action_add_home_shortcut",
    )

    @Test
    fun `Customize menu follows its options`() = checkCustomizeMenu(
        options = mapOf(
            "hideUseDesktopMode" to false, "hideReadingMode" to false, "hideImmersiveMode" to false, "hideSuperVideo" to false,
            "hideWindowManagement" to false, "hideDesktopModeIcon" to true, "topEntries" to " forward,COPY LINK, ,Forward",
        ),
        hidden = "type_8,shortcut_desktop",
        top = "type_7,action_copy_link",
    )
}
