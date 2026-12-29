package app.template.patches.scores365.misc.ads

import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.returnEarly
import app.template.patches.shared.Constants.COMPATIBILITY_365SCORES
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

// 14.9.8 replaced the Google Mobile Ads classes with the next-gen Ads SDK, which is compiled
// into the app and R8-renamed to ads_mobile_sdk.*. There is no stable SDK class left to hook
// (only the manifest-kept common.AdActivity), so Disable ads works at the app layer instead.
//
// EntitlementRepository (14.9.8: uej) has two no-arg boolean gates that every ad path asks:
//   - the "ads removed" gate, which logs "isUserAdsRemoved=" (EntFlow) - uej.e() in 14.9.8,
//     eoi.e() in 14.9.7;
//   - its sibling, which reads forceShowAds + IsUserRemovedAdsPackageBuying and does not log the
//     isUserAdsRemoved line - uej.a() in 14.9.8, eoi.a() in 14.9.7.
// Every banner, interstitial, in-feed/MPU, AllScores and betting-promo path checks them through
// uej.c ("showAds=") and uej.d. Forcing both true makes the app behave as if ads were removed,
// which also blocks the betting promos (BPMB).
private const val ADS_REMOVED = "isUserAdsRemoved="
// The debug override key: "forceShowAds" up to 15.0.0, "force_show_ads" (read through a remote-config
// helper) since 15.0.1.
private val FORCE_SHOW_ADS = setOf("forceShowAds", "force_show_ads")
private const val PURCHASE_FLAG = "IsUserRemovedAdsPackageBuying"

// The app's own ad gates. Declared on an R8-renamed interface and implemented by readable base
// activities (GameCenterBaseActivity, BottomNavigationActivity, WebViewActivity, ...) plus a few
// R8-renamed classes. 14.9.8 renamed BaseActionBarActivity to u41, so the presence check uses
// GameCenterBaseActivity, which still survives R8.
// 15.0.5 renamed the methods too, so AdGates finds the interface and its two gates by what they do.
internal const val GATE_ACTIVITY = "Lcom/scores365/gameCenter/GameCenterBaseActivity;"

/** The reasons GameCenterBaseActivity gives for showing no ads (adsBlockReason() up to 15.0.4). */
private val BLOCK_REASONS = setOf("ads_free", "landscape", "no_settings", "competition_blocked")

/**
 * The app's ad screen interface with its two gates: [show] (showAdsForContext up to 15.0.4), which the match page
 * answers with "there is no reason to block ads", and [banner] (isBannerNeedToBeShown), which the base activity
 * answers with another gate of the interface.
 */
internal class AdGates(val type: String, val show: String, val banner: String) {
    fun isGate(method: Method) =
        method.name in setOf(show, banner) && method.returnType == "Z" && method.parameterTypes.isEmpty() && method.implementation != null
}

private fun Method.callsOwn(names: Set<String>, returnType: String) = implementation?.instructions?.any { insn ->
    ((insn as? ReferenceInstruction)?.reference as? MethodReference)?.let {
        it.name in names && it.returnType == returnType && it.parameterTypes.isEmpty()
    } == true
} == true

/** The class [type] and the app's classes above it. */
private fun BytecodePatchContext.withParents(type: String): List<ClassDef> =
    generateSequence(classDefByOrNull(type)) { below -> below.superclass?.let { classDefByOrNull(it) } }.toList()

private fun BytecodePatchContext.hasInterface(type: String, wanted: String): Boolean =
    withParents(type).any { line -> line.interfaces.any { it == wanted || hasInterface(it, wanted) } }

internal fun BytecodePatchContext.adGates(): AdGates {
    val page = classDefBy(GATE_ACTIVITY)
    val reason = page.methods.singleOrNull {
        it.returnType == "Ljava/lang/String;" && it.parameterTypes.isEmpty() && it.strings().containsAll(BLOCK_REASONS)
    } ?: throw PatchException("Disable ads: $GATE_ACTIVITY has no single method with the reasons $BLOCK_REASONS")
    val (base, type) = withParents(GATE_ACTIVITY).flatMap { owner -> owner.interfaces.mapNotNull { classDefByOrNull(it) }.map { owner to it } }
        .singleOrNull { (_, declared) ->
            declared.methods.any { it.name == reason.name && it.returnType == reason.returnType && it.parameterTypes.isEmpty() }
        } ?: throw PatchException("Disable ads: no single interface of $GATE_ACTIVITY declares ${reason.name}()")
    val answers = type.methods.filter { it.returnType == "Z" && it.parameterTypes.isEmpty() }.map { it.name }.toSet()
    fun ClassDef.gate(what: String, calls: (Method) -> Boolean) =
        methods.filter { it.name in answers && it.returnType == "Z" && it.parameterTypes.isEmpty() && calls(it) }.map { it.name }.singleOrNull()
            ?: throw PatchException("Disable ads: ${this.type} has no single $what gate of ${type.type}")
    val show = page.gate("showAdsForContext") { it.callsOwn(setOf(reason.name), reason.returnType) }
    val banner = base.gate("isBannerNeedToBeShown") { it.callsOwn(answers - it.name, "Z") }
    if (show == banner) throw PatchException("Disable ads: one method of ${type.type} is both ad gates")
    return AdGates(type.type, show, banner)
}

@Suppress("unused")
val disableAdsPatch = bytecodePatch(
    name = "Disable ads",
    description = "Removes all ads."
) {
    compatibleWith(COMPATIBILITY_365SCORES)

    execute {
        // 1. The two entitlement gates answer "ads removed".
        var gateOwner: String? = null
        classDefForEach { classDef ->
            if (gateOwner == null && classDef.methods.any { it.isEntitlementGate() }) gateOwner = classDef.type
        }
        val ownerType = gateOwner ?: throw PatchException("Disable ads: no ()Z gate logging $ADS_REMOVED")
        val gates = mutableClassDefBy(ownerType).methods.filter {
            it.returnType == "Z" && it.parameterTypes.isEmpty() && it.implementation != null
        }
        val removedGate = gates.singleOrNull { it.strings().contains(ADS_REMOVED) }
            ?: throw PatchException("Disable ads: no single $ownerType ()Z with $ADS_REMOVED")
        val siblingGate = gates.singleOrNull { method ->
            method !== removedGate &&
                !method.strings().contains(ADS_REMOVED) &&
                method.strings().let { strings -> PURCHASE_FLAG in strings && strings.any { it in FORCE_SHOW_ADS } }
        } ?: throw PatchException("Disable ads: no single $ownerType ()Z reading a force-show-ads key + $PURCHASE_FLAG")
        removedGate.returnEarly(true)
        siblingGate.returnEarly(true)

        // 2. The per-activity gates answer false, so no banner slot or interstitial is requested
        // and the layout keeps no empty ad space.
        val screens = adGates()
        val named = mutableListOf<String>()
        classDefForEach { classDef ->
            if (classDef.methods.any { screens.isGate(it) }) named += classDef.type
        }
        // The names are short in 15.0.5: other classes have such a method too.
        val owners = named.filter { hasInterface(it, screens.type) }
        if (GATE_ACTIVITY !in owners) {
            throw PatchException("$GATE_ACTIVITY no longer implements the app ad gates")
        }
        for (owner in owners) {
            mutableClassDefBy(owner).methods.filter { screens.isGate(it) }.forEach { it.returnEarly(false) }
        }
    }
}

private fun Method.isEntitlementGate() =
    returnType == "Z" && parameterTypes.isEmpty() && implementation != null && strings().contains(ADS_REMOVED)

private fun Method.strings(): List<String> =
    implementation?.instructions?.toList().orEmpty().mapNotNull {
        ((it as? ReferenceInstruction)?.reference as? StringReference)?.string
    }
