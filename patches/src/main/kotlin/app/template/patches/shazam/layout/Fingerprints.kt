package app.template.patches.shazam.layout

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.string

// AppleMusicUpsellCardItem: the "Try Apple Music free for 1 month" card that the Library tab puts
// first in its Recent Shazams row. The class is R8-renamed (a10 in 17.2.0), so it is found through
// its data class toString(), whose prefix string is unique in the dex.
internal object AppleMusicUpsellCardItemToStringFingerprint : Fingerprint(
    returnType = "Ljava/lang/String;",
    parameters = listOf(),
    filters = listOf(string("AppleMusicUpsellCardItem(title=", StringComparisonType.STARTS_WITH)),
)
