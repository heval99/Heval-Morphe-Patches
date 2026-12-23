import app.template.patches.wunderground.news.NEWS_CARD
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class WeatherUndergroundInterfaceSmokeTest {

    @TempDir
    lateinit var workDir: File

    @Test
    fun `Hide news card leaves only the news card out`() {
        val root = repoRoot()
        val apk = File(root, "apks/wunderground/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        val classes = applyPatches(
            apk = apk, workDir = workDir, pkg = "com.wunderground.android.weather", version = "6.20.1",
            patchNames = setOf("Hide news card"),
            allPatches = loadAllPatches(newestPatchBundle(root)),
        )

        val cards = classes.theMethod("cards") { it.name == "createInitialCardsList" }
        val stock = stockOf(cards).instructions()
        val news = stock.indexOfFirst { (it as? NarrowLiteralInstruction)?.narrowLiteral == NEWS_CARD }
        assertEquals("add", stock[news + 3].calledMethod()?.name, "the news card's add")
        assertRemoved("cards", cards, setOf(news + 3))
    }
}
