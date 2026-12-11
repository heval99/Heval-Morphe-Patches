package app.template.patches.truecaller.misc.callscreen

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.methodCall
import app.morphe.patcher.string

// toString() of the call UI's caller-info model (x59 in 26.48.7), a Kotlin data class:
// CallUICallerInfo(normalisedNumber=..., numberForDisplay=..., profileName=..., altName=...).
// Only the stable prefix is matched; the fields are mapped by the labels in the patch.
internal object CallerInfoToStringFingerprint : Fingerprint(
    name = "toString",
    returnType = "Ljava/lang/String;",
    parameters = listOf(),
    filters = listOf(string("CallUICallerInfo(normalisedNumber=", StringComparisonType.STARTS_WITH)),
)

// The phonebook-contact factory (b69.a in 26.48.7): (rc9)w69, builds the PhoneBookContact model
// (q69, a w69 subclass) with its (xu4, String, String, Z, Z, gwn) constructor. The constructor
// signature is unique in the APK.
internal object PhoneBookContactFactoryFingerprint : Fingerprint(
    returnType = "Lw69;",
    parameters = listOf("Lrc9;"),
    filters = listOf(
        methodCall(
            name = "<init>",
            parameters = listOf("Lxu4;", "Ljava/lang/String;", "Ljava/lang/String;", "Z", "Z", "Lgwn;"),
        ),
    ),
)
