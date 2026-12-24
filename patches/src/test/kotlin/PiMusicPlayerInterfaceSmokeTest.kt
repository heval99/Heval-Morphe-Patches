import app.template.patches.pimusicplayer.update.PI_UPDATE_SWITCH
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PiMusicPlayerInterfaceSmokeTest {

    @TempDir
    lateinit var workDir: File

    @Test
    fun `Disable update prompts turns the update switch off`() {
        val root = repoRoot()
        val apk = File(root, "apks/pimusicplayer/base.apk")
        assumeTrue(apk.exists(), "skipping: base.apk not present at ${apk.path}")

        val classes = applyPatches(
            apk = apk, workDir = workDir, pkg = "com.Project100Pi.themusicplayer", version = "3.2.4.0_release_1",
            patchNames = setOf("Disable update prompts"),
            allPatches = loadAllPatches(newestPatchBundle(root)),
        )

        assertAnswersFalse("update switch", classes.theMethod("update switch") { it.returnType == "Z" && PI_UPDATE_SWITCH in it.stringsOf() })
    }
}
