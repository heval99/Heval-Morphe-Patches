package app.template.patches.camscanner.premium

import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.returnEarly
import app.template.patches.camscanner.FlutterVipFingerprint
import app.template.patches.camscanner.IsPremiumFingerprint
import app.template.patches.camscanner.KeySyncFingerprint
import app.template.patches.camscanner.VipExpiryFingerprint
import app.template.patches.camscanner.VipStatusCodeFingerprint
import app.template.patches.camscanner.VipUtilFingerprint
import app.template.patches.shared.Constants.COMPATIBILITY_CAMSCANNER

/**
 * CamScanner keeps its local subscription state in AccountPreference: the vip boolean
 * "qp3sdjd30renew02sd", the status code "qp3sdjd79xhdas02sd", the expiry
 * "tkreds3sdvv22ccsx3xd3", the Flutter account_state query and KEY_SYNC; VipUtil has a second
 * shared-preference vip lookup. They all report a lifetime subscription now.
 *
 * Cloud credits, document conversion and other work the server performs are not touched. The
 * pirate flag is deliberately left alone: forcing it to "genuine" re-routes image editing into a
 * path that then fails the signature check.
 */
@Suppress("unused")
val enablePremiumPatch = bytecodePatch(
    name = "Enable Premium",
    description = "Reports a local VIP account and lifetime expiry for the on-device premium gates.",
) {
    compatibleWith(COMPATIBILITY_CAMSCANNER)

    execute {
        IsPremiumFingerprint.method.returnEarly(true)
        VipStatusCodeFingerprint.method.returnEarly(1L)
        VipExpiryFingerprint.method.returnEarly(9999999999L)
        FlutterVipFingerprint.method.returnEarly(true)
        KeySyncFingerprint.method.returnEarly(true)
        VipUtilFingerprint.method.returnEarly(true)
    }
}
