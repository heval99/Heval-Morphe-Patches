import app.template.patches.scores365.lists.COMPETITIONS_HELPER
import app.template.patches.scores365.lists.COUNTRIES_HELPER
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

private const val PKG = "com.scores365"
private const val SPOILER_FREE = "Lapp/template/extension/scores365/SpoilerFree;"
private const val GAME_OBJ = "Lcom/scores365/entitys/GameObj;"
private const val ROW_BINDING = "Lcom/scores365/viewslibrary/databinding/ScoresGameItemLayoutBinding;"
private const val ENTITLEMENT_STATE = "Lcom/scores365/billingClient/entitlement/EntitlementState;"
private const val GATE_ACTIVITY = "Lcom/scores365/gameCenter/GameCenterBaseActivity;"
private const val SPLASH = "Lcom/scores365/ui/Splash;"
private const val SIGNATURE_SHA1 = "47f994bd2eac89f4aeea0aa1d95cb3ba3ec3f1a1"

private const val ADS_REMOVED = "isUserAdsRemoved="
private val FORCE_SHOW_ADS = setOf("forceShowAds", "force_show_ads") // renamed in 15.0.1
private const val PURCHASE_FLAG = "IsUserRemovedAdsPackageBuying"
private val UPDATE_EXTRAS = setOf("ForceUpdateDialog", "NewVersionPopup")

class Scores365SmokeTest {

    @TempDir
    lateinit var workDir: File

    @Test
    fun `365Scores patches unlock premium, remove ads and update prompts, and route GMS to MicroG RE`() {
        val root = repoRoot()
        val apk = File(root, "apks/365scores/base.apk")

        // The APK lives in the gitignored apks/ directory. Skip rather than fail when it is
        // absent, so CI stays green; locally it is present and the test really runs.
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        val stock = patchedApkClasses(apk)
        val classes = applyPatches(
            apk = apk,
            workDir = workDir,
            pkg = PKG,
            version = "15.0.4",
            patchNames = setOf(
                "Disable ads", "Enable Premium", "Disable update prompts", "GmsCore support", "Spoof signature",
                "Spoiler-free mode", "Patch settings", "Hide competitions", "Hide countries", "AMOLED black",
                "Themed icon", "Disable nags", "Hide main tabs", "Disable telemetry", "Keep screen on during matches",
                "Hide match tabs", "Default match tab", "Hide competition cards",
                "Hide competition types", "Hide competitions by name", "Hide finished matches", "Copy match details",
            ),
            allPatches = loadAllPatches(newestPatchBundle(root)),
        )
        assertMountHost(classes, "com.facebook.CustomTabMainActivity")
        val byType = classes.associateBy { it.type }

        assertDisableAds(classes)
        assertEnablePremium(byType)
        assertDisableUpdatePrompts(classes)
        assertGmsCoreSupport(classes, workDir, PKG, SPLASH, SIGNATURE_SHA1)
        assertSpoofSignature(classes, PKG, SIGNATURE_SHA1)
        assertSpoilerFree(classes, byType)
        assertPatchSettingsEntry(classes)
        assertProfileShortcut(byType)
        assertHideLists(byType)
        assertDisableNags(classes, stock)
        assertHideMainTabs(classes, stock)
        assertMatchTabs(classes, stock)
        assertCompetitionCards(classes, stock)
        assertCompetitionFilters(classes)
        assertHideFinished(classes, stock)
        assertCopyMatch(classes, stock)
        assertDisableTelemetry(classes, stock)
        assertKeepScreenOn(byType, stock)
        assertAmoledBlack(workDir)
        assertThemedIcon(workDir, "@drawable/ic_launcher_foreground",
            "ic_launcher.xml", "ic_launcher_round.xml")
    }

    /** AMOLED black: the five dark theme colors of the decoded values/colors.xml carry the AMOLED values. */
    private fun assertAmoledBlack(workDir: File) {
        val colors = workDir.walkTopDown().singleOrNull { it.name == "colors.xml" && it.parentFile.name == "values" }
            ?: error("res/values/colors.xml was not decoded under $workDir")
        val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(colors)
        val nodes = doc.getElementsByTagName("color")
        val values = (0 until nodes.length).associate { index ->
            val node = nodes.item(index) as org.w3c.dom.Element
            node.getAttribute("name") to node.textContent.trim().lowercase().let { if (it.length == 9 && it.startsWith("#ff")) "#" + it.substring(3) else it }
        }
        val expected = mapOf(
            "dark_theme_card_background" to "#0a0a0a", "dark_theme_scores_new" to "#0a0a0a",
            "dark_theme_surface_secondary" to "#0a0a0a", "dark_theme_toolbar_color" to "#000000",
            "dark_theme_picks_trend_card" to "#121212",
        )
        for ((name, value) in expected) assertEquals(value, values[name], "AMOLED black: $name")
        // The dark background stays pure black and the dividers are not touched.
        assertEquals("#000000", values["dark_theme_background"], "dark_theme_background")
        assertEquals("#3a4145", values["dark_theme_divider_color"], "dark_theme_divider_color")
    }

    /**
     * Hide competitions / Hide countries: GamesObj.getGames(), getCompetitions() and getCountries() hand the response
     * and its map to ListFilters (filterGames / filterCompetitions / filterCountries). The stock getters read the map into the
     * register of the response, so the calls must come first and pass two different registers.
     */
    private fun assertHideLists(byType: Map<String, ClassDef>) {
        val filters = "Lapp/template/extension/scores365/ListFilters;"
        check(byType[filters] != null) { "ListFilters is not in the patched dex" }
        val games = byType["Lcom/scores365/entitys/GamesObj;"] ?: error("GamesObj not found")
        val map = "Ljava/util/LinkedHashMap;"
        val type = games.type
        assertEquals(
            listOf(
                "iget-object v0 v1 $type->games:$map",
                "if-eqz v0",
                "invoke-static[1, 0] $filters->filterGames(Ljava/lang/Object;Ljava/util/Map;)Ljava/util/Map;",
                "move-result-object v0",
                "return-object v0",
                "iget-object v1 v1 $type->games:$map",
            ),
            games.method("getGames", emptyList()).code().take(6), "GamesObj.getGames",
        )
        assertEquals(5, branchTargetOf(games.method("getGames", emptyList()).instructions(), 1), "GamesObj.getGames without games runs the stock code")
        for ((what, helper) in listOf("Competitions" to COMPETITIONS_HELPER, "Countries" to COUNTRIES_HELPER)) {
            assertEquals(
                listOf("invoke-static[0] $type->$helper($type)$map", "move-result-object v0", "return-object v0"),
                games.method("get$what", emptyList()).code().take(3), "GamesObj.get$what",
            )
            assertEquals(
                listOf(
                    "iget-object v0 v1 $type->${what.lowercase()}:$map",
                    "invoke-static[1, 0] $filters->filter$what(Ljava/lang/Object;$map)$map",
                    "move-result-object v0",
                    "return-object v0",
                ),
                games.methods.single { it.name == helper }.code(), "GamesObj.$helper",
            )
        }
        // "All scores" keeps its rows when the loaded games are all hidden.
        val collection = byType.values.single { cls -> cls.methods.any { it.name == "toString" && "GameCollection(games=" in it.strings() } }
        val add = collection.methods.single { it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/util/List;", type) }
        val code = add.code()
        val at = code.indexOfFirst { "$filters->noGames" in it }
        val list = add.implementation!!.registerCount - 2
        assertTrue(at > 1 && code[at - 2].endsWith("Ljava/util/List;->isEmpty()Z"), "noGames does not follow games.isEmpty(): ${code.take(6)}")
        assertTrue(code[at].startsWith("invoke-static/range") && code[at].endsWith("$filters->noGames(Ljava/util/List;Ljava/lang/Object;)Z"), code[at])
        val call = add.instructions()[at] as com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
        assertEquals(list to 2, call.startRegister to call.registerCount, "noGames gets the games and the response")
        assertEquals(code[at - 1], code[at + 1], "noGames answers into the register of isEmpty()")
        assertTrue(code[at + 2].startsWith("if-eqz ${code[at + 1].substringAfter("move-result ")}"), "the answer is not asked: ${code[at + 2]}")
    }

    /**
     * The Patch settings row: the Settings page's list builder (found by its "Change Server" title,
     * as the patch does) adds a "Patch settings" row built with the same row class before its single
     * return, and the row click handler (the builder class's (I)V method) asks SettingsEntry.handles
     * first and returns when it answers true.
     */
    private fun assertPatchSettingsEntry(classes: List<ClassDef>) {
        val all = classes.flatMap { cls -> cls.methods.filter { it.implementation != null } }
        val builders = all.filter { method -> "Change Server" in method.strings() }
        assertEquals(1, builders.size, "Settings list builders")
        val build = builders.single().instructions()
        val titleAt = build.indexOfFirst { it.stringOrNull() == "Patch settings" }
        assertTrue(titleAt >= 0, "list builder: no Patch settings row")
        val returnAt = build.indexOfFirst { it.opcode == Opcode.RETURN_OBJECT }
        assertTrue(titleAt < returnAt, "list builder: the row is added before the return")
        // Each row's constructor is the first (String, int, int) <init> after its title string.
        fun constructorAfter(title: String): MethodReference {
            val at = build.indexOfFirst { it.stringOrNull() == title }
            assertTrue(at >= 0, "list builder: no $title row")
            return build.drop(at).firstNotNullOf { insn ->
                insn.call()?.takeIf { it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;", "I", "I") }
            }
        }
        assertEquals(constructorAfter("Change Server").definingClass, constructorAfter("Patch settings").definingClass, "both rows use the same row class")
        assertTrue(build.any { it is WideLiteralInstruction && it.wideLiteral == 0x5EE7L }, "list builder: the row id 0x5EE7")

        val clicks = all.filter { method ->
            method.definingClass == builders.single().definingClass &&
                method.returnType == "V" && method.parameterTypes.map(CharSequence::toString) == listOf("I")
        }
        assertEquals(1, clicks.size, "Settings row click handlers")
        val click = clicks.single().instructions()
        val handlesAt = click.indexOfFirst { it.call()?.definingClass == "Lapp/template/extension/scores365/SettingsEntry;" && it.call()?.name == "handles" }
        assertTrue(handlesAt > 0, "click handler: no SettingsEntry.handles call")
        assertEquals(Opcode.MOVE_RESULT, click[handlesAt + 1].opcode, "handles result is read")
        assertTrue(click[handlesAt + 2].opcode == Opcode.IF_EQZ, "handles result is tested")
        assertEquals(Opcode.RETURN_VOID, click[handlesAt + 3].opcode, "a handled click returns")
    }

    /**
     * #264: DashboardTopBarBrandView.onAttachedToWindow passes the brand view (p0) to
     * PatchSettingsShortcut.addToTopBar right after super; the stock body follows unchanged.
     */
    private fun assertProfileShortcut(byType: Map<String, ClassDef>) {
        val shortcut = "Lapp/template/extension/scores365/PatchSettingsShortcut;"
        val brand = byType["Lcom/scores365/dashboard/topbar/DashboardTopBarBrandView;"] ?: error("DashboardTopBarBrandView not found")
        val attached = brand.methods.single { it.name == "onAttachedToWindow" && it.parameterTypes.isEmpty() }
        val insns = attached.instructions()
        val p0 = attached.implementation!!.registerCount - 1
        val superAt = insns.indexOfFirst { it.opcode == Opcode.INVOKE_SUPER && it.call()?.name == "onAttachedToWindow" }
        assertEquals(0, superAt, "onAttachedToWindow: super is no longer first")
        val hook = insns[superAt + 1]
        assertTrue(hook.opcode == Opcode.INVOKE_STATIC_RANGE && hook.call()?.definingClass == shortcut && hook.call()?.name == "addToTopBar" &&
            hook.call()?.parameterTypes?.map(CharSequence::toString) == listOf("Landroid/view/View;") &&
            (hook as RegisterRangeInstruction).startRegister == p0 && hook.registerCount == 1,
            "onAttachedToWindow does not call addToTopBar(p0) after super; got ${hook.opcode} ${hook.call()}")
        assertEquals(1, insns.count { it.call()?.definingClass == shortcut }, "addToTopBar is called once")
        // The stock body follows: the once-only flag read on p0.
        val next = insns[superAt + 2]
        assertTrue(next.opcode == Opcode.IGET_BOOLEAN && (next as com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction).registerB == p0,
            "onAttachedToWindow: stock code moved; got ${next.opcode}")
        val strings = byType[shortcut]?.methods?.flatMap { m -> m.instructions().mapNotNull { it.stringOrNull() } } ?: error("$shortcut not in the patched dex")
        assertTrue("iv_top_profile_avatar" in strings && "iv_app_logo" in strings, "addToTopBar does not look up the avatar and logo ids")
        assertTrue("Lapp/template/extension/hevalcontrols/ui/ProfileShortcut;" in byType, "ProfileShortcut is not in the patched dex")
    }

    /**
     * Spoiler-free mode: each hook calls its own SpoilerFree entry point, and each entry point asks
     * its own surface switch (isSurfaceOn with its SURFACE_* constant) before it looks at the marks.
     */
    private fun assertSpoilerFree(classes: List<ClassDef>, byType: Map<String, ClassDef>) {
        val extension = byType[SPOILER_FREE] ?: error("SpoilerFree is not in the patched dex")

        // The surface each extension entry point checks: the constant loaded into the argument of
        // its isSurfaceOn(int) calls.
        fun Method.surfaces(): Set<Int> {
            val insns = instructions()
            return insns.indices.filter { insns[it].isSpoilerCall("isSurfaceOn") }.map { at ->
                val register = (insns[at] as FiveRegisterInstruction).registerC
                val load = insns.subList(0, at).lastOrNull {
                    it is OneRegisterInstruction && it.registerA == register && it.opcode.setsRegister()
                }
                (load as? NarrowLiteralInstruction)?.narrowLiteral ?: error("$name: isSurfaceOn argument is not a constant")
            }.toSet()
        }
        val expectedSurfaces = mapOf(
            "blocksNotification" to setOf(0), "rowScoreText" to setOf(1),
            "afterRowBound" to setOf(3, 4), "afterScoreBox" to setOf(2, 3, 4),
        )
        for ((name, surfaces) in expectedSurfaces) {
            val method = extension.methods.single { it.name == name }
            assertEquals(surfaces, method.surfaces(), "SpoilerFree.$name surface checks")
        }

        val all = classes.flatMap { cls -> cls.methods.filter { it.implementation != null } }
        fun Method.params() = parameterTypes.map(CharSequence::toString)
        fun Method.hasString(prefix: String) = instructions().any { it.stringOrNull()?.startsWith(prefix) == true }

        // 1. The notification handler returns at entry when blocksNotification(p1) says so.
        val handler = all.single {
            it.params() == listOf("Lcom/scores365/entitys/GCMNotificationObj;", "Ljava/lang/Boolean;") &&
                it.hasString("IAA silencing push notification")
        }
        val h = handler.instructions()
        assertRangeCall(h[0], "blocksNotification", handler.p(1)..handler.p(1), "notification handler")
        assertEquals(
            listOf(Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.RETURN_VOID), h.subList(1, 4).map { it.opcode },
            "notification handler: spoiler path",
        )
        assertEquals(4, h.branchTarget(2), "notification handler: an unmarked notification does not reach the stock code")

        // 2. and 3. Both toggles go into the bell's group right after the bell's addView: the match
        // page toolbar builder and the entity page header observer.
        fun assertToggleAfterBell(method: Method, bellArgs: Int, helper: String, label: String) {
            val insns = method.instructions()
            val bell = insns.indices.single {
                insns[it].call()?.let { r -> r.name == "addView" && r.parameterTypes.size == bellArgs } == true
            }
            val group = (insns[bell] as? FiveRegisterInstruction)?.registerC ?: (insns[bell] as RegisterRangeInstruction).startRegister
            assertRangeCall(insns[bell + 1], helper, group..group, label)
            assertEquals(1, insns.count { it.isSpoilerCall(helper) }, "$label: $helper calls")
        }
        val toolbar = byType.getValue(GATE_ACTIVITY).methods.single {
            it.returnType == "V" && it.params() == listOf("Landroid/view/ViewGroup;") && it.hasString("Error adding notification bell")
        }
        assertToggleAfterBell(toolbar, 2, "addMatchToggle", "match toolbar")
        val header = all.single {
            it.name == "onChanged" && it.hasString("SingleEntityMainPage") && it.hasString("Error adding notification bell")
        }
        assertToggleAfterBell(header, 3, "addCompetitionToggle", "entity header")

        // 4. Row score formatter: kickoff time at entry for a marked match.
        val formatter = all.single {
            it.returnType == "Ljava/lang/String;" && AccessFlags.STATIC.isSet(it.accessFlags) &&
                it.params() == listOf(GAME_OBJ, "Z", "Lcom/scores365/entitys/extensions/AbnormalGameStatusTexts;")
        }
        val f = formatter.instructions()
        assertRangeCall(f[0], "rowScoreText", formatter.p(0)..formatter.p(0), "row formatter")
        assertEquals(
            listOf(Opcode.MOVE_RESULT_OBJECT, Opcode.IF_EQZ, Opcode.RETURN_OBJECT), f.subList(1, 4).map { it.opcode },
            "row formatter: spoiler path",
        )
        assertEquals(4, f.branchTarget(2), "row formatter: an unmarked match does not reach the stock code")

        // 5. Row binder: afterRowBound(binding, item, game) before every return.
        val binder = all.single { m ->
            m.returnType == "V" && m.params().let { it.size >= 4 && it[1] == ROW_BINDING && it[3] == GAME_OBJ } &&
                m.instructions().any { it.call()?.let { r -> r.definingClass == formatter.definingClass && r.name == formatter.name } == true }
        }
        assertHookBeforeEveryReturn(binder, "afterRowBound", binder.p(1)..binder.p(3), "row binder")

        // 6. Match page header: ScoreBoxView's binder hands (this, game) to beforeScoreBox at entry
        // (it reuses its parameter registers later), and calls afterScoreBox() before every return.
        val scoreBox = byType.getValue("Lcom/scores365/Design/components/view/ScoreBoxView;").methods.single {
            it.returnType == "V" && it.params() == listOf(GAME_OBJ)
        }
        val s = scoreBox.instructions()
        assertRangeCall(s[0], "beforeScoreBox", scoreBox.p(0)..scoreBox.p(1), "score box")
        val boxReturns = s.indices.filter { s[it].opcode == Opcode.RETURN_VOID }
        assertTrue(boxReturns.isNotEmpty(), "score box: no return-void")
        for (index in boxReturns) {
            assertTrue(
                s[index - 1].opcode == Opcode.INVOKE_STATIC && s[index - 1].isSpoilerCall("afterScoreBox"),
                "score box: return at $index is not preceded by SpoilerFree.afterScoreBox(); got ${s[index - 1].opcode}",
            )
        }
        assertEquals(boxReturns.size, s.count { it.isSpoilerCall("afterScoreBox") }, "score box: afterScoreBox calls")
    }

    private fun Instruction.isSpoilerCall(name: String) = call()?.let { it.definingClass == SPOILER_FREE && it.name == name } == true

    private fun assertRangeCall(insn: Instruction, name: String, registers: IntRange, label: String) {
        assertTrue(
            insn.opcode == Opcode.INVOKE_STATIC_RANGE && insn.isSpoilerCall(name),
            "$label: expected invoke-static/range SpoilerFree.$name, got ${insn.opcode} ${insn.call()}",
        )
        val range = insn as RegisterRangeInstruction
        assertEquals(registers, range.startRegister until range.startRegister + range.registerCount, "$label: $name arguments")
    }

    private fun assertHookBeforeEveryReturn(method: Method, name: String, registers: IntRange, label: String) {
        val insns = method.instructions()
        val returns = insns.indices.filter { insns[it].opcode == Opcode.RETURN_VOID }
        assertTrue(returns.isNotEmpty(), "$label: no return-void")
        for (index in returns) assertRangeCall(insns[index - 1], name, registers, "$label (return at $index)")
        assertEquals(returns.size, insns.count { it.isSpoilerCall(name) }, "$label: $name calls")
    }

    private fun Instruction.call(): MethodReference? = (this as? ReferenceInstruction)?.reference as? MethodReference

    /** The real register index of parameter p[index]. */
    private fun Method.p(index: Int): Int {
        val ins = (if (AccessFlags.STATIC.isSet(accessFlags)) 0 else 1) +
            parameterTypes.map { if (it.toString() == "J" || it.toString() == "D") 2 else 1 }.sum()
        return implementation!!.registerCount - ins + index
    }

    /** The instruction index the offset instruction at [index] jumps to. */
    private fun List<Instruction>.branchTarget(index: Int): Int {
        val offsets = runningFold(0) { address, insn -> address + insn.codeUnits }
        return offsets.indexOf(offsets[index] + (this[index] as OffsetInstruction).codeOffset)
    }

    /** The 14.9.8 ad stack is app-layer: the entitlement gates, plus every activity's own gate. */
    private fun assertDisableAds(classes: List<ClassDef>) {
        val owner = classes.firstOrNull { cls -> cls.methods.any { it.isEntitlementGate() } }
            ?: error("no class with a ()Z gate logging \"$ADS_REMOVED\"")
        val removed = owner.methods.singleOrNull { it.isEntitlementGate() }
            ?: error("expected exactly one \"$ADS_REMOVED\" gate in ${owner.type}")
        assertForcedBoolean(removed, expected = true, label = "${owner.type}.${removed.name}()")

        val sibling = owner.methods.singleOrNull { method ->
            method !== removed &&
                method.returnType == "Z" && method.parameterTypes.isEmpty() && method.implementation != null &&
                !method.strings().contains(ADS_REMOVED) &&
                PURCHASE_FLAG in method.strings() && method.strings().any { it in FORCE_SHOW_ADS }
        } ?: error("no sibling gate reading $FORCE_SHOW_ADS + $PURCHASE_FLAG in ${owner.type}")
        assertForcedBoolean(sibling, expected = true, label = "${owner.type}.${sibling.name}()")

        // Every concrete app ad gate returns false, including the readable base activities.
        val gates = classes.flatMap { cls ->
            cls.methods.filter {
                it.name in setOf("showAdsForContext", "isBannerNeedToBeShown") &&
                    it.returnType == "Z" && it.parameterTypes.isEmpty() && it.implementation != null
            }.map { cls to it }
        }
        check(gates.any { (cls, _) -> cls.type == GATE_ACTIVITY }) { "no app ad gate patched in $GATE_ACTIVITY" }
        for ((cls, method) in gates) {
            assertForcedBoolean(method, expected = false, label = "${cls.type}.${method.name}()")
        }
    }

    private fun assertEnablePremium(byType: Map<String, ClassDef>) {
        // The constructor overwrites the five feature flags (p1..p5) with true before storing them.
        val state = byType[ENTITLEMENT_STATE] ?: error("$ENTITLEMENT_STATE not found")
        val constructor = state.method(
            "<init>",
            listOf("Z", "Z", "Z", "Z", "Z", "Ljava/util/Set;", "Ljava/util/List;", "J", "Z"),
        )
        // p0 = this; parameters take 1+1+1+1+1+1+1+2+1 = 10 registers.
        val p1 = constructor.implementation!!.registerCount - 10
        val insns = constructor.instructions()
        for (slot in 0 until 5) {
            val insn = insns.getOrNull(slot)
            check(
                insn?.opcode == Opcode.CONST_16 &&
                    (insn as OneRegisterInstruction).registerA == p1 + slot &&
                    (insn as WideLiteralInstruction).wideLiteral == 1L
            ) {
                "EntitlementState.<init> instruction $slot is not const/16 p${slot + 1}, 0x1; got ${insn?.opcode}"
            }
        }

        // The Gson-restored cache skips the constructor, so the getters are forced too.
        for (getter in listOf(
            "isPremium", "getAdsFree", "getTipster", "getPlus", "getDelayedNotifications", "getNotificationSounds",
        )) {
            assertForcedBoolean(state.method(getter, emptyList()), expected = true, label = "EntitlementState.$getter()")
        }

        // 15.0.4's Remove ads screen selects APPROVEMENT_SCREEN from getAdsFree(); the forced getter
        // covers it, so there is no grace-key rename to assert.
    }

    private fun assertDisableUpdatePrompts(classes: List<ClassDef>) {
        val readers = classes.flatMap { cls -> cls.methods.filter { it.isUpdateReader() }.map { cls to it } }
        check(readers.size == 2) { "expected 2 onCreate update readers, found ${readers.map { it.first.type }}" }
        for ((cls, onCreate) in readers) {
            val strings = onCreate.instructions().mapNotNull { it.stringOrNull() }
            for (key in UPDATE_EXTRAS) {
                check(key !in strings) { "${cls.type}.onCreate still reads the \"$key\" extra" }
                check("morphe_disabled_$key" in strings) { "${cls.type}.onCreate is missing the renamed \"$key\" key" }
            }
        }
    }

    private fun Method.strings(): List<String> = instructions().mapNotNull { it.stringOrNull() }

    private fun enumWith(classes: List<ClassDef>, names: List<String>): ClassDef = classes.single { cls ->
        cls.superclass == "Ljava/lang/Enum;" && cls.methods.any { it.name == "<clinit>" && it.strings().containsAll(names) }
    }

    /** The patched opcodes with [inserted] (indexes into the patched list) removed equal the stock opcodes. */
    private fun assertStockRemainder(stock: Method, patched: Method, inserted: Collection<Int>, label: String) {
        assertEquals(
            stock.instructions().opcodesWithoutPadding(),
            patched.instructions().filterIndexed { index, _ -> index !in inserted }.opcodesWithoutPadding(),
            "$label: the stock code around the hook changed",
        )
    }

    /** The nop that aligns a switch or array payload comes and goes with the code size before it. */
    private fun List<Instruction>.opcodesWithoutPadding() = filterIndexed { index, insn ->
        insn.opcode != Opcode.NOP || getOrNull(index + 1)?.opcode?.name?.endsWith("-payload") != true
    }.map { it.opcode }

    /**
     * Disable nags: the popup gate answers false at once for the rating, tournament, onboarding, follow and
     * notification popups (and runs its stock body for any other type), and the sorting popup's
     * "already shown" flag reads as true right after it is loaded.
     */
    private fun assertDisableNags(classes: List<ClassDef>, stock: List<ClassDef>) {
        val names = listOf("RateUs", "TournamentPromotion", "EncourageOnboarding", "UpdateApp", "MyScoresSortingSwitch", "FollowPopup")
        val popupType = enumWith(classes, names)
        val clinit = popupType.method("<clinit>").instructions()
        fun fieldOf(name: String): String {
            val at = clinit.indexOfFirst { it.stringOrNull() == name }
            return ((clinit.drop(at).first { it.opcode == Opcode.SPUT_OBJECT } as ReferenceInstruction).reference as FieldReference).name
        }
        val nagFields = listOf(
            "RateUs", "TournamentPromotion", "EncourageOnboarding", "FollowPopup", "FollowEntityByUserBehaviour", "NotificationPromoNotification",
        ).map(::fieldOf)

        val decisionKeys = listOf("MIN_DAYS_RATE_US_MSG", "WIZARD_POPUP_ACTIVATION", "EncourageMe", "my_scores_sorting_switch_popup_shown")
        fun decisionIn(all: List<ClassDef>) = all.flatMap { it.methods }.single { it.returnType == "V" && it.strings().containsAll(decisionKeys) }
        val decision = decisionIn(classes)
        val gateRef = decision.instructions().mapNotNull { it.call() }
            .filter { it.returnType == "Z" && it.parameterTypes.firstOrNull()?.toString() == popupType.type }
            .distinctBy { "${it.definingClass}->${it.name}" }.single()
        fun gateIn(all: List<ClassDef>) = all.single { it.type == gateRef.definingClass }.methods.single {
            it.name == gateRef.name && it.parameterTypes.map(CharSequence::toString) == gateRef.parameterTypes.map(CharSequence::toString)
        }
        val gate = gateIn(classes)
        val insns = gate.instructions()
        val p0 = gate.p(0)
        nagFields.forEachIndexed { i, field ->
            val load = insns[i * 2]
            val ref = (load as? ReferenceInstruction)?.reference as? FieldReference
            check(load.opcode == Opcode.SGET_OBJECT && ref?.definingClass == popupType.type && ref.name == field) {
                "popup gate check $i does not load ${popupType.type}->$field; got ${load.opcode} $ref"
            }
            val compare = insns[i * 2 + 1]
            check(
                compare.opcode == Opcode.IF_EQ && (compare as TwoRegisterInstruction).registerA == p0 &&
                    compare.registerB == (load as OneRegisterInstruction).registerA && load.registerA < p0
            ) { "popup gate check $i does not compare the type (p0 = v$p0) with a local" }
        }
        val gotoAt = nagFields.size * 2
        val nagAt = gotoAt + 1
        check(insns[gotoAt].opcode == Opcode.GOTO && insns.branchTarget(gotoAt) == nagAt + 2) { "popup gate: other types must jump to the stock body" }
        nagFields.indices.forEach { i -> check(insns.branchTarget(i * 2 + 1) == nagAt) { "popup gate check $i does not jump to the false answer" } }
        val falseValue = insns[nagAt]
        check(
            falseValue is NarrowLiteralInstruction && falseValue.narrowLiteral == 0 && insns[nagAt + 1].opcode == Opcode.RETURN &&
                (insns[nagAt + 1] as OneRegisterInstruction).registerA == (falseValue as OneRegisterInstruction).registerA
        ) { "popup gate: a nag type does not return false" }
        assertStockRemainder(gateIn(stock), gate, (0 until nagAt + 2).toList(), "popup gate")

        val decisionInsns = decision.instructions()
        val keyAt = decisionInsns.indexOfFirst { it.stringOrNull() == "my_scores_sorting_switch_popup_shown" }
        val readAt = (keyAt + 1..keyAt + 3).first { decisionInsns[it].call()?.name == "getBoolean" }
        val flag = (decisionInsns[readAt + 1] as OneRegisterInstruction).registerA
        val forced = decisionInsns[readAt + 2]
        check(
            decisionInsns[readAt + 1].opcode == Opcode.MOVE_RESULT && forced is NarrowLiteralInstruction && forced.narrowLiteral == 1 &&
                (forced as OneRegisterInstruction).registerA == flag
        ) { "the sorting popup flag (v$flag) is not forced to true after it is read" }
        val branch = decisionInsns[readAt + 3]
        check(branch.opcode == Opcode.IF_EQZ && (branch as OneRegisterInstruction).registerA == flag) { "the stock check of the sorting flag moved" }
        assertStockRemainder(decisionIn(stock), decision, listOf(readAt + 2), "popup decision")
    }

    /**
     * Hide main tabs: table() carries every tab's menu id, every return of the menu builder goes
     * through filterMainTabs, the apply-tab method writes the visibleTab answer back to the selected
     * tab field, and the deep link's tab id goes through selectableId before its Scores comparison.
     */
    private fun assertHideMainTabs(classes: List<ClassDef>, stock: List<ClassDef>) {
        val mainTabs = "Lapp/template/extension/scores365/MainTabs;"
        val dashboard = "Lcom/scores365/dashboard/MainDashboardActivity;"
        val tabNames = listOf("SCORES", "PICKS", "MEDIA", "FOLLOWING", "MORE", "FIFTH_BTN", "SPECIAL", "SPECIAL_FIFTH", "BETTING_FIFTH_BTN")
        val tabEnum = enumWith(classes, tabNames)
        val extension = classes.single { it.type == mainTabs }

        // The switches the hooks read exist in the extension (a switch that changes nothing would not).
        val ids = app.template.patches.scores365.tabs.MAIN_TAB_FEATURES.map { it.id }
        val extensionStrings = extension.methods.flatMap { it.strings() } + extension.fields.mapNotNull { (it.initialValue as? com.android.tools.smali.dexlib2.iface.value.StringEncodedValue)?.value }
        assertTrue(extensionStrings.containsAll(ids), "MainTabs does not read every switch: ${ids - extensionStrings.toSet()}")

        // table(): the literal loaded right before each const-string NAME in <clinit> is that tab's id.
        val clinit = tabEnum.method("<clinit>").instructions()
        val expected = tabNames.joinToString(";") { name ->
            val at = clinit.indexOfFirst { it.stringOrNull() == name }
            "$name=${(clinit[at - 1] as NarrowLiteralInstruction).narrowLiteral}"
        }
        val table = extension.method("table", emptyList()).instructions()
        assertEquals(expected, table.first().stringOrNull(), "MainTabs.table()")
        assertEquals(Opcode.RETURN_OBJECT, table[1].opcode, "MainTabs.table() return")

        val keys = listOf("MainDashboardActivity.getMenuItems: picksTabEnabled=", "MOBILE_MENU_SCORES")
        fun builderIn(all: List<ClassDef>) = all.single { it.type == dashboard }.methods.single {
            it.returnType == "Ljava/util/ArrayList;" && it.parameterTypes.isEmpty() && it.strings().containsAll(keys)
        }
        val builder = builderIn(classes)
        val insns = builder.instructions()
        val returns = insns.indices.filter { insns[it].opcode == Opcode.RETURN_OBJECT }
        assertEquals(builderIn(stock).instructions().count { it.opcode == Opcode.RETURN_OBJECT }, returns.size, "menu builder returns")
        for (ret in returns) {
            val register = (insns[ret] as OneRegisterInstruction).registerA
            val call = insns[ret - 2]
            check(
                call.opcode == Opcode.INVOKE_STATIC_RANGE && call.call()?.definingClass == mainTabs && call.call()?.name == "filterMainTabs" &&
                    (call as RegisterRangeInstruction).startRegister == register && call.registerCount == 1 &&
                    insns[ret - 1].opcode == Opcode.MOVE_RESULT_OBJECT && (insns[ret - 1] as OneRegisterInstruction).registerA == register
            ) { "menu builder return at $ret (v$register) is not filtered" }
        }
        assertStockRemainder(builderIn(stock), builder, returns.flatMap { listOf(it - 2, it - 1) }, "menu builder")

        fun applyIn(all: List<ClassDef>) = all.single { it.type == dashboard }.methods.single {
            it.returnType == "V" && it.parameterTypes.isEmpty() && it.strings().containsAll(listOf("MOBILE_MENU_SCORES", "reported_landing_page"))
        }
        val apply = applyIn(classes)
        val a = apply.instructions()
        val read = a[0] as TwoRegisterInstruction
        val selected = (a[0] as ReferenceInstruction).reference as FieldReference
        val tab = read.registerA
        check(a[0].opcode == Opcode.IGET_OBJECT && selected.type == tabEnum.type && read.registerB == apply.p(0)) { "apply-tab: the stock read of the selected tab moved" }
        check(a[1].opcode == Opcode.INVOKE_STATIC && a[1].call()?.definingClass == mainTabs && a[1].call()?.name == "visibleTab" &&
            (a[1] as FiveRegisterInstruction).registerCount == 1 && (a[1] as FiveRegisterInstruction).registerC == tab) { "apply-tab: visibleTab is not called with the selected tab (v$tab)" }
        check(a[2].opcode == Opcode.MOVE_RESULT_OBJECT && (a[2] as OneRegisterInstruction).registerA == tab) { "apply-tab: visibleTab result" }
        check(a[3].opcode == Opcode.CHECK_CAST && (a[3] as OneRegisterInstruction).registerA == tab &&
            ((a[3] as ReferenceInstruction).reference as TypeReference).type == tabEnum.type) { "apply-tab: cast" }
        val write = a[4] as TwoRegisterInstruction
        check(a[4].opcode == Opcode.IPUT_OBJECT && write.registerA == tab && write.registerB == apply.p(0) &&
            ((a[4] as ReferenceInstruction).reference as FieldReference).name == selected.name) { "apply-tab: the answer is not written back to ${selected.name}" }
        assertStockRemainder(applyIn(stock), apply, listOf(1, 2, 3, 4), "apply-tab")

        // The deep link(s): dashboard methods that read an eDashboardSection and now call selectableId.
        val hooked = classes.single { it.type == dashboard }.methods.filter { m ->
            m.instructions().any { it.call()?.let { ref -> ref.definingClass == "Lcom/scores365/entitys/eDashboardSection;" && ref.name == "create" } == true } &&
                m.instructions().any { it.call()?.name == "selectableId" }
        }
        assertTrue(hooked.isNotEmpty(), "deep link: no dashboard method calls selectableId")
        for (deepLink in hooked) assertDeepLink(deepLink, stock.single { it.type == dashboard }.method(deepLink.name, deepLink.parameterTypes.map(CharSequence::toString)), mainTabs)
    }

    private fun Instruction.field(): FieldReference? = (this as? ReferenceInstruction)?.reference as? FieldReference

    /** The registers of a 35c call. */
    private fun Instruction.args(): List<Int> =
        (this as FiveRegisterInstruction).let { listOf(it.registerC, it.registerD, it.registerE, it.registerF, it.registerG).take(it.registerCount) }

    private fun registryOf(classes: List<ClassDef>): String =
        classes.single { it.type == "Lapp/template/extension/hevalcontrols/Registry;" }.method("encoded", emptyList()).strings()
            .single { it.startsWith("hevalcontrols-registry:") }

    /**
     * Hide match tabs / Default match tab: the tab groups pass through MatchTabs.hide right before the builder
     * reads them, a card's link to a hidden tab returns first, and the first build of the page writes
     * MatchTabs.start's answer into the activity and its view model unless the page already exists, restores
     * its tabs or came from a notification. Every read uses the stock call's registers.
     */
    private fun assertMatchTabs(classes: List<ClassDef>, stock: List<ClassDef>) {
        val matchTabs = "Lapp/template/extension/scores365/MatchTabs;"
        val names = app.template.patches.scores365.matchpage.MATCH_TABS.map { it.first }
        val tab = enumWith(classes, names + "DETAILS").type
        val extension = classes.single { it.type == matchTabs }
        assertTrue(extension.methods.flatMap { it.strings() }.containsAll(names), "MatchTabs does not know every tab of the patch")

        // 1. The builder.
        fun builderIn(all: List<ClassDef>) = all.flatMap { it.methods }.single { m ->
            m.returnType == "Ljava/util/ArrayList;" && m.parameterTypes.firstOrNull()?.toString() == tab &&
                m.strings().containsAll(listOf("SUB_TAB_NAVIGATION_GC_DETAILS", "SUB_TAB_NAVIGATION_GC_HIGHLIGHTS"))
        }
        val stockBuilder = builderIn(stock)
        val builder = builderIn(classes)
        val insns = builder.instructions()
        val hideAt = insns.indices.single { insns[it].call()?.definingClass == matchTabs }
        assertTrue(insns[hideAt].opcode == Opcode.INVOKE_STATIC && insns[hideAt].call()!!.name == "hide", "match tab builder hook")
        assertEquals("entrySet", insns[hideAt + 1].call()?.name, "the groups are not read right after the hook")
        assertEquals(insns[hideAt + 1].args(), insns[hideAt].args(), "MatchTabs.hide gets another register than the groups")
        assertStockRemainder(stockBuilder, builder, listOf(hideAt), "match tab builder")

        // 2. A card's link to a tab.
        fun linkIn(all: List<ClassDef>) = all.single { it.type == GATE_ACTIVITY }.methods.single { m ->
            m.parameterTypes.size == 4 && m.parameterTypes[0].toString() == tab && m.parameterTypes[2].toString() == "Z" && "recent_form_card" in m.strings()
        }
        val link = linkIn(classes)
        val l = link.instructions()
        assertTrue(l[0].opcode == Opcode.INVOKE_STATIC && l[0].call()?.definingClass == matchTabs && l[0].call()?.name == "isHidden", "tab link hook")
        assertEquals(listOf(link.p(1)), l[0].args(), "isHidden does not get the asked-for tab")
        val answer = (l[1] as OneRegisterInstruction).registerA
        assertTrue(l[1].opcode == Opcode.MOVE_RESULT && answer < link.p(0), "the isHidden answer lands in a parameter register")
        assertTrue(l[2].opcode == Opcode.IF_EQZ && (l[2] as OneRegisterInstruction).registerA == answer && l.branchTarget(2) == 4, "a visible tab does not run the stock code")
        assertEquals(Opcode.RETURN_VOID, l[3].opcode, "a hidden tab does not return")
        assertStockRemainder(linkIn(stock), link, listOf(0, 1, 2, 3), "tab link")

        // 3. The first build of the page.
        fun pageIn(all: List<ClassDef>) = all.single { it.type == GATE_ACTIVITY }.methods.single { "creating UI for game=" in it.strings() }
        val page = pageIn(classes)
        val s = page.instructions()
        val build = s.indices.single { s[it].call()?.let { c -> c.definingClass == builder.definingClass && c.name == builder.name } == true }
        val (_, startTab, game) = s[build].args()
        val pages = (s[build + 1] as OneRegisterInstruction).registerA
        val startRead = s.take(build).last { it.opcode == Opcode.IGET_OBJECT && it.field()?.type == tab }
        val start = startRead.field()!!
        val activity = (startRead as TwoRegisterInstruction).registerB
        assertEquals(startTab, startRead.registerA, "stock: the builder does not get the start tab")
        val at = build + 2
        assertEquals(
            listOf(
                Opcode.IGET_OBJECT, Opcode.IF_NEZ, Opcode.IGET_OBJECT, Opcode.IF_NEZ, Opcode.IGET_OBJECT, Opcode.IGET_BOOLEAN, Opcode.IF_NEZ,
                Opcode.IGET_OBJECT, Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT_OBJECT, Opcode.CHECK_CAST, Opcode.IPUT_OBJECT, Opcode.IPUT_OBJECT,
            ),
            (at until at + 13).map { s[it].opcode }, "Default match tab hook opcodes",
        )
        val value = (s[at] as TwoRegisterInstruction).registerA
        val model = (s[at + 4] as TwoRegisterInstruction).registerA
        assertEquals(5, setOf(value, model, activity, pages, game).size, "the hook's scratch registers clash: v$value v$model")
        for (i in listOf(0, 2, 4, 7, 11)) {
            assertEquals(activity, (s[at + i] as TwoRegisterInstruction).registerB, "hook instruction $i does not use the activity")
            assertEquals(GATE_ACTIVITY, s[at + i].field()!!.definingClass, "hook instruction $i is not an activity field")
        }
        for (i in listOf(1, 3, 6)) assertEquals(at + 13, s.branchTarget(at + i), "check $i does not go to the stock code")
        // The adapter and the restored tabs are the two fields the stock code reads next.
        val next = s.drop(at + 13).filter { it.opcode == Opcode.IGET_OBJECT && it.field()?.definingClass == GATE_ACTIVITY }.take(2).map { it.field()!!.name }
        assertEquals(next, listOf(s[at].field()!!.name, s[at + 2].field()!!.name), "adapter and restored tabs")
        assertEquals(listOf(start.name, start.name), listOf(s[at + 7].field()!!.name, s[at + 11].field()!!.name), "the start tab field")
        assertEquals("start", s[at + 8].call()!!.let { if (it.definingClass == matchTabs) it.name else "" }, "MatchTabs.start call")
        assertEquals(listOf(value, pages, game), s[at + 8].args(), "MatchTabs.start(tab, pages, game) registers")
        assertEquals(tab, ((s[at + 10] as ReferenceInstruction).reference as TypeReference).type, "the answer's cast")
        val current = s[at + 12].field()!!
        assertTrue(current.type == tab && current.definingClass == s[at + 4].field()!!.type, "the view model's current tab")
        assertEquals(listOf(value, model), (s[at + 12] as TwoRegisterInstruction).let { listOf(it.registerA, it.registerB) }, "the view model write")
        assertEquals(current.definingClass, s[at + 5].field()!!.definingClass, "the notification flag")
        // Straight-line stock code writes both scratch registers before anything reads them.
        for (scratch in listOf(value, model)) {
            for (i in at + 13 until s.size) {
                val insn = s[i]
                val reads = when (insn) {
                    is FiveRegisterInstruction -> insn.args()
                    is RegisterRangeInstruction -> (insn.startRegister until insn.startRegister + insn.registerCount).toList()
                    is TwoRegisterInstruction -> listOfNotNull(insn.registerB, insn.registerA.takeUnless { insn.opcode.setsRegister() })
                    is OneRegisterInstruction -> listOfNotNull(insn.registerA.takeUnless { insn.opcode.setsRegister() })
                    else -> emptyList()
                }
                assertTrue(scratch !in reads, "stock reads scratch v$scratch at $i before writing it")
                if (insn.opcode.setsRegister() && (insn as? OneRegisterInstruction)?.registerA == scratch) break
                assertTrue(insn !is OffsetInstruction, "a branch at $i comes before the stock code writes v$scratch")
            }
        }
        assertStockRemainder(pageIn(stock), page, (at until at + 13).toList(), "first build of the match page")

        // 4. The stubs only use their own parameter register.
        for ((name, type) in listOf("tabOf" to tab, "tabsOf" to "Ljava/util/LinkedHashMap;")) {
            val stub = extension.methods.single { it.name == name }
            val body = stub.instructions().take(3)
            assertEquals(listOf(Opcode.CHECK_CAST, Opcode.IGET_OBJECT, Opcode.RETURN_OBJECT), body.map { it.opcode }, "$name body")
            assertEquals(type, body[1].field()!!.type, "$name reads")
            assertEquals(((body[0] as ReferenceInstruction).reference as TypeReference).type, body[1].field()!!.definingClass, "$name cast")
            assertTrue(body.all { (it as OneRegisterInstruction).registerA == stub.p(0) }, "$name writes another register than p0")
        }
        assertEquals(
            insns.mapNotNull { it.call() }.filter { it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == listOf(tab, "Ljava/lang/String;") }.map { it.definingClass }.distinct(),
            listOf(extension.methods.single { it.name == "tabOf" }.instructions()[1].field()!!.definingClass), "tabOf reads the builder's tab entries",
        )

        val features = app.template.patches.scores365.matchpage.HIDE_MATCH_TAB_FEATURES + app.template.patches.scores365.matchpage.DEFAULT_MATCH_TAB_FEATURES
        val encoded = registryOf(classes)
        for (feature in features) assertTrue(feature.id in encoded && !feature.default, "${feature.id} is not registered as off")
    }

    /**
     * Hide competition cards: the page's card map passes through CompetitionCards.hide right before the stock
     * code sorts it, on every path, and typeOf asks the card itself.
     */
    private fun assertCompetitionCards(classes: List<ClassDef>, stock: List<ClassDef>) {
        val cards = app.template.patches.scores365.competition.SCORES365_COMPETITION_CARDS
        val extension = classes.single { it.type == cards }
        val table = extension.methods.flatMap { it.strings() }
        for ((key, _, type) in app.template.patches.scores365.competition.COMPETITION_CARDS) {
            assertTrue(key in table && type in table, "CompetitionCards has no $key/$type")
        }
        val hooked = classes.flatMap { it.methods }.single { m ->
            // Not the extension itself: its anonymous callbacks call back into CompetitionCards.
            !m.definingClass.startsWith("Lapp/template/") && m.instructions().any { it.call()?.definingClass == cards }
        }
        val insns = hooked.instructions()
        val at = insns.indices.single { insns[it].call()?.definingClass == cards }
        assertTrue(insns[at].opcode == Opcode.INVOKE_STATIC && insns[at].call()!!.name == "hide", "competition card hook")
        assertTrue(insns[at + 1].opcode == Opcode.INVOKE_STATIC && insns[at + 1].call()?.returnType == "Ljava/util/List;", "the map is not sorted right after the hook")
        assertEquals(insns[at + 1].args(), insns[at].args(), "CompetitionCards.hide gets another register than the card map")
        val put = insns.take(at).last { it.call()?.let { c -> c.definingClass == "Ljava/util/HashMap;" && c.name == "put" } == true }
        assertEquals(put.args()[0], insns[at].args()[0], "the hook does not get the map the cards went into")
        val jumps = insns.indices.filter { insns[it] is OffsetInstruction && insns[it].opcode !in setOf(Opcode.PACKED_SWITCH, Opcode.SPARSE_SWITCH, Opcode.FILL_ARRAY_DATA) }
        assertTrue(jumps.none { insns.branchTarget(it) == at + 1 }, "a jump skips CompetitionCards.hide")
        val stockMethod = stock.single { it.type == hooked.definingClass }.method(hooked.name, hooked.parameterTypes.map(CharSequence::toString))
        assertStockRemainder(stockMethod, hooked, listOf(at), "competition page rows")

        val typeOf = extension.methods.single { it.name == "typeOf" }
        val body = typeOf.instructions().take(4)
        assertEquals(listOf(Opcode.CHECK_CAST, Opcode.INVOKE_INTERFACE, Opcode.MOVE_RESULT_OBJECT, Opcode.RETURN_OBJECT), body.map { it.opcode }, "typeOf body")
        val read = insns.mapNotNull { it.call() }.first { it.name == "getCardType" }
        assertEquals("${read.definingClass}->${read.returnType}", body[1].call()!!.let { "${it.definingClass}->${it.returnType}" }, "typeOf asks the interface the page asks")
        assertEquals(listOf(typeOf.p(0)), body[1].args(), "typeOf argument")
        assertTrue(listOf(0, 2, 3).all { (body[it] as OneRegisterInstruction).registerA == typeOf.p(0) }, "typeOf writes another register than p0")

        val encoded = registryOf(classes)
        for (feature in app.template.patches.scores365.competition.COMPETITION_CARD_FEATURES) {
            assertTrue(feature.id in encoded && !feature.default, "${feature.id} is not registered as off")
        }
    }

    private fun assertDeepLink(deepLink: Method, stockMethod: Method, mainTabs: String) {
        val d = deepLink.instructions()
        val hookAt = d.indexOfFirst { it.call()?.name == "selectableId" }
        val compareAt = hookAt + 2
        val selectAt = compareAt + 2
        check(d[selectAt].call()?.name == "setSelectedItemId") { "deep link: setSelectedItemId does not follow the comparison" }
        val id = (d[selectAt] as FiveRegisterInstruction).registerD
        check(d[compareAt].opcode == Opcode.IF_EQ && id in listOf((d[compareAt] as TwoRegisterInstruction).registerA, (d[compareAt] as TwoRegisterInstruction).registerB)) {
            "deep link: the stock comparison of the tab id moved"
        }
        check(d[hookAt].opcode == Opcode.INVOKE_STATIC && d[hookAt].call()?.definingClass == mainTabs && d[hookAt].call()?.name == "selectableId" &&
            (d[hookAt] as FiveRegisterInstruction).registerC == id && d[hookAt + 1].opcode == Opcode.MOVE_RESULT &&
            (d[hookAt + 1] as OneRegisterInstruction).registerA == id) { "deep link: selectableId is not applied to the tab id (v$id)" }
        // Every branch (if-*, goto); switch payload offsets are not instruction targets here.
        val jumps = d.indices.filter { d[it] is OffsetInstruction && d[it].opcode !in setOf(Opcode.PACKED_SWITCH, Opcode.SPARSE_SWITCH, Opcode.FILL_ARRAY_DATA) }
        check(jumps.none { d.branchTarget(it) == compareAt }) { "deep link: a jump skips selectableId" }
        check(jumps.any { d.branchTarget(it) == hookAt }) { "deep link: the jump to the comparison does not run selectableId" }
        assertStockRemainder(stockMethod, deepLink, listOf(hookAt, hookAt + 1), "deep link ${deepLink.name}")
    }

    private fun Method.calls(owner: String, name: String) =
        instructions().any { it.call()?.let { ref -> ref.definingClass == owner && ref.name == name } == true }

    /**
     * Disable telemetry: the in-house analytics sink returns at once, the Firebase switches read as
     * off (Crashlytics through the arbiter getter found by shape), every AppsFlyerLib implementation's
     * start/logEvent/logSession/logAdRevenue returns at once, and Facebook's core logEvent returns while
     * its auto-log and advertiser ID getters answer false. Every target is found as the patch finds it.
     */
    private fun assertDisableTelemetry(classes: List<ClassDef>, stock: List<ClassDef>) {
        val all = classes.flatMap { cls -> cls.methods.filter { it.implementation != null } }
        fun Method.params() = parameterTypes.map(CharSequence::toString)

        // 1. In-house analytics: the facade (holder of the background-flush log line) has one static
        // void taking the event class (the data class whose toString starts "AnalyticsEvent(eventName=").
        val eventType = all.single { m ->
            m.name == "toString" && m.parameterTypes.isEmpty() && m.strings().any { it.startsWith("AnalyticsEvent(eventName=") }
        }.definingClass
        val facade = classes.single { cls -> cls.methods.any { "app moved to background, submitting analytics data" in it.strings() } }
        val sinks = facade.methods.filter {
            AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == "V" && it.params() == listOf(eventType) && it.implementation != null
        }
        assertEquals(1, sinks.size, "analytics sinks taking $eventType in ${facade.type}")
        val sink = sinks.single()
        assertReturnsEarlyVoid(sink, "${facade.type}.${sink.name}($eventType) (analytics sink)")
        val stockSink = stock.single { it.type == facade.type }.method(sink.name, listOf(eventType))
        assertTrue(stockSink.calls("Ljava/util/concurrent/Executor;", "execute"), "stock analytics sink no longer posts to an executor")
        assertStockRemainder(stockSink, sink, listOf(0), "analytics sink")

        // 2. Firebase: Analytics (and ad ID), Sessions and Performance as the shared helper sets them;
        // Crashlytics through the synchronized arbiter getter (log line stripped by R8).
        val crashGetters = all.filter { m ->
            AccessFlags.DECLARED_SYNCHRONIZED.isSet(m.accessFlags) && !AccessFlags.STATIC.isSet(m.accessFlags) &&
                m.returnType == "Z" && m.parameterTypes.isEmpty() && "FirebaseCrashlytics" in m.strings() &&
                m.calls("Landroid/util/Log;", "isLoggable") && m.calls("Lcom/google/firebase/FirebaseApp;", "isDataCollectionDefaultEnabled")
        }
        assertEquals(1, crashGetters.size, "Crashlytics data collection getters: ${crashGetters.map { "${it.definingClass}->${it.name}" }}")
        assertFirebaseSwitchesForced(
            classes, analytics = true, crashlytics = true, sessions = true, performance = true,
            crashlyticsGetter = crashGetters.single(),
        )

        // 3. AppsFlyer: every send entry point of every AppsFlyerLib implementation returns at once.
        val sendNames = setOf("start", "logEvent", "logSession", "logAdRevenue", "sendAdRevenue", "sendAdImpression")
        val appsFlyer = classes.filter { it.superclass == "Lcom/appsflyer/AppsFlyerLib;" }
        assertTrue(appsFlyer.isNotEmpty(), "no AppsFlyerLib implementation")
        val sends = appsFlyer.flatMap { cls ->
            cls.methods.filter { it.name in sendNames && it.returnType == "V" && it.implementation != null }
        }
        for (method in sends) assertReturnsEarlyVoid(method, "${method.definingClass}.${method.name}${method.params()} (AppsFlyer)")
        assertTrue(sends.map { it.name }.toSet().containsAll(setOf("start", "logEvent", "logSession", "logAdRevenue")),
            "AppsFlyer send methods patched: ${sends.map { it.name }}")
        assertTrue(sends.count { it.name == "start" } >= 2 && sends.count { it.name == "logEvent" } >= 2, "AppsFlyer start/logEvent overloads")

        // 4. Facebook App Events: the core logEvent (kill-switch string, five fixed parameter types).
        val logEvents = all.filter { m ->
            m.returnType == "V" && "app_events_killswitch" in m.strings() && m.params().let {
                it.size == 6 && it.take(5) == listOf("Ljava/lang/String;", "Ljava/lang/Double;", "Landroid/os/Bundle;", "Z", "Ljava/util/UUID;")
            }
        }
        assertEquals(1, logEvents.size, "Facebook logEvent cores")
        assertReturnsEarlyVoid(logEvents.single(), "${logEvents.single().definingClass}.${logEvents.single().name} (Facebook logEvent)")

        // 5. Facebook UserSettings: the auto-log getter and the advertiser ID getter answer false.
        val settings = classes.single { cls ->
            cls.methods.any { it.name == "<clinit>" && "com.facebook.sdk.AutoLogAppEventsEnabled" in it.strings() } &&
                cls.methods.any { it.returnType == "Z" && it.parameterTypes.isEmpty() && "auto_log_app_events_enabled" in it.strings() }
        }
        val autoLog = settings.methods.single { it.returnType == "Z" && it.parameterTypes.isEmpty() && "auto_log_app_events_enabled" in it.strings() }
        assertForcedBoolean(autoLog, expected = false, label = "${settings.type}.${autoLog.name}() (Facebook auto-log)")
        val clinit = settings.method("<clinit>").instructions()
        val keyAt = clinit.indexOfFirst { it.stringOrNull() == "com.facebook.sdk.AdvertiserIDCollectionEnabled" }
        val field = (clinit.drop(keyAt + 1).first { it.opcode == Opcode.SPUT_OBJECT } as ReferenceInstruction).reference as FieldReference
        val advertiserId = settings.methods.single { m ->
            m.returnType == "Z" && m.parameterTypes.isEmpty() && m.instructions().any { insn ->
                insn.opcode == Opcode.SGET_OBJECT && ((insn as ReferenceInstruction).reference as FieldReference).name == field.name
            }
        }
        assertForcedBoolean(advertiserId, expected = false, label = "${settings.type}.${advertiserId.name}() (Facebook advertiser ID)")
    }

    /**
     * Keep screen on during matches: GameCenterBaseActivity.onResume / onPause start with the ScreenOn
     * hook on p0 (the activity) and the stock body follows unchanged; ScreenOn reads its own switch and
     * sets FLAG_KEEP_SCREEN_ON (0x80); the switch is in the Patch settings registry. The patch is on in
     * Manager, its switch registers off.
     */
    private fun assertKeepScreenOn(byType: Map<String, ClassDef>, stock: List<ClassDef>) {
        val screenOn = "Lapp/template/extension/scores365/ScreenOn;"
        val feature = app.template.patches.scores365.misc.screen.KEEP_SCREEN_ON
        val extension = byType[screenOn] ?: error("ScreenOn is not in the patched dex")
        val keep = extension.method("keepScreenOn", listOf("Landroid/app/Activity;"))
        assertTrue(feature.id in keep.strings(), "ScreenOn.keepScreenOn does not read ${feature.id}")
        assertTrue(keep.calls("Landroid/view/Window;", "addFlags") &&
            keep.instructions().any { it is NarrowLiteralInstruction && it.narrowLiteral == 0x80 }, "ScreenOn.keepScreenOn does not add FLAG_KEEP_SCREEN_ON")
        assertTrue(extension.method("releaseScreen", listOf("Landroid/app/Activity;")).calls("Landroid/view/Window;", "clearFlags"),
            "ScreenOn.releaseScreen does not clear the flag")

        val activity = byType.getValue(GATE_ACTIVITY)
        val stockActivity = stock.single { it.type == GATE_ACTIVITY }
        for ((name, hook) in listOf("onResume" to "keepScreenOn", "onPause" to "releaseScreen")) {
            val method = activity.method(name, emptyList())
            val insns = method.instructions()
            val first = insns.first()
            assertTrue(
                first.opcode == Opcode.INVOKE_STATIC_RANGE && first.call()?.definingClass == screenOn && first.call()?.name == hook &&
                    (first as RegisterRangeInstruction).startRegister == method.p(0) && first.registerCount == 1,
                "GameCenterBaseActivity.$name does not start with ScreenOn.$hook(p0); got ${first.opcode} ${first.call()}",
            )
            assertEquals(1, insns.count { it.call()?.definingClass == screenOn }, "GameCenterBaseActivity.$name: ScreenOn calls")
            assertStockRemainder(stockActivity.method(name, emptyList()), method, listOf(0), "GameCenterBaseActivity.$name")
        }

        val encoded = byType["Lapp/template/extension/hevalcontrols/Registry;"]?.method("encoded", emptyList())?.strings()
            ?.singleOrNull { it.startsWith("hevalcontrols-registry:") } ?: error("Registry.encoded() was not rewritten")
        assertTrue(feature.id in encoded, "Patch settings registry has no ${feature.id}")
        assertEquals(true, app.template.patches.scores365.misc.screen.keepScreenOnPatch.default, "Keep screen on during matches Manager default")
        assertEquals(false, feature.default, "${feature.id} must register off")
    }

    private fun Method.isEntitlementGate(): Boolean =
        returnType == "Z" && parameterTypes.isEmpty() && implementation != null &&
            strings().contains(ADS_REMOVED)

    private fun Method.isUpdateReader(): Boolean =
        name == "onCreate" && returnType == "V" && parameterTypes == listOf("Landroid/os/Bundle;") &&
            implementation != null &&
            strings().containsAll(UPDATE_EXTRAS.map { "morphe_disabled_$it" })

    /** Hide competition types / by name: the ids ListFilters asks are registered, off, the words as a words row. */
    private fun assertCompetitionFilters(classes: List<ClassDef>) {
        val features = app.template.patches.scores365.lists.COMPETITION_TYPE_FEATURES + app.template.patches.scores365.lists.HIDDEN_NAMES
        assertEquals(listOf("women", "youth", "reserves", "friendlies", "lower", "names").map { "scores365.hide_$it" }, features.map { it.id }, "competition filter ids")
        val rules = classes.single { it.type == "Lapp/template/extension/scores365/ListFilters\$Rules;" }.methods.single { it.name == "read" }
        val rows = registryOf(classes).lines().associateBy { it.substringBefore('\t') }
        for (feature in features) {
            assertTrue(feature.id in rules.strings(), "ListFilters does not read ${feature.id}")
            assertTrue(feature.id in rows && !feature.default, "${feature.id} is not registered as off")
        }
        assertEquals("words", rows.getValue("scores365.hide_names").split('\t')[8], "the kind of the words row")
        // The hooks themselves are the ones of "Hide competitions" (assertHideLists).
        val filters = "Lapp/template/extension/scores365/ListFilters;"
        assertCompetitionGroups(classes.associateBy { it.type }, filters, "Lapp/template/extension/hevalcontrols/CompetitionKinds;")
        assertCountryLists(
            classes.associateBy { it.type }, filters,
            listOf(app.template.patches.scores365.lists.HIDDEN_COUNTRIES.id, app.template.patches.scores365.lists.HIDDEN_COUNTRIES_IN_SPORT.id),
            app.template.patches.scores365.lists.ONLY_SHOW_COUNTRIES.id,
        )
        val asked = classes.single { it.type == filters }.methods.flatMap { it.strings() }
        for (getter in listOf("getSid", "isFemale", "isCompetitorTypeNational", "isInternational", "isCountryNotReal")) {
            assertTrue(getter in asked, "ListFilters does not read $getter")
        }
    }

    /**
     * Hide finished matches: both All Scores row builders pass the matches they just asked for, with their
     * competition and section, through FinishedMatches.filter and walk its answer; nothing else calls it.
     */
    private fun assertHideFinished(classes: List<ClassDef>, stock: List<ClassDef>) {
        val finished = app.template.patches.scores365.matches.SCORES365_FINISHED
        val competition = "Lcom/scores365/entitys/CompetitionObj;"
        val hooked = classes.filter { !it.type.startsWith("Lapp/template/") }.flatMap { it.methods }
            .filter { m -> m.instructions().any { it.call()?.definingClass == finished } }
        assertEquals(2, hooked.size, "methods that filter finished matches: ${hooked.map { it.definingClass + it.name }}")
        assertEquals(1, hooked.count { "AllScoresData" in it.strings() }, "the page's own row builder")
        assertEquals(2, hooked.count { m -> m.instructions().any { it.field()?.name == "showInHalfExpandedMode" } }, "both read the half expanded mark")

        for (method in hooked) {
            val label = "${method.definingClass}->${method.name}"
            val insns = method.instructions()
            val at = insns.indices.single { insns[it].call()?.definingClass == finished }
            val stockMethod = stock.single { it.type == method.definingClass }.method(method.name, method.parameterTypes.map(CharSequence::toString))
            assertStockRemainder(stockMethod, method, listOf(at - 1, at, at + 1), label)

            val (matches, scratch, section) = insns[at].args()
            assertEquals(3, setOf(matches, scratch, section).size, "$label: the hook's registers clash")
            assertEquals("filter", insns[at].call()!!.name, "$label hook")
            assertEquals(listOf("I", "Z"), insns[at - 3].call()!!.parameterTypes.map(CharSequence::toString), "$label: the matches are not read before the hook")
            assertEquals(matches, (insns[at - 2] as OneRegisterInstruction).registerA, "$label: filter does not get the matches")
            val move = insns[at - 1] as TwoRegisterInstruction
            val parameter = method.parameterTypes.indexOfFirst { it.toString() == competition } + if (AccessFlags.STATIC.isSet(method.accessFlags)) 0 else 1
            assertEquals(listOf(Opcode.MOVE_OBJECT_FROM16, scratch, method.p(parameter)), listOf(insns[at - 1].opcode, move.registerA, move.registerB), "$label: the competition")
            assertEquals(listOf(Opcode.MOVE_RESULT_OBJECT, matches), listOf(insns[at + 1].opcode, (insns[at + 1] as OneRegisterInstruction).registerA), "$label: the answer")
            assertTrue(insns[at + 2].call()?.name == "iterator" && insns[at + 2].args() == listOf(matches), "$label does not walk the answer")

            // The section register holds the enum with POPULAR: it is loaded from a field or parameter of that type.
            val load = insns.take(at).last { it is TwoRegisterInstruction && it.opcode.setsRegister() && it.registerA == section }
            val type = load.field()?.type ?: method.parameterTypes[(load as TwoRegisterInstruction).registerB - method.p(1)].toString()
            val names = classes.single { it.type == type }.methods.single { it.name == "<clinit>" }.strings()
            assertTrue(names.containsAll(listOf("POPULAR", "REGULAR", "FINAL")), "$label: $type is not the section enum")

            // The stock code writes the scratch register before it reads it, on the straight way after the hook.
            for (index in at + 2..insns.lastIndex) {
                val insn = insns[index]
                assertTrue(insn !is OffsetInstruction, "$label: a branch comes before v$scratch is written")
                val writes = insn.opcode.setsRegister() && (insn as? OneRegisterInstruction)?.registerA == scratch
                if (insn is FiveRegisterInstruction) assertTrue(scratch !in insn.args(), "$label reads v$scratch at $index")
                if (insn is TwoRegisterInstruction) assertTrue(insn.registerB != scratch, "$label reads v$scratch at $index")
                if (writes) break
            }
        }

        val gameOf = classes.single { it.type == finished }.methods.single { it.name == "gameOf" }
        val body = gameOf.instructions().take(3)
        assertEquals(listOf(Opcode.CHECK_CAST, Opcode.IGET_OBJECT, Opcode.RETURN_OBJECT), body.map { it.opcode }, "gameOf body")
        assertEquals(GAME_OBJ, body[1].field()!!.type, "gameOf reads")
        assertEquals(((body[0] as ReferenceInstruction).reference as TypeReference).type, body[1].field()!!.definingClass, "gameOf cast")
        assertTrue(body.all { (it as OneRegisterInstruction).registerA == gameOf.p(0) }, "gameOf writes another register than p0")
        for (method in hooked) {
            assertTrue(method.instructions().any { it.field()?.toString() == body[1].field().toString() }, "${method.name} walks other items")
        }
        val feature = app.template.patches.scores365.matches.HIDE_FINISHED
        assertTrue(feature.id in registryOf(classes) && !feature.default, "${feature.id} is not registered as off")
    }

    /**
     * Copy match details: the page's bell method calls the new helper at its start and again after the bell was
     * added; the helper hands the toolbar group, the current match and its competition to MatchCopy.update.
     */
    private fun assertCopyMatch(classes: List<ClassDef>, stock: List<ClassDef>) {
        val copy = app.template.patches.scores365.matchpage.SCORES365_MATCH_COPY
        val helperName = app.template.patches.scores365.matchpage.COPY_HELPER
        val page = classes.single { it.type == GATE_ACTIVITY }
        val callers = page.methods.filter { m -> m.instructions().any { it.call()?.name == helperName } }
        assertEquals(1, callers.size, "methods that call $helperName")
        val bell = callers.single()
        val insns = bell.instructions()
        val calls = insns.indices.filter { insns[it].call()?.name == helperName }
        val added = insns.indices.single { insns[it].call()?.parameterTypes?.map(CharSequence::toString) == listOf("Landroid/view/ViewGroup;") && insns[it].call()?.definingClass == GATE_ACTIVITY }
        assertEquals(listOf(0, added + 1), calls, "$helperName runs first and after the bell")
        assertTrue(calls.all { insns[it].opcode == Opcode.INVOKE_STATIC && insns[it].args() == listOf(bell.p(0)) }, "$helperName does not get the page")
        assertEquals(Opcode.RETURN_VOID, insns[added + 2].opcode, "the bell branch returns after the hook")
        assertStockRemainder(stock.single { it.type == GATE_ACTIVITY }.method(bell.name, emptyList()), bell, calls, "bell method")

        val helper = page.methods.single { it.name == helperName }
        val h = helper.instructions()
        assertEquals(
            listOf(
                Opcode.IGET_OBJECT, Opcode.IF_EQZ, Opcode.IGET_OBJECT, Opcode.IGET_OBJECT, Opcode.IGET_OBJECT, Opcode.IF_EQZ,
                Opcode.IGET_OBJECT, Opcode.INVOKE_STATIC, Opcode.RETURN_VOID,
            ),
            h.map { it.opcode }, "$helperName body",
        )
        val stockReads = insns.mapNotNull { it.field()?.toString() }
        for (index in listOf(0, 2, 4, 6)) assertTrue(h[index].field().toString() in stockReads, "$helperName reads ${h[index].field()}, which the bell method does not")
        assertEquals(listOf(GAME_OBJ, "Lcom/scores365/entitys/CompetitionObj;"), listOf(h[2].field()!!.type, h[3].field()!!.type), "match and competition")
        assertEquals(h[0].field()!!.type, h[3].field()!!.definingClass, "the competition comes from the page's view model")
        assertTrue(listOf(1, 5).all { h.branchTarget(it) == 8 }, "$helperName: a missing view model or toolbar does not return")
        assertTrue(h[7].call()!!.let { it.definingClass == copy && it.name == "update" }, "$helperName does not call MatchCopy.update")
        assertEquals(listOf(6, 2, 3).map { (h[it] as OneRegisterInstruction).registerA }, h[7].args(), "MatchCopy.update(group, match, competition) registers")

        val feature = app.template.patches.scores365.matchpage.COPY_MATCH
        assertTrue(feature.id in registryOf(classes) && !feature.default, "${feature.id} is not registered as off")
    }
}
