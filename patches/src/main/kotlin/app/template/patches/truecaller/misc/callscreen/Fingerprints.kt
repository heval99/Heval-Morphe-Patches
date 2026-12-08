package app.template.patches.truecaller.misc.callscreen

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.methodCall
import app.morphe.patcher.string

// toString() of the call UI's caller-info model (c49 in 26.47.6), a Kotlin data class:
// CallUICallerInfo(normalisedNumber=..., numberForDisplay=..., profileName=..., altName=...).
// Only the stable prefix is matched; the fields are mapped by the labels in the patch.
internal object CallerInfoToStringFingerprint : Fingerprint(
    name = "toString",
    returnType = "Ljava/lang/String;",
    parameters = listOf(),
    filters = listOf(string("CallUICallerInfo(normalisedNumber=", StringComparisonType.STARTS_WITH)),
)

// The phonebook-contact factory (g49.a in 26.47.6): (xa9)b59, builds the phonebook model with its
// (fu4, String, String, Z, Z, ntn) constructor. The constructor signature is unique in the APK.
internal object PhoneBookContactFactoryFingerprint : Fingerprint(
    returnType = "Lb59;",
    parameters = listOf("Lxa9;"),
    filters = listOf(
        methodCall(
            name = "<init>",
            parameters = listOf("Lfu4;", "Ljava/lang/String;", "Ljava/lang/String;", "Z", "Z", "Lntn;"),
        ),
    ),
)
