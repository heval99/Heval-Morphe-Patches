import app.template.patches.simpleradio.misc.rating.SIMPLERADIO_RATER
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SimpleRadioInterfaceSmokeTest {

    @TempDir
    lateinit var workDir: File

    @Test
    fun `Disable rating prompts stops every rating prompt`() {
        val root = repoRoot()
        val apk = File(root, "apks/simpleradio/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        val classes = applyPatches(
            apk = apk, workDir = workDir, pkg = "com.streema.simpleradio", version = "6.3.2",
            patchNames = setOf("Disable rating prompts"),
            allPatches = loadAllPatches(newestPatchBundle(root)),
        )

        assertInserted("rating prompt", classes.theMethod("rating prompt") { it.parameterTypes.size == 1 && it.stringsOf().containsAll(SIMPLERADIO_RATER) }, mapOf(0 to listOf("return-void")))
    }
}
