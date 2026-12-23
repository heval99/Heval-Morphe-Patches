import app.template.patches.shazam.nags.POPUP_CARD
import app.template.patches.shazam.nags.QUICK_TILE_CARD
import app.template.patches.shazam.nags.REVIEW_SHOWN_KEY
import app.template.patches.shazam.nags.SURVEY_CARD
import com.android.tools.smali.dexlib2.Opcode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ShazamInterfaceSmokeTest {

    @TempDir
    lateinit var workDir: File

    @Test
    fun `Disable nags takes the nothing to show way for the rating prompt and three home cards`() {
        val root = repoRoot()
        val apk = File(root, "apks/shazam/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        val classes = applyPatches(
            apk = apk, workDir = workDir, pkg = "com.shazam.android", version = "17.3.0-261203",
            patchNames = setOf("Disable nags"),
            allPatches = loadAllPatches(newestPatchBundle(root)),
        )

        val review = classes.theMethod("rating prompt") { it.name == "invoke" && REVIEW_SHOWN_KEY in it.stringsOf() }
        val stockReview = stockOf(review).instructions()
        val key = stockReview.indexOfFirst { it.stringOf() == REVIEW_SHOWN_KEY }
        val switch = (key..key + 8).first { stockReview[it].opcode == Opcode.IGET_BOOLEAN } + 1
        // "Already shown" and "switched off" lead to the same answer.
        val shown = (key..switch).first { stockReview[it].opcode == Opcode.IF_NEZ }
        assertEquals(branchTargetOf(stockReview, shown), branchTargetOf(stockReview, switch), "the switch does not mean not due")
        assertInserted("rating prompt", review, mapOf(switch to listOf("const/4 v${stockReview[switch].registerOf()} #0")))

        // Each card: the check that decides about it reads false, and that way jumps over the card.
        val edits = listOf(SURVEY_CARD to 6, QUICK_TILE_CARD to 1, POPUP_CARD to 1).map { (text, distance) ->
            val type = classes.theMethod(text) { it.name == "toString" && text in it.stringsOf() }.definingClass
            val source = classes.theMethod("source of $text") { m -> m.name == "invoke" && m.instructions().any { it.opcode == Opcode.NEW_INSTANCE && it.typeOf() == type } }
            val stock = stockOf(source).instructions()
            val create = stock.indexOfFirst { it.opcode == Opcode.NEW_INSTANCE && it.typeOf() == type }
            val test = create - distance
            assertEquals(Opcode.IF_EQZ, stock[test].opcode, "$text: the check")
            assertTrue(branchTargetOf(stock, test) > create, "$text: no does not jump over the card")
            source to (test to listOf("const/4 v${stock[test].registerOf()} #0"))
        }
        // Two of the cards share one merged lambda.
        edits.groupBy({ it.first.definingClass }, { it }).values.forEach { group ->
            assertInserted("cards in ${group.first().first.definingClass}", group.first().first, group.associate { it.second })
        }
    }
}
