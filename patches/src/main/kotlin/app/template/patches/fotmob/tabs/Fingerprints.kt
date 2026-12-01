package app.template.patches.fotmob.tabs

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.string

// MainActivity is the manifest-declared launcher activity, so R8 keeps its name. Its tab-from-intent
// method (242: i0) is the only (Z)V method that reads the "tab_number" extra: onCreate calls it when
// there is no saved state, onNewIntent calls it for an intent that names a tab, and it opens that tab
// (the Matches tab without an extra).
internal object MainActivityTabFromIntentFingerprint : Fingerprint(
    definingClass = "Lcom/fotmob/android/ui/MainActivity;",
    returnType = "V",
    parameters = listOf("Z"),
    strings = listOf(string("tab_number", StringComparisonType.EQUALS)),
)
