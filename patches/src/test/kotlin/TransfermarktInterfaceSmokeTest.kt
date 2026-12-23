import app.template.patches.transfermarkt.ads.INDEX_HTML
import app.template.patches.transfermarkt.ads.WWW_DIR
import app.template.patches.transfermarkt.shared.TABS_COMPONENT
import app.template.patches.transfermarkt.tabs.START_REDIRECT
import app.template.patches.transfermarkt.tabs.hiddenTabsStyle
import app.template.patches.transfermarkt.theme.AMOLED_STYLE
import app.template.patches.transfermarkt.theme.APPLY_DARK_MODE
import app.template.patches.transfermarkt.theme.APPLY_DARK_MODE_AMOLED
import app.template.patches.transfermarkt.theme.STATUS_BAR_CALL
import app.template.patches.transfermarkt.theme.STATUS_BAR_CALL_AMOLED
import app.template.patches.transfermarkt.update.OPTIONAL_UPDATE
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipFile

class TransfermarktInterfaceSmokeTest {

    @TempDir
    lateinit var workDir: File

    private fun www(apk: File): Map<String, ByteArray> = ZipFile(apk).use { zip ->
        zip.entries().asSequence().filter { !it.isDirectory && it.name.startsWith("$WWW_DIR/") }
            .associate { it.name to zip.getInputStream(it).use { input -> input.readBytes() } }
    }

    @Test
    fun `AMOLED black, Hide main tabs, Default start tab and Disable update prompts edit only their places`() {
        val root = repoRoot()
        val apk = File(root, "apks/transfermarkt/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        val stock = www(apk)
        var patched = emptyMap<String, ByteArray>()
        applyPatches(
            apk = apk, workDir = workDir, pkg = "de.transfermarkt.v2", version = "4.4.2",
            patchNames = setOf("AMOLED black", "Hide main tabs", "Default start tab", "Disable update prompts"),
            allPatches = loadAllPatches(newestPatchBundle(root)),
            onPatchedApk = { patched = www(it) },
            options = mapOf(
                "Hide main tabs" to mapOf("hideStatistics" to true, "hideCompare" to true),
                "Default start tab" to mapOf("startTab" to "rumors-and-transfers"),
            ),
            expectDex = false,
        )
        assertEquals(stock.keys, patched.keys, "the web app's files")
        val changed = stock.keys.filter { !stock.getValue(it).contentEquals(patched.getValue(it)) }.toSet()
        fun before(path: String) = String(stock.getValue(path))
        fun after(path: String) = String(patched.getValue(path))

        val scripts = stock.keys.filter { it.endsWith(".js") }
        val main = scripts.single { Regex("""$WWW_DIR/main\.[0-9a-f]+\.js""").matches(it) }
        val tabs = scripts.single { TABS_COMPONENT in before(it) }
        assertEquals(setOf(INDEX_HTML, main, tabs), changed, "the changed files")

        // Main script: exactly three edits, and the blocking alert is still there.
        val alert = OPTIONAL_UPDATE.findAll(before(main)).single().value
        assertEquals(
            before(main).replace(alert, "!1").replace(STATUS_BAR_CALL, STATUS_BAR_CALL_AMOLED).replace(APPLY_DARK_MODE, APPLY_DARK_MODE_AMOLED),
            after(main), "main script",
        )
        assertEquals(1, Regex("""this\.presentAlert\(2,""").findAll(after(main)).count(), "the required update alert")

        // Start tab: one redirect, to a page that exists.
        assertEquals(before(tabs).replace(START_REDIRECT, "redirectTo:\"app/rumors-and-transfers\""), after(tabs), "tabs script")
        assertTrue("{path:\"rumors-and-transfers\",children:" in before(tabs), "the start page has no route")

        // Styles: both, once each, inside the head, and nothing else in the page.
        val tabStyle = hiddenTabsStyle(listOf("statistics", "compare"))
        assertEquals("ion-tab-button[tab=\"statistics\"],ion-tab-button[tab=\"compare\"]{display:none!important}", tabStyle)
        for (style in listOf(AMOLED_STYLE, tabStyle)) {
            assertEquals(1, after(INDEX_HTML).split("<style>$style</style>").size - 1, "the style $style")
        }
        assertEquals(
            before(INDEX_HTML), after(INDEX_HTML).replace("<style>$AMOLED_STYLE</style>", "").replace("<style>$tabStyle</style>", ""), "index.html",
        )
        // Every colour the theme overrides is one the app defines.
        val css = stock.filterKeys { it.endsWith(".css") }.values.joinToString("\n") { String(it) }
        Regex("""--tm-[a-z-]+(?=:)""").findAll(AMOLED_STYLE).forEach { assertTrue("${it.value}:" in css, "${it.value} is not defined") }
    }
}
