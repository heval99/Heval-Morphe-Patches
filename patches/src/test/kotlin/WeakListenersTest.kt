import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Android keeps these two kinds of listeners as weak references only. One that is made in the call itself is collected
 * soon after and never heard from again, without an error (FotMob's animation scale listener until 2026-12-25). Keep it
 * in a field.
 */
class WeakListenersTest {
    private val madeInTheCall = Regex(
        """\bregister(DurationScale|OnSharedPreference)ChangeListener\(\s*(new\b|\(?[\w\s,]*\)?\s*->|[\w.]+::)""",
    )

    @Test
    fun `no extension registers a weakly held listener it does not keep`() {
        val sources = File(repoRoot(), "extensions").walkTopDown().onEnter { it.name != "build" }
            .filter { it.extension == "java" && "/src/main/" in it.invariantSeparatorsPath }.toList()
        assertTrue(sources.size > 100, "extension sources not found")
        assertEquals(emptyList<String>(), sources.filter { madeInTheCall.containsMatchIn(it.readText()) }.map { it.name })
    }

    @Test
    fun `the rule sees the forms that get lost`() {
        val name = "ValueAnimator.registerDurationScaleChangeListener"
        for (lost in listOf("$name(new ValueAnimator.DurationScaleChangeListener() {", "$name(scale -> enforce());", "$name((s) -> x());", "$name(Foo::bar);")) {
            assertTrue(madeInTheCall.containsMatchIn(lost), lost)
        }
        for (kept in listOf("$name(listener);", "preferences.registerOnSharedPreferenceChangeListener(this);")) {
            assertTrue(!madeInTheCall.containsMatchIn(kept), kept)
        }
    }
}
