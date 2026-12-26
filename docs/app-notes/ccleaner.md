# CCleaner

`com.piriform.ccleaner`, `COMPATIBILITY_CCLEANER`. New notes go at the end; the rules are in [README.md](README.md).

## Until 25 December 2026, from above the entry in Constants.kt

Checked 2026-11-13 against com.piriform.ccleaner 26.16.1 (versionCode 800011534, Google Play
arm64-v8a split set merged; signer CN=Piriform Ltd, cert SHA-256 a6b7f6a1...814a). Avast
Cleaner codebase, 361k methods; app-owned classes keep readable package names while members
use private-use Unicode glyphs, so every hook is anchored on shape and callee.
  - Enable Premium: the single no-arg boolean on PremiumServiceImpl that reads the active
    flag of AclLicenseInfo in the billing license flow, with 75 call sites (feature gates,
    dashboard cards, adviser, the ad service). It returns true now. Play Billing and the
    Avast account are untouched; the product type getter only feeds two adviser cards.
  - Disable ads: GMA only. BaseAdService and the home feed's AdMobDataSource initialize GMA
    and load every format; the MAX/Meta/IronSource/Unity/Vungle/Mintegral/Pangle/InMobi
    classes are mediation adapters with no app call sites. areAdsAllowed() is forced false,
    MobileAds.initialize and the other MobileAds statics are no-oped (the app calls
    setAppVolume, rule 9), and every GMA load entry point returns at once.
  - Disable telemetry: Avast tracking2 maps domain events to Firebase events and sends them
    through FirebaseTracker, with FirebaseTrackerProxy in front; both plus FirebaseManager
    (user properties, Crashlytics keys) are no-oped, every public void FirebaseCrashlytics
    method returns at once, and the manifest collection switches are forced off. Burger and
    local logging are untouched.
Smoke-tested and bytecode-verified; NOT run on a device.

## Newer notes
