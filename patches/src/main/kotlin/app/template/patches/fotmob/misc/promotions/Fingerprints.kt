package app.template.patches.fotmob.misc.promotions

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.methodCall
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags

// The FotMob+ promo config model keeps its name.
internal const val PLUS_PROMO_CONFIG = "Lcom/fotmob/android/feature/billing/model/PlusPromoConfig;"

// The static reader that parses the "fotmobplus_promo" Remote Config value into a PlusPromoConfig
// (239: jnb.a()). Both callers null-check its result: the promo eligibility coroutine then answers
// false, and the RevenueCat experiment attribute is not set.
internal const val CARD_OFFER_APP_MESSAGE = "Lcom/fotmob/android/feature/appmessage/model/CardOfferAppMessage;"
internal const val NETWORK_RESULT = "Lcom/fotmob/android/network/model/NetworkResult;"

// The flow method that turns a CardOffer network result into a CardOfferAppMessage (242: n10.a):
// (NetworkResult, Continuation)Object, and the only method that constructs the kept-name
// CardOfferAppMessage from a CardOffer. Without a CardOffer it falls through to the stock fallback.
internal object CardOfferProducerFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf(NETWORK_RESULT, "L"),
    filters = listOf(
        methodCall(
            definingClass = CARD_OFFER_APP_MESSAGE,
            name = "<init>",
            parameters = listOf("Lcom/fotmob/models/CardOffer;"),
            returnType = "V",
        ),
    ),
)

internal object PlusPromoConfigFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = PLUS_PROMO_CONFIG,
    parameters = listOf(),
    strings = listOf(string("fotmobplus_promo", StringComparisonType.CONTAINS)),
)
